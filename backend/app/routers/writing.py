from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from psycopg.types.json import Jsonb
from ..core.auth import current_user
from ..core import ratelimit
from ..db.pool import user_conn
from ..ai import service as ai, prompts
from ..ai.base import AIError, AINotConfigured
from ..engines import writing as W

router = APIRouter(prefix="/writing", tags=["writing"])
DOC_TYPES = "quality_report|iqc_report|rma_report|ncr|8d|capa|supplier_email|followup_email|meeting_minutes|problem_statement|presentation"

class EvalReq(BaseModel):
    doc_type: str = Field(pattern=f"^({DOC_TYPES})$")
    mode: str = Field(default="editor", pattern="^(teacher|editor)$")
    text: str = Field(min_length=10, max_length=8000)
    context: dict = {}
    client_id: str | None = None

@router.post("/evaluate")
def evaluate(req: EvalReq, uid: str = Depends(current_user)):
    ratelimit.check(uid)
    err = None
    with user_conn(uid) as c:
        if req.client_id:
            ex = c.execute("select id from writing_submissions where client_id=%s", (req.client_id,)).fetchone()
            if ex:
                return get_one(str(ex["id"]), uid)
        mode = c.execute("select explanation_mode from profiles where user_id=%s", (uid,)).fetchone()["explanation_mode"]
        try:
            data, res = ai.run_json(c, uid, "writing_eval", prompts.WRITING_SYSTEM,
                                    prompts.writing_user(req.doc_type, req.mode, req.text, req.context, mode), max_tokens=3000)
            fb = W.validate_feedback(data)
        except (AIError, ValueError) as e:
            err = str(e)
        if err is None:
            sub = c.execute("insert into writing_submissions (user_id,doc_type,mode,original_text,context,client_id) values (%s,%s,%s,%s,%s,%s) returning id",
                            (uid, req.doc_type, req.mode, req.text, Jsonb(req.context), req.client_id)).fetchone()
            lost = sorted(set(W.missing_facts(req.text, fb["corrected_text"])) | set(W.missing_facts(req.text, fb["professional_text"])))
            c.execute("""insert into writing_feedback (submission_id,user_id,prompt_version,provider,model,errors,scores,corrected_text,
                         professional_text,explanations,facts_preserved,followup_exercise) values (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)""",
                      (sub["id"], uid, prompts.PROMPT_VERSION, res.provider, res.model, Jsonb(fb["errors"]), Jsonb(fb["scores"]),
                       fb["corrected_text"], fb["professional_text"], Jsonb(fb["explanations"]), not lost, Jsonb(fb["followup_exercise"])))
            for e in fb["errors"]:                                   # recurring mistakes feed the learner profile
                c.execute("insert into mistakes (user_id,source,source_id,skill,category,severity,original,corrected,explanation) values (%s,'writing',%s,%s,%s,%s,%s,%s,%s)",
                          (uid, sub["id"], "quality_terminology" if e.get("type") == "terminology" else "writing" if e.get("type") in ("tone", "structure") else e.get("type") if e.get("type") in ("grammar", "vocabulary") else "writing",
                          e["category"], e["severity"], e["original"], e["corrected"], Jsonb({"en": e.get("rule_en"), "ar": e.get("explanation_ar")})))
            out = get_one(str(sub["id"]), uid, c)
            out["facts_warning"] = ({"message": "These numbers/codes from your original are missing in the rewrite. Verify before using.", "missing": lost} if lost else None)
            out["questions_for_author"] = fb["questions"]
            return out
    status = 503 if "budget" not in (err or "") else 429
    raise HTTPException(status, f"Writing evaluation unavailable: {err}")

def get_one(sid: str, uid: str, conn=None):
    def q(c):
        s = c.execute("select * from writing_submissions where id=%s", (sid,)).fetchone()
        if not s:
            raise HTTPException(404, "Submission not found")
        f = c.execute("select * from writing_feedback where submission_id=%s order by created_at desc limit 1", (sid,)).fetchone()
        return {"submission": s, "feedback": f}
    if conn:
        return q(conn)
    with user_conn(uid) as c:
        return q(c)

@router.get("/submissions")
def list_submissions(uid: str = Depends(current_user)):
    with user_conn(uid) as c:
        return c.execute("select id,doc_type,mode,created_at,left(original_text,120) as preview from writing_submissions order by created_at desc limit 100").fetchall()

@router.get("/submissions/{sid}")
def one(sid: str, uid: str = Depends(current_user)):
    return get_one(sid, uid)

@router.get('/tools/library')
def tools_library(uid: str = Depends(current_user)):
    from ..writing_library import TEMPLATES, EXAMPLES, CHECKLIST, PROFESSIONAL_LIBRARY
    return {'professional_library':PROFESSIONAL_LIBRARY,'templates': TEMPLATES, 'examples': EXAMPLES, 'checklist': CHECKLIST,
            'note': 'Static learning tools. No AI request or technical approval.'}
