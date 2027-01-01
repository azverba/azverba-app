"""Provider factory, budget guard, usage logging, JSON parsing/validation."""
import json, re
from datetime import datetime, timedelta, timezone
from .base import (AIBudgetReached, AIError, AINotConfigured, AIProviderRefused, AIResult,
                   AIUnreadable, AITruncated)
from .pricing import prices_for
from .providers import OpenAICompatProvider, AnthropicProvider, MockProvider
from .chain import FallbackProvider
from .free_tier import is_free, refusal
import time
from ..core.config import get_settings

_test_provider = None

def set_test_provider(p):
    """Tests may inject a MockProvider, or a FallbackProvider built from several of them."""
    global _test_provider
    if get_settings().app_env != "test":
        raise RuntimeError("Mock AI providers are only allowed when APP_ENV=test")
    _test_provider = p

def _named_provider(s, name: str):
    """One provider from the chain, or None when it has no key yet.

    A chain can name a provider before its key exists: the entry is skipped rather than failing the
    whole call, so adding a key is a settings change and not a deploy of new code. For groq the key
    falls back to the single-provider AI_API_KEY when that one already points at Groq, which is how
    the service was configured before there was a chain.
    """
    name = (name or "").strip().lower()
    if name == "groq":
        key = s.groq_api_key or (s.ai_api_key if "groq" in (s.ai_base_url or "") else "")
        if not key:
            return None
        # GROQ_MODEL wins when it is set, then the model already configured for the service. Nothing
        # is substituted silently: a chain that names a model gets that model, or it gets an error.
        model = s.groq_model or s.ai_model
        return _checked(s, OpenAICompatProvider(s, name="groq", base_url=s.groq_base_url, api_key=key,
                                                model=model), "groq", model)
    if name == "gemini":
        if not s.gemini_api_key:
            return None
        return _checked(s, OpenAICompatProvider(s, name="gemini", base_url=s.gemini_base_url,
                                                api_key=s.gemini_api_key, model=s.gemini_model),
                        "gemini", s.gemini_model)
    if name == "openrouter":
        if not s.openrouter_api_key:
            return None
        return _checked(s, OpenAICompatProvider(s, name="openrouter", base_url=s.openrouter_base_url,
                                                api_key=s.openrouter_api_key, model=s.openrouter_model),
                        "openrouter", s.openrouter_model)
    if name == "anthropic":
        # Nothing on Anthropic is free, so it is never part of a chain that must not bill.
        if s.ai_free_tier_only:
            raise AINotConfigured("anthropic is a paid provider; it is not allowed while "
                                  "AI_FREE_TIER_ONLY is on")
        if not s.ai_api_key or not s.ai_model:
            return None
        return AnthropicProvider(s)
    raise AINotConfigured(f"Unknown AI provider in AI_PROVIDERS: {name}")

def _checked(s, prov, name: str, model: str):
    """The provider, with the free-tier rule applied and the per-call timeout set on it."""
    if s.ai_free_tier_only and not is_free(name, model):
        raise AINotConfigured(refusal(name, model))
    prov.timeout = s.ai_provider_timeout_seconds
    return prov

def _legacy_checked(s, prov):
    """Apply the free-tier rule to the single-provider path, when its base URL names a provider."""
    if not s.ai_free_tier_only:
        return prov
    url = (getattr(prov, "base_url", "") or "").lower()
    for name, marker in (("groq", "groq"), ("gemini", "generativelanguage"), ("openrouter", "openrouter")):
        if marker in url:
            if not is_free(name, getattr(prov, "model", "")):
                raise AINotConfigured(refusal(name, getattr(prov, "model", "")))
            return prov
    # A base URL this app does not recognise (a local model, an OpenAI-compatible server of his
    # own) cannot be checked against a free-tier list, so it is left to whoever configured it.
    return prov


