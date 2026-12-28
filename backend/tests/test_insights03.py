import os,subprocess,uuid
from datetime import date,timedelta
from .conftest import ROOT,db
from app.engines.personalization import recommend,streak
from app.curriculum import lessons

def test_deterministic_progression_and_streak():
    base={'skill':'grammar','minutes':10,'module_seq':1,'seq':1,'completed':False}
    rows=[dict(base,id='b2',cefr='B2'),dict(base,id='c1',cefr='C1')]
    e=[{'skill':'grammar','cefr':'B2','score':40}]
    assert recommend(rows,e,[])[0]['id']=='b2'
    assert recommend(rows,e,[{'skill':'grammar','attempts':6,'accuracy':.9}])[0]['id']=='c1'
    rows[0]['completed']=True
    assert len(recommend(rows,e,[]))==1
    today=date(2026,11,22)
    assert streak([today-timedelta(days=1),today-timedelta(days=2)],today)==2
    assert streak([],today)==0
    assert streak([today-timedelta(days=2)],today)==0

def test_curriculum_contract_and_idempotent_seed(client,user):
    assert len(lessons())==14
    for l in lessons():
        assert l['objective'] and l['vocabulary'][0]['arabic'] and l['listening']['script']
        assert len(l['blocks'])>=3 and l['writing_task'] and l['scenario']
        for q in l['checks']:assert 0<=q['answer']<len(q['options'])
    for _ in range(2):subprocess.run(['python',str(ROOT/'scripts/seed_curriculum03.py')],env=os.environ,check=True,capture_output=True)
    with db() as c:assert c.execute("select count(*) n from lessons where 'qe03'=any(tags)").fetchone()['n']==14

def test_analytics_vocab_and_recommendations_isolated(client,user,user2):
    uid,h=user;_,other=user2
    assert client.get('/analytics').status_code==401
    empty=client.get('/analytics',headers=h).json()
    assert empty['completed_lessons']==0 and empty['recorded_hours'] is None and empty['recall_percent'] is None
    assert empty['streak']==0 and empty['badges']==[] and empty['weakest']==[]
    assert len(empty['activity'])==30
    assert client.get('/vocab/library?q='+('a'*101),headers=h).status_code==422
    library=client.get('/vocab/library?q=containment',headers=h).json()
    assert library['terms'] and library['collections']
    client.post('/vocab/collections/quality/enroll',headers=h)
    card=client.get('/vocab/due',headers=h).json()[0]
    for i in range(2):
        assert client.post(f"/vocab/cards/{card['card_id']}/review",headers=h,json={'quality':1,'client_id':str(uuid.uuid4())}).status_code==200
    analytics=client.get('/analytics',headers=h).json()
    assert analytics['reviews']['total']==2 and analytics['streak']==1 and analytics['cards']['difficult']==1
    assert analytics['recall_percent']==0 and analytics['daily_goal']['completed']
    assert client.get('/analytics',headers=other).json()['reviews']['total']==0
    assert client.get('/vocab/library?difficult=true',headers=h).json()['terms'][0]['card_id']==card['card_id']
    assert client.get('/vocab/library?difficult=true',headers=other).json()['terms']==[]
    rec=client.get('/recommendations',headers=h).json()
    assert len(rec['lessons'])==3 and not rec['has_assessment']
    with db() as c:assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0

def test_analytics_does_not_reward_empty_or_incorrect_clicks(client,user):
    uid,h=user
    with db() as c:
        c.execute("insert into quiz_results(user_id,skill,correct,score,response) values(%s,'grammar',false,0,'{}')",(uid,))
    d=client.get('/analytics',headers=h).json()
    assert d['streak']==0 and not d['daily_goal']['completed'] and d['badges']==[]
