"""The migration runner: it applies, it adopts, it refuses, and it never half-applies.

These tests use their own scratch database so they never touch the suite's shared one.
"""
import pathlib
from urllib.parse import urlsplit, urlunsplit

import psycopg
import pytest

from .conftest import ADMIN, ROOT
from app.db import migrate


def scratch(name="qenglish_migrations_test"):
    with psycopg.connect(ADMIN, autocommit=True) as c:
        c.execute(f"drop database if exists {name} with (force)")
        c.execute(f"create database {name}")
    parts = urlsplit(ADMIN)
    return urlunsplit(parts._replace(path="/" + name))


def tables(url):
    with psycopg.connect(url, autocommit=True) as c:
        return {r[0] for r in c.execute(
            "select table_name from information_schema.tables where table_schema='public'").fetchall()}


def history(url):
    with psycopg.connect(url, autocommit=True) as c:
        return dict(c.execute("select version, checksum from schema_migrations").fetchall())


def test_a_fresh_database_gets_every_migration_once():
    url = scratch()
    first = migrate.apply_pending(url=url, log=None)
    assert len(first.applied) == len(migrate.files()), first.summary()
    assert "profiles" in tables(url)

    # Running again is a no-op: this is what every boot does.
    second = migrate.apply_pending(url=url, log=None)
    assert second.applied == [] and second.baselined == []
    assert len(second.skipped) == len(migrate.files())
    assert len(history(url)) == len(migrate.files())


def test_a_database_built_by_hand_is_adopted_not_rerun():
    """Production was migrated by hand before this runner existed. It must not re-run those."""
    url = scratch("qenglish_migrations_adopt")
    with psycopg.connect(url, autocommit=True) as c:
        c.execute((ROOT / "scripts/pg_shim.sql").read_text())
        for path in migrate.files():
            c.execute(path.read_text())
    before = tables(url)

    result = migrate.apply_pending(url=url, log=None)
    assert result.applied == [], "an existing schema must never be re-migrated"
    assert len(result.baselined) == len(migrate.files())
    assert tables(url) - {"schema_migrations"} == before, "the schema itself must be untouched"
    assert len(history(url)) == len(migrate.files())


def test_a_broken_migration_fails_loudly_and_leaves_nothing_behind(tmp_path, monkeypatch):
    url = scratch("qenglish_migrations_broken")
    good = tmp_path / "20260101000000_good.sql"
    good.write_text("create table migration_probe (id int primary key);")
    broken = tmp_path / "20260102000000_broken.sql"
    broken.write_text("create table should_not_exist (id int);\nthis is not sql;")
    monkeypatch.setattr(migrate, "MIGRATIONS_DIR", pathlib.Path(tmp_path))

    with pytest.raises(migrate.MigrationError) as e:
        migrate.apply_pending(url=url, log=None)
    assert "20260102000000_broken.sql" in str(e.value), "the failing file has to be named"

    present = tables(url)
    assert "migration_probe" in present, "the file that ran before the failure keeps its effect"
    assert "should_not_exist" not in present, "the broken file must leave nothing behind"
    assert list(history(url)) == ["20260101000000_good.sql"]


def test_an_edited_migration_is_an_error(tmp_path, monkeypatch):
    url = scratch("qenglish_migrations_edited")
    path = tmp_path / "20260101000000_first.sql"
    path.write_text("create table first_table (id int);")
    monkeypatch.setattr(migrate, "MIGRATIONS_DIR", pathlib.Path(tmp_path))
    migrate.apply_pending(url=url, log=None)

    path.write_text("create table first_table (id int, extra text);")   # edited after being applied
    with pytest.raises(migrate.MigrationError) as e:
        migrate.apply_pending(url=url, log=None)
    assert "changed after it was applied" in str(e.value)


def test_status_reports_pending_without_changing_anything(tmp_path, monkeypatch):
    url = scratch("qenglish_migrations_status")
    one = tmp_path / "20260101000000_one.sql"
    one.write_text("create table one_table (id int);")
    monkeypatch.setattr(migrate, "MIGRATIONS_DIR", pathlib.Path(tmp_path))
    migrate.apply_pending(url=url, log=None)

    two = tmp_path / "20260102000000_two.sql"
    two.write_text("create table two_table (id int);")
    assert migrate.status(url=url, log=None) == 0
    assert "two_table" not in tables(url), "--status must not apply anything"
