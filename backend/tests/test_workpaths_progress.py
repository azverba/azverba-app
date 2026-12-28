import json,pathlib
from .test_workspace05 import save
from .conftest import db
ROOT=pathlib.Path(__file__).resolve().parents[2]
FIX=json.loads((ROOT/'qa/systems12-state-fixtures.json').read_text())
HFIX=json.loads((ROOT/'qa/handoff11-state-fixtures.json').read_text())

def test_work_progress_requires_auth_and_starts_empty(client,user):
    assert client.get('/learning-paths/work-progress').status_code==401
    _,h=user
    r=client.get('/learning-paths/work-progress',headers=h)
    assert r.status_code==200
    body=r.json()
    assert [p['key'] for p in body['paths']]==['inspection-path','investigation-path','handoff-path','systems-path']
    assert all(p['saved'] is False and p['cloud'] is None for p in body['paths'])
    assert body['suggestions']==[]
    assert 'cloud' in body['note'] and 'No AI calls' in body['note']

def test_work_progress_summarises_saved_copies_with_isolation(client,user,user2):
    _,h=user;_,h2=user2
    assert save(client,h,key='systems-path',payload={'state':FIX['valid'][0]}).status_code==200
    assert save(client,h2,key='handoff-path',payload={'state':HFIX['valid'][0]}).status_code==200
    body=client.get('/learning-paths/work-progress',headers=h).json()
    sys_entry=[p for p in body['paths'] if p['key']=='systems-path'][0]
    assert sys_entry['saved'] is True
    assert sys_entry['cloud']['completed']==12 and sys_entry['cloud']['total_steps']==12
    assert sys_entry['cloud']['next_step'] is None
    assert sys_entry['cloud']['cards']['total']==20
    assert sys_entry['cloud']['first_checks']['answered']==48
    # The other account's handoff copy must not leak here.
    assert [p for p in body['paths'] if p['key']=='handoff-path'][0]['saved'] is False
    # A completed path produces no continue/review suggestion for itself.
    assert all(s['path']!='systems-path' or s['kind']!='continue' for s in body['suggestions'])
    other=client.get('/learning-paths/work-progress',headers=h2).json()
    assert [p for p in other['paths'] if p['key']=='systems-path'][0]['saved'] is False

def test_work_progress_partial_copy_gives_continue_and_review(client,user):
    _,h=user
    state=json.loads(json.dumps(FIX['valid'][1]))  # fresh path with one reviewed card due in the past relative to now? cards due far future; instead use fresh-path state with no cards
    state['steps']=state['steps'][:0]+json.loads(json.dumps(FIX['valid'][0]['steps'][:1]))+state['steps'][1:]
    assert save(client,h,key='systems-path',payload={'state':state}).status_code==200
    body=client.get('/learning-paths/work-progress',headers=h).json()
    entry=[p for p in body['paths'] if p['key']=='systems-path'][0]['cloud']
    assert entry['completed']<12 and entry['next_step'] is not None
    kinds={(s['path'],s['kind']) for s in body['suggestions']}
    assert ('systems-path','continue') in kinds and ('systems-path','review') in kinds
    for s in body['suggestions']:
        assert s['evidence']['source']=='learning_workspace'
        assert s['text']['en'] and s['text']['ar']

def test_work_progress_is_read_only(client,user):
    uid,h=user
    assert save(client,h,key='systems-path',payload={'state':FIX['valid'][0]}).status_code==200
    before=client.get('/workspace/systems-path',headers=h).json()['version']
    client.get('/learning-paths/work-progress',headers=h)
    after=client.get('/workspace/systems-path',headers=h).json()['version']
    assert before==after
    with db() as c:
        assert c.execute('select count(*) n from quiz_results where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0
