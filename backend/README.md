# XyperOTA /dumps — Private Backend

Owner-only backend for the xyperota.app `/dumps` console: queue
Dump It / Analyse It jobs and issue short-lived signed downloads
(whole ROM tree / partition / folder `.zip`, single APK) from private
ROM Scout storage. **ROM binaries are never hosted publicly** — this
server is the only door, it requires the owner code, and every download
link expires (default 10 minutes).

Pure Python 3.10+ standard library. No dependencies, no secrets in code.

## What it does

| Endpoint | Auth | Purpose |
|---|---|---|
| `GET /health` | – | liveness, `auth_configured`, storage present |
| `POST /auth/login` `{code}` | code hash | sets HttpOnly owner session cookie |
| `POST /auth/logout` | – | clears cookie |
| `GET /auth/me` | ✓ | `{owner:true}` |
| `POST /dump-jobs` | ✓ | queue job (validated, deduped, SSRF-checked URL) |
| `GET /dump-jobs` · `GET /dump-jobs/<id>` | ✓ | list / one job with status |
| `POST /dump-jobs/<id>/cancel` | ✓ | cancel queued job |
| `POST /dump-jobs/<id>/approve-publish` | ✓ | record metadata-publish approval |
| `GET /dump-jobs/queue.json` | ✓ | export queue |
| `GET /tree?brand&codename&version&path` | ✓ | list a private folder (file browser) |
| `POST /dump-downloads` `{scope,brand,codename,version,path}` | ✓ | returns `{url, filename}` signed URL |
| `GET /signed-download/<token>` | token | streams the zip/APK, then link dies |

Auth details:

- The owner code itself is **never stored or sent back**. The server
  holds only `OWNER_CODE_SHA256` (SHA-256 hex of the same code as the
  Internal Tracker) and compares digests with `hmac.compare_digest`.
- Sessions + download tokens are HMAC-SHA256 signed with
  `SESSION_SECRET` / `SIGNING_SECRET` from the environment.
- API clients may instead send `X-Owner-Code: <code>` per request.
- Login is rate-limited (10 failures / 15 min / IP); every login, job
  and download is written to `data/audit.log` (no codes/tokens logged;
  signed-download URLs are redacted in server logs).

Path safety: brand/codename/version must match a strict segment regex;
download paths reject `..`, absolute paths and non-allowlisted first
segments (partitions only: `system vendor product system_ext odm boot
bootimg bootdts mi_ext mi_product system_dlkm vendor_dlkm odm_dlkm`);
the resolved real path must stay inside the build root; symlinks inside
a tree are skipped when zipping, so a ROM tree cannot pull files from
outside private storage. Size/file-count caps are env-configurable.

Storage layouts recognised under `ROM_STORAGE_ROOT` (first match wins):

```
<root>/<brand>/<codename>/<version>/<partition>/...
<root>/<codename>/<version>/<partition>/...
<root>/<codename>/<partition>/...        # ROM Scout extracted-partitions
```

## Run locally

```bash
cd ~/workspace/projects/xyperota-dumps-backend
cp .env.example .env        # fill in real values on the server only
# owner-code hash (use the Internal Tracker code; type it, don't paste
# it into chat/logs):
printf %s 'YOUR-CODE' | sha256sum   # -> OWNER_CODE_SHA256
openssl rand -hex 32                 # -> SESSION_SECRET
openssl rand -hex 32                 # -> SIGNING_SECRET
chmod 600 .env
./run.sh                             # http://127.0.0.1:8787
curl http://127.0.0.1:8787/health
```

Without `OWNER_CODE_SHA256`/`SESSION_SECRET` the server still starts
but protected endpoints return `503` — it never runs unauthenticated.

Tests (fake ROM tree + throwaway test code, localhost only):

```bash
python3 -m unittest discover -s tests -v
```

Worker (hands queued jobs to the real ROM Scout pipeline):

```bash
# Wrapper receives a job-JSON file path; exit 0 = report ready.
WORKER_COMMAND="/path/to/rom-scout-run.sh" python3 worker.py --once
WORKER_COMMAND="/path/to/rom-scout-run.sh" python3 worker.py --loop
```

If `WORKER_COMMAND` is unset the worker prints the next job and exits
without changing its status — nothing is ever marked done that did not
run. Metadata publish still needs the owner's approve-publish call.

## Wire the website to it

In `xyperota-site/dumps/dumps-private.js` set:

```js
var QUEUE_ENDPOINT    = "https://api.xyperota.app/dump-jobs";
var DOWNLOAD_ENDPOINT = "https://api.xyperota.app/dump-downloads";
```

The page already POSTs with `credentials:"include"` and only marks a
job `queued-backend` on HTTP success; download buttons enable
themselves and navigate only to the returned signed URL (the frontend
requires an `https://` URL, hence `PUBLIC_BASE_URL` must be https).

