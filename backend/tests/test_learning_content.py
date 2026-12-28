import json,uuid,subprocess,os
import pytest
from .conftest import db,ROOT
from app.ai import service as ai
from app.ai.providers import MockProvider
from app.ai.base import AIError

@pytest.fixture(scope='module',autouse=True)
def lesson_seed(database):
    subprocess.run(['python',str(ROOT/'scripts/seed_lessons.py')],env=os.environ,check=True)

def turn(s,u):
    return json.dumps({'reply':'Could you confirm the containment owner and deadline?', 'feedback':{
        'strength':'Your request is clear.','corrections':[{'original':'We has','corrected':'We have','why_en':'Plural agreement.','why_ar':'تطابق الفاعل والفعل.'},{'original':'Please confirm containment.','corrected':'Please confirm containment.','why_en':'No change','why_ar':'لا تغيير'},{'original':'not in the user text','corrected':'changed','why_en':'bad','why_ar':'خطأ'}],
        'better_reply':'We have 12 defective panels in lot PV-204. Could you confirm containment?',
        'tip_en':'Add a deadline.','tip_ar':'حدد موعدًا.','scores':{'grammar':70,'clarity':85,'professional_tone':90}}})

def start(client,h):
    return client.post('/conversations',headers=h,json={'scenario_id':'supplier-negotiation','client_id':str(uuid.uuid4())}).json()['conversation']['id']

