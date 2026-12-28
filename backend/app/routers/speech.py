import httpx
from fastapi import APIRouter, Depends, HTTPException, Request, Query
from ..core.auth import current_user
from ..core import ratelimit
from ..core.config import get_settings
from ..db.pool import user_conn
from ..engines import speech as S

router = APIRouter(prefix='/speech', tags=['speech'])
MAX_BYTES = 6 * 1024 * 1024
EXT = {'audio/webm': 'webm', 'audio/ogg': 'ogg', 'audio/mp4': 'mp4', 'audio/mpeg': 'mp3', 'audio/wav': 'wav', 'audio/x-wav': 'wav', 'audio/m4a': 'm4a', 'audio/x-m4a': 'm4a'}
# Short vocabulary hint: helps whisper spell quality terms. It never contains user data.
HINT = 'Quality engineering English: NCR, 8D, CAPA, IQC, containment, supplier, lot, root cause.'

def _log(uid, ok, err=None):
    try:
        with user_conn(uid) as c:
            c.execute("insert into ai_usage (user_id, feature, provider, model, ok, error) values (%s,%s,%s,%s,%s,%s)",
                      (uid, 'speech_to_text', 'groq', get_settings().stt_model, ok, (err or None) and err[:300]))
    except Exception:
        pass  # logging must never break the learner's request

async def transcribe_audio(uid: str, request: Request, prompt: str = HINT) -> str:
    s = get_settings()
    if not s.ai_api_key or 'groq' not in s.ai_base_url:
        raise HTTPException(503, 'Voice input is not configured. You can type your reply instead.')
    ctype = (request.headers.get('content-type') or '').split(';')[0].strip().lower()
    if ctype not in EXT: raise HTTPException(415, 'Unsupported audio format')
    data = await request.body()
    if len(data) > MAX_BYTES: raise HTTPException(413, 'Recording is too long. Keep it under about two minutes.')
    if len(data) < 1500: raise HTTPException(422, 'Recording was empty. Hold the button a little longer and speak.')
    ratelimit.check(uid, 'stt')
    try:
        async with httpx.AsyncClient(timeout=60) as cl:
            r = await cl.post(s.ai_base_url.rstrip('/') + '/audio/transcriptions',
                              headers={'Authorization': f'Bearer {s.ai_api_key}'},
                              data={'model': s.stt_model, 'language': 'en', 'temperature': '0', 'response_format': 'json', 'prompt': prompt},
                              files={'file': (f'speech.{EXT[ctype]}', data, ctype)})
    except httpx.HTTPError as e:
        _log(uid, False, f'network: {e}')
        raise HTTPException(503, 'Voice transcription is temporarily unavailable. Type your reply instead.')
    if r.status_code == 429:
        _log(uid, False, 'groq rate limit')
        raise HTTPException(429, 'The free voice quota is used up for now. Type your reply, or try voice again in a few minutes.')
    if r.status_code != 200:
        _log(uid, False, f'groq {r.status_code}: {r.text[:200]}')
        raise HTTPException(503, 'Voice transcription is temporarily unavailable. Type your reply instead.')
    _log(uid, True)
    return (r.json().get('text') or '').strip()

@router.post('/transcribe')
async def transcribe(request: Request, uid: str = Depends(current_user)):
    text = await transcribe_audio(uid, request)
    if not text: raise HTTPException(422, 'No speech was detected. Try again closer to the microphone.')
    return {'text': text}

@router.post('/check')
async def check(request: Request, target: str = Query(min_length=3, max_length=300), uid: str = Depends(current_user)):
    text = await transcribe_audio(uid, request)
    return {'heard': text, 'target': target, **S.compare(target, text),
            'note': 'Compares what the speech recogniser heard with the target words. It cannot judge accent or exact sounds.'}

# Server TTS is optional. Clients fall back to their local engine on any error.
# The same configured Groq key is used only on the server. Chat model is unchanged.
from pydantic import BaseModel, Field
from fastapi.responses import Response
from collections import OrderedDict
import hashlib, time

class SynthesisReq(BaseModel):
    text: str = Field(min_length=1, max_length=200)
    voice: str = Field(default='troy', pattern='^(troy|hannah)$')

# What the provider says is left of the free voice allowance today. Read off the response headers
# rather than counted here: our own count drifts, theirs is the truth. One interview costs about 12
# requests and 54 seconds of audio, so the guard keeps one interview in reserve.
VOICE_RESERVE = 12
_VOICE_BUDGET = {'remaining': None, 'limit': None, 'reset': None}


def _reset_seconds(raw):
    """'2h52m48s' -> 10368. The header is the only place the reset is stated."""
    if not raw:
        return None
    import re as _re
    total = 0
    for value, unit in _re.findall(r'(\d+)([hms])', raw):
        total += int(value) * {'h': 3600, 'm': 60, 's': 1}[unit]
    return total or None