def build_chain(s=None):
    """The provider a call uses: one, or an ordered chain when AI_PROVIDERS names several."""
    s = s or get_settings()
    names = [n for n in (s.ai_providers or "").replace(";", ",").split(",") if n.strip()]
    if not names:
        # The single-provider configuration is not a way around the free-tier rule: Anthropic is
        # refused outright, and a base URL that names a known provider has its model checked.
        if s.ai_provider == "anthropic":
            if s.ai_free_tier_only:
                raise AINotConfigured("anthropic is a paid provider; it is not allowed while "
                                      "AI_FREE_TIER_ONLY is on")
            return AnthropicProvider(s)
        prov = OpenAICompatProvider(s)
        prov.timeout = s.ai_provider_timeout_seconds
        return _legacy_checked(s, prov)
    built = [p for p in (_named_provider(s, n) for n in names) if p is not None]
    if not built:
        raise AINotConfigured("AI_PROVIDERS names no provider that has a key")
    return built[0] if len(built) == 1 else FallbackProvider(built)

def get_provider():
    s = get_settings()
    if s.ai_provider == "mock":
        if s.app_env != "test" or _test_provider is None:
            raise AINotConfigured("Mock provider is only available in automated tests")
        return _test_provider
    if _test_provider is not None and s.app_env == "test":
        return _test_provider
    return build_chain(s)

def _model_of(prov, s) -> str:
    """The model a usage row should name when the call did not produce a result."""
    return getattr(prov, "model", "") or s.ai_model or getattr(prov, "name", "")

def estimate_cost(r: AIResult) -> float:
    """What this call cost at list price: input and output priced separately, per model."""
    s = get_settings()
    pin, pout = prices_for(r.model or s.ai_model, s.ai_price_in_per_mtok, s.ai_price_out_per_mtok)
    return round(r.input_tokens / 1e6 * pin + r.output_tokens / 1e6 * pout, 6)

_WINDOWS = {"day": "date_trunc('day', now())", "month": "date_trunc('month', now())"}

def spend(conn, uid: str | None = None, window: str = "month") -> float:
    """Money metered in the window: for one learner when uid is given, else the whole project."""
    since = _WINDOWS[window]
    if uid:
        row = conn.execute(f"select coalesce(sum(est_cost_usd),0) as s from ai_usage "
                           f"where user_id=%s and created_at >= {since}", (uid,)).fetchone()
    else:
        row = conn.execute(f"select coalesce(sum(est_cost_usd),0) as s from ai_usage "
                           f"where created_at >= {since}").fetchone()
    return float(row["s"])

def calls(conn, uid: str | None = None, window: str = "day") -> int:
    """Requests recorded in the window, for one learner or for the whole project.

    For a learner only calls that produced an answer count. A request that failed, or came back
    with nothing usable in it, gave the learner nothing, so it must not use up the allowance they
    were promised; it stays in the table with ok=false and still carries what it cost. The project
    totals count every call, because the provider counted it too.
    """
    since = _WINDOWS[window]
    if uid:
        row = conn.execute(f"select count(*) as n from ai_usage where user_id=%s and ok and created_at >= {since}",
                           (uid,)).fetchone()
    else:
        row = conn.execute(f"select count(*) as n from ai_usage where created_at >= {since}").fetchone()
    return int(row["n"])

def month_spend(conn) -> float:
    return spend(conn, None, "month")

def project_totals(conn) -> tuple[float, int, int]:
    """(month USD, day requests, month requests) for the whole project.

    The learner's own connection is scoped by RLS, so it cannot see other learners' rows; the
    project-level cap still has to count them, so the totals come from a SECURITY DEFINER function
    that returns the three aggregates and nothing else. It reads on the connection the request
    already holds: opening a second one made every AI call take two of the pool's ten connections,
    and five concurrent calls could stall the whole service on a checkout timeout.
    """
    row = conn.execute("select month_usd, day_calls, month_calls from ai_project_totals()").fetchone()
    return float(row["month_usd"]), int(row["day_calls"]), int(row["month_calls"])

def _seconds_until_day_rolls() -> int:
    """The request caps count a UTC day (`date_trunc('day', now())` in the database), so the wait
    ends at UTC midnight. A learner told "tomorrow" gets an answer that is actually true."""
    now = datetime.now(timezone.utc)
    nxt = (now + timedelta(days=1)).replace(hour=0, minute=0, second=0, microsecond=0)
    return max(60, int((nxt - now).total_seconds()))


def _seconds_until_month_rolls() -> int:
    now = datetime.now(timezone.utc)
    nxt = (now.replace(day=1) + timedelta(days=32)).replace(day=1, hour=0, minute=0, second=0,
                                                           microsecond=0)
    return max(60, int((nxt - now).total_seconds()))


