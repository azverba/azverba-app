import json
from uuid import UUID
from fastapi import APIRouter,Depends,HTTPException
from pydantic import BaseModel,Field,ConfigDict,ValidationError
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..core import ratelimit
from ..db.pool import user_conn
from ..ai import service as ai
from ..ai.base import AIError
from ..engines import conversation as C, writing as W

router=APIRouter(prefix='/conversations',tags=['conversation'])
class Correction(BaseModel):
    original: str=Field(max_length=2000)
    corrected: str=Field(max_length=2000)
    why_en: str=Field(max_length=2000)
    why_ar: str=Field(max_length=2000)
class Scores(BaseModel):
    grammar:int=Field(ge=0,le=100)
    clarity:int=Field(ge=0,le=100)
    professional_tone:int=Field(ge=0,le=100)
class Feedback(BaseModel):
    strength:str=Field(max_length=2000)
    corrections:list[Correction]=Field(max_length=3)
    better_reply:str=Field(min_length=1,max_length=4000)
    tip_en:str=Field(max_length=2000)
    tip_ar:str=Field(max_length=2000)
    scores:Scores
class Turn(BaseModel):
    reply:str=Field(min_length=1,max_length=2500)
    feedback:Feedback
class Start(BaseModel):
    scenario_id:str=Field(max_length=80)
    client_id:UUID
class Reply(BaseModel):
    text:str=Field(min_length=2,max_length=2500)
    client_id:UUID

@router.get('/scenarios')
def scenarios(uid:str=Depends(current_user)):
    return C.SCENARIOS

@router.get('')
def history(uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        return c.execute('''select c.*, (select count(*) from conversation_messages m where m.conversation_id=c.id and role='user') as turns
            from conversations c order by started_at desc limit 50''').fetchall()

def read_session(c,cid):
    row=c.execute('select * from conversations where id=%s',(cid,)).fetchone()
    if not row: raise HTTPException(404,'Conversation not found')
    messages=c.execute('''select id,role,content,turn_index from conversation_messages where conversation_id=%s
        order by turn_index nulls last,created_at,id''',(cid,)).fetchall()
    feedback=c.execute('select message_id,feedback from conversation_assessments where conversation_id=%s order by created_at',(cid,)).fetchall()
    by_id={str(m['id']):m['content'] for m in messages if m['role']=='user'}
    for f in feedback:
        original=by_id.get(str(f['message_id']))
        if original is not None and f['feedback']:
            f['feedback']=C.learner_feedback(original,f['feedback'])
    return {'conversation':row,'scenario':C.scenario(row['scenario']),'messages':messages,'feedback':feedback,'limit':20}

@router.post('')
def start(req:Start,uid:str=Depends(current_user)):
    s=C.scenario(req.scenario_id)
    if not s: raise HTTPException(422,'Unknown scenario')
    # Deterministic per-user request ID lets retries reopen the same session.
    from uuid import uuid5
    cid=uuid5(UUID(uid),str(req.client_id))
    with user_conn(uid) as c:
        c.execute('insert into conversations (id,user_id,scenario) values (%s,%s,%s) on conflict (id) do nothing',(cid,uid,s['id']))
        row=c.execute('select scenario from conversations where id=%s for update',(cid,)).fetchone()
        if row['scenario']!=req.scenario_id: raise HTTPException(409,'This request ID was used for another scenario')
        c.execute('''insert into conversation_messages (conversation_id,user_id,role,content,turn_index)
            values (%s,%s,'assistant',%s,0) on conflict (conversation_id,turn_index) do nothing''',(cid,uid,s['opening']))
        return read_session(c,cid)

@router.get('/{cid}')
def get_session(cid:UUID,uid:str=Depends(current_user)):
    with user_conn(uid) as c: return read_session(c,cid)

@router.post('/{cid}/messages')
def reply(cid:UUID,req:Reply,uid:str=Depends(current_user)):
    if not req.text.strip(): raise HTTPException(422,'Write a reply first')
    err=None
    with user_conn(uid) as c:
        # Serialise turns before the provider call. Concurrent retries cannot double-charge or interleave.
        conv=c.execute('select * from conversations where id=%s for update',(cid,)).fetchone()
        if not conv: raise HTTPException(404,'Conversation not found')
        old=c.execute('select conversation_id,content from conversation_messages where client_id=%s',(req.client_id,)).fetchone()
        if old:
            if str(old['conversation_id'])!=str(cid) or old['content']!=req.text.strip(): raise HTTPException(409,'This reply ID was already used')
            return read_session(c,cid)
        if conv['ended_at']: raise HTTPException(409,'This session is complete. Start a new conversation.')
        messages=c.execute('select role,content from conversation_messages where conversation_id=%s order by turn_index nulls last,created_at,id',(cid,)).fetchall()
        turns=sum(m['role']=='user' for m in messages)
        if turns>=20: raise HTTPException(422,'This practice session has reached 20 replies. Start a new session.')
        s=C.scenario(conv['scenario'])
        if not s: raise HTTPException(409,'This scenario is no longer available')
        ratelimit.check(uid)
        mode=c.execute('select explanation_mode from profiles where user_id=%s',(uid,)).fetchone()['explanation_mode']
        payload=json.dumps({'counterpart_role':s['role'],'scenario_facts':s['facts'],'learner_goal':s['goal'],'explanation_mode':mode,'history':messages,'learner_reply':req.text.strip()},ensure_ascii=False)
        try:
            data,res=ai.run_json(c,uid,'business_conversation',C.SYSTEM,payload,max_tokens=2200)
            result=Turn.model_validate(data)
            fb=C.learner_feedback(req.text.strip(),result.feedback.model_dump())
        except (AIError,ValueError,ValidationError) as e:
            err=str(e)
        if err is None:
            mid=c.execute('''insert into conversation_messages (conversation_id,user_id,role,content,turn_index,client_id)
                values (%s,%s,'user',%s,%s,%s) returning id''',(cid,uid,req.text.strip(),turns*2+1,req.client_id)).fetchone()['id']
            c.execute('''insert into conversation_messages (conversation_id,user_id,role,content,turn_index)
                values (%s,%s,'assistant',%s,%s)''',(cid,uid,result.reply,turns*2+2))
            c.execute('''insert into conversation_assessments (conversation_id,user_id,message_id,scores,repeated_errors,recommendations,feedback)
                values (%s,%s,%s,%s,%s,%s,%s)''',(cid,uid,mid,Jsonb(fb['scores']),Jsonb(fb['corrections']),Jsonb([fb['tip_en'],fb['tip_ar']]),Jsonb(fb)))
            return read_session(c,cid)
    # Allow usage/error logging to commit even when inference or validation fails.
    status=429 if 'budget' in (err or '').lower() or 'rate' in (err or '').lower() else 503
    raise HTTPException(status,'Conversation feedback is temporarily unavailable. Your reply was not saved. Retry shortly; your earlier messages are safe.')

@router.post('/{cid}/finish')
def finish(cid:UUID,uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        r=c.execute('update conversations set ended_at=coalesce(ended_at,now()) where id=%s returning id',(cid,)).fetchone()
        if not r: raise HTTPException(404,'Conversation not found')
        return read_session(c,cid)
