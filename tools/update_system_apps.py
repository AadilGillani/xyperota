#!/usr/bin/env python3
"""Merge a verified system-app feed into data/system-apps.json and emit the
public feed (system-apps/feed.json) that Telegram automation posts from.

Feed source: $SYSTEM_APPS_FEED_URL (JSON) or a local file path argument.
Feed item shape: {"name","package","category","description","version",
"region","size_mb","date","android_min","arch","download_url","sha256",
"changelog":[...]}. Only allowlisted download domains are accepted;
versions without a verified download_url are tracked, never invented.
Run: python3 tools/update_system_apps.py [feed.json]
"""
import json, os, sys, urllib.request
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data" / "system-apps.json"
FEED_OUT = ROOT / "system-apps" / "feed.json"
ALLOW = {"xyperota.app", "bigota.d.miui.com", "cdnorg.d.miui.com",
         "hugeota.d.miui.com", "www.apkmirror.com", "github.com",
         "objects.githubusercontent.com"}

def load_feed():
    if len(sys.argv) > 1:
        return json.loads(Path(sys.argv[1]).read_text())
    url = os.environ.get("SYSTEM_APPS_FEED_URL", "")
    if not url:
        return []
    with urllib.request.urlopen(url, timeout=30) as r:
        return json.loads(r.read().decode())

def main():
    data = json.loads(DATA.read_text())
    apps = {a["package"]: a for a in data["apps"]}
    added = 0
    for item in load_feed():
        pkg, ver = item.get("package"), item.get("version")
        if not pkg or not ver:
            continue
        url = item.get("download_url")
        if url and urlparse(url).hostname not in ALLOW:
            print(f"skip non-allowlisted download domain: {pkg} {ver}")
            url = None
        app = apps.setdefault(pkg, {"name": item.get("name", pkg), "package": pkg,
            "category": item.get("category", "System"),
            "description": item.get("description", ""),
            "icon_letter": (item.get("name") or pkg)[0].upper(), "versions": []})
        if any(v["version"] == ver for v in app["versions"]):
            continue
        app["versions"].insert(0, {"version": ver, "region": item.get("region"),
            "size_mb": item.get("size_mb"), "date": item.get("date"),
            "android_min": item.get("android_min"), "arch": item.get("arch"),
            "download_url": url, "sha256": item.get("sha256"),
            "changelog": item.get("changelog", [])})
        added += 1
    for a in apps.values():
        a["versions"].sort(key=lambda v: v.get("date") or "", reverse=True)
    data["apps"] = sorted(apps.values(), key=lambda a: a["name"].lower())
    DATA.write_text(json.dumps(data, indent=1, ensure_ascii=False))
    feed = [{"kind": "system_app", "name": a["name"], "package": a["package"],
             "version": v["version"], "region": v.get("region"),
             "size_mb": v.get("size_mb"), "date": v.get("date"),
             "page_url": f"https://xyperota.app/system-apps/version.html?package={a['package']}&version={v['version']}",
             "download_url": v.get("download_url")}
            for a in data["apps"] for v in a["versions"]]
    FEED_OUT.write_text(json.dumps({"updated": data["updated"], "items": feed}, indent=1))
    print(f"added {added} versions; feed items {len(feed)}")

if __name__ == "__main__":
    main()