def check_budget(conn, uid: str) -> None:
    """Refuse the call when a cap is reached. Money first (project, then learner), then requests.

    Each refusal says which cap it was and when it lifts, so the app can tell the learner what to do
    instead of showing one dead "unavailable" for every cause.
    """
    s = get_settings()
    project_money, project_day, project_month = project_totals(conn)
    if s.ai_monthly_budget_usd > 0 and project_money >= s.ai_monthly_budget_usd:
        raise AIBudgetReached(
            f"Monthly AI budget reached for the project (${project_money:.2f} of ${s.ai_monthly_budget_usd:.2f}). "
            "The app keeps working with the scoring done on the phone.",
            code="budget_month", retry_after_seconds=_seconds_until_month_rolls())
    mine = spend(conn, uid, "month")
    if s.ai_user_monthly_budget_usd > 0 and mine >= s.ai_user_monthly_budget_usd:
        raise AIBudgetReached(
            f"Your monthly AI budget is used up (${mine:.2f} of ${s.ai_user_monthly_budget_usd:.2f}). "
            "The app keeps working with the scoring done on the phone.",
            code="budget_month", retry_after_seconds=_seconds_until_month_rolls())
    if s.ai_daily_requests > 0 and project_day >= s.ai_daily_requests:
        raise AIBudgetReached(
            f"The daily AI request budget for the project is used up ({s.ai_daily_requests} requests). "
            "The app keeps working with the scoring done on the phone.",
            code="budget_day", retry_after_seconds=_seconds_until_day_rolls())
    if s.ai_user_daily_requests > 0 and calls(conn, uid, "day") >= s.ai_user_daily_requests:
        raise AIBudgetReached(
            f"Your daily AI request budget is used up ({s.ai_user_daily_requests} requests). "
            "The app keeps working with the scoring done on the phone.",
            code="budget_day", retry_after_seconds=_seconds_until_day_rolls())
    if s.ai_monthly_requests > 0 and project_month >= s.ai_monthly_requests:
        raise AIBudgetReached(
            f"The monthly AI request budget for the project is used up ({s.ai_monthly_requests} requests). "
            "The app keeps working with the scoring done on the phone.")

def parse_json(text: str) -> dict:
    t = text.strip()
    t = re.sub(r"^```(?:json)?|```$", "", t, flags=re.M).strip()
    try:
        return json.loads(t)
    except json.JSONDecodeError:
        m = re.search(r"\{.*\}", t, re.S)
        if m:
            try:
                return json.loads(m.group(0))
            except json.JSONDecodeError:
                pass
        raise AIError("AI returned invalid JSON")


def _child_objects(text: str) -> tuple[list[str], int | None]:
    """Every object written directly inside the reply's outer object, and where an unfinished one starts.

    A reply cut off at the output limit never closes its outer object, so json.loads sees nothing
    at all. The objects inside it that did arrive are still whole, and they are the answers. The
    second value is the start of a child object the reply stopped in the middle of, so the caller can
    try to salvage the part of it that did arrive.
    """
    out, depth, start, unfinished = [], 0, None, None
    in_str, esc = False, False
    for i, ch in enumerate(text):
        if in_str:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == '"':
                in_str = False
            continue
        if ch == '"':
            in_str = True
        elif ch == "{":
            depth += 1
            if depth == 2:
                start = i
        elif ch == "}":
            if depth == 2 and start is not None:
                out.append(text[start:i + 1])
                start = None
            if depth:
                depth -= 1
    if start is not None:
        unfinished = start
    return out, unfinished


def _closed_object(chunk: str) -> dict | None:
    """A cut-off object closed at its last whole member, or None when nothing in it is whole.

    The reply stops mid-sentence, so the object it was writing is not valid JSON and json.loads
    refuses all of it. Everything up to the last comma, closing brace or closing bracket is still
    the model's own writing; closing the brackets it left open turns that into an object. The cut is
    walked backwards so the most complete version wins, and a cut inside a string is skipped: half a
    word is not a correction.
    """
    ends = []
    in_str = esc = False
    for i, ch in enumerate(chunk):
        if in_str:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == '"':
                in_str = False
            continue
        if ch == '"':
            in_str = True
        elif ch in ",}]":
            ends.append(i)
    for i in reversed(ends):
        head = chunk[:i].rstrip().rstrip(",").rstrip()
        if not head:
            continue
        stack, in_str, esc = [], False, False
        for ch in head:
            if in_str:
                if esc:
                    esc = False
                elif ch == "\\":
                    esc = True
                elif ch == '"':
                    in_str = False
                continue
            if ch == '"':
                in_str = True
            elif ch == "{":
                stack.append("}")
            elif ch == "[":
                stack.append("]")
            elif ch in "}]":
                if stack:
                    stack.pop()
        if in_str:
            continue
        try:
            obj = json.loads(head + "".join(reversed(stack)))
        except json.JSONDecodeError:
            continue
        if isinstance(obj, dict):
            return obj
    return None


