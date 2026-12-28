"""SM-2 spaced repetition (Wozniak, 1990), with a 'lapse' counter for weak-word revision.

quality: 0-5 (>=3 = recalled). Pure functions: no I/O, fully testable.
"""
from dataclasses import dataclass, replace
from datetime import datetime, timedelta

@dataclass(frozen=True)
class CardState:
    ease: float = 2.5
    interval_days: int = 0
    repetitions: int = 0
    lapses: int = 0

MIN_EASE = 1.3

def review(card: CardState, quality: int, now: datetime) -> tuple[CardState, datetime]:
    if not 0 <= quality <= 5:
        raise ValueError("quality must be 0..5")
    if quality < 3:                                  # failed recall: restart, review again tomorrow
        new = replace(card, repetitions=0, interval_days=1, lapses=card.lapses + 1,
                      ease=max(MIN_EASE, card.ease - 0.2))
    else:
        reps = card.repetitions + 1
        interval = 1 if reps == 1 else 6 if reps == 2 else round(card.interval_days * card.ease)
        ease = card.ease + (0.1 - (5 - quality) * (0.08 + (5 - quality) * 0.02))
        new = replace(card, repetitions=reps, interval_days=max(1, interval), ease=max(MIN_EASE, ease))
    return new, now + timedelta(days=new.interval_days)

def is_weak(card: CardState) -> bool:
    return card.lapses >= 2 or card.ease < 1.8
