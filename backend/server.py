#!/usr/bin/env python3
"""XyperOTA /dumps private backend (owner-only).

Stdlib-only Python 3.10+ server. No secrets in code: every secret and
deployment-specific value comes from environment variables (see
.env.example / README.md).

Endpoints
---------
GET  /health                     liveness + whether auth is configured
POST /auth/login                 {code} -> owner session cookie
POST /auth/logout                clears the session cookie
GET  /auth/me                    {owner: true} when authenticated
POST /dump-jobs                  queue a dump/analyse job        (auth)
GET  /dump-jobs                  list jobs                        (auth)
GET  /dump-jobs/<id>             one job                          (auth)
POST /dump-jobs/<id>/cancel      cancel queued job                (auth)
POST /dump-jobs/<id>/approve-publish  owner publish approval      (auth)
GET  /dump-jobs/queue.json       export queue                     (auth)
GET  /tree?brand&codename&version&path   list a private folder    (auth)
POST /dump-downloads             {scope,brand,codename,version,path}
                                 -> {url, filename} signed URL    (auth)
GET  /signed-download/<token>    short-lived signed zip/APK download

Auth: the owner code is never stored. The server only holds its SHA-256
hex digest (OWNER_CODE_SHA256 env var) and compares digests in constant
time. Sessions and download tokens are HMAC-SHA256 signed with
SESSION_SECRET / SIGNING_SECRET from the environment.

Downloads are served only from ROM_STORAGE_ROOT (private ROM Scout
storage). Paths are validated segment-by-segment, the first segment
must be an allowlisted partition, and the resolved real path must stay
inside the storage root (symlink escapes are rejected/skipped).
"""
from __future__ import annotations

import hashlib
import hmac
import ipaddress
import json
import os
import re
import secrets
import socket
import tempfile
import threading
import time
import urllib.request
import zipfile
from http import cookies
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, quote, unquote, urlparse

# ---------------------------------------------------------------- config

def _env(name: str, default: str = "") -> str:
    return os.environ.get(name, default).strip()


class Config:
    def __init__(self) -> None:
        self.host = _env("HOST", "127.0.0.1")
        self.port = int(_env("PORT", "8787"))
        self.owner_code_sha256 = _env("OWNER_CODE_SHA256").lower()
        self.session_secret = _env("SESSION_SECRET")
        # Download-token signing may use its own secret; default: session one.
        self.signing_secret = _env("SIGNING_SECRET") or self.session_secret
        here = Path(__file__).resolve().parent
        self.data_dir = Path(_env("DATA_DIR", str(here / "data"))).expanduser()
        default_storage = (
            here.parent / "ROM-SCOUT-INFINITY-OMEGA" / "extracted-partitions"
        )
        self.storage_root = Path(
            _env("ROM_STORAGE_ROOT", str(default_storage))
        ).expanduser()
        self.public_base_url = _env("PUBLIC_BASE_URL").rstrip("/")
        # Render (no ROM files) proxies tree/download to the storage
        # host tunnel, e.g. http://bore.pub:18787 (non-secret URL).
        self.storage_proxy_url = _env("STORAGE_PROXY_URL").rstrip("/")
        self.relay_secret = _env("RELAY_SECRET")
        self.allowed_origin = _env("ALLOWED_ORIGIN", "https://xyperota.app")
        self.session_ttl = int(_env("SESSION_TTL_SECONDS", str(12 * 3600)))
        self.signed_ttl = int(_env("SIGNED_URL_TTL_SECONDS", "600"))
        self.max_download_bytes = int(
            _env("MAX_DOWNLOAD_BYTES", str(8 * 1024**3))
        )
        self.max_download_files = int(_env("MAX_DOWNLOAD_FILES", "60000"))
        self.max_queue_jobs = int(_env("MAX_QUEUE_JOBS", "50"))
        self.cookie_secure = _env("COOKIE_SECURE", "1") not in ("0", "false")
        self.cookie_samesite = _env("COOKIE_SAMESITE", "Lax")
        self.ssrf_dns_check = _env("SSRF_DNS_CHECK", "1") not in ("0", "false")
        self.rom_host_allowlist = [
            h.strip().lower()
            for h in _env("ROM_URL_HOST_ALLOWLIST").split(",")
            if h.strip()
        ]

    @property
    def auth_configured(self) -> bool:
        return bool(
            re.fullmatch(r"[0-9a-f]{64}", self.owner_code_sha256)
            and len(self.session_secret) >= 16
            and len(self.signing_secret) >= 16
        )


CFG = Config()

# Owner code cached in RAM only (never logged/persisted) so the public
# Render instance can forward tree/download requests to the private
# storage host with X-Owner-Code. Keyed by sha256(session token).
_CODE_CACHE: dict[str, tuple[str, float]] = {}
_CODE_LOCK = threading.Lock()

