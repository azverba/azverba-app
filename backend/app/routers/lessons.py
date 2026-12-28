from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..core.config import get_settings
from ..db.pool import user_conn
from ..ai import prompts
from ..ai.base import AIError
from ..ai.service import run_json
from ..core import ratelimit
from .interview import _failure

router=APIRouter(prefix='/lessons',tags=['lessons'])

@router.get('')
def catalog(uid: str=Depends(current_user)):
    with user_conn(uid) as c:
        estimates=c.execute('select distinct on (skill) skill,cefr from skill_estimates order by skill,created_at desc').fetchall()
        levels={r['skill']:r['cefr'] for r in estimates}
        rows=c.execute('''select l.id,l.title,l.skill,l.cefr,l.minutes,l.seq,l.body->>'title_ar' as title_ar,
            l.body->>'objective' as objective,l.body->>'objective_ar' as objective_ar,
            l.body->>'path' path,l.body->>'topic' topic,coalesce((l.body->>'module_final')::boolean,false) module_final,
            m.title as module_title,m.seq as module_seq,c.title as course_title,
            exists(select 1 from quiz_results q where q.lesson_id=l.id and q.client_id='lesson-complete:'||l.id::text) as completed,
            coalesce((select q.response->>'needs_review' from quiz_results q where q.lesson_id=l.id and q.client_id='lesson-complete:'||l.id::text),'false')='true' as completion_needs_review
            from lessons l join modules m on m.id=l.module_id join courses c on c.id=m.course_id
            where c.active order by m.seq,l.seq''').fetchall()
        for r in rows:
            # A needs-review close is a deferred close, never a full completion or mastery.
            deferred=r.pop('completion_needs_review')
            r['completion_state']='needs_review' if r['completed'] and deferred else ('completed' if r['completed'] else 'none')
            r['recommended']=levels.get(r['skill'])=='B2' and r['cefr']=='B2'
            r['reason']='Your latest diagnostic estimates this skill at B2.' if r['recommended'] else 'Study difficulty, not an assessed level. Completion does not change your assessed CEFR.'
        return rows

@router.get('/{lid}')
def lesson(lid: UUID,uid: str=Depends(current_user)):
    with user_conn(uid) as c:
        l=c.execute('select * from lessons where id=%s',(lid,)).fetchone()
        if not l: raise HTTPException(404,'Lesson not found')
        # Answer keys are never sent before an attempt.
        l['exercises']=c.execute('select id,prompt from exercises where lesson_id=%s order by id',(lid,)).fetchall()
        ids=l['body'].get('resource_ids',[])
        l['resources']=c.execute('select id,title,url,provider,integration,verified_at from educational_resources where id=any(%s::uuid[])',(ids,)).fetchall() if ids else []
        comp=c.execute('select response from quiz_results where lesson_id=%s and client_id=%s',(lid,'lesson-complete:'+str(lid))).fetchone()
        l['completed']=bool(comp)
        tr=c.execute('select response from quiz_results where lesson_id=%s and client_id=%s',(lid,'lesson-transfer:'+str(lid))).fetchone()
        resp=(tr or {}).get('response') or {}
        passed=bool(resp.get('graded')) and resp.get('verdict')=='meets'
        deferred=bool(resp.get('needs_review')) and not passed
        l['transfer_state']='needs_review' if deferred else ('graded' if resp.get('graded') else 'none')
        l['transfer_text']=resp.get('text') or ''
        l['transfer_verdict']=resp.get('verdict') or ''
        l['transfer_attempts']=resp.get('attempts') or 0
        # The last correction comes back with the lesson, so leaving and returning restores the
        # draft, the answer and the lesson context before any new judgement is made. The model
        # answer is not part of it: it is only shown when he chooses it after an attempt.
        l['transfer_feedback']=({'verdict':resp.get('verdict'),'right':resp.get('right') or [],
            'wrong':resp.get('wrong') or [],'correction':resp.get('correction'),
            'text':resp.get('text') or ''} if resp.get('graded') else None)
        comp_resp=(comp or {}).get('response') or {}
        l['completion_state']=('needs_review' if comp_resp.get('needs_review') or deferred else 'completed') if comp else 'none'
        l['passed_exercise_ids'] = [str(r['exercise_id']) for r in c.execute(
            'select distinct exercise_id from quiz_results where lesson_id=%s and correct', (lid,)).fetchall()]
        return l

class Answer(BaseModel):
    option: int=Field(ge=0,le=20)
    client_id: UUID

@router.post('/{lid}/exercises/{eid}/answer')
def answer(lid: UUID,eid: UUID,req: Answer,uid: str=Depends(current_user)):
    with user_conn(uid) as c:
        e=c.execute('select * from exercises where id=%s and lesson_id=%s',(eid,lid)).fetchone()
        if not e: raise HTTPException(404,'Exercise not found')
        if req.option>=len(e['prompt']['options']): raise HTTPException(422,'Invalid option')
        old=c.execute('select exercise_id,response from quiz_results where client_id=%s',(str(req.client_id),)).fetchone()
        if old and (str(old['exercise_id'])!=str(eid) or old['response']!={'option':req.option}):
            raise HTTPException(409,'This attempt ID was already used for a different answer')
        key=e['answer_key']; correct=req.option==key['answer']
        if not old:
            c.execute('''insert into quiz_results (user_id,exercise_id,lesson_id,skill,correct,score,response,client_id)
                values (%s,%s,%s,%s,%s,%s,%s,%s) on conflict (user_id,client_id) do nothing''',
                (uid,eid,lid,e['skill'],correct,100 if correct else 0,Jsonb({'option':req.option}),str(req.client_id)))
        return {'correct':correct,**key}

