"""Seed/update global content. Idempotent. Usage: DATABASE_URL=... python scripts/seed.py"""
import sys, os
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "backend"))
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "content"))
from psycopg.types.json import Jsonb
from app.db.pool import service_conn
from app.engines.cefr import b_for
from bank import ITEMS, TERMS

def main():
    with service_conn() as c:
        for it in ITEMS:
            c.execute("""insert into assessment_items (code,skill,type,cefr,difficulty,prompt,answer_key,rubric,tags)
                values (%s,%s,%s,%s,%s,%s,%s,%s,%s)
                on conflict (code) do update set prompt=excluded.prompt, answer_key=excluded.answer_key,
                  rubric=excluded.rubric, tags=excluded.tags, cefr=excluded.cefr, difficulty=excluded.difficulty, version=assessment_items.version+1""",
                (it["code"], it["skill"], it["type"], it["cefr"], b_for(it["cefr"]), Jsonb(it["prompt"]),
                 Jsonb(it["answer_key"]) if it["answer_key"] else None, Jsonb(it["rubric"]) if it["rubric"] else None, it["tags"]))
        for t in TERMS:
            c.execute("""insert into vocabulary_terms (owner_id,term,arabic,definition,example,professional_use,collection)
                values (null,%s,%s,%s,%s,%s,'quality') on conflict (owner_id,term) do update set arabic=excluded.arabic,
                definition=excluded.definition, example=excluded.example, professional_use=excluded.professional_use""", t)
    print(f"seeded {len(ITEMS)} items, {len(TERMS)} terms")
main()
