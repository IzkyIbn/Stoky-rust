"""Banyak kunci Gemini: pengumpulan, giliran, dan cooldown (port dari worker.js v10)."""
import json
import math
import re
import threading
import time

MAX_API_KEYS, MAX_KEY_ROTATIONS, MAX_GEMINI_CALLS, MAX_PARALLEL_KEYS = 32, 3, 40, 4
COOLDOWN_QUOTA_S, COOLDOWN_INVALID_S, COOLDOWN_MAX_S = 60.0, 600.0, 900.0

_lock = threading.Lock()
_cooldowns = {}          # nilai kunci -> (bebas_pada, jenis)
_lease = [0]


def reset():
    with _lock:
        _cooldowns.clear()
        _lease[0] = 0


def _clean(v):
    return re.sub(r"[\"'\[\]{}]|\s+", "", "" if v is None else str(v))


def _split_list(raw):
    text = str(raw or "").strip()
    if not text:
        return []
    if text[0] in "[{":
        try:
            parsed = json.loads(text)
            return [_clean(x) for x in (parsed.values() if isinstance(parsed, dict) else parsed)]
        except ValueError:
            pass
    return [_clean(x) for x in re.split(r"[\s,;]+", text)]


def collect(env):
    keys, seen = [], set()

    def add(value, name):
        v = _clean(value)
        if len(v) >= 4 and v not in seen:
            seen.add(v)
            keys.append({"value": v, "name": name, "label": f"kunci #{len(keys) + 1}"})

    add(env.get("GEMINI_API_KEY"), "GEMINI_API_KEY")
    add(env.get("AI_API_KEY"), "AI_API_KEY")
    for i in range(1, MAX_API_KEYS + 1):
        for name in (f"GEMINI_API_KEY{i}", f"GEMINI_API_KEY_{i}", f"AI_API_KEY{i}", f"AI_API_KEY_{i}"):
            add(env.get(name), name)
    for name in ("GEMINI_API_KEYS", "AI_API_KEYS", "GEMINI_KEYS"):
        for v in _split_list(env.get(name)):
            add(v, name)
    for name in sorted(n for n in env if re.match(r"^(?:AI|GEMINI)_API_KEY(?:_?\d+)?\Z", n)):
        add(env[name], name)
    return keys


def cooling_left(key):
    with _lock:
        until = _cooldowns.get(key["value"], (0, ""))[0]
    return max(0.0, until - time.time())


def is_cooling(key):
    return cooling_left(key) > 0


def cool(key, err, env):
    """Beri cooldown sesuai jenis error. Saran Retry-After hanya boleh memperpanjang."""
    kind = err.kind
    try:
        base = float(env.get("AI_KEY_INVALID_COOLDOWN_MS" if kind == "key" else "AI_KEY_COOLDOWN_MS")) / 1000.0
        if not (math.isfinite(base) and base >= 0):
            raise ValueError
    except (TypeError, ValueError):
        base = COOLDOWN_INVALID_S if kind == "key" else COOLDOWN_QUOTA_S if kind == "quota" else 0.0
    seconds = min(max(err.retry_after, base), COOLDOWN_MAX_S)
    with _lock:
        if seconds > 0:
            _cooldowns[key["value"]] = (time.time() + seconds, kind)
        else:
            _cooldowns.pop(key["value"], None)
    return seconds


def rotation(keys, start):
    healthy = [k for k in keys if not is_cooling(k)]
    if not healthy:
        return []
    start %= len(healthy)
    return healthy[start:] + healthy[:start]


def soonest(keys):
    return min(keys, key=cooling_left) if keys else None


def candidates(keys, start):
    """(giliran kunci sehat, kandidat yang dicoba). Semua cooldown -> yang paling cepat bebas."""
    order = rotation(keys, start)
    return order, order or ([soonest(keys)] if keys else [])


def lease(keys):
    if len(keys) <= 1:
        return 0
    with _lock:
        _lease[0] += 1
        return _lease[0] - 1


def summary(keys):
    cooling = []
    for k in keys:
        left = cooling_left(k)
        if left > 0:
            with _lock:
                kind = _cooldowns.get(k["value"], (0, "-"))[1]
            cooling.append({"label": k["label"], "name": k["name"], "reason": kind, "retryInSec": math.ceil(left)})
    return {"total": len(keys), "ready": len(keys) - len(cooling), "cooling": cooling}


def parallel_limit(env, keys, photos):
    healthy = max(1, len(rotation(keys, 0)))
    raw = str(env.get("AI_PARALLEL_KEYS") or "").strip().lower()
    try:
        want = min(MAX_PARALLEL_KEYS, healthy) if raw in ("", "auto") else round(float(raw))
    except (ValueError, OverflowError):
        return 1
    return max(1, min(want, MAX_PARALLEL_KEYS, healthy, photos))


class Tally:
    def __init__(self, limit=MAX_GEMINI_CALLS):
        self.n, self.max = 0, limit

    def take(self):
        with _lock:
            if self.n >= self.max:
                return False
            self.n += 1
            return True
