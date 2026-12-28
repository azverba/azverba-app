import httpx, pytest
from app.engines import speech as S
from app.core.config import get_settings

def test_compare_word_level():
    r = S.compare('Lot PV-204 is on hold until we see your containment plan.', 'lot pv 204 is on hold until we see the containment plan')
    st = {w['word']: w for w in r['target_words']}
    assert st['your']['status'] == 'wrong' and st['your']['heard'] == 'the'
    assert st['containment']['status'] == 'ok' and r['match_percent'] >= 85
    r = S.compare('Please confirm the deadline.', 'please confirm deadline')
    assert [w['status'] for w in r['target_words']] == ['ok', 'ok', 'missing', 'ok']
    r = S.compare('Send the log.', 'Send the test log')
    assert r['extra_words'] == ['test'] and r['match_percent'] == 100
    assert S.compare('Twelve panels', '12 panels')['match_percent'] == 100

class FakeResp:
    def __init__(s, code, js): s.status_code, s._js, s.text = code, js, str(js)
    def json(s): return s._js

def fake_client(code, js, seen):
    class C:
        def __init__(s, **k): pass
        async def __aenter__(s): return s
        async def __aexit__(s, *a): return False
        async def post(s, url, **k): seen.update(url=url, **k); return FakeResp(code, js)
    return C

def test_transcribe_and_errors(client, user, monkeypatch):
    uid, h = user
    get_settings().ai_api_key = 'k'; get_settings().ai_base_url = 'https://api.groq.com/openai/v1'
    audio = b'x' * 4000
    assert client.post('/speech/transcribe', content=audio, headers={'content-type': 'audio/webm'}).status_code == 401
    seen = {}
    monkeypatch.setattr(httpx, 'AsyncClient', fake_client(200, {'text': ' Hello there. '}, seen))
    r = client.post('/speech/transcribe', content=audio, headers={**h, 'content-type': 'audio/webm;codecs=opus'})
    assert r.status_code == 200 and r.json()['text'] == 'Hello there.'
    assert seen['url'].endswith('/audio/transcriptions') and seen['data']['model'] == 'whisper-large-v3'
    assert client.post('/speech/transcribe', content=b'x', headers={**h, 'content-type': 'audio/webm'}).status_code == 422
    assert client.post('/speech/transcribe', content=audio, headers={**h, 'content-type': 'text/plain'}).status_code == 415
    monkeypatch.setattr(httpx, 'AsyncClient', fake_client(429, {'error': 'rate'}, {}))
    assert client.post('/speech/transcribe', content=audio, headers={**h, 'content-type': 'audio/webm'}).status_code == 429
    monkeypatch.setattr(httpx, 'AsyncClient', fake_client(200, {'text': 'lot pv 204 is on hold'}, {}))
    r = client.post('/speech/check?target=Lot PV-204 is on hold.', content=audio, headers={**h, 'content-type': 'audio/mp4'})
    assert r.status_code == 200 and r.json()['match_percent'] == 100

def test_server_tts_and_fallback(client,user,monkeypatch):
    from app.routers import speech
    speech._TTS_CACHE.clear(); speech._TTS_CACHE_BYTES=0
    get_settings().ai_api_key='test';get_settings().ai_base_url='https://api.groq.com/openai/v1'
    seen=[]
    class C:
        code=200
        def __init__(self,**kwargs):pass
        async def __aenter__(self):return self
        async def __aexit__(self,*a):pass
        async def post(self,url,**kwargs):
            seen.append((url,kwargs))
            return httpx.Response(self.code,content=b'RIFF0000WAVE'+b'x'*100 if self.code==200 else b'{"error":"model_terms_required"}')
    monkeypatch.setattr(httpx,'AsyncClient',C)
    _,h=user
    assert client.post('/speech/synthesize',json={'text':'Hello.'}).status_code==401
    r=client.post('/speech/synthesize',headers=h,json={'text':'Hello.'})
    assert r.status_code==200 and r.content.startswith(b'RIFF')
    assert r.headers['content-type']=='audio/wav' and r.headers['cache-control']=='private, no-store'
    assert seen[0][1]['json']['model']=='canopylabs/orpheus-v1-english'
    client.post('/speech/synthesize',headers=h,json={'text':'Hello.'});assert len(seen)==1
    assert client.post('/speech/synthesize',headers=h,json={'text':'x'*201}).status_code==422
    assert client.post('/speech/synthesize',headers=h,json={'text':'Hi','voice':'bad'}).status_code==422
    C.code=403
    assert client.post('/speech/synthesize',headers=h,json={'text':'Other.'}).status_code==503
    C.code=429
    assert client.post('/speech/synthesize',headers=h,json={'text':'Quota.'}).status_code==429