def _cache_code(token: str, code: str) -> None:
    with _CODE_LOCK:
        _CODE_CACHE[hashlib.sha256(token.encode()).hexdigest()] = (
            code, time.time() + CFG.session_ttl)

def _cached_code(handler) -> str:
    jar = cookies.SimpleCookie(handler.headers.get("Cookie", ""))
    morsel = jar.get("xyper_owner")
    if not morsel:
        return handler.headers.get("X-Owner-Code", "")
    key = hashlib.sha256(morsel.value.encode()).hexdigest()
    with _CODE_LOCK:
        code, exp = _CODE_CACHE.get(key, ("", 0))
    return code if exp > time.time() else ""

# Relay: public instance queues owner requests; storage-host agent
# polls outbound (no inbound tunnel needed) and fulfils them.
_RELAY: dict[str, dict] = {}
_RELAY_COND = threading.Condition()

def _relay_create(kind, payload):
    jid = "relay-" + secrets.token_hex(8)
    with _RELAY_COND:
        _RELAY[jid] = {"id": jid, "kind": kind, "payload": payload,
                       "status": "pending", "result": None,
                       "file": None, "filename": None, "ctype": None,
                       "created": time.time()}
        _RELAY_COND.notify_all()
    return jid

def _relay_wait(jid, timeout=25):
    end = time.time() + timeout
    with _RELAY_COND:
        while time.time() < end:
            job = _RELAY.get(jid)
            if job and job["status"] in ("done", "error"):
                return job
            _RELAY_COND.wait(timeout=max(0.1, end - time.time()))
    return None

ALLOWED_PARTITIONS = {
    "system", "vendor", "product", "system_ext", "odm", "boot",
    "bootimg", "bootdts", "mi_ext", "mi_product", "system_dlkm",
    "vendor_dlkm", "odm_dlkm",
}
SEGMENT_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._+-]*$")
JOB_ID_RE = re.compile(r"^job-[a-z0-9-]+$")
ACTIONS = {"dump-analyse", "analyse-only", "dump-only"}
PRIORITIES = {"low", "normal", "high"}
SOURCES = {"dumps-request-page", "dumps-build-button",
           "internal-tracker-new-build"}
SCOPES = {"rom", "partition", "folder", "apk"}

STAGES = {
    "dump-analyse": ["download", "verify-hash", "extract-payload-partitions",
                     "identity-gate", "inventory-manifest", "scan-dex-jar",
                     "scan-every-apk-resources", "apktool-jadx-priority",
                     "dtb-apex-native", "anchors-regex-iterative",
                     "executive-report", "publish-metadata-approval"],
    "analyse-only": ["identity-check", "scan-dex-jar",
                     "scan-every-apk-resources", "apktool-jadx-priority",
                     "dtb-apex-native", "anchors-regex-iterative",
                     "executive-report", "publish-metadata-approval"],
    "dump-only": ["download", "verify-hash", "extract-payload-partitions",
                  "identity-gate", "inventory-manifest", "private-store"],
}


class ApiError(Exception):
    def __init__(self, status: int, message: str):
        super().__init__(message)
        self.status = status
        self.message = message


# ---------------------------------------------------------------- helpers

def _b64u(data: bytes) -> str:
    import base64
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def _b64u_decode(text: str) -> bytes:
    import base64
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def sign_token(payload: dict, secret: str) -> str:
    body = _b64u(json.dumps(payload, separators=(",", ":")).encode())
    sig = hmac.new(secret.encode(), body.encode(), hashlib.sha256).digest()
    return f"{body}.{_b64u(sig)}"


def verify_token(token: str, secret: str) -> dict | None:
    try:
        body, sig = token.split(".", 1)
        expected = hmac.new(secret.encode(), body.encode(),
                            hashlib.sha256).digest()
        if not hmac.compare_digest(expected, _b64u_decode(sig)):
            return None
        payload = json.loads(_b64u_decode(body))
    except Exception:
        return None
    if not isinstance(payload, dict) or payload.get("exp", 0) < time.time():
        return None
    return payload


def code_matches(code: str) -> bool:
    if not CFG.auth_configured or not code:
        return False
    digest = hashlib.sha256(code.encode()).hexdigest()
    return hmac.compare_digest(digest, CFG.owner_code_sha256)


def audit(event: str, **fields) -> None:
    """Append-only audit log. Never log codes, tokens or secrets."""
    try:
        CFG.data_dir.mkdir(parents=True, exist_ok=True)
        entry = {"ts": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                 "event": event, **fields}
        with open(CFG.data_dir / "audit.log", "a", encoding="utf-8") as fh:
            fh.write(json.dumps(entry) + "\n")
    except OSError:
        pass


