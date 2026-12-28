import re
from datetime import date
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..core import ratelimit
from ..db.pool import user_conn
from ..engines import assessment as A, roadmap as R
from ..ai import service as ai
from ..ai.base import AIError
from .learning import save_plan

router = APIRouter(prefix="/assessments", tags=["assessment"])
SKILL_ORDER = ["grammar", "vocabulary", "reading", "listening", "quality_terminology",
               "business_communication", "writing", "speaking", "pronunciation"]
AUTO_TYPES = {"multiple_choice", "error_correction", "sentence_construction", "translation",
              "reading_passage", "listening"}

class StartReq(BaseModel):
    kind: str = "diagnostic"
    client_id: str | None = None

class AnswerReq(BaseModel):
    item_id: str
    response: dict
    time_spent_ms: int | None = None
    client_id: str | None = None

def _norm(s: str) -> str:
    return re.sub(r"[^a-z0-9 ]", "", str(s).lower()).strip()

def grade_auto(key: dict, response: dict) -> float:
    if "correct" in key:
        return 1.0 if str(response.get("choice")) == str(key["correct"]) else 0.0
    if "accepted" in key:
        given = _norm(response.get("text", ""))
        return 1.0 if given in {_norm(a) for a in key["accepted"]} else 0.0
    raise HTTPException(500, "Item has unsupported answer_key")

GRADE_SYSTEM = ("You grade one English assessment answer for a Quality Engineer. Use ONLY the rubric. "
                "Return JSON: {\"score\": 0..1, \"criteria\": [{\"name\": str, \"score\": 0..1, \"note\": str}], "
                "\"errors\": [{\"category\": str, \"original\": str, \"corrected\": str, \"severity\": 1|2|3}]}")

def _load_answers(conn, aid: str):
    rows = conn.execute("""select a.score, a.max_score, a.grader, i.id::text as iid, i.skill, i.cefr, i.tags, i.difficulty
                           from assessment_answers a join assessment_items i on i.id = a.item_id
                           where a.assessment_id = %s order by a.answered_at""", (aid,)).fetchall()
    return [A.Answer(A.Item(r["iid"], r["skill"], r["cefr"], r["tags"], float(r["difficulty"]),
                            r["grader"] == "auto"), float(r["score"]), 1.0) for r in rows]

def _owned(conn, aid: str):
    a = conn.execute("select * from assessments where id=%s", (aid,)).fetchone()
    if not a:
        raise HTTPException(404, "Assessment not found")
    return a

