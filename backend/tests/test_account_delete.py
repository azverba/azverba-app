"""Deleting an account needs the password again, not just an open session.

The endpoint removes the auth row with the admin connection, so the check that guards it is the
whole safety story: typed confirmation, then the account's own password, then the delete.
"""
from .conftest import db, make_user
from app.routers import account as account_router
from app.core.config import get_settings


def account_exists(uid: str) -> bool:
    with db() as c:
        return c.execute("select count(*) n from auth.users where id=%s", (uid,)).fetchone()["n"] == 1


def test_the_typed_confirmation_alone_does_not_delete(client):
    uid, h = make_user()
    r = client.request("DELETE", "/me", json={"confirm": "DELETE MY ACCOUNT"}, headers=h)
    assert r.status_code == 422
    assert "password" in r.json()["detail"].lower()
    assert account_exists(uid), "nothing may be deleted without the password"


def test_a_wrong_confirmation_is_refused_before_any_check(client):
    uid, h = make_user()
    r = client.request("DELETE", "/me", json={"confirm": "yes", "password": "whatever"}, headers=h)
    assert r.status_code == 422
    assert account_exists(uid)


def test_without_password_verification_configured_nothing_is_deleted(client):
    uid, h = make_user()
    s = get_settings()
    assert not s.supabase_url and not s.supabase_anon_key, "the test environment has no Supabase"
    r = client.request("DELETE", "/me", json={"confirm": "DELETE MY ACCOUNT", "password": "anything"}, headers=h)
    assert r.status_code == 503
    assert "not deleted" in r.json()["detail"].lower()
    assert account_exists(uid)


def test_a_wrong_password_does_not_delete(client, monkeypatch):
    uid, h = make_user()
    monkeypatch.setattr(account_router, "password_is_right", lambda email, password: False)
    r = client.request("DELETE", "/me", json={"confirm": "DELETE MY ACCOUNT", "password": "wrong"}, headers=h)
    assert r.status_code == 403
    assert "not right" in r.json()["detail"].lower()
    assert account_exists(uid)


def test_the_right_password_deletes_the_account_and_its_data(client, monkeypatch):
    uid, h = make_user()
    client.get("/me/profile", headers=h)
    monkeypatch.setattr(account_router, "password_is_right", lambda email, password: password == "the-real-one")
    r = client.request("DELETE", "/me", json={"confirm": "DELETE MY ACCOUNT", "password": "the-real-one"}, headers=h)
    assert r.status_code == 200 and r.json()["deleted"] is True
    assert not account_exists(uid)
    with db() as c:
        assert c.execute("select count(*) n from profiles where user_id=%s", (uid,)).fetchone()["n"] == 0