# ---------------------------------------------------------------- job store

class JobStore:
    def __init__(self, path: Path):
        self.path = path
        self.lock = threading.Lock()

    def _load(self) -> list[dict]:
        try:
            data = json.loads(self.path.read_text(encoding="utf-8"))
            return data if isinstance(data, list) else []
        except (OSError, ValueError):
            return []

    def _save(self, jobs: list[dict]) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.path.with_suffix(".tmp")
        tmp.write_text(json.dumps(jobs, indent=2), encoding="utf-8")
        os.replace(tmp, self.path)

    def list(self) -> list[dict]:
        with self.lock:
            return self._load()

    def add(self, job: dict) -> dict:
        with self.lock:
            jobs = self._load()
            active = [j for j in jobs
                      if j.get("status") not in
                      ("failed", "cancelled", "published-metadata")]
            if len(active) >= CFG.max_queue_jobs:
                raise ApiError(429, "queue is full")
            # Dedupe: same codename+version+action already queued/running.
            for j in active:
                if (j.get("codename") == job["codename"]
                        and j.get("version") == job["version"]
                        and j.get("action") == job["action"]
                        and job["codename"]):
                    raise ApiError(
                        409, f"already queued as {j.get('id')} "
                             f"({j.get('status')})")
            jobs.insert(0, job)
            self._save(jobs)
            return job

    def update(self, job_id: str, **fields) -> dict | None:
        with self.lock:
            jobs = self._load()
            for j in jobs:
                if j.get("id") == job_id:
                    j.update(fields)
                    j["updated_at"] = time.strftime(
                        "%Y-%m-%dT%H:%M:%SZ", time.gmtime())
                    self._save(jobs)
                    return j
            return None

    def get(self, job_id: str) -> dict | None:
        return next((j for j in self.list() if j.get("id") == job_id), None)


STORE = JobStore(CFG.data_dir / "jobs.json")

# Simple per-IP login rate limit (in-memory; resets on restart).
_login_failures: dict[str, list[float]] = {}
_login_lock = threading.Lock()


def login_rate_limited(ip: str) -> bool:
    now = time.time()
    with _login_lock:
        hits = [t for t in _login_failures.get(ip, []) if now - t < 900]
        _login_failures[ip] = hits
        return len(hits) >= 10


def record_login_failure(ip: str) -> None:
    with _login_lock:
        _login_failures.setdefault(ip, []).append(time.time())


# ------------------------------------------------------------- validation

def clean_segment(value: str, field: str, *, required: bool = True) -> str:
    value = (value or "").strip()
    if not value:
        if required:
            raise ApiError(400, f"{field} is required")
        return ""
    if value in (".", "..") or not SEGMENT_RE.match(value):
        raise ApiError(400, f"invalid {field}")
    return value


def validate_rom_url(url: str) -> str:
    url = (url or "").strip()
    if not url:
        return ""
    parsed = urlparse(url)
    if parsed.scheme != "https" or not parsed.hostname:
        raise ApiError(400, "rom_url must be an https:// URL")
    host = parsed.hostname.lower()
    if host in ("localhost",) or host.endswith((".local", ".internal")):
        raise ApiError(400, "rom_url host is not allowed")
    if CFG.rom_host_allowlist and not any(
            host == h or host.endswith("." + h)
            for h in CFG.rom_host_allowlist):
        raise ApiError(400, "rom_url host is not in the allowlist")
    # Block literal private/loopback/link-local IPs.
    try:
        ip = ipaddress.ip_address(host)
        if not ip.is_global:
            raise ApiError(400, "rom_url host is not a public address")
        return url
    except ValueError:
        pass
    if CFG.ssrf_dns_check:
        try:
            infos = socket.getaddrinfo(host, 443, proto=socket.IPPROTO_TCP)
        except OSError:
            raise ApiError(400, "rom_url host does not resolve")
        for info in infos:
            ip = ipaddress.ip_address(info[4][0])
            if not ip.is_global:
                raise ApiError(400, "rom_url resolves to a non-public "
                                    "address")
    return url


