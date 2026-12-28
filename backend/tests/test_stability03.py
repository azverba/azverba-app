import uuid
from .conftest import db

def test_vocab_validation_retry_and_isolation(client,user,user2):
    uid,h=user;_,other=user2
    assert client.get('/vocab/due?limit=-1',headers=h).status_code==422
    assert client.get('/vocab/due?limit=101',headers=h).status_code==422
    client.post('/vocab/collections/quality/enroll',headers=h)
    cards=client.get('/vocab/due',headers=h).json();assert len(cards)>1
    cid=cards[0]['card_id'];p={'quality':4,'client_id':str(uuid.uuid4())}
    assert client.post(f'/vocab/cards/{cid}/review',headers=other,json=p).status_code==404
    assert client.post(f'/vocab/cards/{cid}/review',headers=h,json=p).status_code==200
    assert client.post(f'/vocab/cards/{cid}/review',headers=h,json=p).json()['duplicate']
    assert client.post(f"/vocab/cards/{cards[1]['card_id']}/review",headers=h,json=p).status_code==409
    p['quality']=1
    assert client.post(f'/vocab/cards/{cid}/review',headers=h,json=p).status_code==409
    assert client.post('/vocab/cards/bad/review',headers=h,json=p).status_code==422
    with db() as c:assert c.execute('select count(*) n from srs_reviews where user_id=%s',(uid,)).fetchone()['n']==1

def test_lesson_saved_checks_are_account_scoped(client,user,user2):
    from .test_learning_content import lesson_seed
    import subprocess,os
    from .conftest import ROOT
    subprocess.run(['python',str(ROOT/'scripts/seed_lessons.py')],env=os.environ,check=True,capture_output=True)
    _,h=user;_,other=user2
    lid=client.get('/lessons',headers=h).json()[0]['id']
    lesson=client.get(f'/lessons/{lid}',headers=h).json();eid=lesson['exercises'][0]['id']
    assert lesson['passed_exercise_ids']==[]
    with db() as c:k=c.execute('select answer_key from exercises where id=%s',(eid,)).fetchone()['answer_key']
    client.post(f'/lessons/{lid}/exercises/{eid}/answer',headers=h,json={'option':k['answer'],'client_id':str(uuid.uuid4())})
    assert client.get(f'/lessons/{lid}',headers=h).json()['passed_exercise_ids']==[eid]
    assert client.get(f'/lessons/{lid}',headers=other).json()['passed_exercise_ids']==[]