def parse_json_lenient(text: str) -> dict:
    """Whatever could be read from the reply: the objects that arrived whole, and the summary.

    Used where half an answer is worth more than none, such as a graded interview: the objects
    that arrived whole are kept and the caller marks the rest as not graded. The answer the reply
    was cut off in the middle of is kept too, but only when it carries a finished correction or a
    note: a row holding nothing but its qid says nothing about that answer, and grading it as
    "no errors" would be a mark the model never gave.
    """
    t = re.sub(r"^```(?:json)?|```$", "", text.strip(), flags=re.M).strip()
    try:
        data = json.loads(t)
        if isinstance(data, dict):
            return data
    except json.JSONDecodeError:
        pass
    chunks, unfinished = _child_objects(t)
    rows = []
    for chunk in chunks:
        try:
            row = json.loads(chunk)
        except json.JSONDecodeError:
            continue
        if isinstance(row, dict) and row.get("qid"):
            rows.append(row)
    if unfinished is not None:
        tail = _closed_object(t[unfinished:])
        if (isinstance(tail, dict) and tail.get("qid")
                and (tail.get("fixes") or str(tail.get("note") or "").strip())):
            rows.append(tail)
    summary = ""
    m = re.search(r'"summary"\s*:\s*"((?:[^"\\]|\\.)*)"', t, re.S)
    if m:
        try:
            summary = json.loads('"' + m.group(1) + '"')
        except json.JSONDecodeError:
            summary = ""
    if not rows and not summary:
        raise AIError("AI returned invalid JSON")
    return {"turns": rows, "summary": summary}

def _row(conn, uid: str, feature: str, provider: str, model: str, *, input_tokens: int = 0,
         output_tokens: int = 0, cost: float = 0.0, latency_ms: int | None = None,
         estimated: bool = False, ok: bool = True, error: str | None = None) -> None:
    """Write one usage row.

    The row is written inside the request's own transaction, so a route that turns the failure into
    an HTTP error must do it after the transaction closes (the pattern the other AI routes already
    use), or the row that proves the call happened is rolled back with it.
    """
    conn.execute("insert into ai_usage (user_id, feature, provider, model, input_tokens, output_tokens,"
                 " est_cost_usd, latency_ms, usage_estimated, ok, error)"
                 " values (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
                 (uid, feature, provider, model, input_tokens, output_tokens, cost, latency_ms,
                  estimated, ok, error))


def _provider_could_not_make_json(err: AIError) -> bool:
    """True when the provider itself failed to produce a parseable object.

    Groq's JSON mode answers 400 "Failed to generate JSON" or "Failed to validate JSON" when the
    model, not the request, failed to emit valid JSON. It is intermittent: the same prompt usually
    succeeds on the next try, and a plain-text reply still carries the object, which the lenient
    parser can read. It is not the learner's fault and it is not a broken feature.
    """
    msg = str(err).lower()
    return "failed to generate json" in msg or "failed to validate json" in msg


_REPAIR_NOTE = ("Your previous reply was not valid JSON. Send the same content again as one JSON "
                "object and nothing else: no prose, no code fence, no explanation.")


def _repair_attempt(prov, system: str, user: str, previous: str, max_tokens: int, parser):
    """One last try with the unreadable reply in hand, or None when it is still unreadable.

    The three attempts before this one ask the same question again and hope. This one shows the model
    what it wrote and asks for the JSON only, which is the failure the learner actually hit: three
    replies in a row that answered in prose, and a whole interview graded as nothing.
    """
    try:
        res = prov.complete(system + "\n\n" + _REPAIR_NOTE,
                            user + "\n\nThe reply that could not be read:\n" + previous[:6000],
                            json_mode=True, max_tokens=max_tokens)
    except AIError:
        return None
    try:
        return parser(res.text), res
    except AIError:
        return None