One addition is still needed in the page: after the owner enters the
code at the gate, also call the backend once so the session cookie
exists (the static gate alone cannot set it):

```js
await fetch("https://api.xyperota.app/auth/login", {
  method: "POST", credentials: "include",
  headers: {"Content-Type": "application/json"},
  body: JSON.stringify({code: enteredCode})
});
```

For the cookie to be sent from `xyperota.app` to `api.xyperota.app`,
keep `ALLOWED_ORIGIN=https://xyperota.app`, `COOKIE_SECURE=1`, and
serve the API over https on the same registrable domain (subdomain is
fine with `SameSite=Lax` for fetch POSTs from the same site).

## Deploy option A — Cloudflare (recommended)

The backend must run where the private ROM storage is (this machine or
a VPS with the extracted trees). Cloudflare provides the public https
front door + an extra owner-only wall:

1. Run the backend bound to localhost (`HOST=127.0.0.1`, `PORT=8787`)
   under systemd/`run.sh`, secrets in `.env` (`chmod 600`).
2. Install `cloudflared`, create a tunnel, and route
   `api.xyperota.app` → `http://127.0.0.1:8787`. No inbound ports are
   opened on the machine.
3. In Cloudflare Zero Trust → Access, add an application for
   `api.xyperota.app` **and** `xyperota.app/dumps/*` with a policy
   allowing only the owner's email. This makes the static `/dumps`
   pages truly private too (the in-page password gate becomes a second
   layer, not the only one).
4. Set `PUBLIC_BASE_URL=https://api.xyperota.app` so signed URLs use
   the public https host. Signed links still expire in minutes and
   only work for the exact scope/path they were issued for; Access on
   top means even a leaked link needs the owner's Cloudflare login.
5. Verify logged-out: `curl https://api.xyperota.app/health` should
   hit Access first; from the site, queue a job and download a folder
   zip end-to-end before announcing anything.

VPS variant: same server behind Caddy/Nginx with a Let's Encrypt cert
for `api.xyperota.app`, firewall allowing only 443, `.env` secrets,
systemd unit running `run.sh` as a non-root user with read-only access
to `ROM_STORAGE_ROOT` and write access only to `DATA_DIR`.

## Deploy option B — Supabase (auth/queue) + this worker

Supabase can replace parts, but not the private file serving: extracted
ROM trees are far too large/private for public buckets, and zipping a
partition needs a machine with the files. Sensible split:

- **Supabase Auth**: owner-only user (disable public sign-ups).
- **Postgres `dump_jobs` table** mirroring `queue-schema.json`, RLS
  enabled with a policy `auth.uid() = owner_uid` for all operations;
  the website inserts/selects jobs with the anon key + owner session.
  `service_role` key stays server-side only, never in page JS.
- **This backend** (or the same code on a VPS/tunnel) verifies the
  Supabase JWT instead of/alongside the code cookie, polls
  `dump_jobs` for `queued-backend` rows, runs ROM Scout, writes back
  status/percent, and serves signed downloads from private storage.
  Keep `OWNER_CODE_SHA256` login as a break-glass path if desired.
- Do **not** put ROM zips/APKs in Supabase Storage public buckets. If
  a finished private zip must be handed over via Storage, use a
  private bucket + `createSignedUrl` with a few-minutes expiry and
  delete the object after download.

## Security checklist

- [ ] `.env` filled on the server only, `chmod 600`, never committed
- [ ] `OWNER_CODE_SHA256` is the hash — the code itself appears nowhere
- [ ] API reachable only over https (tunnel/reverse proxy), `HOST=127.0.0.1`
- [ ] Cloudflare Access (owner email only) on `api.` + `/dumps/*`
- [ ] `ROM_URL_HOST_ALLOWLIST` set to official Xiaomi CDN hosts
- [ ] Worker command runs as a limited user; disk quota checked pre-download
- [ ] `data/audit.log` reviewed; backups of `data/` (jobs/audit) only
- [ ] Logged-out test: queue + download endpoints refuse (401/Access)

## Storage relay (Render + private storage host)

Render has no ROM files (`storage_root_exists:false`). The storage
host (machine with `extracted-partitions/`) runs `relay_agent.py`,
which polls the public backend outbound — no inbound tunnel needed:

1. Set the same `RELAY_SECRET` (long random) on Render and in the
   storage host `.env.live` (`chmod 600`, never in chat/git).
2. Storage host: `./start-storage-host.sh`
3. Owner unlocks xyperota.app/dumps with the code; the page logs into
   the backend, then `/builds`, `/tree`, `/dump-downloads` are relayed
   to the storage host and APK/zip bytes stream back through Render
   via short-lived signed URLs. Unauthenticated requests get 401.
