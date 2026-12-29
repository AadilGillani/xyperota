# @XyperUpdateBot + XyperOTA Telegram automation

One bot, two jobs:
1. **Interactive bot** (`src/bot.py`) — XiaomiGeeks-style commands + XyperOTA extras.
2. **Channel automation** (`src/automation.py`) — GitHub Actions every 30 min
   sends verified updates to the right channel: certification, internal
   (private only), system apps, OTA/tracker, news, app releases.

## Commands
OS: /recovery /fastboot /latest /archive /list /ota · Firmware: /firmware
/vendor /eu /twrp /of /pb /oss · Device: /whatis /codename /models /specs ·
XyperOTA: /systemapps /certification /tracker /internal (owner) /dumps
/romscout /app /website /news /mods /network · /subscribe /subscriptions
/unsubscribe /set_codename /set_lang /settings · /guides /unlockbl /tools /arb

## One-time setup (Aadil)
1. @BotFather → /newbot → name `Xyper Update`, username `XyperUpdateBot`.
2. BotFather → /setcommands → paste `docs/botfather-commands.txt`.
3. Add bot as **admin** (post messages) to every XyperOTA channel/group.
4. Token ONLY into GitHub Secrets / host env — never in chat or code.
5. Push this folder to a repo (e.g. AadilGillani/xyperota under
   `telegram/` or its own repo). Workflow: `.github/workflows/xyperupdatebot.yml`.
6. GitHub Secrets: `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_CERTIFICATION`,
   `TELEGRAM_CHAT_SYSTEM_APPS`, `TELEGRAM_CHAT_INTERNAL`, `TELEGRAM_CHAT_DUMPS`
   (numeric chat IDs for private/env channels), feed URLs as feeds go live:
   `OTA_TRACKER_FEED_URL`, `TRACKER_RSS_URL`, `INTERNAL_TRACKER_FEED_URL`,
   `SYSTEM_APPS_FEED_URL`, `CERTIFICATION_FEED_URL`, `NEWS_RSS_URL`.
7. Enable each source in `config/sources.json` only when its feed is verified.
8. Actions → run workflow `mode=test dry_run=1`, then `dry_run=0`,
   then `mode=backfill days=120` for 3–4 month backfill.
9. Interactive bot needs an always-on host (Render worker / Railway / VPS):
   `TELEGRAM_BOT_TOKEN=... TELEGRAM_OWNER_ID=<your numeric id> python3 src/bot.py`

## Safety
- Dry-run default. Internal builds hard-routed to private chat, never public.
- Source + download domains allowlisted; OTA needs device/build/region;
  incremental needs exact from_build; fastboot must be .tgz; checksums checked.
- No copied posts/media from other channels; credit feed source in post.
- System-app APKs linked, not re-hosted. Certification ≠ launch.

## Test
`python3 tests/test_templates.py` · `DRY_RUN=1 python3 src/bot.py` ·
`DRY_RUN=1 python3 src/automation.py test`
Feed item shapes: `data/feed-examples.json`. Research: `docs/CHANNEL_RESEARCH.md`.

## Real feeds live (2026-12-29)
- OTA + internal: XM Firmware Updater public `latest.yml` (credit in post), Recovery+Fastboot buttons grouped; test builds OS*.0.100.x -> private internal only.
- System apps: MobileOS Updates (MemeOS) public app-page watchlist, Download APK button to app page.
- Certification: Google Play public supported-devices CSV (Xiaomi/Redmi/POCO).
- News: XimiTimes RSS headline+link+summary, credit.
- No test posts: `test` previews real items, never sends.
- `backfill` = all previous available in feeds, capped 25/kind/run, dedupe persists; scheduled `run` every 15 min caps 5/kind.
- Needed secrets: TELEGRAM_BOT_TOKEN (set), TELEGRAM_CHAT_INTERNAL (private internal chat id). Public handles used for certification/system-apps/dumps.

## 2026-12-29 fix: 429 / system apps / internal / own-site links
- Sender honours Telegram `retry_after`, paces 3.5s (`SEND_DELAY_SECONDS`), retries 429/5xx/network x4.
- Priority: system_app, internal_build, certification, then OTA; caps backfill 10/kind, run 3/kind.
- Dedupe per target (`key@target`), persisted after each delivery; a 429-failed channel retries next run. Legacy bare keys = all targets (no duplicates); optional `REPLAY_LEGACY_TARGETS=download,pakistan_india` one-off replay to those targets only.
- No source-credit lines/links in posts; buttons link xyperota.app (system apps -> own version page) + official ROM download buttons.
- Chat env secret (numeric id) overrides @handle. Internal builds still need `TELEGRAM_CHAT_INTERNAL` secret (private channel numeric -100... id, bot admin); without it they stay unseen, never public.
