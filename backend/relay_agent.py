#!/usr/bin/env python3
"""Storage-host relay agent: polls the public Render backend outbound
and fulfils owner tree/builds/download requests from private ROM
storage. Env: RELAY_SECRET (same as Render), ROM_STORAGE_ROOT,
RELAY_BASE_URL (default https://xyperota-backend.onrender.com)."""
import json, os, sys, time, urllib.request, urllib.error
from pathlib import Path
from urllib.parse import parse_qs, urlparse
sys.path.insert(0, str(Path(__file__).resolve().parent))
os.environ.setdefault("ROM_STORAGE_ROOT", str(
    Path.home() / "workspace/projects/ROM-SCOUT-INFINITY-OMEGA"
    / "extracted-partitions"))
import server as S  # noqa: E402

BASE = os.environ.get("RELAY_BASE_URL",
                      "https://xyperota-backend.onrender.com").rstrip("/")
SECRET = os.environ.get("RELAY_SECRET", "")

def call(method, path, body=None, raw=None, headers=None):
    req = urllib.request.Request(BASE + path, method=method,
        data=raw if raw is not None else
        (json.dumps(body).encode() if body is not None else None),
        headers={"X-Relay-Secret": SECRET,
                 "Content-Type": "application/json", **(headers or {})})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read() or b"{}")

def tree_result(payload):
    q = parse_qs(urlparse(payload["path_qs"]).query)
    def g(n): return (q.get(n) or [""])[0]
    brand = S.clean_segment(g("brand").lower(), "brand", required=False)
    codename = S.clean_segment(g("codename").lower(), "codename")
    version = S.clean_segment(g("version"), "version", required=False)
    raw = g("path").strip().strip("/")
    target = (S.resolve_download_path("folder", brand, codename, version, raw)
              if raw else S.resolve_build_root(brand, codename, version))
    entries = []
    for child in sorted(target.iterdir(),
                        key=lambda p: (not p.is_dir(), p.name.lower())):
        kind = ("symlink" if child.is_symlink() else
                "dir" if child.is_dir() else "file")
        entries.append({"name": child.name, "kind": kind,
                        "size": None if kind != "file"
                        else child.stat().st_size})
    return {"brand": brand, "codename": codename, "version": version,
            "path": raw, "entries": entries}

def builds_result():
    builds = []
    for child in sorted(S.CFG.storage_root.iterdir()):
        if child.is_dir() and not child.is_symlink():
            builds.append({"codename": child.name, "partitions": sorted(
                p.name for p in child.iterdir()
                if p.is_dir() and p.name in S.ALLOWED_PARTITIONS)})
    return {"builds": builds}

def handle(job):
    kind, payload, jid = job["kind"], job["payload"], job["id"]
    try:
        if kind == "tree":
            call("POST", f"/relay/result/{jid}",
                 {"result": tree_result(payload)})
        elif kind == "builds":
            call("POST", f"/relay/result/{jid}",
                 {"result": builds_result()})
        elif kind == "download":
            target = S.resolve_download_path(
                payload.get("scope",""), payload.get("brand",""),
                payload.get("codename",""), payload.get("version",""),
                payload.get("path",""))
            filename = S.download_filename(payload.get("scope",""),
                payload.get("codename","").lower(),
                payload.get("version",""), target)
            if payload.get("scope") == "apk":
                data, ctype = target.read_bytes(), \
                    "application/vnd.android.package-archive"
            else:
                spool, _ = S.build_zip(target)
                spool.seek(0); data, ctype = spool.read(), "application/zip"
            call("POST", f"/relay/upload/{jid}", raw=data, headers={
                "Content-Type": ctype, "X-Filename": filename})
    except S.ApiError as e:
        call("POST", f"/relay/result/{jid}",
             {"error": e.message, "http_status": e.status})
    except Exception as e:  # noqa: BLE001
        call("POST", f"/relay/result/{jid}",
             {"error": str(e), "http_status": 502})

def main():
    if len(SECRET) < 16:
        print("RELAY_SECRET env required (>=16 chars)", flush=True); return 2
    print(f"relay agent polling {BASE} storage={S.CFG.storage_root}",
          flush=True)
    while True:
        try:
            job = call("GET", "/relay/poll")
            if job.get("id"):
                handle(job)
        except Exception as e:  # noqa: BLE001
            print("poll error:", e, flush=True); time.sleep(5)

if __name__ == "__main__":
    raise SystemExit(main())
