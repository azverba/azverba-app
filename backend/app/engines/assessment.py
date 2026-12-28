"""Adaptive diagnostic engine.

- Rasch (1PL) model per skill; ability estimated by MAP over a grid with a weak N(0, 1.5) prior.
- Next item = unanswered item whose difficulty is closest to current estimate (max information).
- Stops per skill when standard error is low enough (after a minimum number of items) or at a cap.
- AI-graded productive items give fractional scores and carry a lower weight than auto-graded items,
  because rubric grading is noisier than an answer key.
- Starting level is deliberately NOT assumed: theta starts at 0 (B1/B2 boundary) with high uncertainty.
"""
from __future__ import annotations
import math
from dataclasses import dataclass, field
from collections import defaultdict
from .cefr import b_for, level_for, score_for, THETA_MIN, THETA_MAX

ENGINE_VERSION = "assess-1.0"
MIN_ITEMS, MAX_ITEMS, SE_STOP = 5, 10, 0.55
PRIOR_SD = 1.5
GRID = [THETA_MIN + i * 0.05 for i in range(int((THETA_MAX - THETA_MIN) / 0.05) + 1)]

@dataclass
class Item:
    id: str
    skill: str
    cefr: str
    tags: list[str] = field(default_factory=list)
    difficulty: float | None = None
    auto_graded: bool = True

    @property
    def b(self) -> float:
        return self.difficulty if self.difficulty is not None else b_for(self.cefr)

@dataclass
class Answer:
    item: Item
    score: float          # fraction 0..1
    max_score: float = 1.0

    @property
    def frac(self) -> float:
        return max(0.0, min(1.0, self.score / self.max_score))

    @property
    def weight(self) -> float:
        return 1.0 if self.item.auto_graded else 0.7

def _p(theta: float, b: float) -> float:
    return 1.0 / (1.0 + math.exp(-(theta - b)))

def estimate(answers: list[Answer]) -> tuple[float, float]:
    """Return (theta, standard_error)."""
    if not answers:
        return 0.0, PRIOR_SD
    best, best_ll = 0.0, -1e18
    for t in GRID:
        ll = -0.5 * (t / PRIOR_SD) ** 2
        for a in answers:
            p = min(max(_p(t, a.item.b), 1e-9), 1 - 1e-9)
            ll += a.weight * (a.frac * math.log(p) + (1 - a.frac) * math.log(1 - p))
        if ll > best_ll:
            best, best_ll = t, ll
    info = sum(a.weight * _p(best, a.item.b) * (1 - _p(best, a.item.b)) for a in answers) + 1 / PRIOR_SD ** 2
    return best, 1 / math.sqrt(info)

def confidence(se: float, n: int) -> float:
    c = max(0.0, 1.0 - se / PRIOR_SD)
    if n < MIN_ITEMS:
        c *= n / MIN_ITEMS            # few items can never yield high confidence
    return round(min(c, 0.95), 2)

def should_stop(answers: list[Answer]) -> bool:
    n = len(answers)
    if n >= MAX_ITEMS:
        return True
    if n < MIN_ITEMS:
        return False
    return estimate(answers)[1] <= SE_STOP

def next_item(skill: str, bank: list[Item], answers: list[Answer]) -> Item | None:
    """Pick the most informative unanswered item; spread across tags to broaden evidence."""
    done = {a.item.id for a in answers}
    seen_tags = defaultdict(int)
    for a in answers:
        for t in a.item.tags:
            seen_tags[t] += 1
    theta, _ = estimate(answers)
    pool = [i for i in bank if i.skill == skill and i.id not in done]
    if not pool:
        return None
    return min(pool, key=lambda i: (round(abs(i.b - theta), 2), sum(seen_tags[t] for t in i.tags), i.id))

@dataclass
class SkillResult:
    skill: str
    theta: float
    cefr: str
    score: float
    confidence: float
    n_items: int
    evidence: list[dict]
    weaknesses: list[dict]

def analyse_skill(skill: str, answers: list[Answer]) -> SkillResult:
    theta, se = estimate(answers)
    evidence = [{"item": a.item.id, "cefr": a.item.cefr, "tags": a.item.tags,
                 "score": round(a.frac, 2), "auto_graded": a.item.auto_graded} for a in answers]
    # Weakness = tag where learner scored < 60% on at least one item AND tag difficulty is at/below their level.
    by_tag: dict[str, list[Answer]] = defaultdict(list)
    for a in answers:
        for t in a.item.tags:
            by_tag[t].append(a)
    weaknesses = []
    for tag, items in by_tag.items():
        acc = sum(a.frac for a in items) / len(items)
        if acc < 0.6:
            weaknesses.append({"tag": tag, "accuracy": round(acc, 2), "items": len(items),
                               "below_own_level": any(a.item.b <= theta for a in items)})
    weaknesses.sort(key=lambda w: (not w["below_own_level"], w["accuracy"]))
    return SkillResult(skill, round(theta, 2), level_for(theta), score_for(theta),
                       confidence(se, len(answers)), len(answers), evidence, weaknesses)
