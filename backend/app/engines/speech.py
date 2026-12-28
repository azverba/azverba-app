"""Word-level comparison of a spoken transcript against a target sentence."""
import re, difflib

_NUM = {'0':'zero','1':'one','2':'two','3':'three','4':'four','5':'five','6':'six','7':'seven','8':'eight','9':'nine','10':'ten','12':'twelve','14':'fourteen'}

def words(text: str) -> list[str]:
    t = text.lower().replace('’', "'")
    t = re.sub(r"[^a-z0-9' -]", ' ', t).replace('-', ' ')
    out = []
    for w in t.split():
        w = w.strip("'")
        if w: out.append(_NUM.get(w, w))
    return out

def compare(target: str, heard: str) -> dict:
    """Return per-target-word status (ok / wrong / missing) plus extra heard words and a match percentage."""
    a, b = words(target), words(heard)
    sm = difflib.SequenceMatcher(a=a, b=b, autojunk=False)
    items, extra = [], []
    for op, i1, i2, j1, j2 in sm.get_opcodes():
        if op == 'equal':
            items += [{'word': w, 'status': 'ok'} for w in a[i1:i2]]
        elif op == 'delete':
            items += [{'word': w, 'status': 'missing'} for w in a[i1:i2]]
        elif op == 'insert':
            extra += b[j1:j2]
        else:  # replace: pair up words, leftover are missing / extra
            n = min(i2 - i1, j2 - j1)
            for k in range(n):
                items.append({'word': a[i1 + k], 'status': 'wrong', 'heard': b[j1 + k]})
            items += [{'word': w, 'status': 'missing'} for w in a[i1 + n:i2]]
            extra += b[j1 + n:j2]
    ok = sum(1 for i in items if i['status'] == 'ok')
    return {'target_words': items, 'extra_words': extra, 'match_percent': round(100 * ok / len(a)) if a else 0}
