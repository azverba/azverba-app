import json,os,subprocess,uuid
from app.curriculum04 import topics,units
from app.ai import service as ai
from app.ai.providers import MockProvider
from .conftest import ROOT,db

def test_graded_content_coverage():
 assert len(topics())==24 and len(units())==144
 assert len({x['code'] for x in units()})==144
 for u in units():
  assert u['objective_ar'] and u['blocks'][0]['ar'] and u['listening']['script'] and u['writing_task']
  assert len(u['checks'])==2
  assert all(0<=q['answer']<len(q['options']) for q in u['checks'])
 assert len({x['case'] for x in topics()})==24

def test_paths_seed_progression_isolation(client,user,user2):
 for _ in range(2):subprocess.run(['python',str(ROOT/'scripts/seed_curriculum04.py')],env=os.environ,check=True,capture_output=True)
 uid,h=user;_,other=user2
 assert client.get('/learning-paths').status_code==401
 d=client.get('/learning-paths',headers=h).json()
 legacy_ids={str(uuid.uuid5(uuid.UUID('258df04d-17ce-4529-80d0-c6eedceee074'),'module:'+str(u['module']))) for u in units()}
 assert [sum(m['id'] in legacy_ids for m in p['modules']) for p in d['paths'][:3]]==[24,24,24]
 m=d['paths'][0]['modules'][0];unit,final=m['lessons'];assert not unit['completed']
 assert client.post(f"/lessons/{final['id']}/complete",headers=h).status_code==422
 for lesson in [unit,final]:
  l=client.get('/lessons/'+str(lesson['id']),headers=h).json()
  with db() as c:keys=c.execute('select id,answer_key from exercises where lesson_id=%s',(lesson['id'],)).fetchall()
  for q in keys:
   req={'option':q['answer_key']['answer'],'client_id':str(uuid.uuid4())};url=f"/lessons/{lesson['id']}/exercises/{q['id']}/answer"
   assert client.post(url,headers=h,json=req).json()['correct']
   assert client.post(url,headers=h,json=req).status_code==200
  ai.set_test_provider(MockProvider(lambda s,u:json.dumps({'verdict':'meets','right':['You did the task.'],'wrong':[],
   'correction':{'original':'x','corrected':'x','why':'No change needed.'},
   'checks':{'states_observation':True,'no_invented_cause':True,'names_lot_and_sample':True,'grammatical':True},
   'model_answer':'A model answer.'})))
  assert client.post('/lessons/'+str(lesson['id'])+'/transfer',headers=h,json={'text':'A sentence for the task.'}).status_code==200
  assert client.post('/lessons/'+str(lesson['id'])+'/complete',headers=h).status_code==200
 assert client.get('/learning-paths',headers=h).json()['paths'][0]['completed_modules']==1
 assert client.get('/learning-paths',headers=other).json()['paths'][0]['completed_modules']==0
 with db() as c:
  assert c.execute("select count(*) n from lessons where 'qe04'=any(tags)").fetchone()['n']==144
  # Seeding and the seeded checks call no model. Finishing a lesson now reads the sentence he
  # wrote, once, and that one call is budget-capped and metered as its own feature.
  assert c.execute("select count(*) n from ai_usage where user_id=%s and feature<>'lesson_transfer'",(uid,)).fetchone()['n']==0

def test_recommendation_revision_evidence_stability():
 from app.engines.personalization import recommend
 base={'id':'old','skill':'grammar','cefr':'B2','module_seq':1,'seq':1,'completed':True,'recent_errors':2}
 p=[{'skill':'grammar','attempts':6,'accuracy':.5,'recent_accuracy':0,'prior_accuracy':1,'exercise_ids':['a','b','c']}]
 a=recommend([base],[],p);assert a[0]['revision'] and a[0]['evidence']
 assert a==recommend([base],[],p)
 assert recommend([dict(base,recent_errors=0)],[],[])==[]
 assert recommend([dict(base,completed=False,module_final=True,prerequisite_completed=False)],[],p)==[]