def validate_job(body: dict) -> dict:
    action = body.get("action") or "dump-analyse"
    if action not in ACTIONS:
        raise ApiError(400, "invalid action")
    priority = body.get("priority") or "normal"
    if priority not in PRIORITIES:
        raise ApiError(400, "invalid priority")
    source = body.get("source") or "dumps-request-page"
    if source not in SOURCES:
        source = "dumps-request-page"
    brand = clean_segment(str(body.get("brand") or "").lower(), "brand",
                          required=False)
    codename = clean_segment(str(body.get("codename") or "").lower(),
                             "codename", required=False)
    version = clean_segment(str(body.get("version") or ""), "version",
                            required=False)
    rom_url = validate_rom_url(str(body.get("rom_url") or ""))
    if not rom_url and not codename:
        raise ApiError(400, "paste a ROM link, or give at least the codename")
    job_id = str(body.get("id") or "")
    if not JOB_ID_RE.match(job_id):
        job_id = ("job-" + format(int(time.time()), "x") + "-"
                  + secrets.token_hex(4))
    return {
        "id": job_id,
        "created_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "requested_by": "owner",
        "source": source,
        "action": action,
        "brand": brand,
        "codename": codename,
        "model": str(body.get("model") or "").strip()[:200],
        "version": version,
        "channel": str(body.get("channel") or "").strip()[:100],
        "rom_url": rom_url,
        "note": str(body.get("note") or "").strip()[:1000],
        "priority": priority,
        "status": "queued-backend",
        "pipeline": "rom-scout-infinity-omega",
        "stages": STAGES[action],
        "stage_index": 0,
        "percent": 0,
        "publish": "metadata-only-after-owner-approval",
        "binaries": "private-never-hosted",
    }


def resolve_build_root(brand: str, codename: str, version: str) -> Path:
    """Locate a build in private storage.

    Supported layouts (first existing wins):
      <root>/<brand>/<codename>/<version>/
      <root>/<codename>/<version>/
      <root>/<codename>/            (ROM Scout extracted-partitions layout)
    """
    root = CFG.storage_root
    candidates = []
    if brand and version:
        candidates.append(root / brand / codename / version)
    if version:
        candidates.append(root / codename / version)
    candidates.append(root / codename)
    root_real = root.resolve()
    for cand in candidates:
        if cand.is_dir():
            real = cand.resolve()
            if real == root_real or root_real in real.parents:
                return real
    raise ApiError(404, "build not found in private storage "
                        f"({brand}/{codename} {version})".strip())


def resolve_download_path(scope: str, brand: str, codename: str,
                          version: str, raw_path: str) -> Path:
    if scope not in SCOPES:
        raise ApiError(400, "invalid scope")
    brand = clean_segment(brand.lower(), "brand", required=False)
    codename = clean_segment(codename.lower(), "codename")
    version = clean_segment(version, "version", required=False)
    build_root = resolve_build_root(brand, codename, version)

    rel = unquote(raw_path or "").strip().strip("/")
    if scope == "rom":
        return build_root
    if not rel:
        raise ApiError(400, "path is required for this scope")
    parts = rel.split("/")
    for part in parts:
        if part in ("", ".", "..") or not SEGMENT_RE.match(part):
            raise ApiError(400, f"invalid path segment: {part!r}")
    if parts[0] not in ALLOWED_PARTITIONS:
        # Static tree pages carry APK buttons with a bare filename
        # (e.g. "Settings.apk"); resolve it inside allowlisted
        # partitions of this build only, never outside storage.
        if scope == "apk" and len(parts) == 1 and \
                parts[0].lower().endswith(".apk"):
            for part in sorted(ALLOWED_PARTITIONS):
                base = build_root / part
                if not base.is_dir():
                    continue
                for hit in base.rglob(parts[0]):
                    if hit.is_file() and not hit.is_symlink():
                        real = hit.resolve()
                        if build_root in real.parents:
                            return real
            raise ApiError(404, "apk not found in private storage")
        raise ApiError(400, f"partition not allowlisted: {parts[0]}")
    if scope == "partition" and len(parts) != 1:
        raise ApiError(400, "partition scope needs a single partition path")
    if scope == "apk" and not parts[-1].lower().endswith(".apk"):
        raise ApiError(400, "apk scope needs an .apk path")
    target = build_root.joinpath(*parts)
    if not target.exists():
        raise ApiError(404, "path not found in private storage")
    real = target.resolve()
    if real != build_root and build_root not in real.parents:
        raise ApiError(400, "path escapes the build root")
    if scope in ("partition", "folder", "rom") and not real.is_dir():
        raise ApiError(400, "path is not a folder")
    if scope == "apk" and not real.is_file():
        raise ApiError(400, "path is not a file")
    return real


def download_filename(scope: str, codename: str, version: str,
                      path: Path) -> str:
    if scope == "apk":
        return path.name
    if scope == "rom":
        base = f"{codename}-{version}-tree" if version else f"{codename}-tree"
    elif scope == "partition":
        base = path.name
    else:
        base = "-".join(path.parts[-2:]) if len(path.parts) >= 2 else path.name
    base = re.sub(r"[^A-Za-z0-9._-]+", "-", base).strip("-") or "download"
    return base + ".zip"


