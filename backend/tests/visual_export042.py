"""Export synthetic, local-only API responses for the 0.4.2 visual harness.
Run explicitly under pytest with an isolated test database. No live account.
"""
import json, pathlib, subprocess, os, uuid
from .conftest import ROOT, db
from .test_api import mock, grade_ok, run_assessment, writing_ai
from .test_learning_content import turn


def test_export_visual_fixtures(client, user):
    for script in ['seed_lessons.py','seed_curriculum03.py','seed_curriculum04.py','seed_curriculum041.py']:
        subprocess.run(['python',str(ROOT/'scripts'/script)],check=True,env=os.environ,capture_output=True)
    uid,h=user
    fixtures={'provenance':'Synthetic learner in a fresh local test database. Mock AI only. Not a live account or hardware acceptance test.','get':{},'empty':{},'post':{}}
    def get(path,empty=False):
        r=client.get(path,headers=h)
        (fixtures['empty'] if empty else fixtures['get'])[path]={'status':r.status_code,'body':r.json()}
        assert r.status_code in (200,404),(path,r.text)
        return r.json()
    for p in ['/me/profile','/today','/plan/current','/assessments','/analytics','/recommendations','/vocab/due','/conversations','/writing/submissions']:
        get(p,True)
    profile=client.put('/me/profile',headers=h,json={'display_name':'Visual QA learner','daily_target_minutes':45}).json()
    assert profile['daily_target_minutes']==45
    mock(grade_ok)
    aid=run_assessment(client,h,'B1')
    done=client.post(f'/assessments/{aid}/complete',headers=h)
    assert done.status_code==200,done.text
    first=client.post('/assessments',headers=h,json={'kind':'diagnostic'}).json()
    fixtures['post']['/assessments']={'status':200,'body':first}
    get(f'/assessments/{first["id"]}/next')
    paths=get('/learning-paths')
    lesson_id=paths['paths'][0]['modules'][0]['lessons'][0]['id']
    get('/lessons/'+lesson_id)
    fixtures['lesson_id']=lesson_id
    fixtures['assessment_id']=aid
    client.post('/vocab/collections/quality/enroll',headers=h,json={}).raise_for_status()
    mock(writing_ai())
    written=client.post('/writing/evaluate',headers=h,json={'doc_type':'supplier_email','mode':'editor','text':'We found 12 scratch in lot 7782 during inspection.','client_id':'fixture-writing042'})
    assert written.status_code==200,written.text
    fixtures['post']['/writing/evaluate']={'status':200,'body':written.json()}
    get('/writing/submissions/'+written.json()['submission']['id'])
    mock(turn)
    conversation=client.post('/conversations',headers=h,json={'scenario_id':'supplier-negotiation','client_id':str(uuid.uuid5(uuid.NAMESPACE_URL,'qenglish-visual-conversation042'))})
    assert conversation.status_code==200,conversation.text
    cid=conversation.json()['conversation']['id']
    fixtures['post']['/conversations']={'status':200,'body':conversation.json()}
    response=client.post('/conversations/'+cid+'/messages',headers=h,json={'text':'We has 12 defective panels in lot PV-204. Please confirm containment.','client_id':str(uuid.uuid5(uuid.NAMESPACE_URL,'qenglish-visual-message042'))})
    assert response.status_code==200,response.text
    fixtures['post']['/conversations/'+cid+'/messages']={'status':200,'body':response.json()}
    get('/conversations/'+cid)
    get('/assessments/'+aid+'/report')
    for p in ['/me/profile','/today','/plan/current','/assessments','/analytics','/recommendations','/lessons','/learning-paths','/vocab/library','/vocab/due','/conversations/scenarios','/conversations','/writing/tools/library','/writing/submissions']:
        get(p)
    # All subsequent visual mutations are intercepted. No provider or production access.
    path=ROOT/'qa/fixtures042.json';path.parent.mkdir(exist_ok=True)
    path.write_text(json.dumps(fixtures,ensure_ascii=False,indent=2),encoding='utf-8')
    assert len(fixtures['get']['/lessons']['body'])==224
    print('Exported synthetic fixtures:',len(fixtures['get']),'GET routes')