def test_recommendation_snapshot_no_study_credit(client,user,user2):
 from .conftest import db
 uid,h=user;_,other=user2
 a=client.get('/recommendations',headers=h).json();b=client.get('/recommendations',headers=h).json()
 assert a==b and all(x['evidence'] for x in a['lessons'])
 assert client.get('/analytics',headers=h).json()['streak']==0
 with db() as c:
  assert c.execute('select count(*) n from progress_snapshots where user_id=%s',(uid,)).fetchone()['n']==1
  assert c.execute('select count(*) n from progress_snapshots where user_id=%s',(user2[0],)).fetchone()['n']==0

def test_workplace_studies_no_ai_and_legacy_ids(client,user):
 from app.engines.conversation import SCENARIOS
 uid,h=user;data=client.get('/conversations/scenarios',headers=h).json()
 assert len(data)==14
 assert {'supplier-negotiation','ncr-discussion','quality-meeting','escalation-readout'}<={s['id'] for s in data}
 for s in data:
  assert len(s['model_dialogue'])==4 and s['final_task'] and s['description']
  assert s['learning_objectives'] and s['common_mistakes'] and s['grammar_explanations'][0]['ar']
 with db() as c:assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0

def test_contextual_writing_preserves_templates(client,user):
 d=client.get('/writing/tools/library',headers=user[1]).json()
 assert len(d['templates'])==9 and len(d['professional_library'])==10
 for t in d['templates']:
  assert all(t[k] for k in ['purpose','structure','professional_expressions','grammar_mistakes','technical_vocabulary','fictional_example'])
  assert '[' not in t['fictional_example']
 for t in d['professional_library']:assert '[' not in t['text'] and t['id'].startswith('example-')

def test_progress_comparison_needs_evidence():
 from app.engines.progress04 import compare_skills
 rows=[dict(skill='grammar',correct=i<3,created_at=str(i),exercise_id=str(i)) for i in range(6)]
 assert compare_skills(rows[:5])==[]
 d=compare_skills(rows)[0];assert d['recent_percent']==0 and d['previous_percent']==100 and d['change_points']==-100

def test_analytics04_missing_and_account_isolation(client,user,user2):
 uid,h=user;_,other=user2
 d=client.get('/analytics',headers=h).json()
 assert d['skill_performance']==[] and d['comparisons']==[] and d['writing_activity']['submissions']==0
 assert d['listening_activity']['checked_exercises']==0 and d['consistency']['active_days_7']==0
 assert d['recorded_hours'] is None
 assert all(m['completed']==0 for m in d['modules'])
 assert client.get('/vocab/library?level=C9',headers=h).status_code==422
 lib=client.get('/vocab/library?level=B2',headers=h).json();assert lib['terms']
 for x in lib['terms']:assert x['cefr']=='B2' and 'collocations' in x and 'review_recommendation' in x
 assert client.get('/analytics',headers=other).json()['skill_performance']==[]

def test_analytics04_distinct_calculation_and_timezone(client,user,user2):
 import uuid
 from datetime import datetime,timezone
 uid,h=user
 with db() as c:
  c.execute("update profiles set timezone='Pacific/Honolulu' where user_id=%s",(uid,))
  checks=c.execute('select id,lesson_id,skill from exercises order by id limit 2').fetchall()
  for i,e in enumerate(checks):
   for _ in range(2):c.execute('insert into quiz_results(user_id,exercise_id,lesson_id,skill,correct,score,response,client_id) values(%s,%s,%s,%s,%s,%s,\'{}\',%s)',(uid,e['id'],e['lesson_id'],e['skill'],i==0,100 if i==0 else 0,str(uuid.uuid4())))
 d=client.get('/analytics',headers=h).json();assert d['timezone']=='Pacific/Honolulu'
 assert sum(x['checks'] for x in d['skill_performance'])==2
 assert d['consistency']['active_days_7']==1
 assert d['comparisons']==[]
 assert client.get('/analytics',headers=user2[1]).json()['skill_performance']==[]
