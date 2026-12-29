#!/usr/bin/env python3
"""XyperUpdateBot channel automation (GitHub Actions / cron).
Sends verified updates to the right XyperOTA channel per kind:
certification, internal (PRIVATE only), system_app, ota/tracker, news, releases.
Dry-run by default; set DRY_RUN=0 + TELEGRAM_BOT_TOKEN secret to go live.
Usage: python3 src/automation.py run|backfill|test [--days N] [--kind KIND]
"""
import argparse, json, os, sys, urllib.parse, urllib.request
from datetime import datetime, timezone, timedelta
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from xyper import ROOT, load, fmt, buttons, validate, fetch, item_key

def send(chat, text, markup=None):
    if os.environ.get("DRY_RUN","1") == "1":
        print(f"[DRY-RUN] -> {chat}\n{text}\nButtons: {json.dumps(markup)}\n---"); return True
    token = os.environ.get("TELEGRAM_BOT_TOKEN")
    if not token: raise SystemExit("TELEGRAM_BOT_TOKEN secret missing")
    payload = {"chat_id": chat, "text": text, "parse_mode": "HTML", "disable_web_page_preview": "false"}
    if markup: payload["reply_markup"] = json.dumps(markup)
    req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage",
                                 data=urllib.parse.urlencode(payload).encode())
    with urllib.request.urlopen(req, timeout=30) as r:
        ok = json.loads(r.read().decode()).get("ok")
    print(f"sent -> {chat}: {ok}"); return bool(ok)

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("cmd", choices=["run","backfill","test"])
    ap.add_argument("--days", type=int, default=7); ap.add_argument("--kind", default="")
    a = ap.parse_args()
    channels, sources = load("config/channels.json"), load("config/sources.json")
    if a.cmd == "test":
        send("@xyperotatesters", "🧪 XyperUpdateBot automation test (dry-run unless DRY_RUN=0)"); return
    state_path = os.path.join(ROOT, "data/state.json")
    state = json.load(open(state_path)) if os.path.exists(state_path) else {"seen": []}
    seen = set(state["seen"])
    since = datetime.now(timezone.utc) - timedelta(days=120 if a.cmd == "backfill" else a.days)
    sent = skipped = 0
    for source in sources["sources"]:
        if not source.get("enabled"): print(f"disabled: {source['id']}"); continue
        if a.kind and source["kind"] != a.kind: continue
        try: items = fetch(source, since)
        except Exception as e: print(f"source {source['id']} failed: {e}"); continue
        for item in items:
            err = validate(item, sources["allowlist_domains"])
            if err: print(f"skip invalid {item.get('title') or item.get('build')}: {err}"); skipped += 1; continue
            key = item_key(item)
            if key in seen: continue
            targets = channels["routing"].get(item["kind"], ["main"])
            if item["kind"] == "internal_build": targets = ["internal_tracker"]  # hard safety, never public
            delivered = False
            for t in targets:
                c = channels["channels"][t]
                chat = c.get("chat") or os.environ.get(c.get("env",""), "")
                if not chat: print(f"skip {t}: chat env {c.get('env')} not set"); continue
                if send(chat, fmt(item), buttons(item, sources["allowlist_domains"])):
                    delivered = True; sent += 1
            if delivered: seen.add(key)
    state["seen"] = sorted(seen)[-8000:]
    if os.environ.get("DRY_RUN","1") != "1":
        json.dump(state, open(state_path,"w"), indent=2)
    print(f"done: sent={sent} skipped_invalid={skipped} seen={len(seen)}")

if __name__ == "__main__": main()