def build_zip(source: Path) -> tuple[tempfile.SpooledTemporaryFile, int]:
    """Zip a folder into a spooled temp file. Symlinks are skipped so a
    tree can never pull files from outside the build root."""
    total = 0
    count = 0
    spool = tempfile.SpooledTemporaryFile(max_size=64 * 1024 * 1024)
    with zipfile.ZipFile(spool, "w", zipfile.ZIP_DEFLATED,
                         compresslevel=6) as zf:
        for dirpath, dirnames, filenames in os.walk(source, followlinks=False):
            dirnames[:] = [d for d in dirnames
                           if not os.path.islink(os.path.join(dirpath, d))]
            for name in filenames:
                full = Path(dirpath) / name
                if full.is_symlink() or not full.is_file():
                    continue
                size = full.stat().st_size
                total += size
                count += 1
                if total > CFG.max_download_bytes:
                    spool.close()
                    raise ApiError(413, "download exceeds size limit")
                if count > CFG.max_download_files:
                    spool.close()
                    raise ApiError(413, "download exceeds file-count limit")
                zf.write(full, full.relative_to(source).as_posix())
    spool.seek(0, os.SEEK_END)
    size = spool.tell()
    spool.seek(0)
    return spool, size

# ------------------------------------------------------------------- HTTP

