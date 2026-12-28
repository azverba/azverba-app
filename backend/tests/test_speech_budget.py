"""The server voice has a daily allowance of 100 requests on the free tier, shared by everyone.

One interview is about twelve requests, so the guard keeps one interview in reserve and says so in
a sentence, rather than letting a call collapse mid-question or failing silently into a voice the
learner did not choose.
"""

from app.routers import speech as SP


def test_budget_is_reported_and_reserve_is_kept(client, user):
    uid, headers = user
    # Nothing measured yet: the client must not be told the voice is gone.
    SP._VOICE_BUDGET.update(remaining=None, limit=None, reset=None)
    r = client.get('/speech/voice-budget', headers=headers)
    assert r.status_code == 200
    body = r.json()
    assert body['remaining'] is None
    assert body['server_voice_available'] is True
    assert body['reserve'] == SP.VOICE_RESERVE

    # Measured, with plenty left.
    SP._VOICE_BUDGET.update(remaining=88, limit=100, reset=10368)
    body = client.get('/speech/voice-budget', headers=headers).json()
    assert body == {
        'remaining': 88,
        'limit': 100,
        'reset_seconds': 10368,
        'reserve': SP.VOICE_RESERVE,
        'server_voice_available': True,
    }

    # Down to the reserve: one interview left, so a new call is told to use the phone's voice.
    SP._VOICE_BUDGET.update(remaining=SP.VOICE_RESERVE, limit=100, reset=60)
    body = client.get('/speech/voice-budget', headers=headers).json()
    assert body['server_voice_available'] is False


def test_synthesis_refuses_when_the_allowance_is_spent(client, user):
    uid, headers = user
    SP._VOICE_BUDGET.update(remaining=SP.VOICE_RESERVE - 1, limit=100, reset=60)
    r = client.post('/speech/synthesize', headers=headers, json={'text': 'Say this out loud.', 'voice': 'troy'})
    assert r.status_code == 429
    assert 'used up for today' in r.json()['detail']
    assert 'tomorrow' in r.json()['detail']


def test_reset_header_is_read_as_seconds():
    assert SP._reset_seconds('2h52m48s') == 10368
    assert SP._reset_seconds('48s') == 48
    assert SP._reset_seconds('') is None
