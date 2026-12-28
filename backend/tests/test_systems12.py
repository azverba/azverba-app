import copy,json,pathlib,pytest
from app.inspection_path import validate_state as validate_base
from app.routers.workspace import SYSTEMS_PACK as PACK
def validate_state(s):return validate_base(s,PACK)
from .test_workspace05 import save
from .conftest import db
ROOT=pathlib.Path(__file__).resolve().parents[2]
FIX=json.loads((ROOT/'qa/systems12-state-fixtures.json').read_text())

def test_path_content_chains_and_unique_information():
    assert len(PACK['modules'])==4 and len(PACK['chains'])==3 and len(PACK['steps'])==12
    assert sum(len(m['vocabulary']) for m in PACK['modules'])==20
    assert sum(len(m['grammar']) for m in PACK['modules'])==8
    assert len({s['reading'] for s in PACK['steps']})==12
    assert len({s['audio'][0]['text'] for s in PACK['steps']})==12
    for i,s in enumerate(PACK['steps']):
        assert s['chain']==i//4 and s['module']==i%4
        assert s['audio'][0]['text']!=s['reading']
        assert bool(s['model'])==(i<4)
        assert len(s['questions'])==4
        if s['model']:assert 60<=len(s['model'].split())<=160
        for q in s['questions']:
            assert len({o['id'] for o in q['options']})==3
            assert q['correct_option'] in {o['id'] for o in q['options']}
            assert q['feedback'] and q['feedback_ar'] and q['question_ar']
    assert (ROOT/'web/lib/systems_path12.json').read_bytes()==(ROOT/'backend/app/content/systems_path12.json').read_bytes()

def test_path_shared_state_fixtures():
    for s in FIX['valid']:assert validate_state(s)==s
    for s in FIX['invalid']:
        with pytest.raises(ValueError):validate_state(s)
    s=copy.deepcopy(FIX['valid'][0]);s['private_extra']='not accepted'
    with pytest.raises(ValueError):validate_state(s)

def test_path_workspace_auth_isolation_retries_conflicts_and_no_activity(client,user,user2):
    uid,h=user;_,h2=user2;p={'state':FIX['valid'][0]}
    assert client.get('/workspace/systems-path').status_code==401
    a=save(client,h,key='systems-path',payload=p)
    assert a.status_code==200 and a.json()['version']==1
    assert a.json()['payload']==p
    assert client.get('/workspace/systems-path',headers=h2).json()['payload'] is None
    assert save(client,h,key='systems-path',payload=p,version=0).status_code==409
    assert save(client,h,key='systems-path',payload={'state':{'version':'invalid'}},version=1).status_code==422
    assert client.get('/workspace/systems-path',headers=h).json()['payload']==p
    assert client.post('/workspace/systems-path/remove',headers=h,json={'base_version':1}).status_code==200
    assert client.get('/workspace/systems-path',headers=h).json()['payload'] is None
    assert save(client,h,key='systems-path',payload=p,version=0).status_code==409
    assert save(client,h,key='systems-path',payload=p,version=2).status_code==200
    with db() as c:
        assert c.execute('select count(*) n from quiz_results where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0

def test_path_workspace_direct_rls_and_export(client,user,user2):
    uid,h=user;uid2,_=user2
    assert save(client,h,key='systems-path',payload={'state':FIX['valid'][1]}).status_code==200
    export=client.get('/me/export',headers=h).json()
    assert any(x['key']=='systems-path' for x in export['learning_workspace'])
    with db() as c:
        c.execute('set role authenticated');c.execute("select set_config('request.jwt.claim.sub',%s,false)",(uid2,))
        assert c.execute("select count(*) n from learning_workspace where key='systems-path'").fetchone()['n']==0
        assert c.execute("update learning_workspace set payload='{}'::jsonb where user_id=%s and key='systems-path'",(uid,)).rowcount==0


def test_path_resources_never_accept_the_other_version(client,user):
    from .test_inspection09 import FIX as OLD
    from .test_investigation10 import FIX as MID
    from .test_handoff11 import FIX as PREV
    _,h=user
    assert save(client,h,key='systems-path',payload={'state':OLD['valid'][0]}).status_code==422
    assert save(client,h,key='systems-path',payload={'state':MID['valid'][0]}).status_code==422
    assert save(client,h,key='systems-path',payload={'state':PREV['valid'][0]}).status_code==422
    assert save(client,h,key='inspection-path',payload={'state':FIX['valid'][0]}).status_code==422
    assert save(client,h,key='investigation-path',payload={'state':FIX['valid'][0]}).status_code==422
    assert save(client,h,key='handoff-path',payload={'state':FIX['valid'][0]}).status_code==422
    assert save(client,h,key='systems-path',payload={'state':FIX['valid'][0]}).status_code==200
    assert client.get('/workspace/inspection-path',headers=h).json()['payload'] is None

def test_case_outcomes_are_distinct_and_no_procedure_is_invented():
    s=PACK['steps']
    assert 'night shift' in s[3]['audio'][0]['text'] and 'suggest' in s[3]['audio'][0]['text']
    assert 'Shift B' in s[7]['audio'][0]['text'] and 'suggest' in s[7]['audio'][0]['text']
    assert 'no evidence of abnormal variation' in s[11]['audio'][0]['text'] and 'impossible' in s[11]['audio'][0]['text']
    assert all(len(set(q['correct_option'] for q in step['questions']))==1 for step in s)
    assert all(len(step['review_facts_ar'])==3 for step in s)
    assert len({tuple(step['review_facts_ar']) for step in s})==12