@router.post('/{lid}/complete')
def complete(lid: UUID,uid: str=Depends(current_user)):
    with user_conn(uid) as c:
        l=c.execute('select skill,body from lessons where id=%s',(lid,)).fetchone()
        if not l: raise HTTPException(404,'Lesson not found')
        required=l['body'].get('requires_lesson_id')
        if required and not c.execute("select 1 from quiz_results where lesson_id=%s and response->>'completed'='true'",(required,)).fetchone():
            raise HTTPException(422,'Complete the learning unit before saving its module review')
        missing=c.execute('''select count(*) as n from exercises e where lesson_id=%s
            and not exists(select 1 from quiz_results q where q.exercise_id=e.id and q.correct)''',(lid,)).fetchone()['n']
        if missing: raise HTTPException(422,'Answer each lesson check correctly before completing the lesson')
        # A lesson with a writing task is not finished by pressing a button: it is finished when the
        # sentence he wrote for it has been read. A grading that failed does not count, so a lesson
        # can never be marked done on the strength of an unread answer.
        # One place decides the gate: the setting, read here and nowhere else. With it off the
        # route behaves exactly as it did before the writing slice existed.
        needs_review=False
        if (l['body'].get('transfer') or '').strip() and get_settings().lesson_writing_gate:
            row=c.execute('''select response from quiz_results where lesson_id=%s and client_id=%s''',
                (lid,'lesson-transfer:'+str(lid))).fetchone()
            resp=(row or {}).get('response') or {}
            # Only a verdict that meets the task is a full completion. A wrong or partial answer
            # blocks direct completion: he sees the one correction and tries again. The two
            # deferred closes are a failed grading (provider/network, never counted wrong or
            # right) and a model answer he explicitly confirmed or rewrote; both close only as
            # needs_review, which is neither mastery nor a full completion. No writing at all
            # still cannot finish.
            passed=bool(resp.get('graded')) and resp.get('verdict')=='meets'
            needs_review=bool(resp.get('needs_review')) and not passed
            if not passed and not needs_review:
                if resp.get('graded'):
                    raise HTTPException(422,'Fix the writing task and check it again, or confirm the model answer, before completing the lesson')
                raise HTTPException(422,'Write the lesson task and have it read before completing the lesson')
        state='needs_review' if needs_review else 'completed'
        c.execute('''insert into quiz_results (user_id,lesson_id,skill,response,client_id)
            values (%s,%s,%s,%s,%s) on conflict (user_id,client_id) do update set response=excluded.response''',
            (uid,lid,l['skill'],Jsonb({'completed':True,'needs_review':needs_review,'completion_state':state}),'lesson-complete:'+str(lid)))
        note=('Saved as needs review: not mastery and not a full completion. It will be read later; your assessed CEFR level is unchanged.'
              if needs_review else 'Lesson progress saved. Your assessed CEFR level is unchanged.')
        return {'completed':True,'needs_review':needs_review,'completion_state':state,'note':note}


class TransferIn(BaseModel):
    text: str = Field(min_length=1, max_length=1200)


def _transfer_ok(data: dict) -> bool:
    """What counts as a read answer: a verdict, the one correction, and what he did right."""
    if not isinstance(data, dict):
        return False
    if data.get('verdict') not in ('meets', 'partly', 'needs_work'):
        return False
    corr = data.get('correction')
    if not isinstance(corr, dict) or not isinstance(corr.get('corrected'), str) or not corr['corrected'].strip():
        return False
    return isinstance(data.get('right'), list) and isinstance(data.get('wrong'), list)


