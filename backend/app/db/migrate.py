"""Schema migrations that run themselves.

Every deploy has to end with the database matching the code, and a migration that fails has to fail
the deploy instead of letting the app serve traffic against a half-migrated schema. There is no
migration framework here on purpose: one table, one advisory lock, one transaction per file. No new
dependency, no new service, no cost.

How it runs
-----------
* The app's **startup** runs it before the first request is served. A pending migration is applied
  there; a failing one stops the process, uvicorn exits non-zero, Render marks the deploy failed and
  the previous version keeps serving. The schema is left untouched because each file is a
  transaction.
* Render's **pre-deploy command** would be the stronger place for this, because it runs before the
  new instance takes over at all, but on this plan that field is a gated feature (the dashboard shows
  "Gated feature" and the input is disabled). If the service ever moves to a paid instance, set the
  pre-deploy command to `python -m app.db.migrate` and this runner needs no change.
* `python -m app.db.migrate` and `--status` exist for running it by hand, from `backend/`.

What it guarantees
------------------
* **Idempotent.** With nothing pending it does one SELECT and exits 0.
* **Serialised.** A session advisory lock means two instances booting together cannot race; the
  second waits and then finds nothing to do.
* **Atomic per file.** Each file runs inside its own transaction together with its history row, so a
  failure leaves the schema exactly as it was.
* **Honest.** A file that changed after it was applied is an error, not a silent skip.
* **Adopted once.** A database that already has the schema but no history table (this one was built
  by hand) is baselined loudly instead of re-running migrations that already happened.

Rules for a new migration
-------------------------
* Add one file to ``supabase/migrations`` named ``<UTC timestamp>_<name>.sql``; it runs in filename
  order.
* Keep it inside a transaction. A statement that cannot run in one (``CREATE INDEX CONCURRENTLY``)
  must be marked with a first-line comment ``-- migrate:no-transaction``; the runner then applies
  that file on an autocommit connection and still records it.
* Never edit a file after it has been applied. Add a new one.
"""
from __future__ import annotations

import argparse
import hashlib
import sys
import time
from dataclasses import dataclass, field
from pathlib import Path

import psycopg

ROOT = Path(__file__).resolve().parents[3]
MIGRATIONS_DIR = ROOT / "supabase" / "migrations"
SHIM = ROOT / "scripts" / "pg_shim.sql"

# One constant lock id: 'AZVB'. Any process that runs migrations takes it first.
LOCK_ID = 0x415A5642
HISTORY = "schema_migrations"


class MigrationError(RuntimeError):
    """A migration failed, or the history does not match the files."""


@dataclass
class Result:
    applied: list[str] = field(default_factory=list)
    baselined: list[str] = field(default_factory=list)
    skipped: list[str] = field(default_factory=list)

    @property
    def changed(self) -> bool:
        return bool(self.applied or self.baselined)

    def summary(self) -> str:
        return (f"applied {len(self.applied)}, baselined {len(self.baselined)}, "
                f"already applied {len(self.skipped)}")


def files() -> list[Path]:
    """Every migration, in the order it must run."""
    if not MIGRATIONS_DIR.is_dir():
        raise MigrationError(f"migrations directory not found: {MIGRATIONS_DIR}")
    found = sorted(p for p in MIGRATIONS_DIR.glob("*.sql") if p.is_file())
    if not found:
        raise MigrationError(f"no migrations in {MIGRATIONS_DIR}")
    return found


