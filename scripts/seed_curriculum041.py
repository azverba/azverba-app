"""Content-only, transactional and idempotent. Never rewrites a learner record."""
import os,sys,uuid
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','backend'))
from app.curriculum041 import units
from app.db.pool import service_conn
from psycopg.types.json import Jsonb
NS=uuid.UUID('2d904105-e3f1-49a9-b95d-83acc81b4011')
def cid(k):return uuid.uuid5(NS,k)
def main():
 with service_conn() as c:
  course=cid('course')
  c.execute("insert into courses(id,path,title,description,cefr_from,cefr_to) values(%s,'quality','Advanced Presentations and Daily QE Practice 0.4.1','Original language study, not certification','A1','C2') on conflict(id) do nothing",(course,))
  for l in units():
   mid=cid('module:'+str(l['module']));lid=cid(l['code'])
   c.execute('insert into modules(id,course_id,seq,title) values(%s,%s,%s,%s) on conflict(id) do update set title=excluded.title',(mid,course,l['module'],l['module_title']))
   body={k:v for k,v in l.items() if k not in ('checks','module','module_title','code','skill','cefr','minutes','title','seq')}
   if l.get('requires_code'):body['requires_lesson_id']=str(cid(l['requires_code']))
   c.execute('''insert into lessons(id,module_id,seq,title,skill,cefr,minutes,body,tags) values(%s,%s,%s,%s,%s,%s,%s,%s,%s) on conflict(id) do update set body=excluded.body,title=excluded.title''',(lid,mid,l['seq'],l['title'],l['skill'],l['cefr'],l['minutes'],Jsonb(body),['qe041',l['topic'],l['path']]))
   for i,q in enumerate(l['checks']):
    c.execute('''insert into exercises(id,lesson_id,skill,type,cefr,prompt,answer_key,tags) values(%s,%s,%s,'multiple_choice',%s,%s,%s,%s) on conflict(id) do update set prompt=excluded.prompt,answer_key=excluded.answer_key''',(cid(l['code']+':q'+str(i)),lid,l['skill'],'A2' if l['cefr']=='A2' else l['cefr'],Jsonb({k:q[k] for k in ('question','options')}),Jsonb({k:q[k] for k in ('answer','explanation_en','explanation_ar')}),['qe041',l['topic']]))
  from app.routers.report_patterns import ENTRIES
  for v in ENTRIES.values():
   if v['kind']!='term':continue
   c.execute("""insert into vocabulary_terms(owner_id,term,arabic,definition,example,professional_use,collection,cefr)
    values(null,%s,%s,%s,%s,%s,'presentation-and-reports','B2') on conflict(owner_id,term) do nothing""",
    (v['term'],v['arabic'],v['definition'],v['example'],'Use only within the recorded report scope.'))
 print('Seeded',len(units()),'additive entries;',sum(len(l['checks']) for l in units()),'checks. Learner records unchanged.')
if __name__=='__main__':main()