def _remaining_chain(prov, exclude: set):
    """The providers not in `exclude`, as a chain of their own, or None.

    A provider that already failed this call is never asked the same question again: that is the
    failure the chain is meant to move past, and asking it twice spends its allowance for nothing.
    What comes back is still a chain, so the providers left can fall back among themselves instead
    of the call stopping at the first one of them that happens to be rate-limited.
    """
    if not isinstance(prov, FallbackProvider):
        return None
    rest = [p for p in prov.providers if getattr(p, "name", "?") not in exclude]
    if not rest:
        return None
    return rest[0] if len(rest) == 1 else FallbackProvider(rest, on_failure=prov.on_failure)


def run_json(conn, uid: str, feature: str, system: str, user: str, max_tokens: int = 2000,
             parser=None, usable=None, ceiling: int | None = None) -> tuple[dict, AIResult]:
    """Budget check -> provider call -> usage row -> parsed JSON. Raises AIError subclasses on failure.

    `parser` reads the reply; the interview passes the lenient one, because half a grade is worth
    more than none. `usable` decides whether what came back counts as an answer: when it says no,
    the call is recorded as failed with the tokens and cost it did use, so it is visible and still
    metered against the money cap, but it does not use up the learner's own request allowance.

    `ceiling` is the largest allowance the caller is willing to spend on this call. A reply the
    provider cut off at `max_tokens` gets exactly one more try at the ceiling, because asking the
    same question again with the same allowance is the one retry that cannot work: the model is
    stopped at the same place every time. A caller that passes no ceiling gets no escalation, and a
    cut reply it cannot read is reported as cut.
    """
    s = get_settings()
    check_budget(conn, uid)
    prov = get_provider()
    # Two extra tries, and only when the provider failed to make JSON at all: the second still asks
    # for JSON mode, the third drops it and lets the lenient parser read a plain-text object. A single
    # hiccup used to reach the learner as "grading unavailable" on a fifteen-minute interview, and the
    # live check recorded it as a broken feature. Anything else, and a third failure, is reported as
    # before.
    attempt = 0
    last_text = ""
    tried: set = set()
    started = time.monotonic()
    # The allowance this call sends, and the one escalation a cut reply earns. Both live here rather
    # than in the loop so the retry, the repair and the record all name the same number.
    budget = max_tokens
    escalated = False

    def _escalate() -> bool:
        """One bigger allowance after a reply was cut off, or False when there is none left."""
        nonlocal budget, escalated
        if escalated or not ceiling or budget >= ceiling:
            return False
        budget, escalated = ceiling, True
        return True

    def _cut(where: str, record: bool = True) -> AITruncated:
        """Record the cut reply as a failed call, and the error the caller raises for it.

        `record` is False where the caller has already written the row for this attempt with the
        tokens and cost it used: one attempt is one row, or the request caps count it twice.
        """
        if record:
            _row(conn, uid, feature, getattr(prov, "name", "?"), _model_of(prov, s), ok=False,
                 error=f"truncated: the reply was cut off at the {budget}-token output limit {where}")
        return AITruncated(
            f"The AI's reply was cut off at the {budget}-token output limit {where}, so there was "
            "nothing to read.", code="truncated")
    # Every provider that fails an attempt is written to the usage table as it fails, not only the
    # one that ends the call: a chain that burns three allowances must be visible to the money and
    # request caps, which is where the learner's own allowance and the project's are counted.
    if isinstance(prov, FallbackProvider):
        prov.on_failure = lambda name, model, err: _row(
            conn, uid, feature, name, model or name, ok=False, error=str(err)[:500])
        # The ceiling is handed to the chain as well, so it is checked before each provider is
        # called and not only between one attempt and the next: a chain of three with a slow
        # provider in the middle must stop inside the chain, not after it.
        prov.deadline = started + s.ai_call_timeout_seconds
    while True:
        attempt += 1
        # The chain multiplies attempts, so one call gets a ceiling of its own. Without it a request
        # could sit through every provider's timeout, every retry and every repair.
        if time.monotonic() - started > s.ai_call_timeout_seconds:
            _row(conn, uid, feature, getattr(prov, "name", "?"), _model_of(prov, s), ok=False,
                 error="the call ran past its time ceiling")
            raise AIError(
                f"The AI call ran past its {s.ai_call_timeout_seconds}s ceiling with no answer.",
                code="timeout", retryable=False)
        try:
            res = prov.complete(system, user, json_mode=attempt < 3, max_tokens=budget)
        except AIError as e:
            if getattr(e, "truncated", False):
                # An empty reply from a model that spent the whole allowance thinking is the same
                # failure as a reply cut mid-object, and it is answered the same way: one longer try.
                if _escalate():
                    continue
                raise _cut("before it wrote anything") from e
            if attempt < 3 and _provider_could_not_make_json(e):
                continue
            _row(conn, uid, feature, prov.name, _model_of(prov, s), ok=False, error=str(e)[:500])
            if _provider_could_not_make_json(e):
                # The provider refused to produce JSON at all: there is no reply to salvage, and the
                # learner is told the service refused rather than that the app is broken.
                raise AIProviderRefused(str(e), code="provider") from e
            raise
        last_text = res.text
        try:
            data = (parser or parse_json)(res.text)
        except AIError as e:
            if res.truncated:
                # Nothing readable came out of a reply the provider cut off. Another try at the same
                # allowance would stop in the same place, and a repair would spend a whole request
                # re-reading a fragment: one longer try, then the truth that it was cut.
                if _escalate():
                    continue
                raise _cut("before anything in it could be read") from e
            if attempt < 3:
                continue
            # The repair goes to the providers that have not already failed this call, never back
            # to the one that just answered badly and never to one that was rate-limited a moment
            # ago: restarting the chain from the top spent the same allowance twice for the same
            # question.
            tried.add(getattr(res, "provider", ""))
            # A single provider gets the repair on itself, as it always did. A chain gets it on the
            # providers that have not failed yet, and gets none at all when there are none left.
            repair_chain = (_remaining_chain(prov, tried) if isinstance(prov, FallbackProvider)
                            else prov)
            repaired = (None if repair_chain is None else
                        _repair_attempt(repair_chain, system, user, last_text, budget,
                                        parser or parse_json))
            if repaired is not None:
                data, res = repaired
            else:
                # A reply that cannot be read is a malformed answer too, so the next provider gets
                # one try at the same question before the learner is told it could not be read. One
                # more provider is tried at most once this way, so a chain cannot loop.
                tried.add(getattr(res, "provider", ""))
                nxt = _remaining_chain(prov, tried)
                if nxt is not None:
                    prov, attempt = nxt, 0
                    continue
                _row(conn, uid, feature, prov.name, _model_of(prov, s), ok=False,
                     error="unreadable: three replies and a repair, none of them an answer")
                raise AIUnreadable(
                    "The AI answered three times and a repair, and none of the replies could be read "
                    "as an answer.", code="unreadable") from e
        if usable is not None and not usable(data):
            _row(conn, uid, feature, res.provider, res.model, ok=False,
                 error="the reply had nothing usable in it", input_tokens=res.input_tokens,
                 output_tokens=res.output_tokens, cost=estimate_cost(res),
                 latency_ms=res.latency_ms, estimated=res.estimated)
            if res.truncated:
                if _escalate():
                    continue
                raise _cut("before it carried an answer", record=False)
            # Nothing usable in the answer is a malformed answer too: the next provider may still
            # have one, and a made-up score is the one thing that must never reach the learner.
            tried.add(getattr(res, "provider", ""))
            nxt = _remaining_chain(prov, tried)
            if nxt is not None:
                prov, attempt = nxt, 0
                continue
            raise AIError("AI returned nothing usable", code="unreadable")
        break
    _row(conn, uid, feature, res.provider, res.model, input_tokens=res.input_tokens,
         output_tokens=res.output_tokens, cost=estimate_cost(res), latency_ms=res.latency_ms,
         estimated=res.estimated,
         # A grade read out of a cut reply is still a grade, and the row says so: the answers the
         # model did not reach come back marked not graded, and this is where that shows in the log.
         error=(f"truncated at {budget} tokens: the reply was cut, and what it carried was kept"
                if res.truncated else None))
    return data, res
