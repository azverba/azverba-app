"""All learner queries run as the `authenticated` role with the caller's uid in the JWT claim setting,
so Postgres RLS is enforced even if an API handler forgets a WHERE user_id filter (defence in depth)."""
from contextlib import contextmanager
from psycopg_pool import ConnectionPool
from psycopg.rows import dict_row
from ..core.config import get_settings

_pool: ConnectionPool | None = None

def pool() -> ConnectionPool:
    global _pool
    if _pool is None:
        _pool = ConnectionPool(get_settings().database_url, min_size=1, max_size=10,
                               kwargs={"row_factory": dict_row}, open=True)
    return _pool

def reset_pool():
    global _pool
    if _pool is not None:
        _pool.close(); _pool = None

@contextmanager
def user_conn(uid: str):
    with pool().connection() as conn:
        with conn.transaction():
            conn.execute("set local role authenticated")
            conn.execute("select set_config('request.jwt.claim.sub', %s, true)", (uid,))
            yield conn

@contextmanager
def service_conn():
    """Bypasses RLS. Only for global-content writes (seeding) and admin tasks; never for learner requests."""
    with pool().connection() as conn:
        with conn.transaction():
            yield conn
