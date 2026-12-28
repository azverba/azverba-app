from .conftest import db

def test_static_tools_require_auth_and_do_not_use_ai(client,user):
    uid,h=user
    assert client.get('/writing/tools/library').status_code==401
    r=client.get('/writing/tools/library',headers=h);assert r.status_code==200,r.text
    d=r.json();assert len(d['templates'])==9 and d['examples'] and d['checklist']
    assert len({t['id'] for t in d['templates']})==9
    for t in d['templates']:assert '[' in t['text'] and t['task'] and t['doc_type']
    scenarios=client.get('/conversations/scenarios',headers=h).json();assert len(scenarios)>=7
    for s in scenarios:assert s['instructions'] and s['expected_expressions'] and s['model_answer']
    with db() as c:
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from writing_submissions where user_id=%s',(uid,)).fetchone()['n']==0
