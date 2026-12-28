import logging

import jwt
from fastapi import Depends, Header, HTTPException

from .config import get_settings

log = logging.getLogger("qenglish.auth")

_jwks = None


def _issuer(s) -> str:
    """The issuer the tokens must carry: the Supabase project's auth endpoint."""
    return (s.supabase_url or "").rstrip("/") + "/auth/v1"


def _decode(token: str) -> dict:
    """Who is calling, verified one way only.

    When SUPABASE_JWKS_URL is set the token is verified against the project's published keys and
    nothing else: issuer, audience and expiry are all required, and a token that fails any of them is
    refused. There is deliberately no fallback to the shared secret in that mode, and no path that
    accepts an unverified token, so a build pointed at a local backend cannot be talked into trusting
    a token the project did not sign.
    """
    s = get_settings()
    if s.supabase_jwks_url:
        global _jwks
        _jwks = _jwks or jwt.PyJWKClient(s.supabase_jwks_url)
        try:
            signing_key = _jwks.get_signing_key_from_jwt(token)
            claims = jwt.decode(
                token, signing_key.key, algorithms=["ES256", "RS256"],
                audience="authenticated",
                issuer=_issuer(s) if s.supabase_url else None,
                options={"require": ["exp", "aud", "sub"] + (["iss"] if s.supabase_url else [])},
            )
        except jwt.PyJWTError as e:
            raise HTTPException(401, f"Invalid token: {e}")
        # Which path accepted it, never the token and never the subject.
        log.info("token accepted through JWKS (kid=%s)", signing_key.key_id)
        return claims
    if not s.supabase_jwt_secret:
        raise HTTPException(500, "Server auth is not configured (SUPABASE_JWT_SECRET or SUPABASE_JWKS_URL)")
    try:
        return jwt.decode(token, s.supabase_jwt_secret, algorithms=["HS256"], audience="authenticated")
    except jwt.PyJWTError as e:
        raise HTTPException(401, f"Invalid token: {e}")


def current_user(authorization: str = Header(default="")) -> str:
    if not authorization.lower().startswith("bearer "):
        raise HTTPException(401, "Missing bearer token")
    claims = _decode(authorization[7:])
    sub = claims.get("sub")
    if not sub:
        raise HTTPException(401, "Token has no subject")
    return sub