@router.post("")
def start(req: StartReq, uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        if req.client_id:
            ex = c.execute("select id from assessments where client_id=%s", (req.client_id,)).fetchone()
            if ex:
                return {"id": str(ex["id"]), "existing": True}
        ip = c.execute("select id from assessments where status='in_progress' and kind=%s order by started_at desc limit 1",
                       (req.kind,)).fetchone()
        if ip:
            return {"id": str(ip["id"]), "existing": True}          # resume unfinished assessment
        row = c.execute("insert into assessments (user_id, kind, engine_version, client_id) values (%s,%s,%s,%s) returning id",
                        (uid, req.kind, A.ENGINE_VERSION, req.client_id)).fetchone()
        return {"id": str(row["id"]), "existing": False}

@router.get("/{aid}/next")
def next_question(aid: str, uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        a = _owned(c, aid)
        if a["status"] != "in_progress":
            return {"done": True}
        rows = c.execute("select id::text, skill, cefr, tags, difficulty, type, prompt, answer_key is not null as auto "
                         "from assessment_items where active").fetchall()
        bank = [A.Item(r["id"], r["skill"], r["cefr"], r["tags"], float(r["difficulty"]), r["auto"]) for r in rows]
        by_id = {r["id"]: r for r in rows}
        answers = _load_answers(c, aid)
        per_skill = {s: [x for x in answers if x.item.skill == s] for s in SKILL_ORDER}
        candidates = []
        for s in SKILL_ORDER:
            if A.should_stop(per_skill[s]):
                continue
            it = A.next_item(s, bank, per_skill[s])
            if it:
                candidates.append((len(per_skill[s]), SKILL_ORDER.index(s), it))
        if not candidates:
            return {"done": True, "answered": len(answers)}
        it = min(candidates, key=lambda t: (t[0], t[1]))[2]
        r = by_id[it.id]
        return {"done": False, "answered": len(answers), "item": {"id": r["id"], "skill": r["skill"], "type": r["type"],
                "cefr_hint": None, "prompt": r["prompt"], "auto_graded": r["auto"]}}   # level hidden: no answer leakage

@router.post("/{aid}/answers")
def answer(aid: str, req: AnswerReq, uid: str = Depends(current_user)):
    err = None
    with user_conn(uid) as c:
        a = _owned(c, aid)
        if a["status"] != "in_progress":
            raise HTTPException(409, "Assessment already completed")
        item = c.execute("select * from assessment_items where id=%s and active", (req.item_id,)).fetchone()
        if not item:
            raise HTTPException(404, "Item not found")
        dup = c.execute("select id from assessment_answers where assessment_id=%s and item_id=%s", (aid, req.item_id)).fetchone()
        if dup:
            return {"duplicate": True}
        evidence, grader = {}, "auto"
        if item["answer_key"] is not None:
            score = grade_auto(item["answer_key"], req.response)
            evidence = {"correct": score == 1.0}
        else:
            grader = "ai"
            ratelimit.check(uid)
            try:
                data, _ = ai.run_json(c, uid, "assessment_grade", GRADE_SYSTEM,
                                      f"RUBRIC: {item['rubric']}\nTASK: {item['prompt']}\nLEARNER ANSWER: {req.response}")
                score = max(0.0, min(1.0, float(data["score"])))
                evidence = {"criteria": data.get("criteria", []), "errors": data.get("errors", [])}
            except (AIError, KeyError, ValueError, TypeError) as e:
                err = str(e)
        if err is None:
            c.execute("""insert into assessment_answers (assessment_id,user_id,item_id,response,score,max_score,grader,evidence,time_spent_ms,client_id)
                         values (%s,%s,%s,%s,%s,1,%s,%s,%s,%s)""",
                      (aid, uid, req.item_id, Jsonb(req.response), score, grader, Jsonb(evidence), req.time_spent_ms, req.client_id))
            for e in evidence.get("errors", []):
                c.execute("insert into mistakes (user_id,source,source_id,skill,category,severity,original,corrected) values (%s,'assessment',%s,%s,%s,%s,%s,%s)",
                          (uid, aid, item["skill"], str(e.get("category", "other")), e.get("severity", 2), e.get("original"), e.get("corrected")))
            return {"score": score, "grader": grader, "evidence": evidence}
    raise HTTPException(503, f"AI grading unavailable: {err}. Your answer was not recorded; retry later.")

@router.post("/{aid}/complete")
def complete(aid: str, uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        a = _owned(c, aid)
        if a["status"] == "completed":
            return report(aid, uid)
        answers = _load_answers(c, aid)
        results = []
        for s in SKILL_ORDER:
            sa = [x for x in answers if x.item.skill == s]
            if sa:
                results.append(A.analyse_skill(s, sa))
        if not results:
            raise HTTPException(400, "No answers recorded")
        burden = {}
        for r in c.execute("select skill, sum(severity)::int as s from mistakes where created_at > now()-interval '30 days' group by skill"):
            burden[r["skill"]] = min(1.0, r["s"] / 10)
        inputs = [R.SkillInput(r.skill, r.theta, r.confidence, burden.get(r.skill, 0.0)) for r in results]
        prof = c.execute("select daily_target_minutes from profiles where user_id=%s", (uid,)).fetchone()
        plan = R.build_plan(inputs, prof["daily_target_minutes"] if prof else 60, date.today())
        prio = {p["skill"]: p for p in plan["priorities"]}
        for r in results:
            c.execute("""insert into skill_estimates (user_id,assessment_id,skill,cefr,score,confidence,evidence,weaknesses,priorities)
                         values (%s,%s,%s,%s,%s,%s,%s,%s,%s)""",
                      (uid, aid, r.skill, r.cefr, r.score, r.confidence, Jsonb(r.evidence), Jsonb(r.weaknesses), Jsonb([prio[r.skill]])))
        c.execute("update assessments set status='completed', completed_at=now() where id=%s", (aid,))
        plan_id = save_plan(c, uid, aid, plan)
        return {**report(aid, uid, c), "plan_id": plan_id}

def report(aid: str, uid: str, conn=None):
    def build(c):
        a = _owned(c, aid)
        est = c.execute("select skill,cefr,score,confidence,evidence,weaknesses,priorities from skill_estimates where assessment_id=%s", (aid,)).fetchall()
        assessed = {e["skill"] for e in est}
        return {"assessment": {"id": aid, "kind": a["kind"], "status": a["status"], "completed_at": a["completed_at"]},
                "skills": est, "not_assessed": [s for s in SKILL_ORDER if s not in assessed],
                "disclaimer": "Estimated level from an AI-assisted internal assessment. Not an official CEFR certification."}
    if conn is not None:
        return build(conn)
    with user_conn(uid) as c:
        return build(c)

@router.get("/{aid}/report")
def get_report(aid: str, uid: str = Depends(current_user)):
    return report(aid, uid)

@router.get("")
def history(uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        rows = c.execute("""select a.id, a.kind, a.status, a.started_at, a.completed_at,
              (select jsonb_object_agg(skill, jsonb_build_object('cefr',cefr,'score',score)) from skill_estimates s where s.assessment_id=a.id) as skills
              from assessments a order by a.started_at desc""").fetchall()
        return rows
