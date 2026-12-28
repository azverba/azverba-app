from contextlib import asynccontextmanager
from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from .core.config import get_settings
from .routers import assessments, learning, writing, account, lessons, conversations, speech, insights


@asynccontextmanager
async def lifespan(_app: FastAPI):
    """Refuse to serve traffic against a schema that is behind the code.

    This is the deploy gate: Render runs the start command, the process applies pending migrations
    and only then accepts traffic. A failing migration exits the process, which Render reports as a
    failed deploy, so the previous version keeps serving and the database is left as it was. (Render's
    pre-deploy command would run earlier still, but on the free plan that field is a gated feature.)
    """
    if get_settings().app_env != "test":
        from .db.migrate import apply_on_startup
        apply_on_startup(log=lambda m: print(m, flush=True))
    yield


app = FastAPI(title="QEnglish API", version="0.1.0", lifespan=lifespan,
              description="Shared backend for the Android and Web apps. Auth: Supabase JWT (Bearer).")
app.add_middleware(CORSMiddleware, allow_origins=get_settings().cors_origins.split(","),
                   allow_methods=["*"], allow_headers=["*"])
for r in (assessments.router, learning.router, writing.router, account.router, lessons.router, conversations.router, speech.router, insights.router):
    app.include_router(r)

@app.get("/health", tags=["meta"])
def health():
    """What is up, and which commit is serving it.

    The commit is the point: the live checks run against production, and a push run starts within
    seconds of a push while a deploy takes a minute or more. Without this, a run can pass or fail
    on the build before the one it names, and nobody can tell afterwards which it was.
    """
    s = get_settings()
    return {"status": "ok", "env": s.app_env, "commit": (s.render_git_commit or "").strip() or None}

from .routers.paths import router as paths_router
app.include_router(paths_router)

from .routers.report_patterns import router as report_patterns_router
app.include_router(report_patterns_router)

from .routers.practice import router as practice_router
app.include_router(practice_router)

from .routers.workspace import router as workspace_router
app.include_router(workspace_router)

from .routers.interview import router as interview_router
app.include_router(interview_router)
