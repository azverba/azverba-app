from collections import Counter
from datetime import datetime,timedelta,timezone
from zoneinfo import ZoneInfo,ZoneInfoNotFoundError
from psycopg.types.json import Jsonb
from fastapi import APIRouter,Depends,Query
from ..core.auth import current_user
from ..db.pool import user_conn
from ..engines.personalization import recommend,streak
router=APIRouter(tags=['learning insights'])

def local_context(c,uid):
    row=c.execute('select timezone from profiles where user_id=%s',(uid,)).fetchone()
    try:tz=ZoneInfo(row['timezone'] if row else 'Africa/Cairo')
    except (ZoneInfoNotFoundError,ValueError):tz=ZoneInfo('Africa/Cairo')
    return tz,datetime.now(tz).date()

@router.get('/recommendations')
def recommendations(uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        estimates=c.execute('select distinct on(skill) skill,cefr,score,confidence,assessment_id from skill_estimates order by skill,created_at desc').fetchall()
        performance=c.execute("""with latest as (select distinct on(exercise_id) exercise_id,skill,correct,created_at from quiz_results where exercise_id is not null order by exercise_id,created_at desc,id desc), numbered as (select *,row_number() over(partition by skill order by created_at desc,exercise_id) rn from latest)
          select skill,count(*) attempts,avg(correct::int) accuracy,
          case when count(*) filter(where rn<=3)=3 then avg(correct::int) filter(where rn<=3) end recent_accuracy,
          case when count(*) filter(where rn between 4 and 6)=3 then avg(correct::int) filter(where rn between 4 and 6) end prior_accuracy,
          array_agg(exercise_id order by rn) exercise_ids from numbered where rn<=20 group by skill""").fetchall()
        for p in performance:
            for k in ('recent_accuracy','prior_accuracy'):
                if p[k] is not None:p[k]=float(p[k])
        lessons=c.execute("""select l.id,l.title,l.skill,l.cefr,l.minutes,l.seq,m.seq module_seq,l.body->>'objective' objective,
            coalesce((l.body->>'module_final')::boolean,false) module_final,
            (l.body->>'requires_lesson_id' is not null) has_prerequisite,
            exists(select 1 from quiz_results q where q.lesson_id::text=l.body->>'requires_lesson_id' and q.response->>'completed'='true') prerequisite_completed,
            (select count(*) from (select distinct on(exercise_id) correct from quiz_results q where q.lesson_id=l.id and exercise_id is not null order by exercise_id,created_at desc,id desc) x where not correct) recent_errors,
            exists(select 1 from quiz_results q where q.lesson_id=l.id and q.client_id='lesson-complete:'||l.id::text) completed
            from lessons l join modules m on m.id=l.module_id join courses c on c.id=m.course_id where c.active order by m.seq,l.seq""").fetchall()
        tz,today=local_context(c,uid)
        old=c.execute("select metrics->'recommendations04' rec from progress_snapshots where period='day' and period_start<%s order by period_start desc limit 7",(today,)).fetchall()
        previous={i for x in old for i in (x['rec'] or [])}
        reviews=c.execute('select count(*) filter(where due_at<=now()) due,count(*) filter(where lapses>=2 or ease<1.8) difficult from srs_cards').fetchone()
        activity=c.execute('select max(ts) last_action from (select created_at ts from quiz_results union all select reviewed_at from srs_reviews) a').fetchone()
        result=recommend(lessons,estimates,performance,previous=previous,reviews=reviews,activity=activity)
        # First generated set per local date, not a claim that it was viewed/studied.
        c.execute("""insert into progress_snapshots(user_id,period,period_start,metrics) values(%s,'day',%s,%s)
          on conflict(user_id,period,period_start) do update set metrics=progress_snapshots.metrics || excluded.metrics
          where not (progress_snapshots.metrics ? 'recommendations04')""",(uid,today,Jsonb({'recommendations04':[str(x['id']) for x in result]})))
        return {'lessons':result,'evidence':'Latest answer per distinct exercise, at most 20 per skill. Decline needs two windows of three. Saved estimates, due/difficult cards, activity and prior generated sets. No AI.','has_assessment':bool(estimates),'vocabulary_review':dict(reviews),'history_note':'Stored generated recommendations are not study events.'}

@router.get('/analytics')
def analytics(uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        tz,today=local_context(c,uid)
        events=c.execute('''select created_at ts from quiz_results where (exercise_id is not null and correct) or response->>'completed'='true' or response->>'practice05'='attempt'
            union all select reviewed_at from srs_reviews union all select created_at from writing_submissions
            union all select completed_at from assessments where completed_at is not null
            union all select created_at from conversation_messages where role='user' ''').fetchall()
        days=[r['ts'].astimezone(tz).date() for r in events]
        counts=Counter(days)
        # A needs-review close is deferred, not a full completion: it is counted separately and
        # never toward completed lessons, badges or curriculum completion.
        completed=c.execute("select count(distinct lesson_id) n from quiz_results where response->>'completed'='true' and response->>'needs_review' is distinct from 'true'").fetchone()['n']
        needs_review=c.execute("select count(distinct lesson_id) n from quiz_results where response->>'completed'='true' and response->>'needs_review'='true'").fetchone()['n']
        total=c.execute('select count(*) n from lessons l join modules m on m.id=l.module_id join courses c on c.id=m.course_id where c.active').fetchone()['n']
        cards=c.execute('''select count(*) total,count(*) filter(where due_at<=now()) due,count(*) filter(where lapses>=2 or ease<1.8) difficult,
            count(*) filter(where repetitions>=3 and interval_days>=6) established from srs_cards''').fetchone()
        reviews=c.execute('select count(*) total,count(*) filter(where quality>=3) recalled from srs_reviews').fetchone()
        skills=c.execute('select skill,cefr,score,confidence,created_at from skill_estimates order by created_at').fetchall()
        latest={r['skill']:r for r in skills};ordered=sorted(latest.values(),key=lambda x:float(x['score']))
        # Never infer learning time from lesson duration or open time.
        seconds=c.execute('select coalesce(sum(actual_seconds),0) seconds from plan_activities').fetchone()['seconds']
        plan=c.execute('''select count(*) total,count(*) filter(where status='done') done from plan_activities
            where plan_id=(select id from learning_plans where status='active' order by created_at desc limit 1)''').fetchone()
        assessments=c.execute('select id,kind,status,started_at,completed_at from assessments order by started_at desc limit 30').fetchall()
        # Distinct exercise evidence avoids counting repeated presses as new mastery.
        performance=c.execute("""with latest as (select distinct on(exercise_id) skill,exercise_id,correct,created_at from quiz_results where exercise_id is not null order by exercise_id,created_at desc,id desc)
            select skill,count(*) checks,round(avg(correct::int)*100,1) accuracy from latest group by skill order by skill""").fetchall()
        modules=c.execute("""select m.id,m.title,count(l.id) total,
            count(l.id) filter(where exists(select 1 from quiz_results q where q.lesson_id=l.id and q.response->>'completed'='true' and q.response->>'needs_review' is distinct from 'true')) completed
            from modules m join lessons l on l.module_id=m.id group by m.id,m.title order by m.seq""").fetchall()
        from ..practice_evidence import summary as practice_summary
        applied_writing=practice_summary(c)
        writing=c.execute('select count(*) submissions,max(created_at) latest from writing_submissions').fetchone()
        listening=c.execute("select count(distinct q.exercise_id) checked_exercises from quiz_results q join lessons l on l.id=q.lesson_id where l.skill='listening'").fetchone()
        listening['note']='Saved checks in listening-focused lessons, not playback duration. Playback is not tracked.'
        from ..engines.progress04 import compare_skills
        comparison_rows=c.execute("select distinct on(exercise_id) exercise_id,skill,correct,created_at from quiz_results where exercise_id is not null order by exercise_id,created_at desc,id desc").fetchall()
        comparisons=compare_skills(comparison_rows)
        consistency={'active_days_7':len([d for d in counts if today-timedelta(days=6)<=d<=today]),'active_days_30':len([d for d in counts if today-timedelta(days=29)<=d<=today])}
        n=streak(days,today)
        badges=[]
        for threshold in [1,5,10,25]:
            if completed>=threshold:badges.append(f'{threshold} lesson completed' if threshold == 1 else f'{threshold} lessons completed')
        for threshold in [10,50,100]:
            if cards['established']>=threshold:badges.append(f'{threshold} words established through spaced review')
        if n>=3:badges.append('3-day learning streak')
        return {'applied_writing':applied_writing,'skill_performance':performance,'modules':modules,'writing_activity':writing,'listening_activity':listening,'comparisons':comparisons,'consistency':consistency,'coverage_note':'Saved records only. No records means no recorded evidence, not proof that no learning occurred. Checks and self-rated recall are not validated proficiency scores.','as_of':today,'timezone':str(tz),'completed_lessons':completed,'needs_review_lessons':needs_review,'available_lessons':total,'curriculum_completion_percent':round(completed/max(total,1)*100),
            'recorded_hours':round(seconds/3600,2) if seconds else None,'time_note':'Only explicitly recorded engaged activity time. Unknown is not zero.',
            'weekly_actions':sum(v for d,v in counts.items() if today-timedelta(days=6)<=d<=today),'monthly_actions':sum(v for d,v in counts.items() if today-timedelta(days=29)<=d<=today),
            'activity':[{'date':(today-timedelta(days=i)),'actions':counts.get(today-timedelta(days=i),0)} for i in range(29,-1,-1)],
            'streak':n,'cards':cards,'reviews':reviews,'recall_percent':round(reviews['recalled']/reviews['total']*100) if reviews['total'] else None,
            'skill_history':skills,'weakest':ordered[:2],'strongest':list(reversed(ordered))[:2],'assessments':assessments,'plan':plan,'badges':badges,
            'daily_goal':{'target':1,'completed':counts.get(today,0)>0},'weekly_challenge':{'target_days':3,'active_days':len([d for d in counts if today-timedelta(days=6)<=d<=today])}}

@router.get('/vocab/library')
def vocab_library(q:str=Query(default='',max_length=100),collection:str=Query(default='',max_length=80),difficult:bool=False,level:str=Query(default='',pattern='^(|A1|A2|B1|B2|C1|C2)$'),uid:str=Depends(current_user)):
    with user_conn(uid) as c:
        rows=c.execute('''select t.id,t.term,t.arabic,t.definition,t.example,t.professional_use,t.collection,t.cefr,t.related,
            (t.owner_id is not null and t.collection='my-report-phrases') personal_report_item,s.id card_id,s.lapses,s.repetitions,s.interval_days,s.due_at,(s.lapses>=2 or s.ease<1.8) difficult
            from vocabulary_terms t left join srs_cards s on s.term_id=t.id
            where (%s='' or t.term ilike %s or t.arabic ilike %s or t.definition ilike %s)
            and (%s='' or t.collection=%s) and (%s='' or t.cefr::text=%s) and (not %s or s.lapses>=2 or s.ease<1.8) order by t.collection,t.term limit 200''',
            (q,'%'+q+'%','%'+q+'%','%'+q+'%',collection,collection,level,level,difficult)).fetchall()
        cats=c.execute('select collection,count(*) count from vocabulary_terms group by collection order by collection').fetchall()
        from ..curriculum04 import topics
        enrichment={t['term']:t for t in topics()}
        for row in rows:
            t=enrichment.get(row['term'])
            row['collocations']=[t['collocation']] if t else []
            row['synonyms']={'nonconformity':['nonconformance'],'finding':['observation, depending on context']}.get(row['term'],[])
            row['level_basis']='Editorial study label where available, not learner assessment.' if row['cefr'] else 'Level not classified.'
            row['review_recommendation']='Enrol this collection to start spaced review.' if row['card_id'] is None else ('Prioritise this difficult word at its scheduled review.' if row['difficult'] else 'Review when due; repeated clicks are not proof of retention.')
        return {'terms':rows,'collections':cats,'limit':200,'note':'Search/filter narrows the first 200 results. CEFR labels are editorial, missing labels stay unclassified. SM-2 unchanged.'}
