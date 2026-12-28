import hashlib,json,uuid
from pathlib import Path
from psycopg.types.json import Jsonb
from app.practice05 import CATALOG as OLD,check as old_check
from app.practice06 import CATALOG as STRAND
from app.practice_content import CATALOG,BY_ID,check
from .conftest import ROOT,db


def payload(unit='status-a1',**kw):
    data=dict(client_id=str(uuid.uuid4()),unit_id=unit,stage='first',text=BY_ID[unit]['model'])
    data.update(kw)
    return data


def test_linked_original_content_and_export_parity():
    units=STRAND['units']
    assert len(units)==12 and len({u['record'] for u in units})==12
    assert len(CATALOG['units'])==18
    assert CATALOG['units'][:6]==OLD['units']
    previous=None
    for u in units:
        assert u['requires_unit_id']==previous
        previous=u['id']
        assert len(u['vocabulary'])==5 and len(u['grammar'])==2
        assert len(u['questions'])==4 and len(u['listening_script'])==2
        result=check(u['id'],u['model'],{str(i):q[1][0] for i,q in enumerate(u['questions'])})
        assert all(x['detected'] for x in result['checks']),u['id']
        assert all(x['detected'] for x in result['retrieval'])
        assert 'client-reported' in result['note']
    for file in ['backend/app/content/practice06.json','web/lib/practice06.json']:
        assert json.loads((ROOT/file).read_text())==STRAND


def test_strand_progression_saved_revision_and_no_level_promotion(client,user):
    uid,h=user
    second=STRAND['units'][1]['id']
    blocked=client.post('/practice/attempts',headers=h,json=payload(second))
    assert blocked.status_code==422
    for u in STRAND['units']:
        data=payload(u['id'],model_exposure='not_opened_in_session',content_version=u['content_version'],rubric_version=u['rubric_version'])
        response=client.post('/practice/attempts',headers=h,json=data)
        assert response.status_code==200,response.text
        assert response.json()['model_exposure']=='not_opened_in_session'
        assert client.post('/practice/attempts',headers=h,json=data).json()==response.json()
        if u['step']=='guided':
            revised=payload(u['id'],stage='revised',baseline_client_id=data['client_id'],text=u['model']+' Please confirm the review scope.',reflection='I made the evidence request more specific.')
            assert client.post('/practice/attempts',headers=h,json=revised).status_code==200
    summary=client.get('/practice/summary',headers=h).json()
    assert summary['first_drafts']==12 and summary['revisions']==4 and summary['tasks_attempted']==12
    analytics=client.get('/analytics',headers=h).json()
    assert analytics['applied_writing']['total_saves']==16
    assert analytics['daily_goal']['completed'] is True
    assert analytics['streak']==1
    assert analytics['skill_performance']==[]
    assert analytics['writing_activity']['submissions']==0
    with db() as c:
        assert c.execute('select count(*) n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0


def test_rich_comparison_snapshots_retry_and_isolation(client,user,user2):
    h=user[1];h2=user2[1]
    first=payload(text='A short draft with missing record details.',model_exposure='unknown')
    a=client.post('/practice/attempts',headers=h,json=first).json()
    revised=payload(stage='revised',baseline_client_id=first['client_id'],reflection='I restored the recorded identifier and scope.',model_exposure='opened_before_save')
    b=client.post('/practice/attempts',headers=h,json=revised)
    assert b.status_code==200,b.text
    b=b.json()
    assert b['first_draft']['text']==first['text']
    assert b['first_draft']['model_exposure']=='unknown'
    assert b['comparison']['comparable_features'] is True
    assert any(not f['before'] and f['after'] for f in b['comparison']['feature_changes'])
    assert 'score' not in b['comparison']
    assert client.post('/practice/attempts',headers=h,json=revised).json()==b
    assert client.get('/practice/attempts',headers=h).json()['attempts'][0]==b
    assert client.get('/practice/attempts',headers=h2).json()['attempts']==[]
    assert client.get('/practice/summary',headers=h2).json()['total_saves']==0
    assert client.post('/practice/attempts',headers=h2,json=dict(revised,client_id=str(uuid.uuid4()))).status_code==422
    assert client.get('/practice/summary',headers=h).json()['total_saves']==2
    with db() as c:
        stored=c.execute('select response from quiz_results where id=%s',(a['id'],)).fetchone()['response']
        assert stored['text']==first['text'] and stored['model_exposure']=='unknown'


def test_legacy_retry_fingerprint_and_history_never_rewritten(client,user):
    uid,h=user
    old=payload()
    original=dict(old,answers={},reflection='',baseline_client_id=None)
    fingerprint=hashlib.sha256(json.dumps(original,sort_keys=True,ensure_ascii=False).encode()).hexdigest()
    body=dict(practice05='attempt',fingerprint=fingerprint,**original,checks=old_check(old['unit_id'],old['text']))
    with db() as c:
        row=c.execute("insert into quiz_results(user_id,skill,response,client_id) values(%s,'writing',%s,%s) returning id",(uid,Jsonb(body),'practice05:'+old['client_id'])).fetchone()
    retried=client.post('/practice/attempts',headers=h,json=old)
    assert retried.status_code==200,retried.text
    assert retried.json()['id']==str(row['id'])
    assert 'model_exposure' not in retried.json()
    revised=payload(stage='revised',baseline_client_id=old['client_id'],text=old['text']+' No approval is recorded.',reflection='I stated the decision boundary.')
    response=client.post('/practice/attempts',headers=h,json=revised).json()
    assert response['first_draft']['model_exposure']=='unknown'
    assert response['comparison']['comparable_features'] is False
    assert response['comparison']['feature_changes']==[]
    with db() as c:
        assert c.execute('select response from quiz_results where id=%s',(row['id'],)).fetchone()['response']==body


def test_summary_is_not_limited_to_history_page(client,user):
    h=user[1]
    for i in range(23):
        assert client.post('/practice/attempts',headers=h,json=payload()).status_code==200
    assert len(client.get('/practice/attempts',headers=h).json()['attempts'])==20
    summary=client.get('/practice/summary',headers=h).json()
    assert summary['total_saves']==23 and summary['tasks_attempted']==1
    assert client.get('/analytics',headers=h).json()['applied_writing']['first_drafts']==23


def test_versions_unknown_metadata_and_workspace_keys(client,user):
    h=user[1]
    assert client.get('/practice/summary').status_code==401
    assert client.post('/practice/attempts',headers=h,json=payload(content_version='future')).status_code==409
    assert client.post('/practice/attempts',headers=h,json=payload(model_exposure='unassisted')).status_code==422
    a=client.post('/practice/attempts',headers=h,json=payload()).json()
    assert a['model_exposure']=='unknown'
    unit=STRAND['units'][0]['id']
    data=dict(base_version=0,request_id=str(uuid.uuid4()),payload=dict(text='Local fictional strand draft',answers={},reflection=''))
    assert client.put('/workspace/practice05:'+unit,headers=h,json=data).status_code==200