def test_lesson_catalog_and_answer_keys(client,user):
    uid,h=user
    assert client.get('/lessons').status_code==401
    rows=client.get('/lessons',headers=h).json();assert len(rows)>=12
    lid=rows[0]['id'];l=client.get('/lessons/'+lid,headers=h).json()
    assert len(l['resources'])==1 and l['resources'][0]['integration']=='link_only'
    assert 'answer_key' not in json.dumps(l) and 'explanation_en' not in json.dumps(l['exercises'])
    assert client.post(f'/lessons/{lid}/complete',headers=h).status_code==422
    for e in l['exercises']:
        with db() as c:k=c.execute('select answer_key from exercises where id=%s',(e['id'],)).fetchone()['answer_key']
        payload={'option':k['answer'],'client_id':str(uuid.uuid4())}
        r=client.post(f"/lessons/{lid}/exercises/{e['id']}/answer",headers=h,json=payload)
        assert r.status_code==200 and r.json()['correct']
        assert client.post(f"/lessons/{lid}/exercises/{e['id']}/answer",headers=h,json=payload).status_code==200
        payload['option']=(k['answer']+1)%3
        assert client.post(f"/lessons/{lid}/exercises/{e['id']}/answer",headers=h,json=payload).status_code==409
    # The lesson's own writing task has to be read before the lesson counts (see
    # test_lesson_transfer.py for the gate itself); this test is about the checks and the keys.
    assert client.post(f'/lessons/{lid}/complete',headers=h).status_code==422
    ai.set_test_provider(MockProvider(lambda s,u:json.dumps({'verdict':'meets','right':['You did the task.'],'wrong':[],
        'correction':{'original':'x','corrected':'x','why':'No change needed.'},
        'checks':{'states_observation':True,'no_invented_cause':True,'names_lot_and_sample':True,'grammatical':True},
        'model_answer':'A model answer.'})))
    assert client.post(f'/lessons/{lid}/transfer',headers=h,json={'text':'A sentence for the task.'}).status_code==200
    assert client.post(f'/lessons/{lid}/complete',headers=h).json()['completed']
    assert client.post(f'/lessons/{lid}/complete',headers=h).status_code==200
    assert client.get('/lessons/'+lid,headers=h).json()['completed']
    with db() as c:
        assert c.execute('select count(*) as n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0
        # two checks, the writing task that was read, and the completion itself
        assert c.execute('select count(*) as n from quiz_results where user_id=%s',(uid,)).fetchone()['n']==4

def test_conversation_saved_feedback_and_idempotence(client,user,user2):
    uid,h=user;_,other=user2
    ai.set_test_provider(MockProvider(turn));cid=start(client,h)
    assert client.get(f'/conversations/{cid}',headers=other).status_code==404
    p={'text':'We has 12 defective panels in lot PV-204. Please confirm containment.','client_id':str(uuid.uuid4())}
    r=client.post(f'/conversations/{cid}/messages',headers=h,json=p)
    assert r.status_code==200,r.text
    s=r.json();assert len(s['messages'])==3 and len(s['feedback'])==1
    assert len(s['feedback'][0]['feedback']['corrections'])==1
    assert [m['role'] for m in s['messages']]==['assistant','user','assistant']
    assert client.post(f'/conversations/{cid}/messages',headers=h,json=p).json()['messages']==s['messages']
    assert client.get('/conversations',headers=other).json()==[]
    assert client.get(f'/conversations/{cid}',headers=h).json()['feedback']==s['feedback']
    assert client.post(f'/conversations/{cid}/finish',headers=h).json()['conversation']['ended_at']
    assert client.post(f'/conversations/{cid}/messages',headers=h,json={'text':'Another reply','client_id':str(uuid.uuid4())}).status_code==409
    with db() as c:assert c.execute("select count(*) as n from ai_usage where user_id=%s and feature='business_conversation'",(uid,)).fetchone()['n']==1

def test_conversation_provider_failure_preserves_history(client,user):
    uid,h=user;cid=start(client,h)
    def boom(s,u):raise AIError('provider unavailable')
    ai.set_test_provider(MockProvider(boom))
    p={'text':'Could you confirm containment?','client_id':str(uuid.uuid4())}
    assert client.post(f'/conversations/{cid}/messages',headers=h,json=p).status_code==503
    assert len(client.get(f'/conversations/{cid}',headers=h).json()['messages'])==1
    with db() as c:assert c.execute('select count(*) as n from ai_usage where user_id=%s and not ok',(uid,)).fetchone()['n']==1
    ai.set_test_provider(MockProvider(turn))
    assert client.post(f'/conversations/{cid}/messages',headers=h,json=p).status_code==200

def test_conversation_invalid_feedback_not_saved(client,user):
    _,h=user;cid=start(client,h)
    ai.set_test_provider(MockProvider(lambda s,u:'{"reply":"hello","feedback":{}}'))
    r=client.post(f'/conversations/{cid}/messages',headers=h,json={'text':'Please update us.','client_id':str(uuid.uuid4())})
    assert r.status_code==503
    assert len(client.get(f'/conversations/{cid}',headers=h).json()['messages'])==1

def test_conversation_start_retry_and_parent_isolation(client,user,user2):
    uid,h=user;uid2,other=user2
    p={'scenario_id':'quality-meeting','client_id':str(uuid.uuid4())}
    a=client.post('/conversations',headers=h,json=p).json();b=client.post('/conversations',headers=h,json=p).json()
    assert a['conversation']['id']==b['conversation']['id'] and len(b['messages'])==1
    cid=a['conversation']['id']
    import psycopg
    with pytest.raises(psycopg.errors.InsufficientPrivilege):
        with db() as c:
            with c.transaction():
                c.execute('set local role authenticated');c.execute("select set_config('request.jwt.claim.sub',%s,true)",(uid2,))
                c.execute("insert into conversation_messages(conversation_id,user_id,role,content) values (%s,%s,'user','bad parent')",(cid,uid2))


def test_rewrite_uses_only_matching_fact_preserving_edits():
    from app.engines.conversation import learner_feedback
    text='We has 12 panels in lot PV-204. Please confirm the owner.'
    fb={'better_reply':'We have appointed an owner and approved lot PV-204.', 'corrections':[
        {'original':'We has','corrected':'We have'},
        {'original':'12 panels','corrected':'10 panels'},
        {'original':'Please confirm the owner.','corrected':'Please confirm the owner.'},
        {'original':'missing text','corrected':'new text'}]}
    result=learner_feedback(text,fb)
    assert result['better_reply']=='We have 12 panels in lot PV-204. Please confirm the owner.'
    assert len(result['corrections'])==1