def _remember_budget(headers):
    try:
        if headers.get('x-ratelimit-remaining-requests') is not None:
            _VOICE_BUDGET['remaining'] = int(headers.get('x-ratelimit-remaining-requests'))
        if headers.get('x-ratelimit-limit-requests') is not None:
            _VOICE_BUDGET['limit'] = int(headers.get('x-ratelimit-limit-requests'))
        _VOICE_BUDGET['reset'] = _reset_seconds(headers.get('x-ratelimit-reset-requests'))
    except (TypeError, ValueError):
        pass


@router.get('/voice-budget')
async def voice_budget(uid: str = Depends(current_user)):
    """How much server voice is left today, so a client can plan instead of discovering it mid-call."""
    remaining = _VOICE_BUDGET['remaining']
    return {
        'remaining': remaining,
        'limit': _VOICE_BUDGET['limit'],
        'reset_seconds': _VOICE_BUDGET['reset'],
        'reserve': VOICE_RESERVE,
        'server_voice_available': remaining is None or remaining > VOICE_RESERVE,
    }

_TTS_CACHE = OrderedDict()  # bounded, private per-user cache, never a public audio URL
_TTS_CACHE_BYTES = 0
_TTS_MAX_CACHE_BYTES = 12 * 1024 * 1024

@router.post('/synthesize')
async def synthesize(req: SynthesisReq, uid: str = Depends(current_user)):
    global _TTS_CACHE_BYTES
    s = get_settings()
    if not req.text.strip():
        raise HTTPException(422, 'Enter some English text to read.')
    if not s.ai_api_key or s.ai_base_url.rstrip('/') != 'https://api.groq.com/openai/v1':
        raise HTTPException(503, 'Server voice unavailable. Use your device voice.')
    remaining = _VOICE_BUDGET['remaining']
    if remaining is not None and remaining <= VOICE_RESERVE:
        raise HTTPException(429, 'The free server voice is used up for today. It comes back tomorrow.')
    ratelimit.check(uid, 'tts')
    key = hashlib.sha256((uid + '\0' + req.voice + '\0' + req.text).encode()).hexdigest()
    old = _TTS_CACHE.get(key)
    if old and time.monotonic() - old[0] < 1800:
        _TTS_CACHE.move_to_end(key)
        return Response(old[1], media_type='audio/wav', headers={'Cache-Control': 'private, no-store'})
    if old:
        _TTS_CACHE_BYTES -= len(_TTS_CACHE.pop(key)[1])
    try:
        async with httpx.AsyncClient(timeout=25) as cl:
            r = await cl.post(s.ai_base_url.rstrip('/') + '/audio/speech',
                headers={'Authorization': f'Bearer {s.ai_api_key}'},
                json={'model': 'canopylabs/orpheus-v1-english', 'input': req.text,
                      'voice': req.voice, 'response_format': 'wav'})
            _remember_budget(r.headers)
    except httpx.HTTPError:
        raise HTTPException(503, 'Server voice unavailable. Use your device voice.')
    if r.status_code == 429:
        raise HTTPException(429, 'Free server voice quota reached. Use your device voice.')
    if r.status_code != 200:
        # This includes model_terms_required. No switch/redeploy is needed after org acceptance.
        raise HTTPException(503, 'Server voice not ready. Use your device voice for now.')
    data = r.content
    if not data.startswith(b'RIFF') or data[8:12] != b'WAVE' or len(data) > 2 * 1024 * 1024:
        raise HTTPException(503, 'Server voice returned invalid audio. Use your device voice.')
    # Groq may return streaming RIFF/data lengths. Fix them for native players.
    import struct
    wav = bytearray(data)
    struct.pack_into('<I', wav, 4, len(wav) - 8)
    pos = 12
    while pos + 8 <= len(wav):
        size = struct.unpack_from('<I', wav, pos + 4)[0]
        if wav[pos:pos + 4] == b'data':
            struct.pack_into('<I', wav, pos + 4, len(wav) - pos - 8)
            break
        pos += 8 + size + (size % 2)
    data = bytes(wav)
    _TTS_CACHE[key] = (time.monotonic(), data)
    _TTS_CACHE_BYTES += len(data)
    while _TTS_CACHE and (_TTS_CACHE_BYTES > _TTS_MAX_CACHE_BYTES or len(_TTS_CACHE) > 48):
        _, (_, dropped) = _TTS_CACHE.popitem(last=False)
        _TTS_CACHE_BYTES -= len(dropped)
    return Response(data, media_type='audio/wav', headers={'Cache-Control': 'private, no-store'})
