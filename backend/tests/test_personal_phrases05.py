from .conftest import db

PHRASE=dict(term='connector latch',arabic='لسان تثبيت الموصل',definition='A part that holds a connector in position.',example='Check the connector latch on the fictional sample.')

def test_private_phrase_fields_only_retry_schedule_and_account_isolation(client,user,user2):
    uid,h=user;_,other=user2
    assert client.post('/vocab/personal/custom',json=PHRASE).status_code==401
    a=client.post('/vocab/personal/custom',headers=h,json=PHRASE);assert a.status_code==200
    a=a.json();assert a['saved'] and a['enrolled']
    with db() as c:
        term=c.execute('select * from vocabulary_terms where id=%s',(a['term_id'],)).fetchone()
        assert str(term['owner_id'])==uid and term['cefr'] is None and term['collection']=='my-report-phrases'
        card=c.execute('select * from srs_cards where user_id=%s and term_id=%s',(uid,a['term_id'])).fetchone()
        c.execute('update srs_cards set interval_days=17,repetitions=4 where id=%s',(card['id'],))
    b=client.post('/vocab/personal/custom',headers=h,json=PHRASE).json()
    assert b['already_saved'] and b['term_id']==a['term_id'] and not b['enrolled']
    with db() as c:
        assert c.execute('select interval_days,repetitions from srs_cards where id=%s',(card['id'],)).fetchone()==dict(interval_days=17,repetitions=4)
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
    mine=client.get('/vocab/library?collection=my-report-phrases',headers=h).json()['terms']
    theirs=client.get('/vocab/library?collection=my-report-phrases',headers=other).json()['terms']
    assert any(x['id']==a['term_id'] for x in mine) and not any(x['id']==a['term_id'] for x in theirs)
    assert client.delete('/vocab/personal/'+a['term_id'],headers=other).status_code==404
    assert client.delete('/vocab/personal/'+a['term_id'],headers=h).status_code==200
    with db() as c:assert c.execute('select count(*) n from srs_cards where id=%s',(card['id'],)).fetchone()['n']==0

def test_private_phrase_bounds_raw_report_rejected_and_conflicts_do_not_overwrite(client,user):
    h=user[1]
    for patch in [dict(term='123'),dict(term=' '*10),dict(arabic=' '),dict(definition='x'),dict(term='x'*121),dict(example='x'*601),dict(raw_report='This whole source report must not be accepted.')]:
        assert client.post('/vocab/personal/custom',headers=h,json={**PHRASE,**patch}).status_code==422
    a=client.post('/vocab/personal/custom',headers=h,json=PHRASE).json()
    assert client.post('/vocab/personal/custom',headers=h,json={**PHRASE,'term':'CONNECTOR LATCH','definition':'Changed meaning must not silently replace.'}).status_code==409
    assert client.post('/vocab/personal/custom',headers=h,json={**PHRASE,'term':' CONNECTOR   LATCH '}).json()['term_id']==a['term_id']
    with db() as c:assert c.execute('select definition from vocabulary_terms where id=%s',(a['term_id'],)).fetchone()['definition']==PHRASE['definition']
