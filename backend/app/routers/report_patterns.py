"""Save explicit local-pattern selections. The API never accepts raw reports."""
import json
from pathlib import Path
from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, ConfigDict, Field, field_validator
import re
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..db.pool import user_conn

DATA=json.loads((Path(__file__).parents[1]/'content/report_patterns.json').read_text())
ENTRIES={e['id']:e for e in DATA['entries']}
router=APIRouter(prefix='/vocab/personal',tags=['personal vocabulary'])

class PatternSelection(BaseModel):
    model_config=ConfigDict(extra='forbid')
    ids:list[str]=Field(min_length=1,max_length=30)

@router.post('/patterns')
def save_patterns(req:PatternSelection,uid:str=Depends(current_user)):
    ids=list(dict.fromkeys(req.ids))
    if any(k not in ENTRIES for k in ids):
        raise HTTPException(422,'Unknown local pattern. Refresh the app and review your selection.')
    selected=[ENTRIES[k] for k in ids]
    rows=[dict(term=e['term'],arabic=e['arabic'],definition=e['definition'],example=e['example']) for e in selected]
    with user_conn(uid) as c:
        # Do not overwrite a learner item, reset reviews or touch global terms on retry.
        new=c.execute('''insert into vocabulary_terms(owner_id,term,arabic,definition,example,professional_use,collection)
          select %s,x.term,x.arabic,x.definition,x.example,'User-selected local report pattern; not a verified report fact.','my-report-phrases'
          from jsonb_to_recordset(%s) x(term text,arabic text,definition text,example text)
          on conflict(owner_id,term) do nothing returning id''',(uid,Jsonb(rows))).fetchall()
        terms=[e['term'] for e in selected]
        cards=c.execute('''insert into srs_cards(user_id,term_id) select %s,id from vocabulary_terms
          where owner_id=%s and term=any(%s) on conflict(user_id,term_id) do nothing returning id''',(uid,uid,terms)).fetchall()
    return dict(saved=len(new),already_saved=len(ids)-len(new),enrolled=len(cards),
        note='Selected dictionary terms/patterns only. No raw report or number excerpts were uploaded. Review schedule is unchanged for existing cards.')

class CustomPhrase(BaseModel):
    model_config=ConfigDict(extra='forbid')
    term:str=Field(min_length=2,max_length=120)
    arabic:str=Field(min_length=2,max_length=160)
    definition:str=Field(min_length=5,max_length=500)
    example:str=Field(default='',max_length=600)

    @field_validator('term','arabic','definition','example')
    @classmethod
    def clean(cls,v,info):
        value=re.sub(r'\s+',' ',v).strip()
        minimum={'term':2,'arabic':2,'definition':5,'example':0}[info.field_name]
        if len(value)<minimum:raise ValueError('Complete the selected phrase fields before saving.')
        if info.field_name=='term' and not re.search('[A-Za-z]',value):
            raise ValueError('Enter an English term or phrase, not numbers alone.')
        return value

@router.post('/custom')
def save_custom(req:CustomPhrase,uid:str=Depends(current_user)):
    fields=req.model_dump()
    with user_conn(uid) as c:
        c.execute('select pg_advisory_xact_lock(hashtextextended(%s,0))',(uid+':custom-vocabulary',))
        old=c.execute('select id,term,arabic,definition,example from vocabulary_terms where owner_id=%s and lower(term)=lower(%s) order by id limit 1',(uid,req.term)).fetchone()
        if old:
            if any((old[k] or '')!=fields[k] for k in ('arabic','definition','example')):
                raise HTTPException(409,'This phrase already has a private entry with different details. Open it in your library; it was not overwritten.')
            term_id=old['id'];saved=False
        else:
            total=c.execute("select count(*) n from vocabulary_terms where owner_id=%s and collection='my-report-phrases'",(uid,)).fetchone()['n']
            if total>=500:raise HTTPException(422,'Your personal report library has 500 items. Remove an unused entry before adding another.')
            term_id=c.execute("""insert into vocabulary_terms(owner_id,term,arabic,definition,example,professional_use,collection)
                values(%s,%s,%s,%s,%s,'User-authored personal phrase; not independently reviewed.','my-report-phrases') returning id""",(uid,req.term,req.arabic,req.definition,req.example)).fetchone()['id']
            saved=True
        card=c.execute('insert into srs_cards(user_id,term_id) values(%s,%s) on conflict(user_id,term_id) do nothing returning id',(uid,term_id)).fetchone()
        return dict(saved=saved,already_saved=not saved,term_id=str(term_id),enrolled=bool(card),
            note='Only the explicitly entered phrase fields were saved. User-authored meaning, not automatic translation. Existing review schedules were not reset.')

@router.delete('/{term_id}')
def delete_personal(term_id:UUID,uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        row=c.execute("delete from vocabulary_terms where id=%s and owner_id=%s and collection='my-report-phrases' returning id",(term_id,uid)).fetchone()
        if not row:raise HTTPException(404,'Personal report item not found')
    return {'deleted':True,'note':'The item and its associated review history were removed.'}
