#!/usr/bin/env python3
"""XyperUpdateBot channel automation (GitHub Actions, every 15 min).
Real verified feeds only: XMFU latest.yml OTA/internal, MemeOS system apps,
Google Play certification, XimiTimes news, XyperOTA GitHub releases.
No test posts: `test` only previews newest real items, never sends.
Usage: python3 src/automation.py run|backfill|test [--days N] [--kind KIND] [--limit N]
backfill = ALL previous available in feeds (capped per kind per run,
dedupe state persists, so repeated runs keep filling history)."""
import argparse, json, os, sys, time, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from xyper import ROOT, load, fmt, buttons, validate, fetch, item_key

def send(chat, text, markup=None):
    if os.environ.get("DRY_RUN", "1") == "1":
        print(f"[DRY-RUN] -> {chat}\n{text}\nButtons: {json.dumps(markup)}\n---"); return True
    token = os.environ.get("TELEGRAM_BOT_TOKEN")
    if not token: raise SystemExit("TELEGRAM_BOT_TOKEN secret missing")
    payload = {"chat_id": chat, "text": text, "parse_mode": "HTML", "disable_web_page_preview": "false"}
    if markup: payload["reply_markup"] = json.dumps(markup)
    req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage",
                                 data=urllib.parse.urlencode(payload).encode())
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            ok = json.loads(r.read().decode()).get("ok")
    except Exception as e:
        print(f"send failed -> {chat}: {e}"); return False
    print(f"sent -> {chat}: {ok}")
    time.sleep(1.2)  # Telegram flood safety
    return bool(ok)

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("cmd", choices=["run", "backfill", "test"])
    ap.add_argument("--days", type=int, default=7); ap.add_argument("--kind", default="")
    ap.add_argument("--limit", type=int, default=0, help="max posts per kind this run")
    a = ap.parse_args()
    channels, sources = load("config/channels.json"), load("config/sources.json")
    limit = a.limit or (25 if a.cmd == "backfill" else 5)
    if a.cmd == "test":
        os.environ["DRY_RUN"] = "1"  # preview only, NEVER a test post
        limit = min(limit, 2)
    state_path = os.path.join(ROOT, "data/state.json")
    state = json.load(open(state_path)) if os.path.exists(state_path) else {"seen": []}
    seen = set(state["seen"])
    # backfill = all previous available; run = recent window
    since = datetime.now(timezone.utc) - timedelta(days=36500 if a.cmd in ("backfill",) else a.days)
    if a.cmd == "test":
        since = datetime.now(timezone.utc) - timedelta(days=30)
    sent = skipped = 0; per_kind = {}
    for source in sources["sources"]:
        if not source.get("enabled"): print(f"disabled: {source['id']}"); continue
        if a.kind and source["kind"] != a.kind: continue
        try: items = fetch(source, since)
        except Exception as e: print(f"source {source['id']} failed: {e}"); continue
        print(f"source {source['id']}: {len(items)} items")
        for item in items:
            if per_kind.get(item["kind"], 0) >= limit: continue
            err = validate(item, sources["allowlist_domains"])
            if err: print(f"skip invalid {item.get('title') or item.get('build')}: {err}"); skipped += 1; continue
            key = item_key(item)
            if key in seen: continue
            targets = channels["routing"].get(item["kind"], ["main"])
            if item["kind"] == "internal_build": targets = ["internal_tracker"]  # hard safety, never public
            if item["kind"] == "ota_build" and item.get("region") == "India":
                targets = targets + ["pakistan_india"]
            delivered = False
            for t in targets:
                c = channels["channels"][t]
                chat = c.get("chat") or os.environ.get(c.get("env", ""), "")
                if not chat: print(f"skip {t}: chat env {c.get('env')} not set"); continue
                if send(chat, fmt(item), buttons(item, sources["allowlist_domains"])):
                    delivered = True; sent += 1
            if delivered:
                seen.add(key); per_kind[item["kind"]] = per_kind.get(item["kind"], 0) + 1
    state["seen"] = sorted(seen)[-60000:]
    if os.environ.get("DRY_RUN", "1") != "1":
        json.dump(state, open(state_path, "w"), indent=2)
    print(f"done: sent={sent} per_kind={per_kind} skipped_invalid={skipped} seen={len(seen)}")

if __name__ == "__main__": main()
