"""Server HTTP (WSGI) untuk Worker Stoky. Jalankan: python -m stoky_worker  (env: GEMINI_API_KEY, APP_TOKEN, GEMINI_MODEL, PORT)."""
import json
import os
import urllib.error
import urllib.request
from wsgiref.simple_server import make_server

from .core import CORS, handle

MAX_BODY = 40 * 1024 * 1024


def real_fetch(url, method, headers, body, timeout):
    req = urllib.request.Request(url, data=body.encode("utf-8") if body is not None else None, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace"), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace"), dict(e.headers or {})


def make_app(env=None, fetch=real_fetch):
    def app(environ, start_response):
        e = env if env is not None else dict(os.environ)
        hdrs = {k[5:].replace("_", "-").lower(): v for k, v in environ.items() if k.startswith("HTTP_")}
        try:
            n = int(environ.get("CONTENT_LENGTH") or 0)
        except ValueError:
            n = 0
        raw = environ["wsgi.input"].read(min(n, MAX_BODY)) if n else b""
        status, data = handle(environ["REQUEST_METHOD"], hdrs, raw, e, fetch)
        payload = b"" if data is None else json.dumps(data, ensure_ascii=False).encode("utf-8")
        headers = list(CORS.items()) + [("Content-Type", "application/json; charset=utf-8"), ("Cache-Control", "no-store"),
                                        ("Content-Length", str(len(payload)))]
        start_response(f"{status} {'OK' if status < 400 else 'Error'}", headers)
        return [payload]
    return app


def main():
    port = int(os.environ.get("PORT", "8080"))
    print(f"Stoky worker (Python) di http://0.0.0.0:{port}")
    make_server("0.0.0.0", port, make_app()).serve_forever()
