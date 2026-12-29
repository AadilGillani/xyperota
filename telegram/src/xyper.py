#!/usr/bin/env python3
"""Shared XyperUpdateBot logic: validation, original post templates, feed adapters.
Stdlib only. No secrets in code. Inspiration: public channel formats only;
no posts/media copied from other channels. Credit feed sources in posts."""
import hashlib, html, json, os, re, urllib.parse, urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone, timedelta

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FOOTER = "🖤💙 @xyperota · @xyperotacommunity · xyperota.app"
def load(p):
    with open(os.path.join(ROOT, p)) as f: return json.load(f)
def esc(s): return html.escape(str(s or ""))
def http(url, headers=None):
    req = urllib.request.Request(url, headers={"User-Agent": "XyperUpdateBot/2.0 (+https://xyperota.app)", **(headers or {})})
    with urllib.request.urlopen(req, timeout=30) as r: return r.read()
def allowed(url, domains):
    host = urllib.parse.urlparse(url or "").hostname or ""
    return bool(host) and any(host == d or host.endswith("." + d) for d in domains)

DOWNLOADS = [("recovery_url","📥 Recovery ROM"),("incremental_url","📥 Incremental OTA"),
             ("fastboot_url","📥 Fastboot ROM"),("apk_url","🔗 Download APK"),
             ("certificate_url","🏷️ Certificate"),("url","🔗 Source")]
def buttons(item, domains):
    rows = [[{"text": label, "url": item[key]}] for key, label in DOWNLOADS
            if item.get(key) and allowed(item[key], domains)]
    rows.append([{"text":"🖤💙 XyperOTA","url":"https://t.me/xyperota"},
                 {"text":"👥 Community","url":"https://t.me/xyperotacommunity"}])
    return {"inline_keyboard": rows}

def validate(item, domains):
    k = item.get("kind","")
    if not item.get("url") or not allowed(item["url"], domains): return "source url missing/not allowlisted"
    for key,_ in DOWNLOADS:
        if item.get(key) and not allowed(item[key], domains): return f"{key} not allowlisted"
    if item.get("md5") and not re.fullmatch(r"[0-9a-fA-F]{32}", str(item["md5"])): return "bad md5"
    if item.get("sha256") and not re.fullmatch(r"[0-9a-fA-F]{64}", str(item["sha256"])): return "bad sha256"
    if k in ("ota_build","internal_build","tracker_build") and not all(item.get(x) for x in ("device","build","region")):
        return f"{k} needs device/build/region"
    if item.get("incremental_url") and not item.get("from_build"): return "incremental needs from_build"
    if item.get("fastboot_url") and ".tgz" not in item["fastboot_url"].lower(): return "fastboot must be .tgz"
    if k == "system_app" and not all(item.get(x) for x in ("app","version")): return "system_app needs app/version"
    if k == "certification" and not all(item.get(x) for x in ("model","authority")): return "certification needs model/authority"
    if k == "news" and not item.get("title"): return "news needs title"
    return None

