"""Explicit cloud workspace with account RLS, CAS conflicts and bounded payloads."""
import hashlib,json
from typing import Literal
from uuid import UUID
from fastapi import APIRouter,Depends,HTTPException
from pydantic import BaseModel,ConfigDict,Field
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..db.pool import user_conn
from ..practice_content import BY_ID
from ..inspection_path import validate_state
from ..workpath_packs import WORK_PATHS,EYEBROWS
INVESTIGATION_PACK=WORK_PATHS['investigation-path']
HANDOFF_PACK=WORK_PATHS['handoff-path']
SYSTEMS_PACK=WORK_PATHS['systems-path']
from ..writing_library import TEMPLATES,PROFESSIONAL_LIBRARY

router=APIRouter(prefix='/workspace',tags=['explicit cloud workspace'])
DOCS={'quality_report','iqc_report','rma_report','ncr','8d','capa','supplier_email','followup_email','meeting_minutes','problem_statement','presentation'}
FAVOURITES={x['id'] for x in [*TEMPLATES,*PROFESSIONAL_LIBRARY]}

class Save(BaseModel):
    model_config=ConfigDict(extra='forbid')
    base_version:int=Field(ge=0,le=2147483647)
    request_id:UUID
    payload:dict=Field(max_length=4)

class Remove(BaseModel):
    model_config=ConfigDict(extra='forbid')
    base_version:int=Field(ge=1,le=2147483647)

def valid_key(key):
    if key in {'writing-draft','template-favourites','inspection-path','investigation-path','handoff-path','systems-path'}:return
    if key.startswith('practice05:') and key.split(':',1)[1] in BY_ID:return
    raise HTTPException(404,'Workspace item not found')

def validate(key,p):
    valid_key(key)
    if key in {'inspection-path','investigation-path','handoff-path','systems-path'}:
        try:
            if set(p)!={'state'}:raise ValueError('Invalid path fields')
            pack={'investigation-path':INVESTIGATION_PACK,'handoff-path':HANDOFF_PACK,'systems-path':SYSTEMS_PACK}.get(key)
            return {'state':validate_state(p['state'],pack)} if pack else {'state':validate_state(p['state'])}
        except (ValueError,TypeError,KeyError):raise HTTPException(422,'Invalid or unsupported inspection path copy. Local work is unchanged.')
    if key=='template-favourites':
        if set(p)!={'ids'} or not isinstance(p['ids'],list) or len(p['ids'])>100 or any(not isinstance(v,str) or v not in FAVOURITES for v in p['ids']):
            raise HTTPException(422,'Save known template/example IDs only, at most 100.')
        return {'ids':list(dict.fromkeys(p['ids']))}
    allowed={'text','doc_type'} if key=='writing-draft' else {'text','answers','reflection'}
    if set(p)!=allowed or not isinstance(p.get('text'),str) or len(p['text'])>8000:
        raise HTTPException(422,'Invalid draft fields or text exceeds 8000 characters.')
    if key=='writing-draft' and (not isinstance(p['doc_type'],str) or p['doc_type'] not in DOCS):raise HTTPException(422,'Unknown writing document type')
    if key.startswith('practice05:'):
        a=p.get('answers');r=p.get('reflection')
        if len(p['text'])>6000 or not isinstance(r,str) or len(r)>1000 or not isinstance(a,dict) or len(a)>4 or any(k not in {'0','1','2','3'} or not isinstance(v,str) or len(v)>120 for k,v in a.items()):
            raise HTTPException(422,'Invalid practice draft, answers or reflection.')
    return p

def view(key,row):
    return dict(key=key,payload=row['payload'] if row and not row.get('deleted') else None,version=row['version'] if row else 0,updated_at=row['updated_at'] if row else None)

@router.get('/{key}')
def get(key:str,uid:str=Depends(current_user)):
    valid_key(key)
    with user_conn(uid) as c:
        return view(key,c.execute('select payload,version,updated_at,deleted from learning_workspace where key=%s',(key,)).fetchone())

@router.put('/{key}')
def put(key:str,req:Save,uid:str=Depends(current_user)):
    payload=validate(key,req.payload)
    fingerprint=hashlib.sha256(json.dumps(dict(base_version=req.base_version,payload=payload),sort_keys=True,ensure_ascii=False).encode()).hexdigest()
    with user_conn(uid) as c:
        c.execute('select pg_advisory_xact_lock(hashtextextended(%s,0))',(uid+':workspace:'+key,))
        old=c.execute('select * from learning_workspace where key=%s',(key,)).fetchone()
        if old and str(old['last_request_id'])==str(req.request_id):
            if old['fingerprint']!=fingerprint:raise HTTPException(409,'This request ID already belongs to a different save.')
            return view(key,old)
        if (old['version'] if old else 0)!=req.base_version:
            raise HTTPException(409,'The cloud copy changed. Your local copy has not been replaced. Load and compare before choosing which to save.')
        row=c.execute('''insert into learning_workspace(user_id,key,payload,version,last_request_id,fingerprint)
            values(%s,%s,%s,1,%s,%s) on conflict(user_id,key) do update set payload=excluded.payload,
            version=learning_workspace.version+1,deleted=false,last_request_id=excluded.last_request_id,fingerprint=excluded.fingerprint,updated_at=now()
            returning payload,version,updated_at,deleted''',(uid,key,Jsonb(payload),req.request_id,fingerprint)).fetchone()
        return view(key,row)

@router.post('/{key}/remove')
def remove(key:str,req:Remove,uid:str=Depends(current_user)):
    valid_key(key)
    with user_conn(uid) as c:
        c.execute('select pg_advisory_xact_lock(hashtextextended(%s,0))',(uid+':workspace:'+key,))
        old=c.execute('select version from learning_workspace where key=%s',(key,)).fetchone()
        if not old:return dict(deleted=True,key=key)
        if old['version']!=req.base_version:raise HTTPException(409,'The cloud copy changed. Load and compare before deleting it.')
        c.execute("update learning_workspace set payload='{}'::jsonb,deleted=true,version=version+1,last_request_id=gen_random_uuid(),fingerprint='',updated_at=now() where key=%s",(key,))
        return dict(deleted=True,key=key)
