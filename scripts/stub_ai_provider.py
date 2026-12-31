#!/usr/bin/env python3
"""A scripted stand-in for the AI provider, for the acceptance gate on a device.

The acceptance gate used to grade its writing check against a real provider, so the deploy
decision depended on that provider's uptime: on 31 December a 503 from it turned a main-commit
gate red with "provider_failed" while the same code had just passed the same suite. This server
takes its place on the gate's path, and the real provider is exercised by the live AI checks
(.github/workflows/ai-e2e.yml), which are not required for a deploy.

It speaks the OpenAI-compatible shape the backend already parses, and nothing else:

  POST /v1/chat/completions   the completion itself, in one of two modes
  POST /__mode   {"mode": "grade"|"fail", "reset": bool}
                 switch modes; reset restarts the scripted sequence, and only an explicit reset does
  GET  /__stats  the request and failure counts, so the gate can compare them to its own ledger

Modes:
  grade  a scripted sequence: the first graded answer comes back "partly" with one correction,
         every answer after it comes back "meets". The gate walks the app's real flow: read the
         verdict, apply the one fix, check again, and only then is the lesson complete.
  fail   every request answers 503, which is the shape of a provider outage and the shape the
         gate injects to test what the app does when the grading service is down.

What this proves and what it does not: it proves the app's handling of a graded answer and of a
provider failure end to end on a device, deterministically. It cannot prove that the real model
still returns a payload our validator accepts, because the payload is scripted here. That is the
live check's job, and this file is not a substitute for it.

Stdlib only, no dependencies, no key, no network beyond localhost.
"""

from __future__ import annotations

import argparse
import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# The sentence the gate types, and the one span the first scripted answer corrects. The correction
# has to be a span of his own text: the app applies it as an edit, and a correction that is not
# found would test the app's fallback rather than its normal path.
PARTLY = {
    "verdict": "partly",
    "right": ["You named the lot and the sample.", "You said what is on hold."],
    "wrong": [{"what": "The hold is stated twice", "why": "Say it once, in one sentence."}],
    "correction": {
        "original": "is on hold",
        "corrected": "is still on hold",
        "why": "One short sentence carries the hold, and 'still' shows it has not lifted.",
    },
    "checks": {"states_observation": True, "no_invented_cause": True,
               "names_lot_and_sample": True, "grammatical": True},
    "model_answer": ("Incoming inspection found eight scratched housings in slot H81. "
                     "The slot is still on hold and the batch is in the hold area. "
                     "Could you confirm the expected delivery date for replacement housings?"),
}

MEETS = {
    "verdict": "meets",
    "right": ["You named the lot and the sample.", "You asked the one question the task needed."],
    "wrong": [],
    "correction": {
        "original": "is still on hold",
        "corrected": "is still on hold",
        "why": "Nothing to fix: the sentence does the task.",
    },
    "checks": {"states_observation": True, "no_invented_cause": True,
               "names_lot_and_sample": True, "grammatical": True},
    "model_answer": ("Incoming inspection found eight scratched housings in slot H81. "
                     "The slot is still on hold and the batch is in the hold area. "
                     "Could you confirm the expected delivery date for replacement housings?"),
}

STATE = {"mode": "grade", "requests": 0, "failures": 0, "grades": 0}
LOCK = threading.Lock()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt: str, *args) -> None:
        # One line per request, with the mode it was answered in: the run log is the evidence.
        print(f"stub: {self.command} {self.path} mode={STATE['mode']} " + (fmt % args), flush=True)

    def _raw_body(self) -> bytes:
        """The request body, chunked or not.

        The app's HTTP client sends chunked bodies. Reading only Content-Length leaves that body in
        the socket, where it is parsed as the next request line: the run log filled with
        "Bad request version" lines, and the client saw a 400 it never asked for on a connection it
        was still using. Every response now closes the connection as well, so nothing is left over.
        """
        if "chunked" in (self.headers.get("Transfer-Encoding") or "").lower():
            chunks = []
            while True:
                line = self.rfile.readline(65536).strip()
                if not line:
                    break
                try:
                    size = int(line.split(b";")[0], 16)
                except ValueError:
                    break
                if size == 0:
                    self.rfile.readline(65536)
                    break
                chunks.append(self.rfile.read(size))
                self.rfile.read(2)
            return b"".join(chunks)
        length = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(length) if length else b""

    def _send(self, status: int, body: dict) -> None:
        raw = json.dumps(body).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Connection", "close")
        self.close_connection = True
        self.end_headers()
        self.wfile.write(raw)

    def _body(self) -> dict:
        raw = self._raw_body()
        try:
            parsed = json.loads(raw or b"{}")
        except ValueError:
            return {}
        return parsed if isinstance(parsed, dict) else {}

    def do_GET(self) -> None:  # noqa: N802 - the name is the HTTP method
        if self.path == "/__stats":
            with LOCK:
                self._send(200, dict(STATE))
            return
        self._send(404, {"error": {"message": f"no route {self.path}"}})

    def do_POST(self) -> None:  # noqa: N802 - the name is the HTTP method
        if self.path == "/__mode":
            # The body is read once: a second read on the same request blocks on bytes that have
            # already been consumed, which is a hang rather than an error.
            data = self._body()
            wanted = str(data.get("mode") or "")
            if wanted not in ("grade", "fail"):
                self._send(400, {"error": {"message": "mode must be grade or fail"}})
                return
            reset = bool(data.get("reset"))
            with LOCK:
                STATE["mode"] = wanted
                # The sequence is reset only when the caller asks for it. Switching back to grade
                # must NOT restart it: after an outage the learner's next check is the same answer
                # being read again, and it should get the answer the sequence had reached, not a
                # fresh "partly" that leaves the lesson uncrossable.
                if reset:
                    STATE["grades"] = 0
                current = dict(STATE)
            print(f"stub: mode set to {wanted}", flush=True)
            self._send(200, current)
            return

        if self.path.rstrip("/").endswith("/chat/completions"):
            with LOCK:
                STATE["requests"] += 1
                mode = STATE["mode"]
                if mode == "fail":
                    STATE["failures"] += 1
                    failures = STATE["failures"]
            if mode == "fail":
                # The provider-outage shape: a 5xx, which the backend reports as a failed attempt
                # and the app reports as a check that did not finish.
                self._send(503, {"error": {"message": f"scripted provider failure #{failures}",
                                           "type": "service_unavailable"}})
                return
            with LOCK:
                STATE["grades"] += 1
                attempt = STATE["grades"]
            payload = PARTLY if attempt == 1 else MEETS
            self._send(200, {
                "id": f"stub-{attempt}",
                "object": "chat.completion",
                "model": "stub-grader",
                "choices": [{"index": 0, "finish_reason": "stop",
                             "message": {"role": "assistant",
                                         "content": json.dumps(payload)}}],
                "usage": {"prompt_tokens": 150, "completion_tokens": 90},
            })
            return

        self._send(404, {"error": {"message": f"no route {self.path}"}})


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=9100)
    parser.add_argument("--host", default="127.0.0.1")
    args = parser.parse_args()
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"stub: listening on http://{args.host}:{args.port} in mode {STATE['mode']}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
