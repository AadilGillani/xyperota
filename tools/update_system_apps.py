#!/usr/bin/env python3
"""Merge catalogue metadata while preserving the existing feed selection.

New entries are pending. An upstream link or digest never enables downloads.
Only separately reviewed catalogue rows can supply a first-party link.
The generator does not authenticate, download, serve or publish APK files.
"""
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import sys
from urllib.parse import quote, urlencode
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data" / "system-apps.json"
FEED_OUT = ROOT / "system-apps" / "feed.json"
BASE = "https://xyperota.app/system-apps/"
EMPTY_DIGEST = sha256(b"").hexdigest()
FEED_FIELDS = ("region", "size_mb", "date")
PACKAGE = re.compile(r"[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)+")
VERSION = re.compile(r"[A-Za-z0-9][A-Za-z0-9._+-]*")


def load_feed():
    if len(sys.argv) > 1:
        return json.loads(Path(sys.argv[1]).read_text())
    url = os.environ.get("SYSTEM_APPS_FEED_URL", "")
    if not url:
        return []
    with urllib.request.urlopen(url, timeout=30) as r:
        return json.loads(r.read().decode())


def identity(pkg, version):
    if not (isinstance(pkg, str) and PACKAGE.fullmatch(pkg) and
            isinstance(version, str) and VERSION.fullmatch(version)):
        raise ValueError("Invalid catalogue identity")
    return pkg, version


def own_path(pkg, version):
    return BASE + "download/" + pkg + "/" + quote(version, safe="") + ".apk"


def reviewed_url(pkg, row):
    expected = own_path(pkg, row["version"])
    digest = row.get("sha256")
    if (row.get("download_status") == "verified" and row.get("download_url") == expected
            and row.get("own_download_url") == expected and isinstance(digest, str)
            and re.fullmatch(r"[a-fA-F0-9]{64}", digest)
            and digest.lower() not in ("0" * 64, EMPTY_DIGEST)):
        return expected
    return None


def merge(data, feed, updates):
    apps = {}
    versions = {}
    for app in data["apps"]:
        pkg = app["package"]
        if pkg in apps:
            raise ValueError("Duplicate package in catalogue")
        apps[pkg] = app
        for row in app["versions"]:
            key = identity(pkg, row["version"])
            if key in versions:
                raise ValueError("Duplicate package/version in catalogue")
            versions[key] = row

    # Do not rebuild a curated feed from the complete history. Keep its order,
    # check it against the existing catalogue and add only this import's new rows.
    seen = set()
    for item in feed["items"]:
        key = identity(item["package"], item["version"])
        if key in seen or key not in versions:
            raise ValueError("Duplicate or unlisted feed item")
        seen.add(key)

    additions = []
    for item in updates:
        key = identity(item.get("package"), item.get("version"))
        if key in versions:
            continue
        pkg, ver = key
        if pkg not in apps:
            name = item.get("name") or pkg
            apps[pkg] = {"name": name, "package": pkg, "category": item.get("category") or "System",
                         "description": item.get("description") or "",
                         "icon_letter": name[0].upper(), "versions": []}
            data["apps"].append(apps[pkg])
        row = {k: item.get(k) for k in ("region", "size_mb", "date", "android_min", "arch")}
        row.update(version=ver, changelog=item.get("changelog") or [],
                   own_download_url=own_path(pkg, ver), download_status="pending_own_server",
                   download_url=None, sha256=None)
        versions[key] = row
        apps[pkg]["versions"].append(row)
        additions.append({"kind": "system_app", "name": apps[pkg]["name"], "package": pkg,
                          "version": ver, "region": row["region"], "size_mb": row["size_mb"],
                          "date": row["date"]})

    if additions:
        for pkg in {item["package"] for item in additions}:
            apps[pkg]["versions"].sort(key=lambda v: v.get("date") or "", reverse=True)
        data["apps"].sort(key=lambda app: app["name"].lower())
        feed["items"] = additions + feed["items"]

    # Recheck previously included links as well, including on an empty import.
    for item in feed["items"]:
        pkg, ver = item["package"], item["version"]
        # Keep the selected rows and order, but take details from the exact version page.
        for field in FEED_FIELDS:
            item[field] = versions[pkg, ver].get(field)
        item["page_url"] = BASE + "version.html?" + urlencode({"package": pkg, "version": ver})
        item["download_url"] = reviewed_url(pkg, versions[pkg, ver])
    return len(additions)


def main():
    data = json.loads(DATA.read_bytes())
    feed = json.loads(FEED_OUT.read_bytes())
    prior = json.dumps(feed, sort_keys=True)
    added = merge(data, feed, load_feed())
    if added:
        DATA.write_text(json.dumps(data, indent=1, ensure_ascii=False), encoding="utf-8")
    if json.dumps(feed, sort_keys=True) != prior:
        FEED_OUT.write_text(json.dumps(feed, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"Added {added} versions. Feed items {len(feed['items'])}.")


if __name__ == "__main__":
    main()
