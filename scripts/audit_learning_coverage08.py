"""Audit packaged source coverage. Does not read learner data or external state."""
import collections
import json
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
source = json.loads((ROOT / 'backend/app/content/offline_course05.json').read_text())
catalog = source['catalog']
lessons = source['lessons']
introductions = []
for entry in catalog:
    if entry['course_title'] != 'Quality Engineering English Library':
        continue
    lesson = lessons[entry['id']]
    body = lesson['body']
    introductions.append(dict(domain=entry['module_title'], id=entry['id'],
        vocabulary_terms=len(body.get('vocabulary', [])),
        teaching_blocks=len(body.get('blocks', [])),
        script_turns=len(body.get('listening', {}).get('script', [])),
        comprehension_items=len(lesson.get('exercises', [])),
        writing_prompt=bool(body.get('writing_task'))))
graded = [x for x in catalog if x['course_title'] == 'Graded Quality English 0.4']
groups = collections.defaultdict(list)
for entry in graded:
    groups[(entry['topic'], entry['path'])].append(lessons[entry['id']])
grammar = [b['en'] for entry in graded for b in lessons[entry['id']]['body'].get('blocks', []) if b['heading'] == 'Grammar in context']
report = dict(source_commit='e784d55f3eb06ca943005619c117f0e27f536700',
    catalog_count=len(catalog),
    course_entries=dict(collections.Counter(x['course_title'] for x in catalog)),
    skill_labels=dict(collections.Counter(x['skill'] for x in catalog)),
    cefr_labels_not_validation=dict(collections.Counter(x['cefr'] for x in catalog)),
    domain_introductions=introductions,
    graded_topic_counts=dict(collections.Counter(x.get('topic') for x in graded)),
    repetition=dict(graded_teaching_review_pairs=len(groups),
        identical_listening_pairs=sum(len(v) == 2 and v[0]['body']['listening'] == v[1]['body']['listening'] for v in groups.values()),
        grammar_blocks=len(grammar), distinct_grammar_explanations=len(set(grammar))))
out = ROOT / 'docs/learning-depth08/coverage-evidence.json'
out.write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n')
print(json.dumps({k:report[k] for k in ('catalog_count','course_entries','repetition')}, indent=2))
