import json, os, subprocess, uuid
from .conftest import ROOT, db
from app.curriculum041 import units, source
from app.ai import service as ai
from app.ai.providers import MockProvider

TRANSFER = {'verdict':'meets','right':['You did the task.'],'wrong':[],
            'correction':{'original':'x','corrected':'x','why':'No change needed.'},
            'checks':{'states_observation':True,'no_invented_cause':True,'names_lot_and_sample':True,'grammatical':True},
            'model_answer':'A model answer.'}


def test_original_additive_presentation_and_daily_practice_coverage():
    all_units=units()
    assert len(all_units)==54 and len({u['code'] for u in all_units})==54
    assert sum(len(u['checks']) for u in all_units)==131
    presentations=[u for u in all_units if u['path']=='presentations']
    assert len(presentations)==24 and len({u['module'] for u in presentations})==8
    assert {u['cefr'] for u in presentations}=={'B2','C1'}
    daily=[u for u in all_units if u['path']!='presentations']
    assert len(daily)==30 and len({u['topic'] for u in daily})==5
    assert {u['cefr'] for u in daily}=={'A2','B2','C1'}
    for u in all_units:
        assert u['objective_ar'] and u['writing_task'] and u['listening']['script']
        assert all(b['ar'] and b['en'] for b in u['blocks'])
        for q in u['checks']:
            assert 0<=q['answer']<len(q['options']) and q['explanation_ar']
    assert 18/1200*100==1.5 and 24/1200*100==2
    assert (2-1.5)/2*100==25 and sum([20,40,40,40,20,20])==180


def seed():
    subprocess.run(['python',str(ROOT/'scripts/seed_curriculum041.py')],env=os.environ,check=True,capture_output=True)


def pass_lesson(client,headers,lid):
    with db() as c:
        checks=c.execute('select id,answer_key from exercises where lesson_id=%s',(lid,)).fetchall()
    for q in checks:
        assert client.post(f'/lessons/{lid}/exercises/{q["id"]}/answer',headers=headers,
            json=dict(option=q['answer_key']['answer'],client_id=str(uuid.uuid4()))).json()['correct']
    # A lesson that sets a writing task is finished only once that writing has been read.
    ai.set_test_provider(MockProvider(lambda s,u:json.dumps(TRANSFER)))
    assert client.post(f'/lessons/{lid}/transfer',headers=headers,json={'text':'A sentence for the task.'}).status_code==200
    assert client.post(f'/lessons/{lid}/complete',headers=headers).status_code==200


def test_041_seed_idempotence_preserves_old_content_and_progression(client,user,user2):
    h=user[1]
    with db() as c:
        old=c.execute("select id,body from lessons where 'qe04'=any(tags) order by id").fetchall()
    seed();seed()
    with db() as c:
        assert c.execute("select id,body from lessons where 'qe04'=any(tags) order by id").fetchall()==old
        assert c.execute("select count(*) n from lessons where 'qe041'=any(tags)").fetchone()['n']==54
        assert c.execute("select count(*) n from exercises where 'qe041'=any(tags)").fetchone()['n']==131
    paths=client.get('/learning-paths',headers=h).json()['paths']
    p=next(p for p in paths if p['id']=='presentations');assert len(p['modules'])==8
    a,b,review=p['modules'][0]['lessons']
    assert client.post(f'/lessons/{b["id"]}/complete',headers=h).status_code==422
    assert client.post(f'/lessons/{review["id"]}/complete',headers=h).status_code==422
    for lesson in (a,b,review):pass_lesson(client,h,lesson['id'])
    seed()
    assert client.get(f'/lessons/{a["id"]}',headers=h).json()['completed']
    p=next(p for p in client.get('/learning-paths',headers=h).json()['paths'] if p['id']=='presentations')
    other=next(p for p in client.get('/learning-paths',headers=user2[1]).json()['paths'] if p['id']=='presentations')
    assert p['completed_modules']==1 and other['completed_modules']==0
    # Only the reading of what he wrote for the lesson task is metered here; seeding and the
    # seeded checks themselves spend nothing.
    with db() as c:assert c.execute("select count(*) n from ai_usage where user_id=%s and feature<>'lesson_transfer'",(user[0],)).fetchone()['n']==0


