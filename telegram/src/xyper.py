#!/usr/bin/env python3
"""Shared XyperUpdateBot logic: validation, original post templates, feed adapters.
Stdlib only. No secrets in code. Inspiration: public channel formats only;
no posts/media copied from other channels. Posts link only to xyperota.app
(plus official ROM/APK download buttons); no source-credit lines or source links."""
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
             ("fastboot_url","📥 Fastboot ROM"),("apk_url","🔗 Download APK")]
SITE = "https://xyperota.app"
def site_url(item):
    if item.get("site_url"): return item["site_url"]
    if item.get("kind") == "system_app" and item.get("package"):
        q = urllib.parse.urlencode({"package": item["package"], "version": item.get("version","")})
        return f"{SITE}/system-apps/version.html?{q}"
    if item.get("kind") == "internal_build": return f"{SITE}/internal-tracker.html"
    return SITE + "/"
def buttons(item, domains):
    rows = [[{"text": label, "url": item[key]}] for key, label in DOWNLOADS
            if item.get(key) and allowed(item[key], domains)]
    rows.append([{"text":"🌐 xyperota.app","url":site_url(item)},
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
            "⚠️ Verify device/codename/region + checksum before flashing. Incremental OTA only from the exact From build.", FOOTER)
    if k == "internal_build":
        return _lines(
            f"<b>{g('device')} - {g('region')} - {g('build')}" + (f" (Android {g('android')})" if item.get("android") else "") + "</b>",
            "🚨 <b>New internal test version detected!</b> #internal",
            f"📆 {g('date')} 📱 #{g('codename')}" if item.get("date") or item.get("codename") else "",
            "🔒 Internal/private tracking only — not a public release, do not flash unless you know exactly what you are doing.", FOOTER)
    if k == "system_app":
        return _lines(
            f"<b>New {g('app')} Update 👇</b>",
            f"🗞 <code>{g('version')}</code>",
            f"🌏 Region: {g('region') or 'Universal'}",
            f"🗃 Size: {g('size')}" if item.get("size") else "",
            f"📦 Package: <code>{g('package')}</code>" if item.get("package") else "",
            f"✨ {g('notes')[:500]}" if item.get("notes") else "",
            "⚠️ Check region/Android/HyperOS compatibility before installing.", FOOTER)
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
            "ℹ️ Certification ≠ launch confirmed. Model identity is provisional until official announcement.", FOOTER)
    if k == "news":
        return _lines(f"📰 <b>{g('title')}</b>",
            f"{g('notes')[:900]}" if item.get("notes") else "", FOOTER)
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
    from email.utils import parsedate_to_datetime
    for it in root.iter("item"):
        get = lambda t: (it.findtext(t) or "").strip()
        try:
            dt = parsedate_to_datetime(get("pubDate"))
            if dt < since: continue
            date = dt.date().isoformat()
        except Exception: date = get("pubDate")[:16]
        out.append({"kind": source["kind"], "title": html.unescape(get("title")), "url": get("link"),
                    "notes": html.unescape(re.sub("<[^>]+>","", get("description")))[:600],
                    "date": date, "source_name": source.get("name","RSS")})
    out.sort(key=lambda x: x.get("date") or "", reverse=True)
    return out


# ---- Real verified feeds (enabled 2026-12-29) ----
REGION_SUFFIX = [("_eea_global","EEA"),("_in_global","India"),("_id_global","Indonesia"),
 ("_ru_global","Russia"),("_tr_global","Turkey"),("_tw_global","Taiwan"),
 ("_jp_global","Japan"),("_kr_global","Korea"),("_sg_global","Singapore"),
 ("_global","Global")]
def _region(codename, name):
    for suf,reg in REGION_SUFFIX:
        if codename.endswith(suf): return reg, codename[:-len(suf)]
    return "China", codename
def _is_internal(version):
    m = re.match(r"OS\d+\.0\.(\d+)\.(\d+)\.", version or "")
    return bool(m) and int(m.group(1)) >= 100 and int(m.group(1)) % 100 == 0 and int(m.group(2)) != 0
