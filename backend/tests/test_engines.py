import math, random
from datetime import datetime, date
from app.engines import srs, assessment as A, roadmap as R, adaptive as AD, planner as P
from app.engines.cefr import level_for, score_for

# ---------- SM-2 ----------
def test_sm2_first_intervals_and_growth():
    now = datetime(2026, 1, 1); c = srs.CardState()
    c, due = srs.review(c, 5, now); assert c.interval_days == 1
    c, due = srs.review(c, 5, now); assert c.interval_days == 6
    c, due = srs.review(c, 5, now); assert c.interval_days == round(6 * c.ease / 1) or c.interval_days > 6
    assert c.ease >= 2.5

def test_sm2_lapse_resets_and_lowers_ease():
    c = srs.CardState(ease=2.5, interval_days=30, repetitions=5)
    c2, _ = srs.review(c, 1, datetime(2026, 1, 1))
    assert c2.repetitions == 0 and c2.interval_days == 1 and c2.lapses == 1 and c2.ease == 2.3

def test_sm2_ease_floor_and_weak_flag():
    c = srs.CardState()
    for _ in range(20):
        c, _ = srs.review(c, 0, datetime(2026, 1, 1))
    assert c.ease == srs.MIN_EASE and srs.is_weak(c)

def test_sm2_rejects_bad_quality():
    try: srs.review(srs.CardState(), 6, datetime.now()); assert False
    except ValueError: pass

# ---------- CEFR ----------
def test_cefr_mapping():
    assert level_for(-3) == "A1" and level_for(-0.5) == "B1" and level_for(0.5) == "B2" and level_for(3) == "C2"
    assert score_for(-3) == 0 and score_for(3) == 100

# ---------- assessment ----------
def bank(skill="grammar"):
    items = []
    for lvl in ["A1", "A2", "B1", "B2", "C1", "C2"]:
        for k in range(3):
            items.append(A.Item(f"{skill}-{lvl}-{k}", skill, lvl, tags=[f"t{k}"]))
    return items

def simulate(true_theta, skill="grammar", seed=1):
    rng = random.Random(seed); b = bank(skill); ans = []
    while not A.should_stop(ans):
        it = A.next_item(skill, b, ans)
        if it is None: break
        p = 1 / (1 + math.exp(-(true_theta - it.b)))
        ans.append(A.Answer(it, 1.0 if rng.random() < p else 0.0))
    return ans

def test_estimate_recovers_level_for_different_learners():
    for true, expected in [(-2.0, {"A1", "A2"}), (-0.5, {"A2", "B1", "B2"}), (1.5, {"B2", "C1", "C2"})]:
        res = [A.analyse_skill("grammar", simulate(true, seed=s)) for s in range(20)]
        mean = sum(r.theta for r in res) / len(res)
        assert abs(mean - true) < 0.9, (true, mean)
        assert level_for(mean) in expected

def test_all_wrong_is_low_all_right_is_high_and_ordering():
    b = bank()
    low = A.analyse_skill("grammar", [A.Answer(i, 0) for i in b[:8]])
    high = A.analyse_skill("grammar", [A.Answer(i, 1) for i in b[-8:]])
    assert low.theta < -1 and high.theta > 1 and high.score > low.score

def test_next_item_targets_current_ability_and_never_repeats():
    b = bank()
    first = A.next_item("grammar", b, [])
    assert first.cefr in ("B1", "B2")            # starts mid-scale: no assumed level
    ans = [A.Answer(first, 1)]
    second = A.next_item("grammar", b, ans)
    assert second.id != first.id and second.b >= first.b

def test_confidence_low_with_few_items_and_stop_rules():
    b = bank()
    few = [A.Answer(b[6], 1), A.Answer(b[7], 0)]
    assert A.analyse_skill("grammar", few).confidence < 0.5
    assert not A.should_stop(few)
    assert A.should_stop([A.Answer(b[i % len(b)], i % 2) for i in range(10)])

def test_ai_graded_items_weigh_less():
    a_auto = A.Answer(A.Item("x", "writing", "B2", auto_graded=True), 0)
    a_ai = A.Answer(A.Item("y", "writing", "B2", auto_graded=False), 0)
    ok = A.Answer(A.Item("z", "writing", "B1"), 1)
    t_auto, _ = A.estimate([a_auto, ok]); t_ai, _ = A.estimate([a_ai, ok])
    assert t_ai > t_auto                          # a failed AI-graded item pulls the estimate down less