def _lines(*xs): return "\n".join(x for x in xs if x)
def fmt(item):
    """Original XyperOTA templates, shaped by the examples Aadil supplied."""
    k = item["kind"]; g = lambda x: esc(item.get(x))
    if k in ("ota_build","tracker_build"):
        tag = f"#{esc(item.get('codename_tag') or item.get('codename',''))}" if item.get("codename") else ""
        return _lines(
            f"<b>{g('device')} - {g('region')} - {g('build')}" + (f" (Android {g('android')})" if item.get("android") else "") + "</b>",
            f"📆 {g('date')} 📱 {tag}" if item.get("date") or tag else "",
            f"Type: <b>{g('ota_type') or 'Stable Recovery'}</b>" + (f" · Size: {g('size')}" if item.get("size") else ""),
            f"From build: <code>{g('from_build')}</code>" if item.get("from_build") else "",
            f"📝 <b>Changelog:</b>\n{g('changelog')[:900]}" if item.get("changelog") else "",
            f"MD5: <code>{g('md5')}</code>" if item.get("md5") else "",
            "⚠️ Verify device/codename/region + checksum before flashing. Incremental OTA only from the exact From build.",
            f"Source: {g('source_name') or g('url')}", FOOTER)
    if k == "internal_build":
        return _lines(
            f"<b>{g('device')} - {g('region')} - {g('build')}" + (f" (Android {g('android')})" if item.get("android") else "") + "</b>",
            "🚨 <b>New internal test version detected!</b> #internal",
            f"📆 {g('date')} 📱 #{g('codename')}" if item.get("date") or item.get("codename") else "",
            "🔒 Internal/private tracking only — not a public release, do not flash unless you know exactly what you are doing.",
            f"Source: {g('source_name') or g('url')}", FOOTER)
    if k == "system_app":
        return _lines(
            f"<b>New {g('app')} Update 👇</b>",
            f"🗞 <code>{g('version')}</code>",
            f"🌏 Region: {g('region') or 'Universal'}",
            f"🗃 Size: {g('size')}" if item.get("size") else "",
            f"📦 Package: <code>{g('package')}</code>" if item.get("package") else "",
            f"✨ {g('notes')[:500]}" if item.get("notes") else "",
            "⚠️ Check region/Android/HyperOS compatibility before installing.",
            f"Source: {g('source_name') or g('url')}", FOOTER)
    if k == "certification":
        return _lines(
            f"🏷️ <b>New {g('authority')} certificate added!</b>",
            f"<b>Model:</b> <code>{g('model')}</code>",
            f"<b>Device:</b> {g('device')}" if item.get("device") else "",
            f"<b>Codename:</b> <code>{g('codename')}</code>" if item.get("codename") else "",
            f"<b>Brand:</b> {g('brand')}" if item.get("brand") else "",
            f"<b>Type:</b> {g('cert_type')}" if item.get("cert_type") else "",
            f"<b>Certification:</b> <code>{g('certification')}</code>" if item.get("certification") else "",
            f"<b>Date:</b> {g('date')}" if item.get("date") else "",
            "ℹ️ Certification ≠ launch confirmed. Model identity is provisional until official announcement.",
            f"Source: {g('source_name') or g('url')}", FOOTER)
    if k == "news":
        return _lines(f"📰 <b>{g('title')}</b>",
            f"{g('notes')[:900]}" if item.get("notes") else "",
            f"Source: {g('source_name') or g('url')}", FOOTER)
    if k == "app_release":
        return _lines(f"🚀 <b>XyperOTA release: {g('title')}</b>",
            f"Version: <code>{g('version')}</code>" if item.get("version") else "",
            f"{g('notes')[:800]}" if item.get("notes") else "", FOOTER)
    if k == "dump_metadata":
        return _lines(f"🗄️ <b>Dump metadata: {g('device') or g('title')}</b>",
            f"Codename: <code>{g('codename')}</code> · Build: <code>{g('build')}</code>",
            "Metadata only — no private ROM binaries published.", FOOTER)
    return _lines(f"<b>{g('title') or 'XyperOTA update'}</b>", g("notes")[:800], FOOTER)

def item_key(item):
    raw = "|".join(str(item.get(x,"")) for x in ("kind","url","build","version","model","title"))
    return hashlib.sha256(raw.encode()).hexdigest()

# ---- Feed adapters (verified/public sources only; see config/sources.json) ----
def fetch_github_releases(source, since):
    tok=os.environ.get("GITHUB_TOKEN",""); data = json.loads(http(f"https://api.github.com/repos/{source['repo']}/releases?per_page=30", {"Authorization": f"Bearer {tok}"} if tok else None))
    out = []
    for r in data:
        dt = datetime.fromisoformat(r["published_at"].replace("Z","+00:00"))
        if dt < since: continue
        out.append({"kind": source["kind"], "title": r["name"] or r["tag_name"],
                    "version": r["tag_name"], "url": r["html_url"],
                    "notes": (r.get("body") or "")[:500], "date": r["published_at"][:10],
                    "source_name": "GitHub"})
    return out

def fetch_json_feed(source, since):
    url = os.environ.get(source.get("url_env",""), "") or source.get("url","")
    if not url: print(f"skip {source['id']}: {source.get('url_env')} not set"); return []
    data = json.loads(http(url))
    rows = data if isinstance(data, list) else data.get("items", [])
    out = []
    for r in rows:
        r = dict(r); r.setdefault("kind", source["kind"])
        if r.get("date"):
            try:
                if datetime.fromisoformat(str(r["date"]).replace("Z","+00:00")) < since: continue
            except ValueError: pass
        out.append(r)
    return out

def fetch_rss(source, since):
    """RSS adapter e.g. XM Firmware Updater per-device feeds / news feeds.
    Items keep title+link+summary only; downloads must come from structured
    fields in a JSON feed, never guessed from RSS text."""
    url = os.environ.get(source.get("url_env",""), "") or source.get("url","")
    if not url: print(f"skip {source['id']}: {source.get('url_env')} not set"); return []
    root = ET.fromstring(http(url)); out = []
    for it in root.iter("item"):
        get = lambda t: (it.findtext(t) or "").strip()
        out.append({"kind": source["kind"], "title": get("title"), "url": get("link"),
                    "notes": re.sub("<[^>]+>","", get("description"))[:600],
                    "date": get("pubDate")[:16], "source_name": source.get("name","RSS")})
    return out

FETCHERS = {"github_releases": fetch_github_releases, "json_feed": fetch_json_feed, "rss": fetch_rss}
def fetch(source, since):
    fn = FETCHERS.get(source["type"])
    if not fn: print(f"unknown source type {source['type']}"); return []
    return fn(source, since)