def parse_xmfu_latest(text):
    rows, cur = [], None
    for line in text.splitlines():
        if line.startswith("- "):
            if cur: rows.append(cur)
            cur = {}
            line = "  " + line[2:]
        if cur is not None and ":" in line:
            k,v = line.strip().split(":",1)
            cur[k.strip()] = v.strip().strip("'\"")
    if cur: rows.append(cur)
    return rows
def fetch_xmfu_latest(source, since):
    """XM Firmware Updater public all-in-one YAML (internal data source only; posts link xyperota.app).
    Groups Recovery+Fastboot of same build into ONE post with both buttons.
    Test/internal builds (OS*.0.100.x etc) -> internal_build, private only."""
    url = os.environ.get(source.get("url_env",""),"") or source.get("url") or "https://raw.githubusercontent.com/XiaomiFirmwareUpdater/miui-updates-tracker/master/data/latest.yml"
    groups = {}
    for r in parse_xmfu_latest(http(url).decode(errors="ignore")):
        if not r.get("version") or not r.get("link"): continue
        try:
            dt = datetime.fromisoformat(r["date"]).replace(tzinfo=timezone.utc)
        except Exception: continue
        if dt < since: continue
        key = (r.get("codename"), r["version"], r.get("branch"))
        g = groups.setdefault(key, dict(r)); g.setdefault("md5", None)
        if g.get("md5") == "null": g["md5"] = None
        if r.get("method") == "Recovery": g["recovery_url"] = r["link"]; g["size"] = r.get("size")
        elif r.get("method") == "Fastboot": g["fastboot_url"] = r["link"]
        if r.get("md5") and r["md5"] != "null": g["md5"] = r["md5"]
    out = []
    for g in groups.values():
        region, base = _region(g.get("codename",""), g.get("name",""))
        device = re.sub(r"\s+(China|Global|EEA|India|Indonesia|Russia|Turkey|Taiwan|Japan|Korea|Singapore)$","",g.get("name",""))
        internal = _is_internal(g["version"]) or g.get("branch") == "Weekly" and _is_internal(g["version"])
        kind = "internal_build" if internal else "ota_build"
        ota_type = {"Stable":"Stable","Weekly":"Weekly / Beta","Public":"Public Beta"}.get(g.get("branch"),g.get("branch") or "Stable")
        methods = " + ".join(x for x,y in [("Recovery",g.get("recovery_url")),("Fastboot",g.get("fastboot_url"))] if y)
        out.append({"kind":kind,"device":device,"region":region,"build":g["version"],
          "android":g.get("android"),"codename":base,"codename_tag":g.get("codename"),
          "date":g.get("date"),"size":g.get("size"),"md5":g.get("md5"),
          "ota_type":f"{ota_type} {methods}".strip(),
          "recovery_url":g.get("recovery_url"),"fastboot_url":g.get("fastboot_url"),
          "url":"https://xmfirmwareupdater.com/hyperos/",
          "source_name":"XM Firmware Updater / XiaomiFirmwareUpdater (data: miui-updates-tracker latest.yml)"})
    out.sort(key=lambda x: x.get("date") or "", reverse=True)
    if source.get("only_kind"): out=[i for i in out if i["kind"]==source["only_kind"]]
    return out