def test_weakness_detection_by_tag():
    b = [A.Item(f"i{k}", "grammar", "B1", tags=["articles" if k < 2 else "tenses"]) for k in range(4)]
    ans = [A.Answer(b[0], 0), A.Answer(b[1], 0), A.Answer(b[2], 1), A.Answer(b[3], 1)]
    r = A.analyse_skill("grammar", ans)
    assert r.weaknesses and r.weaknesses[0]["tag"] == "articles"

# ---------- roadmap ----------
def skills(**kw):
    base = {"grammar": -0.5, "vocabulary": -0.5, "reading": 0.0, "listening": -1.5, "writing": -1.0, "speaking": -1.0,
            "pronunciation": -0.5, "business_communication": -1.5, "quality_terminology": -0.5}
    base.update(kw)
    return [R.SkillInput(k, v, 0.8) for k, v in base.items()]

def test_ranking_is_deterministic_explained_and_gap_driven():
    r1 = R.rank(skills()); r2 = R.rank(skills())
    assert [p.skill for p in r1] == [p.skill for p in r2]
    assert all(p.reasons for p in r1)
    weak = R.rank(skills(grammar=-2.5))
    strong = R.rank(skills(grammar=1.5))
    pos = lambda r: [p.skill for p in r].index("grammar")
    assert pos(weak) < pos(strong)

def test_prerequisite_boost_and_error_burden_increase_priority():
    base = {p.skill: p.priority for p in R.rank(skills())}
    s = skills(); [setattr(x, "error_burden", 1.0) for x in s if x.skill == "listening"]
    assert {p.skill: p.priority for p in R.rank(s)}["listening"] > base["listening"]
    boosted = {p.skill: p for p in R.rank(skills(writing=1.0, grammar=-1.5))}
    assert any("prerequisite" in r for r in boosted["grammar"].reasons)

def test_allocation_sums_to_target_and_shifts_toward_weakness():
    pr = R.rank(skills())
    a = R.allocate_minutes(pr, 60)
    assert sum(v for k, v in a.items() if k != "_leftover") == 60 and all(a[k] >= 5 for k in R.ACTIVITIES)
    listening_weak = R.allocate_minutes(R.rank(skills(listening=-3.5, reading=-3.0)), 60)
    listening_ok = R.allocate_minutes(R.rank(skills(listening=1.5, reading=1.5)), 60)
    assert listening_weak["listening"] > listening_ok["listening"]
    assert max(a[k] for k in R.ACTIVITIES) <= 25          # 40% cap
    for t in (25, 45, 90, 120):
        al = R.allocate_minutes(pr, t); assert sum(v for k, v in al.items() if k != "_leftover") + al["_leftover"] == t

def test_plan_has_monthly_weekly_milestones_and_reasons():
    plan = R.build_plan(skills(), 60, date(2026, 11, 22))
    assert len(plan["milestones"]["monthly"]) == 6 and len(plan["milestones"]["weekly"]) == 4
    m6 = plan["milestones"]["monthly"][-1]["target_theta"]
    assert all(m6[k] >= v for k, v in {s.skill: s.theta for s in skills()}.items())

# ---------- adaptive + planner ----------
def test_adaptive_difficulty_and_method_switch_and_no_completion_promotion():
    assert AD.next_difficulty_shift([1, 1, 1, 0.9, 1]) == 0.5
    assert AD.next_difficulty_shift([0, 0.5, 0, 0.5]) == -0.5
    assert AD.next_difficulty_shift([1, 0]) == 0.0
    assert AD.teaching_method(0) != AD.teaching_method(2) and AD.teaching_method(99) == AD.METHODS[-1]
    assert not AD.may_raise_level(1.0, 0.0, 0.3)           # low confidence cannot promote
    assert AD.may_raise_level(1.0, 0.0, 0.8)

def test_daily_plan_reasons_and_scaling():
    plan = R.build_plan(skills(), 60, date(2026, 11, 22))
    rows = P.plan_day(date(2026, 11, 22), plan["time_allocation"], plan["priorities"], 60, due_cards=12)
    assert sum(r["planned_minutes"] for r in rows) == 60 and all(r["reason"] for r in rows)
    assert any("12 spaced-repetition" in r["reason"] for r in rows)
    short = P.plan_day(date(2026, 11, 22), plan["time_allocation"], plan["priorities"], 30)
    assert 25 <= sum(r["planned_minutes"] for r in short) <= 35
