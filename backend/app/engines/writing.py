"""Guards around AI writing output. The AI may be wrong; these checks are deterministic."""
import re

_NUM = re.compile(r"\d+(?:[.,]\d+)*(?:\s?%)?")
_CODE = re.compile(r"\b[A-Z0-9]{2,}(?:[-_/][A-Z0-9]+)+\b")      # part/lot codes like HV-5500-A

def facts(text: str) -> set[str]:
    """Numbers, percentages, dates (as digit groups) and code-like identifiers found in the text."""
    nums = {m.group(0).replace(" ", "").replace(",", ".") for m in _NUM.finditer(text)}
    return nums | set(_CODE.findall(text))

def missing_facts(original: str, rewritten: str) -> list[str]:
    """Facts present in the original but absent from the rewrite."""
    return sorted(facts(original) - facts(rewritten))

def validate_feedback(data: dict) -> dict:
    """Coerce/validate AI JSON into the stored shape; raise ValueError if unusable."""
    if not isinstance(data, dict) or not data.get("corrected_text") or not data.get("professional_text"):
        raise ValueError("AI feedback missing corrected_text/professional_text")
    scores = data.get("scores") or {}
    clean_scores = {}
    for k in ("grammar", "vocabulary", "terminology", "tone", "clarity", "structure"):
        v = scores.get(k)
        if isinstance(v, (int, float)):
            clean_scores[k] = max(0, min(100, float(v)))
    if not clean_scores:
        raise ValueError("AI feedback missing scores")
    errors = []
    for e in data.get("errors") or []:
        if isinstance(e, dict) and e.get("original") and e.get("corrected"):
            sev = e.get("severity") if e.get("severity") in (1, 2, 3) else 2
            errors.append({**e, "severity": sev, "category": str(e.get("category") or e.get("type") or "other")})
    return {"errors": errors, "scores": clean_scores, "corrected_text": data["corrected_text"],
            "professional_text": data["professional_text"], "explanations": data.get("explanations") or [],
            "questions": data.get("questions_for_author") or [], "followup_exercise": data.get("followup_exercise")}