@router.post('/{lid}/transfer')
def transfer(lid: UUID, req: TransferIn, uid: str = Depends(current_user)):
    """Read the sentence he wrote for the lesson's own task, and say what to fix.

    This is the step that makes a lesson something he produces. It is graded against the task that
    lesson set, never against a generic rubric, and the model answer comes from the facts the task
    itself gave. A failed grading is returned as a failure with a reason the app can act on: it is
    never stored as if it were a grade, so the lesson cannot be completed on an unread answer.
    """
    ratelimit.check(uid, 'lesson-transfer')
    text = req.text.strip()
    with user_conn(uid) as c:
        l = c.execute('select id,title,skill,body from lessons where id=%s', (lid,)).fetchone()
        if not l:
            raise HTTPException(404, 'Lesson not found')
        task = (l['body'].get('transfer') or '').strip()
        if not task:
            raise HTTPException(400, 'This lesson has no writing task')
        examples = [e for b in (l['body'].get('blocks') or []) for e in (b.get('examples') or [])][:6]
        prev_row = c.execute('select response from quiz_results where lesson_id=%s and client_id=%s',
                             (lid, 'lesson-transfer:' + str(lid))).fetchone()
        prev = (prev_row or {}).get('response') or {}
        err = None
        try:
            data, _res = run_json(
                c, uid, 'lesson_transfer', prompts.TRANSFER_SYSTEM,
                prompts.transfer_user(task, l['title'], text, examples), max_tokens=900,
                usable=_transfer_ok)
        except AIError as e:
            err = e
            data = None
        except ValueError as e:
            err = AIError(str(e), code='unreadable')
            data = None
        if err is not None:
            # Store his writing as needs_review, never as a grade: the draft survives, the
            # lesson is not trapped behind a provider outage, and completion reports the state.
            c.execute('''insert into quiz_results (user_id,lesson_id,skill,response,client_id)
                values (%s,%s,%s,%s,%s) on conflict (user_id,client_id) do update set response=excluded.response
                where quiz_results.response->>'graded' is distinct from 'true' ''',
                (uid, lid, l['skill'], Jsonb({'graded': False, 'needs_review': True, 'text': text,
                                              'attempts': prev.get('attempts') or 0,
                                              'failure_code': getattr(err, 'code', 'provider')}),
                 'lesson-transfer:' + str(lid)))
            return _failure(err)
        data['task'] = task
        data['text'] = text
        attempts = (prev.get('attempts') or 0) + 1
        data['attempts'] = attempts
        data['transfer_state'] = 'graded'
        data['can_complete'] = data['verdict'] == 'meets'
        # Stored so completion can see that this lesson's writing was actually read, and so the
        # correction he was given is not lost when he leaves the screen. A new grade clears any
        # earlier deferred close: partly/needs_work must be retried or model-confirmed afresh.
        c.execute('''insert into quiz_results (user_id,lesson_id,skill,response,client_id)
            values (%s,%s,%s,%s,%s) on conflict (user_id,client_id) do update set response=excluded.response''',
            (uid, lid, l['skill'], Jsonb({'graded': True, 'needs_review': False, 'model_confirmed': False,
                                         'verdict': data['verdict'], 'attempts': attempts,
                                         'text': text, 'right': data.get('right') or [],
                                         'wrong': data.get('wrong') or [],
                                         'correction': data.get('correction')}),
             'lesson-transfer:' + str(lid)))
        return data


class ModelConfirmIn(BaseModel):
    understood: bool = False
    rewritten: str = Field(default='', max_length=1200)


def _norm(text: str) -> str:
    return ' '.join((text or '').lower().split()).strip(' .')


@router.post('/{lid}/transfer/model-confirm')
def transfer_model_confirm(lid: UUID, req: ModelConfirmIn, uid: str = Depends(current_user)):
    """Close a missed writing task as needs_review after he chooses the model answer.

    The model is never a shortcut at the first failure: this route only opens after a graded
    attempt that did not meet the task, and only when he either rewrote the sentence in his own
    words (not a copy of the model, not the same wrong text) or explicitly confirmed he
    understands the difference. The close it enables is needs_review, not mastery.
    """
    rewritten = req.rewritten.strip()
    with user_conn(uid) as c:
        l = c.execute('select id,skill,body from lessons where id=%s', (lid,)).fetchone()
        if not l:
            raise HTTPException(404, 'Lesson not found')
        if not (l['body'].get('transfer') or '').strip():
            raise HTTPException(400, 'This lesson has no writing task')
        row = c.execute('select response from quiz_results where lesson_id=%s and client_id=%s',
                        (lid, 'lesson-transfer:' + str(lid))).fetchone()
        resp = dict((row or {}).get('response') or {})
        if not resp.get('graded') or resp.get('verdict') not in ('partly', 'needs_work'):
            raise HTTPException(422, 'Check your sentence first; the model answer opens after an attempt that misses')
        if rewritten:
            if _norm(rewritten) == _norm(resp.get('text') or ''):
                raise HTTPException(422, 'Rewrite the sentence in your own words, or confirm you understand the difference')
            if _norm(rewritten) == _norm(l['body'].get('transfer_model') or ''):
                raise HTTPException(422, 'That is the model answer copied; rewrite it in your own words')
        elif not req.understood:
            raise HTTPException(422, 'Rewrite the sentence in your own words, or confirm you understand the difference')
        resp.update({'needs_review': True, 'model_confirmed': True,
                     'understood': bool(req.understood), 'rewritten': bool(rewritten),
                     'text': rewritten or resp.get('text') or ''})
        c.execute('''insert into quiz_results (user_id,lesson_id,skill,response,client_id)
            values (%s,%s,%s,%s,%s) on conflict (user_id,client_id) do update set response=excluded.response''',
            (uid, lid, l['skill'], Jsonb(resp), 'lesson-transfer:' + str(lid)))
        return {'transfer_state': 'needs_review', 'needs_review': True, 'can_complete': True,
                'completion_state': 'needs_review', 'text': resp['text']}
