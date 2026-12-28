"""CEFR <-> numeric ability scale shared by all engines.

Ability (theta) is a Rasch-style logit scale. Each CEFR level has a centre; boundaries sit midway.
This is an internal estimate, NOT an official CEFR certification.
"""
LEVELS = ["A1", "A2", "B1", "B2", "C1", "C2"]
CENTRE = {"A1": -2.5, "A2": -1.5, "B1": -0.5, "B2": 0.5, "C1": 1.5, "C2": 2.5}
THETA_MIN, THETA_MAX = -4.0, 4.0

def b_for(level: str) -> float:
    return CENTRE[level]

def level_for(theta: float) -> str:
    # boundaries at -2, -1, 0, 1, 2
    idx = sum(theta >= edge for edge in (-2.0, -1.0, 0.0, 1.0, 2.0))
    return LEVELS[idx]

def score_for(theta: float) -> float:
    """0-100 display score."""
    return round(max(0.0, min(100.0, (theta + 3.0) / 6.0 * 100.0)), 1)

def theta_for_score(score: float) -> float:
    return score / 100.0 * 6.0 - 3.0
