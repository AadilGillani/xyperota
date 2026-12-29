#!/usr/bin/env python3
"""XyperUpdateBot channel automation (GitHub Actions, every 15 min).
Real verified feeds only. No test posts: `test` only previews, never sends.
Usage: python3 src/automation.py run|backfill|test [--days N] [--kind KIND] [--limit N]

429 fix (2026-12-29): honour Telegram parameters.retry_after, pace sends
(SEND_DELAY_SECONDS, default 3.5s), retry 429/5xx/network, prioritise
system_app + internal_build first so OTA backfill cannot starve them,
cap backfill 10/kind and run 3/kind by default, and dedupe PER TARGET
("key@target") so a channel that got 429 is retried next run instead of
being marked seen because another channel succeeded. Legacy bare keys
(pre-fix state) count as delivered to all targets to avoid duplicate spam;
set REPLAY_LEGACY_TARGETS=download,pakistan_india to re-send legacy items
only to those targets once (then per-target keys take over).
Internal builds: private only, need TELEGRAM_CHAT_INTERNAL secret (numeric
-100... chat id of the private channel, bot must be admin). Without it they
stay unseen and retry every run; they are never routed public."""
import argparse, json, os, sys, time, urllib.error, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from xyper import ROOT, load, fmt, buttons, validate, fetch, item_key

SEND_DELAY = float(os.environ.get("SEND_DELAY_SECONDS", "3.5"))
MAX_RETRIES = int(os.environ.get("SEND_MAX_RETRIES", "4"))
_last_send = 0.0
PRIORITY = {"system_app": 0, "internal_build": 1, "certification": 2,
            "ota_build": 3, "tracker_build": 3, "app_release": 4, "news": 5}

def parse_retry_after(body):
    """Telegram 429 body -> retry_after seconds (default 30)."""
    try:
        return int(json.loads(body).get("parameters", {}).get("retry_after", 30))
    except Exception:
        return 30

def target_seen(seen, key, target, replay_legacy=()):
    if f"{key}@{target}" in seen:
        return True
    return key in seen and target not in replay_legacy  # legacy bare key

def _pace():
    global _last_send
    wait = SEND_DELAY - (time.monotonic() - _last_send)
    if wait > 0:
        time.sleep(wait)
    _last_send = time.monotonic()

def send(chat, text, markup=None):
    if os.environ.get("DRY_RUN", "1") == "1":
        print(f"[DRY-RUN] -> {chat}\n{text}\nButtons: {json.dumps(markup)}\n---"); return True
    token = os.environ.get("TELEGRAM_BOT_TOKEN")
    if not token: raise SystemExit("TELEGRAM_BOT_TOKEN secret missing")
    payload = {"chat_id": chat, "text": text, "parse_mode": "HTML", "disable_web_page_preview": "false"}
    if markup: payload["reply_markup"] = json.dumps(markup)
    for attempt in range(1, MAX_RETRIES + 1):
        _pace()
        req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage",
                                     data=urllib.parse.urlencode(payload).encode())
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                ok = json.loads(r.read().decode()).get("ok")
            print(f"sent -> {chat}: {ok}"); return bool(ok)
        except urllib.error.HTTPError as e:
            body = e.read().decode(errors="ignore")
            if e.code == 429 and attempt < MAX_RETRIES:
                wait = parse_retry_after(body) + 2
                print(f"429 -> {chat}: retry_after, sleeping {wait}s (attempt {attempt}/{MAX_RETRIES})")
                time.sleep(wait); continue
            if e.code >= 500 and attempt < MAX_RETRIES:
                wait = 5 * attempt
                print(f"{e.code} -> {chat}: sleeping {wait}s (attempt {attempt}/{MAX_RETRIES})")
                time.sleep(wait); continue
            print(f"send failed -> {chat}: HTTP {e.code} {body[:200]}"); return False
        except Exception as e:
            if attempt < MAX_RETRIES:
                wait = 5 * attempt
                print(f"send error -> {chat}: {e}; sleeping {wait}s (attempt {attempt}/{MAX_RETRIES})")
                time.sleep(wait); continue
            print(f"send failed -> {chat}: {e}"); return False
    return False