class Handler(BaseHTTPRequestHandler):
    server_version = "XyperDumpsBackend/1.0"
    protocol_version = "HTTP/1.1"

    # -- plumbing ------------------------------------------------------
    def log_message(self, fmt, *args):  # keep tokens/codes out of logs
        path = urlparse(self.path).path
        if path.startswith("/signed-download/"):
            path = "/signed-download/<redacted>"
        status = args[1] if len(args) > 1 else "-"
        print(f"{self.client_address[0]} {self.command} {path} {status}",
              flush=True)

    def _send_json(self, status: int, obj: dict, extra_headers=None):
        body = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self._cors_headers()
        for k, v in (extra_headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _cors_headers(self):
        origin = self.headers.get("Origin", "")
        if origin and origin == CFG.allowed_origin:
            self.send_header("Access-Control-Allow-Origin", origin)
            self.send_header("Access-Control-Allow-Credentials", "true")
            self.send_header("Vary", "Origin")

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length") or 0)
        if length > 64 * 1024:
            raise ApiError(413, "request body too large")
        raw = self.rfile.read(length) if length else b"{}"
        try:
            data = json.loads(raw or b"{}")
        except ValueError:
            raise ApiError(400, "invalid JSON body")
        if not isinstance(data, dict):
            raise ApiError(400, "JSON body must be an object")
        return data

    # -- auth ----------------------------------------------------------
    def _authenticated(self) -> bool:
        if not CFG.auth_configured:
            return False
        header_code = self.headers.get("X-Owner-Code", "")
        if header_code and code_matches(header_code):
            return True
        jar = cookies.SimpleCookie(self.headers.get("Cookie", ""))
        morsel = jar.get("xyper_owner")
        if morsel:
            payload = verify_token(morsel.value, CFG.session_secret)
            return bool(payload and payload.get("role") == "owner")
        return False

    def _require_auth(self):
        if not CFG.auth_configured:
            raise ApiError(503, "backend auth is not configured "
                                "(set OWNER_CODE_SHA256 and SESSION_SECRET)")
        if not self._authenticated():
            raise ApiError(401, "owner authentication required")

    def _session_cookie(self, value: str, max_age: int) -> str:
        parts = [f"xyper_owner={value}", "Path=/", "HttpOnly",
                 f"Max-Age={max_age}", f"SameSite={CFG.cookie_samesite}"]
        if CFG.cookie_secure:
            parts.append("Secure")
        return "; ".join(parts)

    # -- routing -------------------------------------------------------
    def do_OPTIONS(self):
        self.send_response(204)
        self._cors_headers()
        self.send_header("Access-Control-Allow-Methods",
                         "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers",
                         "Content-Type, X-Owner-Code")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        try:
            self._route_get()
        except ApiError as e:
            self._send_json(e.status, {"error": e.message})
        except BrokenPipeError:
            pass
        except Exception as e:  # noqa: BLE001 - report, never crash thread
            self._send_json(500, {"error": f"internal error: {e}"})

    def do_POST(self):
        try:
            self._route_post()
        except ApiError as e:
            self._send_json(e.status, {"error": e.message})
        except BrokenPipeError:
            pass
        except Exception as e:  # noqa: BLE001
            self._send_json(500, {"error": f"internal error: {e}"})

    def _route_get(self):
        parsed = urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        if path == "/health":
            return self._send_json(200, {
                "ok": True,
                "service": "xyperota-dumps-backend",
                "auth_configured": CFG.auth_configured,
                "storage_root_exists": CFG.storage_root.is_dir(),
                "storage_proxy_configured": bool(CFG.storage_proxy_url),
                "relay_configured": len(CFG.relay_secret) >= 16,
            })
        if path == "/relay/poll":
            return self._relay_poll()
        if path.startswith("/signed-download/"):
            return self._signed_download(
                unquote(path[len("/signed-download/"):]))
        self._require_auth()
        if path == "/auth/me":
            return self._send_json(200, {"owner": True})
        if path == "/dump-jobs":
            return self._send_json(200, {"jobs": STORE.list()})
        if path == "/dump-jobs/queue.json":
            body = json.dumps(STORE.list(), indent=2).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Disposition",
                             'attachment; filename="xyperota-dump-queue.json"')
            self.send_header("Content-Length", str(len(body)))
            self._cors_headers()
            self.end_headers()
            self.wfile.write(body)
            return
        m = re.fullmatch(r"/dump-jobs/(job-[a-z0-9-]+)", path)
        if m:
            job = STORE.get(m.group(1))
            if not job:
                raise ApiError(404, "job not found")
            return self._send_json(200, {"job": job})
        if path == "/tree":
            if self._proxy("GET", self.path):
                return
            return self._tree(parse_qs(parsed.query))
        if path == "/builds":
            if self._proxy("GET", "/builds"):
                return
            builds = []
            if CFG.storage_root.is_dir():
                for child in sorted(CFG.storage_root.iterdir()):
                    if child.is_dir() and not child.is_symlink():
                        parts = sorted(
                            p.name for p in child.iterdir()
                            if p.is_dir() and p.name in ALLOWED_PARTITIONS)
                        builds.append({"codename": child.name,
                                       "partitions": parts})
            return self._send_json(200, {"builds": builds})
        raise ApiError(404, "not found")

    def _drain_body(self):
        """Consume any request body so keep-alive stays in sync."""
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(min(length, 1024 * 1024))

    def _relay_auth(self):
        secret = self.headers.get("X-Relay-Secret", "")
        if len(CFG.relay_secret) < 16 or not hmac.compare_digest(
                secret, CFG.relay_secret):
            raise ApiError(401, "relay auth required")

    def _relay_poll(self):
        self._relay_auth()
        end = time.time() + 20
        with _RELAY_COND:
            while True:
                for job in _RELAY.values():
                    if job["status"] == "pending":
                        job["status"] = "claimed"
                        return self._send_json(200, {
                            "id": job["id"], "kind": job["kind"],
                            "payload": job["payload"]})
                if time.time() >= end:
                    return self._send_json(200, {"job": None})
                _RELAY_COND.wait(timeout=end - time.time())

    def _route_post(self):
        path = urlparse(self.path).path.rstrip("/") or "/"
        if path == "/auth/login":
            return self._login()
        if path == "/auth/logout":
            self._drain_body()
            return self._send_json(
                200, {"ok": True},
                {"Set-Cookie": self._session_cookie("", 0)})
        m = re.fullmatch(r"/relay/(result|upload)/(relay-[a-f0-9]+)", path)
        if m:
            self._relay_auth()
            jid = m.group(2)
            with _RELAY_COND:
                job = _RELAY.get(jid)
            if not job:
                raise ApiError(404, "relay job not found")
            if m.group(1) == "result":
                body = self._read_json()
                with _RELAY_COND:
                    if body.get("error"):
                        job.update(status="error", error=body["error"],
                                   http_status=body.get("http_status", 502))
                    else:
                        job.update(status="done", result=body.get("result"))
                    _RELAY_COND.notify_all()
            else:
                length = int(self.headers.get("Content-Length") or 0)
                if length > CFG.max_download_bytes:
                    raise ApiError(413, "file too large")
                data = self.rfile.read(length)
                with _RELAY_COND:
                    job.update(status="done", file=data,
                               filename=self.headers.get("X-Filename","download"),
                               ctype=self.headers.get("Content-Type"))
                    _RELAY_COND.notify_all()
            return self._send_json(200, {"ok": True})
        self._require_auth()
        if path == "/dump-jobs":
            job = STORE.add(validate_job(self._read_json()))
            audit("job-queued", job=job["id"], codename=job["codename"],
                  version=job["version"], action=job["action"])
            return self._send_json(201, {"job": job, "status": job["status"]})
        m = re.fullmatch(r"/dump-jobs/(job-[a-z0-9-]+)/(cancel|approve-publish)",
                         path)
        if m:
            self._drain_body()
            job = STORE.get(m.group(1))
            if not job:
                raise ApiError(404, "job not found")
            if m.group(2) == "cancel":
                if job["status"] in ("published-metadata", "failed",
                                     "cancelled"):
                    raise ApiError(409, f"job already {job['status']}")
                job = STORE.update(job["id"], status="cancelled")
            else:
                job = STORE.update(job["id"], publish_approved=True)
            audit("job-" + m.group(2), job=job["id"])
            return self._send_json(200, {"job": job})
        if path == "/dump-downloads":
            body = self._read_json()
            if self._proxy("POST", "/dump-downloads", body):
                return
            return self._issue_download(body)
        raise ApiError(404, "not found")

    # -- handlers ------------------------------------------------------
    def _login(self):
        if not CFG.auth_configured:
            raise ApiError(503, "backend auth is not configured "
                                "(set OWNER_CODE_SHA256 and SESSION_SECRET)")
        ip = self.client_address[0]
        if login_rate_limited(ip):
            raise ApiError(429, "too many failed logins; try again later")
        code = str(self._read_json().get("code") or "")
        if not code_matches(code):
            record_login_failure(ip)
            audit("login-failed", ip=ip)
            raise ApiError(401, "wrong code")
        token = sign_token(
            {"role": "owner", "exp": int(time.time()) + CFG.session_ttl},
            CFG.session_secret)
        _cache_code(token, code)
        audit("login-ok", ip=ip)
        self._send_json(200, {"owner": True},
                        {"Set-Cookie": self._session_cookie(
                            token, CFG.session_ttl)})


    def _proxy(self, method, path_qs, body=None):
        """Forward to private storage host; returns True if proxied."""
        if CFG.storage_root.is_dir():
            return False
        if CFG.relay_secret:
            kind = ("download" if path_qs.startswith("/dump-downloads")
                    else "builds" if path_qs.startswith("/builds")
                    else "tree")
            payload = body if body is not None else {"path_qs": path_qs}
            jid = _relay_create(kind, payload)
            job = _relay_wait(jid, timeout=120 if kind=="download" else 25)
            if not job:
                raise ApiError(504, "storage host did not respond; "
                                    "is the relay agent running?")
            if job["status"] == "error":
                raise ApiError(job.get("http_status", 502),
                               job.get("error", "storage error"))
            if kind == "download":
                token = sign_token({"relay_file": jid,
                    "filename": job["filename"],
                    "exp": int(time.time()) + CFG.signed_ttl,
                    "nonce": secrets.token_hex(8)}, CFG.signing_secret)
                base = CFG.public_base_url or ("https://" + self.headers.get("Host",""))
                return self._send_json(200, {
                    "url": f"{base}/signed-download/{quote(token, safe='.')}",
                    "filename": job["filename"],
                    "expires_in_seconds": CFG.signed_ttl}) or True
            return self._send_json(200, job["result"]) or True
        if not CFG.storage_proxy_url:
            return False
        code = _cached_code(self)
        if not code:
            raise ApiError(401, "re-login required for storage access")
        req = urllib.request.Request(
            CFG.storage_proxy_url + path_qs,
            data=json.dumps(body).encode() if body is not None else None,
            method=method,
            headers={"Content-Type": "application/json",
                     "X-Owner-Code": code})
        try:
            with urllib.request.urlopen(req, timeout=120) as resp:
                raw, status = resp.read(), resp.status
        except urllib.error.HTTPError as e:
            raw, status = e.read(), e.code
        except Exception as e:
            raise ApiError(502, f"storage host unreachable: {e}")
        if path_qs.startswith("/dump-downloads") and status == 200:
            data = json.loads(raw)
            # Rewrite signed URL host to this public instance; the
            # token is verified by the storage host on proxy-back.
            token = data["url"].split("/signed-download/", 1)[1]
            base = CFG.public_base_url or (
                "https://" + self.headers.get("Host", ""))
            data["url"] = f"{base}/signed-download/{token}"
            raw = json.dumps(data).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self._cors_headers(); self.end_headers(); self.wfile.write(raw)
        return True

    def _proxy_signed(self, token):
        if CFG.storage_root.is_dir() or not CFG.storage_proxy_url:
            return False
        req = urllib.request.Request(
            CFG.storage_proxy_url + "/signed-download/" + quote(token, safe="."))
        try:
            resp = urllib.request.urlopen(req, timeout=300)
        except urllib.error.HTTPError as e:
            raise ApiError(e.code, "signed link invalid or expired")
        except Exception as e:
            raise ApiError(502, f"storage host unreachable: {e}")
        self.send_response(200)
        for h in ("Content-Type", "Content-Length", "Content-Disposition"):
            if resp.headers.get(h):
                self.send_header(h, resp.headers[h])
        self.send_header("Cache-Control", "no-store"); self.end_headers()
        while True:
            chunk = resp.read(1024 * 1024)
            if not chunk: break
            self.wfile.write(chunk)
        return True

    def _tree(self, query: dict):
        def q(name):
            return (query.get(name) or [""])[0]
        brand = clean_segment(q("brand").lower(), "brand", required=False)
        codename = clean_segment(q("codename").lower(), "codename")
        version = clean_segment(q("version"), "version", required=False)
        raw = q("path").strip().strip("/")
        if raw:
            target = resolve_download_path("folder", brand, codename,
                                           version, raw)
        else:
            target = resolve_build_root(brand, codename, version)
        entries = []
        for child in sorted(target.iterdir(),
                            key=lambda p: (not p.is_dir(), p.name.lower())):
            if child.is_symlink():
                kind, size = "symlink", None
            elif child.is_dir():
                kind, size = "dir", None
            else:
                kind, size = "file", child.stat().st_size
            entries.append({"name": child.name, "kind": kind, "size": size})
        self._send_json(200, {"brand": brand, "codename": codename,
                              "version": version, "path": raw,
                              "entries": entries})

    def _issue_download(self, body: dict):
        scope = str(body.get("scope") or "")
        brand = str(body.get("brand") or "")
        codename = str(body.get("codename") or "")
        version = str(body.get("version") or "")
        raw_path = str(body.get("path") or "")
        # Validate now so the owner gets an immediate, honest error
        # instead of a signed URL that fails later.
        target = resolve_download_path(scope, brand, codename, version,
                                       raw_path)
        filename = download_filename(scope, codename.lower(), version,
                                     target)
        token = sign_token({
            "scope": scope, "brand": brand.lower(),
            "codename": codename.lower(), "version": version,
            "path": raw_path.strip().strip("/"), "filename": filename,
            "exp": int(time.time()) + CFG.signed_ttl,
            "nonce": secrets.token_hex(8),
        }, CFG.signing_secret)
        base = CFG.public_base_url
        if not base:
            host = self.headers.get("Host", f"{CFG.host}:{CFG.port}")
            scheme = "https" if CFG.cookie_secure else "http"
            base = f"{scheme}://{host}"
        audit("download-issued", scope=scope, codename=codename.lower(),
              version=version, path=raw_path)
        self._send_json(200, {
            "url": f"{base}/signed-download/{quote(token, safe='.')}",
            "filename": filename,
            "expires_in_seconds": CFG.signed_ttl,
        })

    def _signed_download(self, token: str):
        if not CFG.auth_configured:
            raise ApiError(503, "backend auth is not configured")
        payload = verify_token(token, CFG.signing_secret)
        if payload and payload.get("relay_file"):
            with _RELAY_COND:
                job = _RELAY.get(payload["relay_file"])
            if not job or not job.get("file"):
                raise ApiError(410, "download expired; click again")
            data = job["file"]
            self.send_response(200)
            self.send_header("Content-Type", job["ctype"] or "application/octet-stream")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Content-Disposition",
                f'attachment; filename="{job["filename"]}"')
            self.send_header("Cache-Control", "no-store"); self.end_headers()
            self.wfile.write(data); return
        if not payload and self._proxy_signed(token):
            return
        if not payload:
            raise ApiError(403, "signed link is invalid or expired; "
                                "click the download button again")
        target = resolve_download_path(
            payload["scope"], payload.get("brand", ""),
            payload["codename"], payload.get("version", ""),
            payload.get("path", ""))
        filename = payload.get("filename") or "download.zip"
        audit("download-served", scope=payload["scope"],
              codename=payload["codename"], path=payload.get("path", ""))
        if payload["scope"] == "apk":
            size = target.stat().st_size
            if size > CFG.max_download_bytes:
                raise ApiError(413, "download exceeds size limit")
            self._stream_file(open(target, "rb"), size, filename,
                              "application/vnd.android.package-archive")
        else:
            spool, size = build_zip(target)
            self._stream_file(spool, size, filename, "application/zip")

    def _stream_file(self, fh, size: int, filename: str, ctype: str):
        safe_name = re.sub(r"[^A-Za-z0-9._-]+", "-", filename)
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(size))
        self.send_header("Content-Disposition",
                         f'attachment; filename="{safe_name}"')
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        with fh:
            while True:
                chunk = fh.read(1024 * 1024)
                if not chunk:
                    break
                self.wfile.write(chunk)


def main() -> None:
    CFG.data_dir.mkdir(parents=True, exist_ok=True)
    if not CFG.auth_configured:
        print("WARNING: auth not configured — set OWNER_CODE_SHA256 and "
              "SESSION_SECRET (see README.md). Protected endpoints will "
              "return 503.", flush=True)
    print(f"storage root: {CFG.storage_root} "
          f"(exists={CFG.storage_root.is_dir()})", flush=True)
    server = ThreadingHTTPServer((CFG.host, CFG.port), Handler)
    print(f"xyperota-dumps-backend listening on "
          f"http://{CFG.host}:{CFG.port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
