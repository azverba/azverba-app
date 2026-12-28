"""Daily session planner: turns plan allocation into dated activities, each with a reason."""
from datetime import date
from .roadmap import ACTIVITIES

ACTIVITY_LABEL = {"grammar": "Grammar and sentence structure", "vocabulary": "Vocabulary and spaced repetition",
                  "listening": "Listening and comprehension", "writing": "Writing and professional practice",
                  "speaking": "Speaking and AI conversation"}

def plan_day(day: date, allocation: dict[str, int], priorities: list[dict], target_minutes: int,
             due_cards: int = 0) -> list[dict]:
    scale = target_minutes / max(1, sum(allocation[a] for a in ACTIVITIES)) if target_minutes else 1
    top_by_act = {}
    from .roadmap import ACTIVITY_OF
    for p in priorities:                       # priorities already sorted high->low
        top_by_act.setdefault(ACTIVITY_OF[p["skill"]], p)
    rows = []
    for a in ACTIVITIES:
        mins = round(allocation[a] * scale / 5) * 5 if scale != 1 else allocation[a]
        if mins <= 0:
            continue
        p = top_by_act.get(a)
        why = f"{mins} min: " + ("; ".join(p["reasons"][:2]) if p else "maintenance")
        if a == "vocabulary" and due_cards:
            why += f"; {due_cards} spaced-repetition cards due today"
        rows.append({"plan_date": day.isoformat(), "kind": a, "label": ACTIVITY_LABEL[a],
                     "planned_minutes": mins, "reason": why})
    return rows
