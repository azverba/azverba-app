"""Priority ranking, time allocation, milestones. Deterministic and explainable: every number has a reason string.

priority(skill) = 0.40*gap + 0.25*error_burden + 0.20*relevance + 0.10*prereq_boost + 0.05*retention_risk
 gap            : distance from target ability (normalised 0..1)
 error_burden   : recent mistake frequency x severity in that skill (0..1)
 relevance      : professional relevance weight for a Quality Engineer
 prereq_boost   : this skill is a prerequisite of a stronger-needed skill that lags behind it
 retention_risk : 1 - recall accuracy on spaced-repetition reviews (vocabulary-type skills only)
Low confidence does not change rank but is flagged so the UI asks for more evidence.
"""
from __future__ import annotations
from dataclasses import dataclass, field
from datetime import date, timedelta
from .cefr import level_for, theta_for_score, b_for

PLAN_VERSION = "plan-1.0"
RELEVANCE = {"quality_terminology": 1.0, "business_communication": 1.0, "writing": 0.95, "speaking": 0.9,
             "vocabulary": 0.8, "listening": 0.75, "grammar": 0.7, "pronunciation": 0.6, "reading": 0.6}
# skill -> skills that must be solid first
PREREQ = {"writing": ["grammar", "vocabulary"], "business_communication": ["writing", "vocabulary"],
          "quality_terminology": ["vocabulary"], "speaking": ["listening", "grammar"],
          "pronunciation": ["listening"], "reading": ["vocabulary"]}
ACTIVITY_OF = {"grammar": "grammar", "vocabulary": "vocabulary", "quality_terminology": "vocabulary",
               "listening": "listening", "reading": "listening",
               "writing": "writing", "business_communication": "writing",
               "speaking": "speaking", "pronunciation": "speaking"}
BASE_SHARE = {"grammar": 10, "vocabulary": 10, "listening": 10, "writing": 15, "speaking": 15}  # spec's starting split
ACTIVITIES = list(BASE_SHARE)

@dataclass
class SkillInput:
    skill: str
    theta: float
    confidence: float
    error_burden: float = 0.0       # 0..1
    retention_risk: float = 0.0     # 0..1

@dataclass
class Priority:
    skill: str
    priority: float
    reasons: list[str]
    low_confidence: bool

def rank(skills: list[SkillInput], target_level: str = "C1") -> list[Priority]:
    target = b_for(target_level)
    by = {s.skill: s for s in skills}
    out = []
    for s in skills:
        gap = max(0.0, min(1.0, (target - s.theta) / 5.0))
        boost = 0.0
        dep_reasons = []
        for dep, pre in PREREQ.items():
            if s.skill in pre and dep in by and by[dep].theta - s.theta > 0.5:
                boost = max(boost, min(1.0, (by[dep].theta - s.theta) / 2.0))
                dep_reasons.append(dep)
        pr = (0.40 * gap + 0.25 * s.error_burden + 0.20 * RELEVANCE.get(s.skill, 0.5)
              + 0.10 * boost + 0.05 * s.retention_risk)
        reasons = [f"estimated {level_for(s.theta)} vs target {target_level} (gap {gap:.2f})",
                   f"professional relevance {RELEVANCE.get(s.skill, 0.5):.2f}"]
        if s.error_burden > 0.2:
            reasons.append(f"frequent/serious mistakes (burden {s.error_burden:.2f})")
        if dep_reasons:
            reasons.append("prerequisite for " + ", ".join(dep_reasons) + " which are ahead of it")
        if s.retention_risk > 0.3:
            reasons.append(f"low recall retention (risk {s.retention_risk:.2f})")
        out.append(Priority(s.skill, round(pr, 4), reasons, s.confidence < 0.5))
    return sorted(out, key=lambda p: -p.priority)

def allocate_minutes(priorities: list[Priority], target_minutes: int = 60, unit: int = 5) -> dict[str, int]:
    """Blend the spec's initial split with weakness-driven demand; largest-remainder rounding to `unit` minutes."""
    units = target_minutes // unit
    demand = {a: 0.0 for a in ACTIVITIES}
    for p in priorities:
        demand[ACTIVITY_OF[p.skill]] += p.priority
    tot_d = sum(demand.values()) or 1.0
    tot_b = sum(BASE_SHARE.values())
    share = {a: 0.35 * BASE_SHARE[a] / tot_b + 0.65 * demand[a] / tot_d for a in ACTIVITIES}
    share = {a: min(s, 0.40) for a, s in share.items()}                   # no activity dominates
    z = sum(share.values())
    ideal = {a: share[a] / z * units for a in ACTIVITIES}
    floor_min = 1 if units >= len(ACTIVITIES) else 0
    alloc = {a: max(floor_min, int(ideal[a])) for a in ACTIVITIES}
    while sum(alloc.values()) > units:                                    # trim the most over-allocated
        a = max(alloc, key=lambda k: alloc[k] - ideal[k]); alloc[a] -= 1
    rem = sorted(ACTIVITIES, key=lambda a: -(ideal[a] - alloc[a]))
    i = 0
    while sum(alloc.values()) < units:
        alloc[rem[i % len(rem)]] += 1; i += 1
    out = {a: alloc[a] * unit for a in ACTIVITIES}
    out["_leftover"] = target_minutes - sum(out.values())                 # minutes not divisible by unit
    return out

def build_milestones(skills: list[SkillInput], priorities: list[Priority], start: date,
                     months: int = 6, target_level: str = "C1") -> dict:
    """Linear ability path to target over `months`; weekly objectives focus on the current top priorities."""
    target = b_for(target_level)
    top = [p.skill for p in priorities[:3]]
    th = {s.skill: s.theta for s in skills}
    monthly = []
    for m in range(1, months + 1):
        goals = {k: round(v + (max(target, v) - v) * m / months, 2) for k, v in th.items()}
        monthly.append({"seq": m, "title": f"Month {m}: reassess and consolidate",
                        "due": (start + timedelta(days=30 * m)).isoformat(),
                        "target_theta": goals,
                        "target_levels": {k: level_for(v) for k, v in goals.items()},
                        "objectives": [f"Improve {s} toward {level_for(goals[s])}" for s in top]})
    weekly = []
    for w in range(1, 5):
        focus = top[(w - 1) % len(top)] if top else "grammar"
        weekly.append({"seq": w, "title": f"Week {w}: focus on {focus}", "focus": focus,
                       "objectives": [f"Complete daily plan >= 5 days", f"Weekly quiz on {focus} >= 70%"],
                       "due": (start + timedelta(days=7 * w)).isoformat()})
    return {"monthly": monthly, "weekly": weekly}

def build_plan(skills: list[SkillInput], target_minutes: int, start: date, target_level: str = "C1") -> dict:
    pr = rank(skills, target_level)
    alloc = allocate_minutes(pr, target_minutes)
    return {"version": PLAN_VERSION, "target_level": target_level,
            "priorities": [p.__dict__ for p in pr], "time_allocation": alloc,
            "milestones": build_milestones(skills, pr, start, target_level=target_level)}
