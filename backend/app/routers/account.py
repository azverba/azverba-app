from datetime import date
import httpx
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from ..core.auth import current_user
from ..core import ratelimit
from ..core.config import get_settings
from ..db.pool import user_conn, service_conn

router = APIRouter(tags=["account"])
EXPORT_TABLES = ["profiles", "assessments", "assessment_answers", "skill_estimates", "learning_plans", "learning_milestones",
                 "plan_activities", "learning_sessions", "quiz_results", "mistakes", "srs_cards", "srs_reviews",
                 "writing_submissions", "writing_feedback", "conversations", "conversation_messages",
                 "conversation_assessments", "progress_snapshots", "ai_usage", "learning_workspace"]

class ProfileUpdate(BaseModel):
    display_name: str | None = Field(default=None, max_length=80)
    ui_language: str | None = Field(default=None, pattern="^(en|ar)$")
    explanation_mode: str | None = Field(default=None, pattern="^(arabic_first|mixed|english_first)$")
    daily_target_minutes: int | None = Field(default=None, ge=10, le=240)
    theme: str | None = Field(default=None, pattern="^(light|dark|system)$")
    reminder_time: str | None = None

@router.get("/me/profile")
def get_profile(uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        p = c.execute("select * from profiles where user_id=%s", (uid,)).fetchone()
        if not p:
            p = c.execute("insert into profiles (user_id) values (%s) returning *", (uid,)).fetchone()
        return p

@router.put("/me/profile")
def update_profile(req: ProfileUpdate, uid: str = Depends(current_user)):
    fields = req.model_dump(exclude_none=True)
    with user_conn(uid) as c:
        c.execute("insert into profiles (user_id) values (%s) on conflict do nothing", (uid,))
        if fields:
            sets = ", ".join(f"{k}=%s" for k in fields)
            c.execute(f"update profiles set {sets} where user_id=%s", (*fields.values(), uid))
        return c.execute("select * from profiles where user_id=%s", (uid,)).fetchone()

@router.get("/me/export")
def export(uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        data={t: c.execute(f"select * from {t}").fetchall() for t in EXPORT_TABLES}
        data["vocabulary_terms"]=c.execute("select * from vocabulary_terms where owner_id=%s",(uid,)).fetchall()
        return data

class DeleteReq(BaseModel):
    confirm: str
    password: str = Field(default="", max_length=200)


def email_of(uid: str) -> str:
    """The caller's own email, read with the admin connection only to check the password."""
    with service_conn() as c:
        row = c.execute("select email from auth.users where id=%s", (uid,)).fetchone()
    return (row or {}).get("email") or ""


def password_is_right(email: str, password: str) -> bool:
    """Ask Supabase to sign in with that password. True only for this account's own password.

    This is the same check the app's sign-in screen makes, made again at the moment of deletion,
    so a session left open on a table cannot delete an account. When the project is not configured
    for it, the deletion is refused rather than allowed without the check.
    """
    s = get_settings()
    if not s.supabase_url or not s.supabase_anon_key:
        raise HTTPException(503, "Password confirmation is not configured on the server, so the account was not deleted.")
    try:
        r = httpx.post(f"{s.supabase_url.rstrip('/')}/auth/v1/token?grant_type=password",
                       headers={"apikey": s.supabase_anon_key, "Content-Type": "application/json"},
                       json={"email": email, "password": password}, timeout=20)
    except httpx.HTTPError:
        raise HTTPException(503, "Could not reach the sign-in service, so the account was not deleted. Try again.")
    if r.status_code in (400, 401, 403):
        return False
    if r.status_code == 429:
        raise HTTPException(429, "Too many attempts. Wait a minute and try again; the account was not deleted.")
    if r.status_code != 200:
        raise HTTPException(503, "Could not confirm the password, so the account was not deleted. Try again.")
    return True


@router.delete("/me")
def delete_account(req: DeleteReq, uid: str = Depends(current_user)):
    """Delete the account: typed confirmation, then the password again, then the delete.

    The delete itself needs the admin connection because it removes the auth row that everything
    cascades from, but it is only reached after the password check, and the check is against the
    caller's own account, so a stale session cannot do it.
    """
    if req.confirm != "DELETE MY ACCOUNT":
        raise HTTPException(422, 'Type "DELETE MY ACCOUNT" to confirm')
    if not req.password:
        raise HTTPException(422, "Enter your password to delete your account. Nothing was deleted.")
    ratelimit.check(uid, "delete")
    email = email_of(uid)
    if not email:
        raise HTTPException(404, "Account not found. Nothing was deleted.")
    if not password_is_right(email, req.password):
        raise HTTPException(403, "That password is not right. Nothing was deleted.")
    with service_conn() as c:                  # cascades to every learner-owned table
        c.execute("delete from auth.users where id=%s", (uid,))
    return {"deleted": True}

@router.get("/ai/usage")
def ai_usage(uid: str = Depends(current_user)):
    from ..core.config import get_settings
    s = get_settings()
    with user_conn(uid) as c:
        m = c.execute("""select count(*) as calls, coalesce(sum(est_cost_usd),0) as cost, coalesce(sum(input_tokens),0) as tin,
                         coalesce(sum(output_tokens),0) as tout,
                         count(*) filter (where usage_estimated) as estimated_calls
                         from ai_usage where created_at >= date_trunc('month', now())""").fetchone()
        by = c.execute("select feature, count(*) as calls, sum(est_cost_usd) as cost from ai_usage where created_at >= date_trunc('month', now()) group by feature").fetchall()
        return {"month": m, "by_feature": by, "budget_usd": s.ai_monthly_budget_usd,
                "caps": {"project_month_usd": s.ai_monthly_budget_usd,
                         "user_month_usd": s.ai_user_monthly_budget_usd,
                         "project_day_requests": s.ai_daily_requests,
                         "user_day_requests": s.ai_user_daily_requests,
                         "project_month_requests": s.ai_monthly_requests},
                # The chain as configured, in the order a call walks it. The usage rows name the
                # provider that actually answered each call; this says what was available.
                "provider": s.ai_provider, "model": s.ai_model or None,
                "providers": [n.strip() for n in (s.ai_providers or "").split(",") if n.strip()]}
