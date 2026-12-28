import json,uuid
from app.practice05 import CATALOG,BY_ID,check
from .conftest import ROOT,db

def request(unit='status-a1',**kw):
    return dict(client_id=str(uuid.uuid4()),unit_id=unit,stage='first',text=BY_ID.get(unit,BY_ID['status-a1'])['model'],**kw)

def test_six_original_bridge_units_and_assets_match():
    assert [u['level'] for u in CATALOG['units']]==['A1','A2','B1','B2','C1','C2']
    assert len({u['record'] for u in CATALOG['units']})==6
    for u in CATALOG['units']:
        assert len(u['grammar'])==2 and len(u['questions'])==4
        assert u['record_ar'] and u['task_ar'] and len(u['annotate'])==3
        assert all(x['detected'] for x in check(u['id'],u['model'])['checks'])
    assert json.loads((ROOT/'web/lib/practice05.json').read_text())==CATALOG
    assert json.loads((ROOT/'backend/app/content/practice05.json').read_text())==CATALOG

def test_checks_are_bounded_features_not_grammar_scores():
    a=check('status-a1','K140 400 Sarah')
    assert not any(x['detected'] for x in a['checks'])
    assert a['word_count']==3 and 'not meaning' in a['note']
    a=check('status-a1',BY_ID['status-a1']['model'],{'0':' k14 ','1':'forty','2':'3','3':'ON HOLD'})
    assert all(x['detected'] for x in a['retrieval'])
    assert not check('status-a1','',{'0':'not K14'})['retrieval'][0]['detected']

def test_catalog_auth_and_invalid_attempts(client,user):
    h=user[1]
    assert client.get('/practice/catalog').status_code==401
    assert len(client.get('/practice/catalog',headers=h).json()['units'])==18
    assert client.post('/practice/attempts',headers=h,json=request(unit='missing')).status_code==404
    for change in [dict(text=' '*20),dict(text='x'*6001),dict(answers={'9':'x'}),dict(answers={'0':'x'*121}),dict(stage='other')]:
        data=request();data.update(change)
        assert client.post('/practice/attempts',headers=h,json=data).status_code==422
    data=request();data['extra']='not allowed'
    assert client.post('/practice/attempts',headers=h,json=data).status_code==422
    assert client.get('/practice/attempts?limit=51',headers=h).status_code==422

def test_saved_attempt_retries_conflicts_isolation_and_no_ai(client,user,user2):
    uid,h=user;_,h2=user2
    data=request()
    a=client.post('/practice/attempts',headers=h,json=data);assert a.status_code==200
    a=a.json();b=client.post('/practice/attempts',headers=h,json=data).json()
    assert a==b and a['checks']['word_count']==27
    assert client.get('/practice/attempts',headers=h2).json()['attempts']==[]
    assert client.get('/practice/attempts?unit_id=status-a1',headers=h).json()['attempts'][0]['text']==data['text']
    data['text']+=' Changed.'
    assert client.post('/practice/attempts',headers=h,json=data).status_code==409
    with db() as c:
        row=c.execute('select correct,score,exercise_id from quiz_results where id=%s',(a['id'],)).fetchone()
        assert row==dict(correct=None,score=None,exercise_id=None)
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0

def test_revision_requires_own_first_draft_and_real_change(client,user,user2):
    h=user[1];h2=user2[1];first=request()
    assert client.post('/practice/attempts',headers=h,json=first).status_code==200
    revised=request();revised.update(stage='revised',baseline_client_id=first['client_id'],reflection='I kept the scope clear.',text=first['text']+' No approval is recorded.')
    assert client.post('/practice/attempts',headers=h2,json=revised).status_code==422
    a=client.post('/practice/attempts',headers=h,json=revised);assert a.status_code==200
    assert a.json()['comparison']['revised_word_count']>a.json()['comparison']['first_word_count']
    bad=dict(revised,client_id=str(uuid.uuid4()),text=first['text'])
    assert client.post('/practice/attempts',headers=h,json=bad).status_code==422
    bad=dict(revised,client_id=str(uuid.uuid4()),baseline_client_id=revised['client_id'])
    assert client.post('/practice/attempts',headers=h,json=bad).status_code==422
    bad=dict(revised,client_id=str(uuid.uuid4()),reflection='')
    assert client.post('/practice/attempts',headers=h,json=bad).status_code==422
    bad=dict(revised,client_id=str(uuid.uuid4()),unit_id='receipt-a2')
    assert client.post('/practice/attempts',headers=h,json=bad).status_code==422
