"""Additive study navigation. RLS-backed progress, no assigned learner level."""
from fastapi import APIRouter,Depends
from ..core.auth import current_user
from ..db.pool import user_conn
from ..curriculum04 import PATHS
from ..curriculum041 import PRESENTATION_PATH
router=APIRouter(prefix='/learning-paths',tags=['learning paths'])
@router.get('')
def paths(uid:str=Depends(current_user)):
 with user_conn(uid) as c:
  rows=c.execute('''select l.id,l.title,l.cefr,l.seq,l.body->>'path' path,l.body->>'topic' topic,
   l.body->>'objective' objective,l.body->>'title_ar' title_ar,l.body->>'objective_ar' objective_ar,
   coalesce((l.body->>'module_final')::boolean,false) module_final,l.body->>'requires_lesson_id' requires_lesson_id,
   m.id module_id,m.title module_title,m.seq module_seq,
   exists(select 1 from quiz_results q where q.lesson_id=l.id and q.response->>'completed'='true') completed
   from lessons l join modules m on m.id=l.module_id where ('qe04'=any(l.tags) or 'qe041'=any(l.tags)) order by m.seq,l.seq''').fetchall()
  result=[]
  for pid,title,ar,level in [*PATHS,PRESENTATION_PATH]:
   modules={}
   for r in rows:
    if r['path']!=pid:continue
    key=str(r['module_id']);modules.setdefault(key,{'id':key,'title':r['module_title'],'topic':r['topic'],'lessons':[]})['lessons'].append(r)
   for m in modules.values():
    m['completed']=all(x['completed'] for x in m['lessons']);m['completed_lessons']=sum(x['completed'] for x in m['lessons'])
   result.append({'id':pid,'title':title,'title_ar':ar,'modules':list(modules.values()),'completed_modules':sum(m['completed'] for m in modules.values()),'unit_target':level})
  return {'paths':result,'note':'Choose a study band, not an assessed level. Core units target A2, B2 and C1; the ranges do not imply exhaustive A1-C2 instruction. Module reviews are open-book practice, not certification. Existing 0.3 lessons remain in the full catalogue.'}

import time
from ..path_progress import path_summary,suggestions
from ..workpath_packs import WORK_PATHS,EYEBROWS
from ..inspection_path import validate_state as _validate

@router.get('/work-progress')
def work_progress(uid:str=Depends(current_user)):
    """Cross-path progress from the caller's explicitly saved cloud copies. Read-only; no AI."""
    now_ms=int(time.time()*1000)
    with user_conn(uid) as c:
        rows={r['key']:r for r in c.execute("select key,payload,version,updated_at,deleted from learning_workspace where key=any(%s)",(list(WORK_PATHS),)).fetchall()}
    paths=[];suggest=[]
    for key,pack in WORK_PATHS.items():
        title=pack['title'];row=rows.get(key);entry=dict(key=key,eyebrow=EYEBROWS[key],title=title,saved=False,cloud=None)
        if row and not row['deleted'] and row['payload'] and 'state' in row['payload']:
            try:
                state=_validate(row['payload']['state'],pack)
            except (ValueError,TypeError,KeyError):
                state=None
            if state is not None:
                summary=path_summary(key,state,now_ms)
                entry['saved']=True
                entry['cloud']=dict(version=row['version'],updated_at=str(row['updated_at']),**summary)
                suggest+=suggestions(key,title,summary,row)
        paths.append(entry)
    order={'continue':0,'review':1}
    suggest.sort(key=lambda s:(order.get(s['kind'],9),s['path']))
    return {'paths':paths,'suggestions':suggest,
            'note':'Reads your explicitly saved cloud copies only. A device may hold newer local work that is not counted here. Completed steps are practice records; self-rated card schedules are not measured retention; nothing here is a proficiency score or CEFR result. No AI calls.'}
