import time
from collections import defaultdict, deque
from fastapi import HTTPException
from .config import get_settings

_hits: dict[str, deque] = defaultdict(deque)

def check(uid: str, bucket: str = "ai"):
    """Sliding-window limit per user (single-instance; swap for Redis if scaled out)."""
    limit, now, q = get_settings().ai_rate_limit_per_min, time.time(), _hits[f"{bucket}:{uid}"]
    while q and now - q[0] > 60:
        q.popleft()
    if len(q) >= limit:
        raise HTTPException(429, "Too many AI requests; wait a minute")
    q.append(now)
