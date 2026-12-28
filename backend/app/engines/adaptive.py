"""Adaptive difficulty + teaching-method switching. Progress never rises from completion alone."""
METHODS = ["explanation", "worked_example", "guided_practice", "arabic_analogy", "error_hunt"]

def next_difficulty_shift(recent_scores: list[float]) -> float:
    """Return shift in theta units for the next exercises, using last <=5 graded results (0..1)."""
    last = recent_scores[-5:]
    if len(last) < 3:
        return 0.0
    acc = sum(last) / len(last)
    return 0.5 if acc >= 0.85 else -0.5 if acc <= 0.5 else 0.0

def teaching_method(failed_attempts: int) -> str:
    """Repeated failure on a topic => teach differently rather than repeat the same format."""
    return METHODS[min(failed_attempts, len(METHODS) - 1)] if failed_attempts else METHODS[0]

def may_raise_level(assessed_theta: float, current_theta: float, confidence: float) -> bool:
    """Level changes require a graded reassessment with adequate confidence, never lesson completion."""
    return assessed_theta > current_theta + 0.3 and confidence >= 0.6