def test_041_recommendation_does_not_skip_guided_prerequisite():
    from app.engines.personalization import recommend
    row=dict(id='independent',skill='reading',cefr='C1',seq=2,module_seq=400,completed=False,
        has_prerequisite=True,prerequisite_completed=False)
    assert recommend([row],[],[])==[]


def test_local_dictionary_has_bounded_safe_unique_entries():
    from app.routers.report_patterns import ENTRIES
    assert len(ENTRIES)==26 and sum(e['kind']=='phrase' for e in ENTRIES.values())==6
    assert len({e['term'] for e in ENTRIES.values()})==26
    assert all(e['arabic'] and e['definition'] and e['aliases'] for e in ENTRIES.values())
    assert all('[' in e['term'] for e in ENTRIES.values() if e['kind']=='phrase')


def test_personal_patterns_require_auth_and_reject_report_upload(client,user):
    route='/vocab/personal/patterns'
    assert client.post(route,json={'ids':['inspection']}).status_code==401
    for body in ({'ids':[]},{'ids':['unknown']},{'ids':['inspection'],'report':'private text'},
                 {'ids':['inspection'],'owner_id':user[0]},{'ids':['inspection']*31}):
        assert client.post(route,headers=user[1],json=body).status_code==422
    with db() as c:assert c.execute('select count(*) n from vocabulary_terms where owner_id=%s',(user[0],)).fetchone()['n']==0


def test_personal_save_retry_srs_isolation_and_removal(client,user,user2):
    uid,h=user;_,other=user2
    route='/vocab/personal/patterns';body={'ids':['inspection','phrase-inspection','inspection']}
    first=client.post(route,headers=h,json=body);assert first.status_code==200,first.text
    assert first.json()['saved']==2 and first.json()['enrolled']==2
    with db() as c:
        cards=c.execute('select * from srs_cards where user_id=%s order by id',(uid,)).fetchall()
    again=client.post(route,headers=h,json=body).json();assert again['saved']==0 and again['already_saved']==2 and again['enrolled']==0
    with db() as c:
        assert c.execute('select * from srs_cards where user_id=%s order by id',(uid,)).fetchall()==cards
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
    d=client.get('/vocab/library?collection=my-report-phrases',headers=h).json()
    assert len(d['terms'])==2 and all(t['personal_report_item'] for t in d['terms'])
    assert client.get('/vocab/library?collection=my-report-phrases',headers=other).json()['terms']==[]
    export=client.get('/me/export',headers=h).json()
    assert {t['id'] for t in export['vocabulary_terms']}=={t['id'] for t in d['terms']}
    assert client.get('/me/export',headers=other).json()['vocabulary_terms']==[]
    lid=d['terms'][0]['id']
    assert client.delete('/vocab/personal/'+lid,headers=other).status_code==404
    assert client.delete('/vocab/personal/'+lid,headers=h).status_code==200
    assert client.delete('/vocab/personal/'+lid,headers=h).status_code==404
    with db() as c:
        assert c.execute('select count(*) n from srs_cards where user_id=%s',(uid,)).fetchone()['n']==1
        global_id=c.execute('select id from vocabulary_terms where owner_id is null limit 1').fetchone()['id']
    assert client.delete('/vocab/personal/'+str(global_id),headers=h).status_code==404


def test_new_daily_studies_and_template_are_static(client,user):
    data=client.get('/conversations/scenarios',headers=user[1]).json()
    assert {'daily-report-presentation','daily-report-questions'}<={s['id'] for s in data}
    library=client.get('/writing/tools/library',headers=user[1]).json()
    t=next(t for t in library['templates'] if t['id']=='daily-briefing')
    assert t['doc_type']=='presentation' and '[' in t['text'] and '[' not in t['fictional_example']
    assert any(t['id']=='example-daily-briefing' for t in library['professional_library'])
