from uuid import UUID
from datetime import date, datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, Query
from pydantic import BaseModel, Field
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..db.pool import user_conn
from ..engines import roadmap as R, planner as P, srs

router = APIRouter(tags=["learning"])

def save_plan(c, uid, aid, plan: dict) -> str:
    c.execute("update learning_plans set status='superseded' where status='active'")
    ver = c.execute("select coalesce(max(version),0)+1 as v from learning_plans").fetchone()["v"]
    row = c.execute("""insert into learning_plans (user_id,assessment_id,version,long_term_objectives,priority_ranking,time_allocation,rationale)
        values (%s,%s,%s,%s,%s,%s,%s) returning id""",
        (uid, aid, ver, Jsonb([f"Reach {plan['target_level']} in professional English for quality engineering"]),
         Jsonb(plan["priorities"]), Jsonb(plan["time_allocation"]),
         "Built from structured assessment data: gap to target, mistakes, professional relevance, prerequisites.")).fetchone()
    pid = row["id"]
    for period, key in (("month", "monthly"), ("week", "weekly")):
        for m in plan["milestones"][key]:
            c.execute("""insert into learning_milestones (plan_id,user_id,period,seq,title,objectives,target_metrics,due_date)
                         values (%s,%s,%s,%s,%s,%s,%s,%s)""",
                      (pid, uid, period, m["seq"], m["title"], Jsonb(m["objectives"]),
                       Jsonb(m.get("target_levels") or {"focus": m.get("focus")}), m["due"]))
    return str(pid)

@router.get("/plan/current")
def current_plan(uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        p = c.execute("select * from learning_plans where status='active' order by created_at desc limit 1").fetchone()
        if not p:
            raise HTTPException(404, "No plan yet: complete the diagnostic assessment first")
        ms = c.execute("select period,seq,title,objectives,target_metrics,due_date,completed_at from learning_milestones where plan_id=%s order by period, seq", (p["id"],)).fetchall()
        return {**p, "milestones": ms}

@router.get("/today")
def today(day: date | None = None, uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        if day is None:
            from .insights import local_context
            _, day = local_context(c, uid)
        rows = c.execute("select * from plan_activities where plan_date=%s order by kind", (day,)).fetchall()
        due = c.execute("select count(*) as n from srs_cards where due_at <= now()").fetchone()["n"]
        if not rows:
            plan = c.execute("select * from learning_plans where status='active' order by created_at desc limit 1").fetchone()
            if not plan:
                raise HTTPException(404, "No plan yet: complete the diagnostic assessment first")
            tgt = c.execute("select daily_target_minutes from profiles where user_id=%s", (uid,)).fetchone()["daily_target_minutes"]
            alloc = R.allocate_minutes([R.Priority(p["skill"], p["priority"], p["reasons"], p["low_confidence"]) for p in plan["priority_ranking"]], tgt)
            for r in P.plan_day(day, alloc, plan["priority_ranking"], tgt, due):
                c.execute("""insert into plan_activities (user_id,plan_id,plan_date,kind,planned_minutes,reason)
                             values (%s,%s,%s,%s,%s,%s) on conflict do nothing""",
                          (uid, plan["id"], day, r["kind"], r["planned_minutes"], r["reason"]))
            rows = c.execute("select * from plan_activities where plan_date=%s order by kind", (day,)).fetchall()
        return {"date": day, "target_minutes": sum(r["planned_minutes"] for r in rows),
                "actual_minutes": round(sum(r["actual_seconds"] for r in rows) / 60, 1), "due_cards": due, "activities": rows}

class ActivityUpdate(BaseModel):
    status: str | None = Field(default=None, pattern="^(pending|in_progress|done|skipped)$")
    skip_reason: str | None = None
    add_seconds: int = Field(default=0, ge=0, le=7200)       # engaged time reported by client

@router.patch("/activities/{aid}")
def update_activity(aid: str, req: ActivityUpdate, uid: str = Depends(current_user)):
    if req.status == "skipped" and not (req.skip_reason or "").strip():
        raise HTTPException(422, "A reason is required to skip an activity")
    with user_conn(uid) as c:
        row = c.execute("""update plan_activities set status=coalesce(%s,status), skip_reason=coalesce(%s,skip_reason),
                           actual_seconds=actual_seconds+%s where id=%s returning *""",
                        (req.status, req.skip_reason, req.add_seconds, aid)).fetchone()
        if not row:
            raise HTTPException(404, "Activity not found")
        return row

# ---------------- vocabulary / SRS ----------------
@router.get("/vocab/due")
def vocab_due(limit: int = Query(default=20, ge=1, le=100), uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        return c.execute("""select s.id as card_id, s.ease, s.interval_days, s.lapses, t.term, t.arabic, t.definition,
                            t.pronunciation, t.example, t.professional_use, t.common_mistakes
                            from srs_cards s join vocabulary_terms t on t.id=s.term_id
                            where s.due_at <= now() order by s.due_at limit %s""", (min(limit, 100),)).fetchall()

class ReviewReq(BaseModel):
    quality: int = Field(ge=0, le=5)
    client_id: str | None = Field(default=None, min_length=1, max_length=128)

@router.post("/vocab/cards/{card_id}/review")
def vocab_review(card_id: UUID, req: ReviewReq, uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        # Serialize same-user retries, including conflicting IDs across cards.
        c.execute("select pg_advisory_xact_lock(hashtextextended(%s, 0))", (uid + ':vocab-review',))
        card = c.execute("select * from srs_cards where id=%s for update", (card_id,)).fetchone()
        if not card:
            raise HTTPException(404, "Card not found")
        client_id = str(req.client_id) if req.client_id else None
        old = c.execute("select card_id,quality from srs_reviews where client_id=%s", (client_id,)).fetchone() if client_id else None
        if old:
            if str(old['card_id']) != str(card_id) or old['quality'] != req.quality:
                raise HTTPException(409, "This review ID was already used for a different review")
            return {"duplicate": True}
        now = datetime.now(timezone.utc)
        new, due = srs.review(srs.CardState(float(card["ease"]), card["interval_days"], card["repetitions"], card["lapses"]), req.quality, now)
        c.execute("update srs_cards set ease=%s, interval_days=%s, repetitions=%s, lapses=%s, due_at=%s, last_reviewed_at=%s where id=%s",
                  (new.ease, new.interval_days, new.repetitions, new.lapses, due, now, card_id))
        c.execute("insert into srs_reviews (user_id,card_id,quality,interval_before,interval_after,client_id) values (%s,%s,%s,%s,%s,%s)",
                  (uid, card_id, req.quality, card["interval_days"], new.interval_days, client_id))
        return {"due_at": due, "interval_days": new.interval_days, "weak": srs.is_weak(new)}

@router.post("/vocab/collections/{collection}/enroll")
def enroll(collection: str, uid: str = Depends(current_user)):
    """Create SRS cards for all global terms in a collection the learner doesn't already have."""
    with user_conn(uid) as c:
        r = c.execute("""insert into srs_cards (user_id, term_id) select %s, t.id from vocabulary_terms t
                         where t.collection=%s and (t.owner_id is null or t.owner_id=%s)
                         on conflict (user_id, term_id) do nothing returning id""", (uid, collection, uid)).fetchall()
        return {"enrolled": len(r)}
