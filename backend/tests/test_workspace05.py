import uuid
import pytest
from psycopg.errors import InsufficientPrivilege
from app.routers.workspace import FAVOURITES
from .conftest import db

def save(client,h,key='writing-draft',version=0,payload=None,rid=None):
    return client.put('/workspace/'+key,headers=h,json=dict(base_version=version,request_id=rid or str(uuid.uuid4()),payload=payload if payload is not None else dict(text='Fictional draft only.',doc_type='supplier_email')))

def test_workspace_explicit_save_auth_retries_and_isolation(client,user,user2):
    uid,h=user;_,h2=user2
    assert client.get('/workspace/writing-draft').status_code==401
    assert client.get('/workspace/writing-draft',headers=h).json()['payload'] is None
    with db() as c:assert c.execute('select count(*) n from learning_workspace where user_id=%s',(uid,)).fetchone()['n']==0
    rid=str(uuid.uuid4());a=save(client,h,rid=rid);assert a.status_code==200
    assert a.json()['version']==1
    assert save(client,h,rid=rid).json()==a.json()
    assert client.get('/workspace/writing-draft',headers=h2).json()['payload'] is None
    assert save(client,h,payload=dict(text='A different draft',doc_type='ncr'),rid=rid).status_code==409
    with db() as c:
        assert c.execute('select count(*) n from quiz_results where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from ai_usage where user_id=%s',(uid,)).fetchone()['n']==0
        assert c.execute('select count(*) n from skill_estimates where user_id=%s',(uid,)).fetchone()['n']==0

def test_workspace_conflict_keeps_newer_copy_and_delete_has_no_aba(client,user):
    h=user[1]
    assert save(client,h).json()['version']==1
    newer=dict(text='Second device chosen copy.',doc_type='ncr')
    assert save(client,h,version=1,payload=newer).json()['version']==2
    assert save(client,h,version=1,payload=dict(text='Stale text.',doc_type='ncr')).status_code==409
    assert client.get('/workspace/writing-draft',headers=h).json()['payload']==newer
    assert client.post('/workspace/writing-draft/remove',headers=h,json={'base_version':1}).status_code==409
    assert client.post('/workspace/writing-draft/remove',headers=h,json={'base_version':2}).status_code==200
    gone=client.get('/workspace/writing-draft',headers=h).json();assert gone['payload'] is None and gone['version']==3
    assert save(client,h,version=0).status_code==409
    assert save(client,h,version=2).status_code==409
    assert save(client,h,version=3).json()['version']==4
    assert client.post('/workspace/writing-draft/remove',headers=h,json={'base_version':1}).status_code==409

def test_workspace_payload_bounds_known_ids_and_export(client,user):
    h=user[1]
    assert save(client,h,key='unknown').status_code==404
    for payload in [dict(text='x',doc_type=[]),dict(text='x'*8001,doc_type='ncr'),dict(text='x',doc_type='ncr',extra=True)]:
        assert save(client,h,payload=payload).status_code==422
    assert save(client,h,key='template-favourites',payload={'ids':['unknown-template']}).status_code==422
    fid=next(iter(FAVOURITES))
    r=save(client,h,key='template-favourites',payload={'ids':[fid,fid]})
    assert r.status_code==200 and r.json()['payload']['ids']==[fid]
    assert save(client,h,key='practice05:status-a1',payload=dict(text='Fictional local practice',answers={'0':'K14'},reflection='Check scope')).status_code==200
    assert save(client,h,key='practice05:status-a1',version=1,payload=dict(text='Fictional',answers={'0':['bad']},reflection='')).status_code==422
    exported=client.get('/me/export',headers=h).json()
    assert len(exported['learning_workspace'])==2

def test_workspace_rls_rejects_direct_cross_account_updates(client,user,user2):
    uid,h=user;uid2,_=user2
    assert save(client,h).status_code==200
    with db() as c:
        c.execute('set role authenticated')
        c.execute("select set_config('request.jwt.claim.sub',%s,false)",(uid2,))
        assert c.execute('select count(*) n from learning_workspace').fetchone()['n']==0
        assert c.execute("update learning_workspace set payload='{}'::jsonb where user_id=%s",(uid,)).rowcount==0
        with pytest.raises(InsufficientPrivilege):
            c.execute("insert into learning_workspace(user_id,key,payload,last_request_id,fingerprint) values(%s,'writing-draft','{}',%s,'x')",(uid,str(uuid.uuid4())))

def test_workspace_roles_have_only_needed_table_privileges(client):
    with db() as c:
        for operation in ('SELECT','INSERT','UPDATE','DELETE'):
            assert c.execute("select has_table_privilege('authenticated','public.learning_workspace',%s) ok",(operation,)).fetchone()['ok']
        for role,operations in (
            ('anon',('SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER')),
            ('authenticated',('TRUNCATE','REFERENCES','TRIGGER')),
        ):
            for operation in operations:
                assert not c.execute('select has_table_privilege(%s,\'public.learning_workspace\',%s) ok',(role,operation)).fetchone()['ok']
