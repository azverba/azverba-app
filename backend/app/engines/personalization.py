"""Deterministic lesson selection and date-based motivation. No AI calls."""
from datetime import date, timedelta
LEVELS=['A1','A2','B1','B2','C1','C2']

def recommend(lessons, estimates, performance, limit=3, previous=(), reviews=None, activity=None):
    by_skill={x['skill']:x for x in estimates};by_perf={x['skill']:x for x in performance}
    ranked=[];reviews=reviews or {};activity=activity or {}
    for lesson in lessons:
        if (lesson.get('module_final') or lesson.get('has_prerequisite')) and not lesson.get('prerequisite_completed'):continue
        e=by_skill.get(lesson['skill']);p=by_perf.get(lesson['skill'],{})
        attempts=int(p.get('attempts',0));accuracy=float(p.get('accuracy') or 0)
        recent=p.get('recent_accuracy');prior=p.get('prior_accuracy')
        decline=recent is not None and prior is not None and float(prior)-float(recent)>=.25
        errors=int(lesson.get('recent_errors') or 0)
        revision=errors>=2 or (decline and lesson.get('completed'))
        if lesson.get('completed') and not revision:continue
        target=e['cefr'] if e else 'B2'
        if attempts>=5 and accuracy>=.8:target=LEVELS[min(5,LEVELS.index(target)+1)]
        elif attempts>=5 and accuracy<.5:target=LEVELS[max(0,LEVELS.index(target)-1)]
        distance=abs(LEVELS.index(lesson['cefr'])-LEVELS.index(target))
        weakness=(100-float(e['score']))/100 if e else .5
        priority=weakness+(1-accuracy if attempts>=3 else 0)-distance+(2 if revision else 0)
        evidence=[]
        if e:evidence.append({'source':'skill_estimates','skill':lesson['skill'],'cefr':e['cefr'],'score':float(e['score']),'assessment_id':str(e.get('assessment_id',''))})
        if attempts:evidence.append({'source':'quiz_results','distinct_exercises':attempts,'latest_accuracy':round(accuracy,3),'recent_three':recent,'previous_three':prior,'exercise_ids':[str(x) for x in p.get('exercise_ids',[])]})
        if errors:evidence.append({'source':'quiz_results','lesson_id':str(lesson['id']),'incorrect_distinct_checks':errors})
        if str(lesson['id']) in previous:priority-=.15;evidence.append({'source':'progress_snapshots','previously_generated':True,'note':'Generated recommendation, not proof of study or viewing.'})
        due=int(reviews.get('due',0));difficult=int(reviews.get('difficult',0))
        if lesson['skill']=='vocabulary' and (due or difficult):priority+=.5;evidence.append({'source':'srs_cards','due':due,'difficult':difficult})
        if activity.get('last_action'):evidence.append({'source':'saved_activity','last_action':str(activity['last_action'])})
        if not evidence:evidence=[{'source':'catalogue','note':'No learner evidence yet. Starter choice only.'}]
        reason=('Revision: repeated incorrect checks or a decline across two three-exercise windows. ' if revision else '')
        reason+=f"Latest {lesson['skill'].replace('_',' ')} estimate: {e['cefr']}. " if e else 'No assessment evidence for this skill yet. '
        if attempts:reason+=f"Latest answers to {attempts} different checks: {round(accuracy*100)}% correct. "
        if due and lesson['skill']=='vocabulary':reason+=f"{due} vocabulary cards are due. "
        reason+='Suggested difficulty only; assessed CEFR is unchanged.'
        ranked.append((priority,lesson['module_seq'],lesson['seq'],str(lesson['id']),{**lesson,'reason':reason,'target_level':target,'revision':revision,'evidence':evidence}))
    return [x[4] for x in sorted(ranked,key=lambda x:(-x[0],x[1],x[2],x[3]))[:limit]]

def streak(days,today):
    days=set(days);cursor=today if today in days else today-timedelta(days=1);n=0
    while cursor in days:n+=1;cursor-=timedelta(days=1)
    return n
