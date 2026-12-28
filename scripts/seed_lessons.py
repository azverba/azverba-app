"""Idempotently seed original lessons and verified external video lesson links.
Does not change assessment items, estimates, plans, or existing learner data.
"""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'backend'))
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'content'))
from psycopg.types.json import Jsonb
from app.db.pool import service_conn
from lessons import LESSONS, RESOURCES, content_id
from listening import LISTENING

def main():
    with service_conn() as c:
        cid = content_id('course-quality-b2-c1')
        c.execute('''insert into courses (id,path,title,description,cefr_from,cefr_to)
            values (%s,'quality',%s,%s,'B2','C1') on conflict (id) do update set title=excluded.title,description=excluded.description''',
            (cid,'Quality English: B2 to C1','Short original lessons for IQC, NCR, 8D, CAPA and supplier conversations. All workplace examples are fictional.'))
        for v in RESOURCES:
            c.execute('''insert into educational_resources (id,title,url,provider,skill,cefr,topic,integration,verified_at)
                values (%s,%s,%s,%s,%s,'B2',%s,'link_only','2026-11-21T19:04:00Z')
                on conflict (id) do update set title=excluded.title,url=excluded.url,provider=excluded.provider,verified_at=excluded.verified_at''',
                (content_id('video-'+v['key']),v['title'],v['url'],v['provider'],v['skill'],v['topic']))
        for i,l in enumerate(LESSONS):
            mid=content_id('module-'+str(l['module'])); lid=content_id('lesson-'+l['code'])
            c.execute('''insert into modules (id,course_id,seq,title) values (%s,%s,%s,%s)
                on conflict (id) do update set title=excluded.title''',(mid,cid,l['module'],l['module_title']))
            body={k:l[k] for k in ('objective','objective_ar','title_ar','blocks','transfer')}
            if l.get('transfer_model'): body['transfer_model']=l['transfer_model']
            # A video is linked only when its topic is this lesson's topic, and the watch task is the
            # lesson's own: taking both from the video gave two different lessons the same passive
            # task word for word, and one of them was not about the passive at all.
            key=l.get('video')
            if key:
                v=next(v for v in RESOURCES if v['key']==key)
                body['resource_ids']=[content_id('video-'+v['key'])]
                body['watch_task']=l.get('watch_task') or v['watch_task']
            body['original_content']=True
            c.execute('''insert into lessons (id,module_id,seq,title,skill,cefr,minutes,body,tags)
                values (%s,%s,%s,%s,%s,%s,%s,%s,%s) on conflict (id) do update
                set title=excluded.title,body=excluded.body,tags=excluded.tags''',
                (lid,mid,i+1,l['title'],l['skill'],l['cefr'],l['minutes'],Jsonb(body),[l['code'],'quality','b2-to-c1']))
            for n,q in enumerate(l['checks']):
                c.execute('''insert into exercises (id,lesson_id,skill,type,cefr,prompt,answer_key,tags)
                    values (%s,%s,%s,'multiple_choice',%s,%s,%s,%s)
                    on conflict (id) do update set prompt=excluded.prompt,answer_key=excluded.answer_key''',
                    (content_id(f"check-{l['code']}-{n}"),lid,l['skill'],l['cefr'],
                     Jsonb({'question':q['question'],'options':q['options']}),
                     Jsonb({k:q[k] for k in ('answer','explanation_en','explanation_ar')}),['lesson-check']))
        base = len(LESSONS)
        for i,l in enumerate(LISTENING):
            mid=content_id('module-'+str(l['module'])); lid=content_id('lesson-'+l['code'])
            c.execute('''insert into modules (id,course_id,seq,title) values (%s,%s,%s,%s)
                on conflict (id) do update set title=excluded.title''',(mid,cid,l['module'],l['module_title']))
            body={k:l[k] for k in ('objective','objective_ar','title_ar')}
            body.update(blocks=[],transfer='Retell the call in your own words: facts first, then the next action, with an owner and a time.',
                        listening={'script':l['script'],'tip':l['tip']},original_content=True)
            c.execute('''insert into lessons (id,module_id,seq,title,skill,cefr,minutes,body,tags)
                values (%s,%s,%s,%s,%s,%s,%s,%s,%s) on conflict (id) do update
                set title=excluded.title,body=excluded.body,tags=excluded.tags''',
                (lid,mid,base+i+1,l['title'],l['skill'],l['cefr'],l['minutes'],Jsonb(body),[l['code'],'quality','listening']))
            for n,q in enumerate(l['checks']):
                c.execute('''insert into exercises (id,lesson_id,skill,type,cefr,prompt,answer_key,tags)
                    values (%s,%s,%s,'multiple_choice',%s,%s,%s,%s)
                    on conflict (id) do update set prompt=excluded.prompt,answer_key=excluded.answer_key''',
                    (content_id(f"check-{l['code']}-{n}"),lid,l['skill'],l['cefr'],
                     Jsonb({'question':q['question'],'options':q['options']}),
                     Jsonb({k:q[k] for k in ('answer','explanation_en','explanation_ar')}),['lesson-check']))
    print(f'Seeded {len(LISTENING)} listening clips;',end=' ')
    print(f'Seeded {len(LESSONS)} lessons, {len(LESSONS)*2} checks and {len(RESOURCES)} linked video lessons; no learner data changed.')
if __name__=='__main__': main()
