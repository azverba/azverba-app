"""Bounded path-copy validation. No new schema, mastery record or provider call."""
import json, math
from pathlib import Path

PACK=json.loads((Path(__file__).parent/'content/inspection_path09.json').read_text())
HELP={'audioRequested','transcript','feedback','model','review','language'}
WORK=HELP|{'choices','firstChoices','checked','text','reflection','snapshots'}

def validate_state(s,pack=PACK):
    def require(ok):
        if not ok: raise ValueError('Unsupported or invalid inspection path copy.')
    def obj(x,keys=None):
        require(type(x) is dict)
        if keys is not None:require(set(x)==keys)
    def text(x,n):require(type(x) is str and len(x)<=n)
    def number(x):require(type(x) in (int,float) and math.isfinite(x))
    def help(x):
        obj(x,HELP)
        for k in HELP:require(type(x[k]) is bool)
    def choices(x,c):
        obj(x)
        allowed={q['id']:{o['id'] for o in q['options']} for q in c['questions']}
        for k,v in x.items():require(k in allowed and type(v) is str and v in allowed[k])
    obj(s,{'version','index','steps','cards'})
    require(len(json.dumps(s,ensure_ascii=False))<=400000)
    require(s['version']==pack['version'] and type(s['index']) is int and 0<=s['index']<12)
    require(type(s['steps']) is list and len(s['steps'])==12)
    seen=set()
    for i,w in enumerate(s['steps']):
        obj(w,WORK);help({k:w[k] for k in HELP});require(type(w['checked']) is bool)
        text(w['text'],3000);text(w['reflection'],1000);choices(w['choices'],pack['steps'][i]);choices(w['firstChoices'],pack['steps'][i])
        require(type(w['snapshots']) is list and len(w['snapshots'])<=6)
        for n,v in enumerate(w['snapshots']):
            obj(v,{'id','at','kind','text','reflection','choices','help'})
            text(v['id'],100);require(bool(v['id']) and v['id'] not in seen);seen.add(v['id'])
            number(v['at']);require(v['at']>0 and v['kind']==('first' if n==0 else 'revision'))
            text(v['text'],3000);text(v['reflection'],1000);choices(v['choices'],pack['steps'][i]);help(v['help'])
    obj(s['cards'])
    allowed={f'{m}:{v}' for m in range(4) for v in range(5)}
    for k,c in s['cards'].items():
        require(k in allowed);obj(c,{'due','last','reviews','again','streak'})
        for key in ('reviews','again','streak'):require(type(c[key]) is int)
        require(1<=c['reviews']<=10000 and 0<=c['again']<=c['reviews'] and 0<=c['streak']<=min(5,c['reviews']))
        number(c['due']);number(c['last']);require(c['last']>0 and c['last']<c['due']<=c['last']+30*86400000)
    return s