def save_state(path, seen):
    tmp = path + ".tmp"
    with open(tmp, "w") as f:
        json.dump({"seen": sorted(seen)[-60000:]}, f, indent=2)
    os.replace(tmp, path)

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("cmd", choices=["run", "backfill", "test"])
    ap.add_argument("--days", type=int, default=7); ap.add_argument("--kind", default="")
    ap.add_argument("--limit", type=int, default=0, help="max posts per kind this run")
    a = ap.parse_args()
    channels, sources = load("config/channels.json"), load("config/sources.json")
    limit = a.limit or (10 if a.cmd == "backfill" else 3)
    if a.cmd == "test":
        os.environ["DRY_RUN"] = "1"  # preview only, NEVER a test post
        limit = min(limit, 2)
    dry = os.environ.get("DRY_RUN", "1") == "1"
    replay_legacy = tuple(x.strip() for x in os.environ.get("REPLAY_LEGACY_TARGETS", "").split(",") if x.strip())
    state_path = os.path.join(ROOT, "data/state.json")
    state = json.load(open(state_path)) if os.path.exists(state_path) else {"seen": []}
    seen = set(state["seen"])
    since = datetime.now(timezone.utc) - timedelta(days=36500 if a.cmd in ("backfill",) else a.days)
    if a.cmd == "test":
        since = datetime.now(timezone.utc) - timedelta(days=30)
    collected = []
    for source in sources["sources"]:
        if not source.get("enabled"): print(f"disabled: {source['id']}"); continue
        if a.kind and source["kind"] != a.kind: continue
        try: items = fetch(source, since)
        except Exception as e: print(f"source {source['id']} failed: {e}"); continue
        print(f"source {source['id']}: {len(items)} items")
        collected.extend(items)
    collected.sort(key=lambda it: PRIORITY.get(it.get("kind", ""), 9))  # stable: newest first within kind
    sent = failed = skipped = no_chat = 0; per_kind = {}
    for item in collected:
        if per_kind.get(item["kind"], 0) >= limit: continue
        err = validate(item, sources["allowlist_domains"])
        if err: print(f"skip invalid {item.get('title') or item.get('build')}: {err}"); skipped += 1; continue
        key = item_key(item)
        targets = channels["routing"].get(item["kind"], ["main"])
        if item["kind"] == "internal_build": targets = ["internal_tracker"]  # hard safety, never public
        if item["kind"] == "ota_build" and item.get("region") == "India":
            targets = targets + ["pakistan_india"]
        pending = [t for t in targets if not target_seen(seen, key, t, replay_legacy)]
        if not pending: continue
        delivered_any = False
        for t in pending:
            c = channels["channels"][t]
            # env (numeric chat id secret) overrides @handle: handles for
            # system_apps/dumps may not be saved/live yet, numeric id always works
            chat = os.environ.get(c.get("env", ""), "") or c.get("chat")
            if not chat:
                no_chat += 1
                print(f"BLOCKER skip {t}: chat env {c.get('env')} not set "
                      f"(item stays unseen, will retry; internal builds need the private channel numeric id secret)")
                continue
            if send(chat, fmt(item), buttons(item, sources["allowlist_domains"])):
                seen.add(f"{key}@{t}"); sent += 1; delivered_any = True
                if not dry: save_state(state_path, seen)  # persist per delivery: no duplicates on crash
            else:
                failed += 1
                print(f"FAILED {item['kind']} -> {t}: not marked seen, retries next run")
        if delivered_any:
            per_kind[item["kind"]] = per_kind.get(item["kind"], 0) + 1
    if not dry: save_state(state_path, seen)
    print(f"done: sent={sent} failed={failed} no_chat={no_chat} per_kind={per_kind} "
          f"skipped_invalid={skipped} seen={len(seen)}")

if __name__ == "__main__": main()
