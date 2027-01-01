"""One interview, one AI request.

A fifteen-minute spoken interview used to cost one AI request per answer. The numbers the learner
sees (speed, fillers, pauses, coverage, the score) are measured on the phone and need no AI at all;
the only thing worth asking a model is the English of the whole set of answers. So the app sends
the session once, at the end, and gets every answer back in one reply.

One reply for twenty answers is also the shape that breaks: a reply that runs past the output
limit is cut mid-object, and the learner used to get nothing at all for the whole interview. So the
prompt is fitted to a single reply, the reply budget follows the number of answers, and a reply
that arrives cut short still gives back the answers it did finish, with the rest marked not graded.
"""
from fastapi import APIRouter, Depends
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from ..ai import prompts, service as ai
from ..ai.base import AIBudgetReached, AIError
from ..core.auth import current_user
from ..core import ratelimit
from ..db.pool import user_conn

router = APIRouter(prefix="/interview", tags=["interview"])

MAX_TURNS = 20
MAX_ANSWER_CHARS = 4000
# The whole session goes into one prompt. Long transcripts are shortened so the model has one
# session to grade, not a wall of text that pushes its own reply past the output limit.
PROMPT_CHARS = 12000
MIN_ANSWER_CHARS = 300
# A reply carries at most three fixes and a note per answer. Sizing the output to the session is
# what keeps a twenty-answer interview from being cut off halfway through.
MAX_OUTPUT_TOKENS = 4096
# The grading model thinks before it writes, and its thinking is billed and counted against the same
# output allowance as the object it then writes. A budget sized only for the object left a
# one-answer grade with 530 tokens for both, so the model was still thinking when the allowance ran
# out: the reply arrived cut, nothing in it could be read, and the learner was told the AI's answer
# could not be read. This headroom is the thinking. It costs nothing unless the model uses it: the
# provider bills the tokens it generates, not the allowance it was given.
REASONING_HEADROOM = 1200
PER_TURN_TOKENS = 180


class TurnIn(BaseModel):
    qid: str = Field(min_length=1, max_length=80)
    question: str = Field(min_length=1, max_length=500)
    answer: str = Field(min_length=1, max_length=MAX_ANSWER_CHARS)


class GradeIn(BaseModel):
    role: str = Field(default="iqc", max_length=40)
    turns: list[TurnIn] = Field(min_length=1, max_length=MAX_TURNS)


def fit_prompt(turns: list[TurnIn]) -> tuple[list[dict], bool]:
    """The turns as they will be sent, and whether any answer had to be shortened.

    An answer is cut at the end, because the opening of a spoken answer carries its structure;
    the cut is marked with an ellipsis so the learner is never told a shortened answer was graded
    in full.
    """
    rows = [{"qid": t.qid, "question": t.question, "answer": t.answer} for t in turns]
    if sum(len(r["question"]) + len(r["answer"]) for r in rows) <= PROMPT_CHARS:
        return rows, False
    share = max(MIN_ANSWER_CHARS, PROMPT_CHARS // max(1, len(rows)))
    trimmed = False
    for r in rows:
        room = max(MIN_ANSWER_CHARS, share - len(r["question"]))
        if len(r["answer"]) > room:
            r["answer"] = r["answer"][:room].rstrip() + " …"
            trimmed = True
    return rows, trimmed


def max_tokens_for(turns: int) -> int:
    """The reply budget for a session of this many answers: the model's thinking, then the answers."""
    return min(MAX_OUTPUT_TOKENS, REASONING_HEADROOM + PER_TURN_TOKENS * max(1, turns))


def validate(data: dict, turns: list[TurnIn], role: str = "") -> dict:
    """One row per answer that was asked, in the order it was asked.

    An answer the model did not reach, or wrote back with no fixes, keeps its place with
    `graded: false` instead of disappearing or failing the whole request.
    """
    got = {}
    for row in data.get("turns") or []:
        if not isinstance(row, dict):
            continue
        qid = str(row.get("qid") or "")
        if not qid or qid in got:
            continue
        fixes = []
        for f in row.get("fixes") or []:
            if not isinstance(f, dict):
                continue
            original = str(f.get("original") or "").strip()
            corrected = str(f.get("corrected") or "").strip()
            if original and corrected and original != corrected:
                fixes.append({"original": original, "corrected": corrected,
                              "why": str(f.get("why") or "").strip()})
        got[qid] = {"qid": qid, "fixes": fixes[:6], "note": str(row.get("note") or "").strip(),
                    "graded": True}
    out = [got.get(t.qid) or {"qid": t.qid, "fixes": [], "note": "", "graded": False} for t in turns]
    graded = sum(1 for row in out if row["graded"])
    return {"role": role, "turns": out, "summary": str(data.get("summary") or "").strip(),
            "answers_requested": len(turns), "answers_graded": graded,
            "partial": graded < len(turns)}


# What the learner is told for each reason, in plain words. The app turns `code` into its own
# language and its own next step; this sentence is the fallback for a client that does not know the
# code yet. It never carries a status code or the provider's own error text: those are ours to read
# in the logs, not his to decode on a finished interview.
_FAILURE_COPY = {
    "budget_day": "You have used today's free AI allowance. Your answers are safe, and everything "
                  "measured on the phone still counts. Try the polish again tomorrow.",
    "budget_month": "This month's free AI allowance is used up. Your answers are safe, and "
                    "everything measured on the phone still counts.",
    "provider": "The AI service refused this request. Your answers are safe; try again in a minute.",
    "unreadable": "The AI's answer could not be read, even after retrying. Your answers are safe; "
                  "try again in a minute.",
    "truncated": "The AI's answer was cut off before it finished, even after a second, longer try. "
                 "Your answers are safe; try again in a minute.",
    "not_configured": "The AI is not set up on this server. Everything measured on the phone still "
                      "counts.",
}


def _failure(err: AIError) -> JSONResponse:
    """The failure as the app needs it: a reason it can act on, and when a retry could work."""
    status = 429 if isinstance(err, AIBudgetReached) else 503
    headers = {"Retry-After": str(err.retry_after_seconds)} if err.retry_after_seconds else None
    return JSONResponse(
        status_code=status,
        headers=headers,
        content={
            "detail": _FAILURE_COPY.get(
                err.code, "The AI could not finish this request. Your answers are safe; try again."),
            "code": err.code,
            "retry_after_seconds": err.retry_after_seconds,
        },
    )


@router.post("/grade")
def grade(req: GradeIn, uid: str = Depends(current_user)):
    ratelimit.check(uid, "interview")
    rows, trimmed = fit_prompt(req.turns)
    wanted = {t.qid for t in req.turns}
    err = None
    # The failure is turned into a response after the transaction closes, so the usage row that
    # records the call (and what it cost) is committed rather than rolled back with the error.
    with user_conn(uid) as c:
        try:
            data, res = ai.run_json(
                c, uid, "interview_grade", prompts.INTERVIEW_SYSTEM,
                prompts.interview_user(req.role, rows),
                max_tokens=max_tokens_for(len(rows)),
                # A cut reply earns one try at the full allowance before the learner hears about it.
                ceiling=MAX_OUTPUT_TOKENS,
                parser=ai.parse_json_lenient,
                usable=lambda d: any(str(r.get("qid") or "") in wanted
                                     for r in d.get("turns") or [] if isinstance(r, dict)),
            )
        except AIError as e:
            err = e
    if err is not None:
        return _failure(err)
    out = validate(data, req.turns, req.role)
    out["trimmed"] = trimmed
    out["provider"] = res.provider
    out["model"] = res.model
    return out