SYSTEM_APP_WATCHLIST = [
 ("HyperOS Launcher","com.miui.home"),("HyperOS Security","com.miui.securitycenter"),
 ("HyperOS Gallery","com.miui.gallery"),("HyperOS Camera","com.android.camera"),
 ("HyperOS Settings","com.android.settings"),("HyperOS Updater","com.android.updater"),
 ("System Service Plugin","com.miui.system"),("HyperOS Notes","com.miui.notes"),
 ("HyperOS Weather","com.miui.weather2"),("HyperOS Clock","com.android.deskclock"),
 ("HyperOS Calculator","com.miui.calculator"),("HyperOS Compass","com.miui.compass"),
 ("HyperOS Files","com.android.fileexplorer"),("HyperOS Themes","com.android.thememanager"),
 ("HyperOS Browser","com.mi.globalbrowser"),("HyperOS Wallet","com.mipay.wallet"),
 ("Mi AI","com.miui.voiceassist"),("HyperOS AOD","com.miui.aod"),
 ("HyperOS Screenshot","com.miui.screenshot"),("HyperOS Screen Recorder","com.miui.screenrecorder"),
 ("HyperOS Cleaner","com.miui.cleanmaster"),("HyperOS Feedback","com.miui.bugreport"),
 ("System Security Components","com.miui.guardprovider"),("HyperOS PowerKeeper","com.miui.powerkeeper"),
 ("Xiaomi System Apps Updater","com.xiaomi.market"),("HyperOS Mi Drive","com.miui.cloudservice"),
]
def fetch_memeos_system_apps(source, since):
    """MemeOS/MobileOS Updates public app pages: latest version/size/dateModified.
    Button links to our own xyperota.app system-app version page."""
    out = []
    for app, pkg in SYSTEM_APP_WATCHLIST:
        url = f"https://memeosupdates.com/apps/{pkg}/"
        try: page = http(url).decode(errors="ignore")
        except Exception as e: print(f"system app {pkg} failed: {e}"); continue
        m = re.search(r"Latest HyperOS Version:\s*([^<]+)", page) or re.search(r"<title>[^<]*?\s([\w.\-]+)\s+APK Download", page)
        if not m: continue
        version = m.group(1).strip()
        size = (re.search(r'"Size":"([^"]+)"', page) or [None,None])[1]
        date = (re.search(r'"dateModified":"(\d{4}-\d{2}-\d{2})"', page) or [None,None])[1]
        if date:
            try:
                if datetime.fromisoformat(date).replace(tzinfo=timezone.utc) < since: continue
            except Exception: pass
        own = f"{SITE}/system-apps/version.html?" + urllib.parse.urlencode({"package":pkg,"version":version})
        out.append({"kind":"system_app","app":app,"version":version,"package":pkg,
          "region":"Universal / China","size":size,"date":date,"apk_url":own,"site_url":own,"url":url,
          "source_name":"MobileOS Updates (MemeOS)"})  # internal audit only, never rendered
    out.sort(key=lambda x: x.get("date") or "", reverse=True)
    return out

def fetch_google_play_certification(source, since):
    """Google Play supported-devices CSV (public): Xiaomi/Redmi/POCO model +
    codename sightings. No dates in source; dedupe state makes only new
    models post after first seeding/backfill caps."""
    url = source.get("url") or "https://storage.googleapis.com/play_public/supported_devices.csv"
    # Large UTF-16 CSV; connection often drops early -> resumable Range reads
    raw, total = b"", None
    for _ in range(30):
        headers = {"Range": f"bytes={len(raw)}-"} if raw else {}
        req = urllib.request.Request(url, headers={"User-Agent": "XyperUpdateBot/2.0", **headers})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                cr = r.headers.get("Content-Range", "")
                if "/" in cr: total = int(cr.rsplit("/", 1)[1])
                elif r.headers.get("Content-Length"): total = int(r.headers["Content-Length"])
                raw += r.read()
        except Exception as e:
            part = getattr(e, "partial", b"")
            if part: raw += part
            elif not raw: raise
        if total and len(raw) >= total: break
    text = raw.decode("utf-16", errors="ignore")
    out, seen_models = [], set()
    import csv, io
    for parts in list(csv.reader(io.StringIO(text)))[1:]:
        parts = [p.strip() for p in parts]
        if len(parts) < 4: continue
        brand, marketing, device, model = parts[0], parts[1], parts[2], parts[3]
        if brand not in ("Xiaomi","Redmi","POCO") or not model or model in seen_models: continue
        seen_models.add(model)
        out.append({"kind":"certification","model":model,"device":marketing or None,
          "codename":device,"brand":brand,"authority":"Google Play",
          "cert_type":"Supported device listing",
          "url":"https://support.google.com/googleplay/answer/1727131",
          "source_name":"Google Play supported devices (public CSV)"})
    out.sort(key=lambda x: (x["model"][:1].isdigit(), x["model"]), reverse=True)
    return out

FETCHERS = {"github_releases": fetch_github_releases, "json_feed": fetch_json_feed, "rss": fetch_rss,
 "xmfu_latest": fetch_xmfu_latest, "memeos_system_apps": fetch_memeos_system_apps,
 "google_play_certification": fetch_google_play_certification}
def fetch(source, since):
    fn = FETCHERS.get(source["type"])
    if not fn: print(f"unknown source type {source['type']}"); return []
    return fn(source, since)
