"""Explicitly saved, unscored practical responses in the existing quiz result store.
No model calls, new tables or automatic uploads. No change to assessed CEFR.
"""
import hashlib
import json
from uuid import UUID
from typing import Literal
from fastapi import APIRouter,Depends,HTTPException,Query
from pydantic import BaseModel,ConfigDict,Field,field_validator,model_validator
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..db.pool import user_conn
from ..practice_content import CATALOG,BY_ID,check,versions
from ..practice_evidence import summary,comparison

router=APIRouter(prefix='/practice',tags=['practical writing'])

class Attempt(BaseModel):
    model_config=ConfigDict(extra='forbid')
    client_id:UUID
    unit_id:str=Field(min_length=1,max_length=80)
    stage:Literal['first','revised']
    text:str=Field(min_length=10,max_length=6000)
    answers:dict[str,str]=Field(default_factory=dict,max_length=4)
    reflection:str=Field(default='',max_length=1000)
    baseline_client_id:UUID|None=None
    model_exposure:Literal['opened_before_save','not_opened_in_session','unknown']|None=None
    content_version:str|None=Field(default=None,max_length=60)
    rubric_version:str|None=Field(default=None,max_length=60)

    @field_validator('answers')
    @classmethod
    def bounded_answers(cls,v):
        if any(k not in {'0','1','2','3'} or len(s)>120 for k,s in v.items()):
            raise ValueError('Answer each of the four retrieval questions in at most 120 characters.')
        return v

    @field_validator('text')
    @classmethod
    def real_text(cls,v):
        if len(v.strip())<10:raise ValueError('Write a response before saving.')
        return v

    @model_validator(mode='after')
    def revision_evidence(self):
        if self.stage=='revised' and (not self.baseline_client_id or len(self.reflection.strip())<5):
            raise ValueError('A revision needs a saved first draft and a short reflection.')
        if self.stage=='first' and self.baseline_client_id:
            raise ValueError('A first draft cannot reference a baseline.')
        if self.baseline_client_id==self.client_id:
            raise ValueError('A revision cannot reference itself.')
        return self

@router.get('/catalog')
def catalog(uid:str=Depends(current_user)):
    return CATALOG

def result(row,first=None):
    out=dict(id=str(row['id']),created_at=row['created_at'],**row['response'])
    if first:out['first_draft']=dict(text=first['text'],checks=first['checks'],client_id=first['client_id'],model_exposure=first.get('model_exposure','unknown'))
    return out

@router.get('/summary')
def practice_summary(uid:str=Depends(current_user)):
    with user_conn(uid) as c:return summary(c)

@router.get('/attempts')
def attempts(unit_id:str|None=None,limit:int=Query(20,ge=1,le=50),uid:str=Depends(current_user)):
    if unit_id is not None and unit_id not in BY_ID:raise HTTPException(404,'Practice unit not found')
    with user_conn(uid) as c:
        rows=c.execute("""select id,created_at,response from quiz_results
            where response->>'practice05'='attempt' and (%s::text is null or response->>'unit_id'=%s)
            order by created_at desc,id desc limit %s""",(unit_id,unit_id,limit)).fetchall()
        references=['practice05:'+r['response']['baseline_client_id'] for r in rows if r['response'].get('baseline_client_id')]
        firsts={r['response']['client_id']:r['response'] for r in c.execute("select response from quiz_results where client_id=any(%s::text[]) and response->>'practice05'='attempt' and response->>'stage'='first'",(references,)).fetchall()} if references else {}
        return dict(attempts=[result(r,firsts.get(r['response'].get('baseline_client_id'))) for r in rows],note='Saved drafts and revisions, not certified proficiency or automatically verified writing quality.')

@router.post('/attempts')
def save(req:Attempt,uid:str=Depends(current_user)):
    if req.unit_id not in BY_ID:raise HTTPException(404,'Practice unit not found')
    # Preserve the exact 0.5 fingerprint for old clients and queued retries.
    added={'model_exposure','content_version','rubric_version'}
    payload=req.model_dump(mode='json',exclude=added)
    payload.update({k:getattr(req,k) for k in added if k in req.model_fields_set})
    fingerprint=hashlib.sha256(json.dumps(payload,sort_keys=True,ensure_ascii=False).encode()).hexdigest()
    client_id='practice05:'+str(req.client_id)
    with user_conn(uid) as c:
        c.execute('select pg_advisory_xact_lock(hashtextextended(%s,0))',(uid+':practice05',))
        old=c.execute('select id,created_at,response from quiz_results where client_id=%s',(client_id,)).fetchone()
        if old:
            if old['response'].get('fingerprint')!=fingerprint:raise HTTPException(409,'This save ID already belongs to a different response. Keep the original or use a new save ID.')
            ref=old['response'].get('baseline_client_id')
            first=c.execute("select response from quiz_results where client_id=%s and response->>'stage'='first'",('practice05:'+ref,)).fetchone() if ref else None
            return result(old,first['response'] if first else None)
        unit=BY_ID[req.unit_id];content_version,rubric_version=versions(unit)
        if (req.content_version is not None and req.content_version!=content_version) or (req.rubric_version is not None and req.rubric_version!=rubric_version):
            raise HTTPException(409,'This practice content changed. Keep your draft and refresh before saving.')
        required=unit.get('requires_unit_id')
        if required and not c.execute("select 1 from quiz_results where response->>'practice05'='attempt' and response->>'unit_id'=%s and response->>'stage'=%s limit 1",(required,unit.get('requires_stage','first'))).fetchone():
            raise HTTPException(422,'Save the required first draft or revision in the preceding strand stage before saving here. Your local draft is unchanged.')
        baseline=None
        if req.baseline_client_id:
            baseline=c.execute("select response from quiz_results where client_id=%s and response->>'practice05'='attempt'",('practice05:'+str(req.baseline_client_id),)).fetchone()
            if not baseline or baseline['response']['unit_id']!=req.unit_id or baseline['response']['stage']!='first':
                raise HTTPException(422,'The saved first draft for this unit is not available in your account.')
            if baseline['response']['text'].strip()==req.text.strip():raise HTTPException(422,'The revision is unchanged. Revise the text before saving it as a revision.')
        checked=check(req.unit_id,req.text,req.answers)
        body=dict(practice05='attempt',fingerprint=fingerprint,**payload,checks=checked)
        body.update(content_version=content_version,rubric_version=rubric_version,model_exposure=req.model_exposure or 'unknown',exposure_basis='Client-reported session state, not verified unaided performance.')
        if baseline:
            body['comparison']=comparison(baseline['response'],body)
        row=c.execute("""insert into quiz_results(user_id,skill,correct,score,response,client_id)
            values(%s,'writing',null,null,%s,%s) returning id,created_at,response""",(uid,Jsonb(body),client_id)).fetchone()
        return result(row,baseline['response'] if baseline else None)
