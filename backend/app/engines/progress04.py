"""Transparent comparisons, only with six different answered exercises."""
def compare_skills(rows):
 grouped={}
 for r in sorted(rows,key=lambda x:(str(x['created_at']),str(x['exercise_id'])),reverse=True):grouped.setdefault(r['skill'],[]).append(r)
 out=[]
 for skill,rs in sorted(grouped.items()):
  if len(rs)<6:continue
  recent=sum(bool(r['correct']) for r in rs[:3])/3*100
  previous=sum(bool(r['correct']) for r in rs[3:6])/3*100
  out.append({'skill':skill,'recent_percent':round(recent,1),'previous_percent':round(previous,1),'change_points':round(recent-previous,1),'basis':'Latest saved answer to each of six different checks, two windows of three; not assessed CEFR or a validated trend.'})
 return out
