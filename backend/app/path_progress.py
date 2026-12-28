"""Cross-path progress from explicitly saved cloud copies. Deterministic; no AI, no schema change.

Reads learning_workspace path rows for the caller only (RLS connection). A saved cloud copy
can lag newer local work on a device; the response says so. Self-rated card schedules are
not measured retention, and completed steps are practice records, not proficiency."""
from .inspection_path import validate_state
from .workpath_packs import WORK_PATHS,EYEBROWS

def step_correct(pack,step_choices,i):
    return all(step_choices.get(q['id'])==q['correct_option'] for q in pack['steps'][i]['questions'])

def path_summary(key,state,now_ms):
    pack=WORK_PATHS[key];steps=pack['steps']
    completed=0;first_correct=0;first_answered=0
    for i,w in enumerate(state['steps']):
        if len(w['snapshots'])>=2 and step_correct(pack,w['snapshots'][-1]['choices'],i):completed+=1
        for q in steps[i]['questions']:
            if q['id'] in w['firstChoices']:
                first_answered+=1
                if w['firstChoices'][q['id']]==q['correct_option']:first_correct+=1
    next_index=next((i for i,w in enumerate(state['steps']) if not (len(w['snapshots'])>=2 and step_correct(pack,w['snapshots'][-1]['choices'],i))),None)
    total_cards=sum(len(m['vocabulary']) for m in pack['modules'])
    due=0;reviewed=0
    for m_i,m in enumerate(pack['modules']):
        for v_i,_ in enumerate(m['vocabulary']):
            card=state['cards'].get(f'{m_i}:{v_i}')
            if card is None:due+=1
            else:
                reviewed+=1
                if card['due']<=now_ms:due+=1
    return dict(completed=completed,total_steps=len(steps),
                next_step=None if next_index is None else dict(index=next_index,id=steps[next_index]['id'],title=steps[next_index]['title']),
                cards=dict(due=due,reviewed=reviewed,total=total_cards),
                first_checks=dict(correct=first_correct,answered=first_answered))

def suggestions(key,title,summary,row):
    out=[];t=title
    if summary['next_step'] is not None:
        out.append(dict(path=key,kind='continue',
            text={'en':f"Continue {t['en']}: next unrecorded step is {summary['next_step']['title']['en']} ({summary['completed']} of {summary['total_steps']} recorded).",
                  'ar':f"كمّل {t['ar']}: الخطوة اللي لسه مالهاش سجل هي {summary['next_step']['title']['ar']} ({summary['completed']} من {summary['total_steps']} مسجلة)."},
            evidence={'source':'learning_workspace','key':key,'cloud_version':row['version'],'updated_at':row['updated_at'],'completed_steps':summary['completed']}))
    if summary['cards']['due']:
        out.append(dict(path=key,kind='review',
            text={'en':f"{summary['cards']['due']} self-review cards are due in {t['en']}.",
                  'ar':f"{summary['cards']['due']} كارت مراجعة ذاتية مستحق في {t['ar']}."},
            evidence={'source':'learning_workspace','key':key,'cloud_version':row['version'],'cards_due':summary['cards']['due'],'note':'Self-rated schedule, not measured retention.'}))
    return out