def checksum(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _log(log, message: str) -> None:
    if log is not None:
        log(message)


def _ensure_history(conn) -> None:
    conn.execute(
        f"""create table if not exists public.{HISTORY} (
                version    text primary key,
                checksum   text not null,
                applied_at timestamptz not null default now()
            )"""
    )
    # The app's own connection is a privileged one; keep the table out of reach of API roles.
    conn.execute(f"revoke all on public.{HISTORY} from public")
    for role in ("anon", "authenticated"):
        conn.execute(
            f"""do $$ begin
                    if exists (select from pg_roles where rolname = '{role}') then
                        execute 'revoke all on public.{HISTORY} from {role}';
                    end if;
                end $$"""
        )


def _history(conn) -> dict[str, str]:
    rows = conn.execute(f"select version, checksum from public.{HISTORY}").fetchall()
    return {r[0]: r[1] for r in rows}


def _schema_exists(conn) -> bool:
    """True when this database was built before the history table existed."""
    return conn.execute("select to_regclass('public.profiles') is not null").fetchone()[0]


def _apply_shim_if_plain_postgres(conn, log=None) -> None:
    """A plain Postgres (local, CI) has no auth schema; Supabase always does.

    The shim only ever creates what is missing, but it must never touch a real Supabase project,
    where auth.uid() is the real function. So it runs only when the auth schema is absent.
    """
    has_auth = conn.execute(
        "select exists (select 1 from information_schema.schemata where schema_name = 'auth')"
    ).fetchone()[0]
    if has_auth or not SHIM.is_file():
        return
    _log(log, f"plain postgres: applying {SHIM.name} first")
    conn.execute(SHIM.read_text())


def apply_pending(url: str | None = None, conn=None, log=print) -> Result:
    """Apply every migration that is not in the history table yet. Safe to call on every boot."""
    own = conn is None
    if own:
        from ..core.config import get_settings
        url = url or get_settings().database_url
        conn = psycopg.connect(url, autocommit=False)

    result = Result()
    try:
        # Serialise: two instances booting at once must not both try to migrate.
        conn.execute("select pg_advisory_lock(%s)", (LOCK_ID,))
        conn.commit()
        try:
            _apply_shim_if_plain_postgres(conn, log)
            conn.commit()
            _ensure_history(conn)
            conn.commit()

            applied = _history(conn)
            paths = files()

            # A database built by hand has the schema but no history. Record what is already there
            # instead of re-running it; say so loudly, because it is a one-time adoption.
            if not applied and _schema_exists(conn):
                for path in paths:
                    conn.execute(
                        f"insert into public.{HISTORY} (version, checksum) values (%s, %s)",
                        (path.name, checksum(path)),
                    )
                    result.baselined.append(path.name)
                conn.commit()
                _log(log, f"baselined {len(result.baselined)} migrations already present in this "
                          f"database (no history table existed)")
                return result

            for path in paths:
                digest = checksum(path)
                if path.name in applied:
                    if applied[path.name] != digest:
                        raise MigrationError(
                            f"{path.name} changed after it was applied "
                            f"(recorded {applied[path.name][:12]}, now {digest[:12]}). "
                            f"Add a new migration instead of editing an applied one."
                        )
                    result.skipped.append(path.name)
                    continue

                sql = path.read_text()
                no_tx = sql.lstrip().startswith("-- migrate:no-transaction")
                _log(log, f"applying {path.name}")
                try:
                    if no_tx:
                        conn.commit()
                        conn.autocommit = True
                        conn.execute(sql)
                        conn.execute(
                            f"insert into public.{HISTORY} (version, checksum) values (%s, %s)",
                            (path.name, digest),
                        )
                        conn.autocommit = False
                    else:
                        with conn.transaction():
                            conn.execute(sql)
                            conn.execute(
                                f"insert into public.{HISTORY} (version, checksum) values (%s, %s)",
                                (path.name, digest),
                            )
                except Exception as e:  # noqa: BLE001 - the message is the point
                    raise MigrationError(f"{path.name} failed: {type(e).__name__}: {e}") from e
                result.applied.append(path.name)

            _log(log, f"migrations: {result.summary()}")
            return result
        finally:
            conn.execute("select pg_advisory_unlock(%s)", (LOCK_ID,))
            conn.commit()
    finally:
        if own:
            conn.close()


def apply_on_startup(attempts: int = 3, pause: float = 2.0, log=print) -> Result:
    """Startup gate: retry a flaky connection, but never swallow a migration failure."""
    from ..core.config import get_settings

    settings = get_settings()
    if not getattr(settings, "migrate_on_startup", True):
        _log(log, "migrations on startup are disabled by configuration")
        return Result()

    last = None
    for attempt in range(1, attempts + 1):
        try:
            return apply_pending(url=settings.database_url, log=log)
        except psycopg.OperationalError as e:      # database not reachable yet
            last = e
            _log(log, f"database not reachable ({attempt}/{attempts}): {e}")
            if attempt < attempts:
                time.sleep(pause)
        except MigrationError:
            raise                                  # loud, and the process must not start
    raise MigrationError(f"could not reach the database to check migrations: {last}")


def status(url: str | None = None, conn=None, log=print) -> int:
    """Report what is applied and what is pending. Changes nothing, not even the history table."""
    own = conn is None
    if own:
        from ..core.config import get_settings
        conn = psycopg.connect(url or get_settings().database_url, autocommit=True)
    try:
        has_history = conn.execute(
            "select to_regclass('public.%s') is not null" % HISTORY).fetchone()[0]
        applied = _history(conn) if has_history else {}
        if not has_history:
            _log(log, "no history table: this database has not been adopted by the runner yet")
        pending = []
        for path in files():
            if path.name not in applied:
                pending.append(path.name)
                _log(log, f"PENDING  {path.name}")
            elif applied[path.name] != checksum(path):
                _log(log, f"CHANGED  {path.name} (applied checksum differs)")
                return 2
            else:
                _log(log, f"applied  {path.name}")
        _log(log, f"{len(applied)} applied, {len(pending)} pending")
        return 0
    finally:
        if own:
            conn.close()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Apply pending database migrations.")
    parser.add_argument("--status", action="store_true", help="show applied and pending, change nothing")
    args = parser.parse_args(argv)
    try:
        if args.status:
            return status()
        apply_pending()
        return 0
    except MigrationError as e:
        print(f"MIGRATION FAILED: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
