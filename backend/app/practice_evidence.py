"""Descriptive saved-practice evidence, never a language grade."""
NOTE='Saved drafts, revisions and task coverage. Not mastery, unaided performance, a validated improvement score or CEFR promotion.'
def summary(c):
    row=c.execute("""select count(*) total_saves,
      count(*) filter(where response->>'stage'='first') first_drafts,
      count(*) filter(where response->>'stage'='revised') revisions,
      count(distinct response->>'unit_id') tasks_attempted,
      max(created_at) latest_saved_at
      from quiz_results where response->>'practice05'='attempt'""").fetchone()
    tasks=c.execute("""select response->>'unit_id' unit_id,
      count(*) filter(where response->>'stage'='first') first_drafts,
      count(*) filter(where response->>'stage'='revised') revisions,
      max(created_at) latest_saved_at from quiz_results where response->>'practice05'='attempt'
      group by response->>'unit_id' order by response->>'unit_id'""").fetchall()
    return dict(row,task_activity=[dict(t) for t in tasks],note=NOTE)

def comparison(first,current):
    a=first['checks'];b=current['checks']
    matched=bool(first.get('rubric_version') and first.get('rubric_version')==current.get('rubric_version'))
    out=dict(first_word_count=a['word_count'],revised_word_count=b['word_count'],
        comparable_features=matched,feature_changes=[],retrieval_changes=[],
        note='Descriptive changes, not verified improvement. Older records without a matching rubric version have no feature comparison.')
    if matched:
        old={v['id']:v for v in a['checks']}
        out['feature_changes']=[dict(id=v['id'],label=v['label'],before=old[v['id']]['detected'],after=v['detected']) for v in b['checks'] if v['id'] in old]
        old={v['index']:v for v in a['retrieval']}
        out['retrieval_changes']=[dict(index=v['index'],before=old[v['index']]['detected'],after=v['detected']) for v in b['retrieval'] if v['index'] in old]
    return out
