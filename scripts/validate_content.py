"""Validate the content bank (content/bank.py) before seeding. Read-only: no DB access.

Checks the exact contract the seed loader and the assessment API rely on:
  - unique item codes; valid skill / CEFR / item types
  - auto-graded items: non-empty distinct options, answer_key letter inside options
  - reading_passage items carry a passage; non-passage auto items are multiple_choice-compatible
  - AI-graded items: no answer_key, non-empty rubric criteria, task + facts in prompt
  - vocabulary terms: 5 non-empty fields, unique terms
  - coverage: >= 15 items per assessed skill; every skill spans >= 3 CEFR levels
Usage: python scripts/validate_content.py
"""
import sys, os, collections

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "content"))
from bank import ITEMS, TERMS

SKILLS = {"grammar", "vocabulary", "reading", "listening", "writing", "speaking",
          "pronunciation", "business_communication", "quality_terminology"}
CEFR = {"A1", "A2", "B1", "B2", "C1", "C2"}
AUTO_TYPES = {"multiple_choice", "error_correction", "sentence_construction", "translation",
              "reading_passage", "listening"}
ITEM_TYPES = AUTO_TYPES | {"email_writing", "technical_report", "spoken_response", "situation"}

errors, warnings = [], []

codes = set()
per_skill = collections.Counter()
levels = collections.defaultdict(set)
for it in ITEMS:
    c = it["code"]
    if c in codes:
        errors.append(f"duplicate code {c}")
    codes.add(c)
    if it["skill"] not in SKILLS:
        errors.append(f"{c}: bad skill {it['skill']}")
    if it["cefr"] not in CEFR:
        errors.append(f"{c}: bad cefr {it['cefr']}")
    if it["type"] not in ITEM_TYPES:
        errors.append(f"{c}: bad type {it['type']}")
    if not it["tags"]:
        warnings.append(f"{c}: no tags")
    per_skill[it["skill"]] += 1
    levels[it["skill"]].add(it["cefr"])
    p = it["prompt"]
    if it["answer_key"] is not None:
        opts = p.get("options") or []
        texts = [o["text"] for o in opts]
        ids = [o["id"] for o in opts]
        if len(opts) < 2 or ids != list("abcd"[:len(opts)]):
            errors.append(f"{c}: malformed options {ids}")
        if len(set(texts)) != len(texts) or any(not t.strip() for t in texts):
            errors.append(f"{c}: duplicate/empty option texts")
        if it["answer_key"].get("correct") not in ids:
            errors.append(f"{c}: answer key {it['answer_key'].get('correct')} not in options")
        if it["type"] == "reading_passage" and not p.get("passage"):
            errors.append(f"{c}: reading_passage without passage")
        if it["type"] != "reading_passage" and p.get("passage"):
            errors.append(f"{c}: passage on non-reading type")
        if it["rubric"] is not None:
            errors.append(f"{c}: auto item should not carry a rubric")
    else:
        if not p.get("task") or not p.get("facts"):
            errors.append(f"{c}: AI item needs prompt.task and prompt.facts")
        crit = (it["rubric"] or {}).get("criteria") or []
        if len(crit) < 3:
            errors.append(f"{c}: AI item needs >= 3 rubric criteria")
        if "options" in p:
            errors.append(f"{c}: AI item must not carry options")

term_names = set()
for t in TERMS:
    if len(t) != 5 or any(not isinstance(x, str) or not x.strip() for x in t):
        errors.append(f"malformed term row: {t!r}")
        continue
    if t[0] in term_names:
        errors.append(f"duplicate term {t[0]}")
    term_names.add(t[0])

for skill in ["grammar", "vocabulary", "quality_terminology", "business_communication", "reading", "writing"]:
    if per_skill[skill] < 15:
        errors.append(f"skill {skill}: only {per_skill[skill]} items (target >= 15)")
    if len(levels[skill]) < 3:
        warnings.append(f"skill {skill}: covers only {sorted(levels[skill])}")

print(f"items: {len(ITEMS)} | terms: {len(TERMS)}")
for s in ["grammar", "vocabulary", "quality_terminology", "business_communication", "reading", "writing"]:
    print(f"  {s:25s} {per_skill[s]:3d} items  levels: {','.join(sorted(levels[s]))}")
# ---- sample documents (content/samples.py) ----
try:
    from samples import SAMPLES, text as sample_text
    CONTENT_DIR = os.path.join(os.path.dirname(__file__), "..", "content")
    DOC_TYPES = {"quality_report", "iqc_report", "rma_report", "ncr", "8d", "capa", "supplier_email",
                 "followup_email", "meeting_minutes", "problem_statement", "presentation"}
    seen = set()
    by_id = {s["id"]: s for s in SAMPLES}
    for s in SAMPLES:
        if s["id"] in seen:
            errors.append(f"duplicate sample id {s['id']}")
        seen.add(s["id"])
        if s["doc_type"] not in DOC_TYPES:
            errors.append(f"sample {s['id']}: doc_type {s['doc_type']} not in Writing Lab doc types")
        if s["variant"] not in {"model", "practice_errors"}:
            errors.append(f"sample {s['id']}: bad variant {s['variant']}")
        if s["cefr"] not in CEFR:
            errors.append(f"sample {s['id']}: bad cefr")
        full = os.path.join(CONTENT_DIR, s["path"])
        if not os.path.isfile(full):
            errors.append(f"sample {s['id']}: missing file {s['path']}")
        else:
            with open(full, encoding="utf-8") as f:
                head = f.read(600)
            if f"id: {s['id']}" not in head:
                errors.append(f"sample {s['id']}: frontmatter id mismatch in {s['path']}")
        if s["pair"]:
            if s["pair"] not in by_id:
                errors.append(f"sample {s['id']}: pair {s['pair']} not found")
            elif by_id[s["pair"]]["pair"] != s["id"]:
                errors.append(f"sample {s['id']}: pair link not symmetric with {s['pair']}")
    n_model = sum(1 for s in SAMPLES if s["variant"] == "model")
    n_prac = sum(1 for s in SAMPLES if s["variant"] == "practice_errors")
    print(f"samples: {len(SAMPLES)} ({n_model} model, {n_prac} practice_errors)")
except ImportError:
    print("samples: content/samples.py not present, skipped")

for w in warnings:
    print("WARN:", w)
if errors:
    for e in errors:
        print("ERROR:", e)
    sys.exit(1)
print("content validation OK")
