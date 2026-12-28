"""Add original 0.3 curriculum only. Idempotent IDs; never modifies learner rows."""
import sys,os,uuid
sys.path.insert(0,os.path.join(os.path.dirname(__file__),'..','backend'))
from app.curriculum import lessons
from app.db.pool import service_conn
from psycopg.types.json import Jsonb
NS=uuid.UUID('5ed93639-0364-4fef-b534-659cb2133930')
def cid(key):return uuid.uuid5(NS,key)
def main():
 with service_conn() as c:
  course=cid('course')
  c.execute("insert into courses(id,path,title,description,cefr_from,cefr_to) values(%s,'quality','Quality Engineering English Library','Original fictional professional English practice','B2','C1') on conflict(id) do nothing",(course,))
  for i,l in enumerate(lessons()):
   mid=cid('module:'+l['code']);lid=cid('lesson:'+l['code'])
   c.execute('insert into modules(id,course_id,seq,title) values(%s,%s,%s,%s) on conflict(id) do update set title=excluded.title',(mid,course,l['module'],l['module_title']))
   body={k:v for k,v in l.items() if k not in ('checks','module','module_title','code','skill','cefr','minutes','title')};body['original_content']=True
   c.execute('''insert into lessons(id,module_id,seq,title,skill,cefr,minutes,body,tags) values(%s,%s,%s,%s,%s,%s,%s,%s,%s)
    on conflict(id) do update set body=excluded.body,title=excluded.title''',(lid,mid,1,l['title'],l['skill'],l['cefr'],l['minutes'],Jsonb(body),['qe03',l['code']]))
   for j,q in enumerate(l['checks']):
    c.execute('''insert into exercises(id,lesson_id,skill,type,cefr,prompt,answer_key,tags) values(%s,%s,%s,'multiple_choice',%s,%s,%s,%s)
      on conflict(id) do update set prompt=excluded.prompt,answer_key=excluded.answer_key''',(cid('check:'+l['code']+str(j)),lid,l['skill'],l['cefr'],Jsonb({'question':q['question'],'options':q['options']}),Jsonb({k:q[k] for k in ('answer','explanation_en','explanation_ar')}),['qe03']))
   for v in l['vocabulary']:
    c.execute('''insert into vocabulary_terms(owner_id,term,arabic,definition,example,professional_use,collection) values(null,%s,%s,%s,%s,%s,%s)
      on conflict(owner_id,term) do nothing''',(v['term'],v['arabic'],v['definition'],v['example'],l['objective'],l['code']))
 print('Seeded 14 original curriculum modules and vocabulary; learner data unchanged.')
if __name__=='__main__':main()
