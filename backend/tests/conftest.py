import os, uuid, subprocess, time, pathlib
import jwt, psycopg, pytest
from fastapi.testclient import TestClient

ROOT = pathlib.Path(__file__).resolve().parents[2]
DB = "qenglish_api_test"
ADMIN = os.environ.get("QE_TEST_DB_ADMIN", "postgresql://postgres:postgres@localhost:5432/postgres")
URL = os.environ.get("QE_TEST_DB_URL", f"postgresql://postgres:postgres@localhost:5432/{DB}")
SECRET = "test-secret-test-secret-test-secret-123"

# The suite shares one database, so the metered caps are set wide here; the cap tests set their
# own limits per test.
os.environ.update(APP_ENV="test", DATABASE_URL=URL, SUPABASE_JWT_SECRET=SECRET, AI_PROVIDER="openai_compat",
                  AI_MODEL="test-model", AI_PRICE_IN_PER_MTOK="1", AI_PRICE_OUT_PER_MTOK="2", AI_MONTHLY_BUDGET_USD="5",
                  AI_USER_MONTHLY_BUDGET_USD="1000", AI_DAILY_REQUESTS="100000", AI_USER_DAILY_REQUESTS="100000",
                  AI_MONTHLY_REQUESTS="1000000",
                  # The writing gate ships off (the build on his phone has no writing screen), so
                  # the suite turns it on here and the one deploy-safety test turns it off again.
                  LESSON_WRITING_GATE="1")

@pytest.fixture(scope="session", autouse=True)
def database():
    with psycopg.connect(ADMIN, autocommit=True) as c:
        c.execute(f"drop database if exists {DB} with (force)")
        c.execute(f"create database {DB}")
    with psycopg.connect(URL, autocommit=True) as c:
        for f in [ROOT / "scripts/pg_shim.sql", *sorted((ROOT / "supabase/migrations").glob("*.sql"))]:
            c.execute(f.read_text())
    subprocess.run(["python", str(ROOT / "scripts/seed.py")], check=True, env=os.environ)
    yield

@pytest.fixture(scope="session")
def client(database):
    from app.main import app
    from app.db.pool import reset_pool
    reset_pool()
    with TestClient(app) as c:
        yield c

def make_user():
    uid = str(uuid.uuid4())
    with psycopg.connect(URL, autocommit=True) as c:
        c.execute("insert into auth.users (id,email) values (%s,%s)", (uid, f"{uid[:8]}@t.com"))
    tok = jwt.encode({"sub": uid, "aud": "authenticated", "exp": int(time.time()) + 3600}, SECRET, algorithm="HS256")
    return uid, {"Authorization": f"Bearer {tok}"}

@pytest.fixture
def user():
    return make_user()

@pytest.fixture
def user2():
    return make_user()

def db():
    return psycopg.connect(URL, autocommit=True, row_factory=psycopg.rows.dict_row)
