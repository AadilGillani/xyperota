#!/usr/bin/env python3
"""Upload CI APK artifacts to the XyperOTA CI Telegram channel.

Stdlib only. Env: TELEGRAM_BOT_TOKEN (required), TELEGRAM_CHAT_CI
(numeric chat id preferred; falls back to @xyperotaci), plus CI_* log fields.
Telegram bots can send documents up to 50 MB; larger APKs get a log
message with the Actions run link instead of a failed upload.
"""
import hashlib, json, mimetypes, os, sys, time, urllib.request, uuid
from pathlib import Path

TOKEN = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
CHAT = os.environ.get("TELEGRAM_CHAT_CI", "").strip() or "@xyperotaci"
MAX_BYTES = 50 * 1024 * 1024
API = f"https://api.telegram.org/bot{TOKEN}"

def api(method, fields, file_field=None, file_path=None):
    boundary = uuid.uuid4().hex
    body = b""
    for k, v in fields.items():
        body += f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
    if file_field and file_path:
        p = Path(file_path)
        ctype = mimetypes.guess_type(p.name)[0] or "application/vnd.android.package-archive"
        body += (f"--{boundary}\r\nContent-Disposition: form-data; name=\"{file_field}\"; "
                 f"filename=\"{p.name}\"\r\nContent-Type: {ctype}\r\n\r\n").encode()
        body += p.read_bytes() + b"\r\n"
    body += f"--{boundary}--\r\n".encode()
    req = urllib.request.Request(f"{API}/{method}", data=body,
        headers={"Content-Type": f"multipart/form-data; boundary={boundary}"})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                return json.loads(r.read())
        except urllib.error.HTTPError as e:
            data = json.loads(e.read() or b"{}")
            retry = data.get("parameters", {}).get("retry_after")
            if e.code == 429 and retry and attempt < 4:
                print(f"429, sleeping {retry + 2}s"); time.sleep(retry + 2); continue
            raise RuntimeError(f"Telegram {method} failed {e.code}: {data.get('description')}")
    raise RuntimeError("Telegram retries exhausted")

def caption(apk: Path, sha: str) -> str:
    flavor = "Play" if "-play-" in apk.name else "Full"
    version = os.environ.get("CI_VERSION") or apk.name.split("-")[1]
    lines = [
        f"🔨 XyperOTA CI build #{os.environ.get('CI_RUN_NUMBER','?')} — {flavor} debug APK",
        f"📦 Version: {version} ({flavor})",
        f"🌿 Branch: {os.environ.get('CI_BRANCH','?')}",
        f"🧾 Commit: {(os.environ.get('CI_COMMIT') or '?')[:7]} {os.environ.get('CI_COMMIT_MSG','')}".strip(),
        f"📏 Size: {apk.stat().st_size/1048576:.1f} MB",
        f"🔐 SHA-256: {sha}",
        f"▶️ Run: {os.environ.get('CI_RUN_URL','')}",
        "⚠️ Debug/test build — install over previous test build only.",
    ]
    return "\n".join(lines)[:1024]

def main():
    if not TOKEN:
        print("TELEGRAM_BOT_TOKEN missing; skipping CI upload."); return 0
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "out")
    apks = sorted(out.glob("*.apk"))
    if not apks:
        print(f"No APKs in {out}"); return 1
    shas = {}
    sha_file = out / "SHA256.txt"
    if sha_file.exists():
        for line in sha_file.read_text().splitlines():
            parts = line.split()
            if len(parts) >= 2: shas[Path(parts[1]).name] = parts[0]
    sent = 0
    for apk in apks:
        sha = shas.get(apk.name) or hashlib.sha256(apk.read_bytes()).hexdigest()
        cap = caption(apk, sha)
        if apk.stat().st_size > MAX_BYTES:
            api("sendMessage", {"chat_id": CHAT, "text": cap + "\n⚠️ APK >50 MB bot limit — download from the Actions run artifact."})
            print(f"{apk.name}: too large, log message sent"); sent += 1; continue
        api("sendDocument", {"chat_id": CHAT, "caption": cap}, "document", apk)
        print(f"{apk.name}: sent to {CHAT}"); sent += 1
        time.sleep(3.5)  # pace under Telegram flood limits
    print(f"done: {sent}/{len(apks)} APK log entries sent")
    return 0

if __name__ == "__main__":
    sys.exit(main())
