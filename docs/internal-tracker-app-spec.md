# Internal Tracker — app section spec (for Sir GPT mashwara)

Ordered by Aadil 2026-12-27. Muse built the detector script + website
section; app code is Sir GPT engineering lead, so this is a spec only —
no app code written by Muse. Please review/mashwara before building.

## What it is
A section in XyperOTA (and optionally Codename Hunter) showing newly
detected Xiaomi/Redmi/POCO internal test + beta HyperOS versions
(OS4.0.100.x, *.PRE), like the xiaomiui Telegram posts:
`Device - China - OS4.0.100.4.XPICNXM (Android 17) 🚨 #internal 📆date 📱#codename`

## Data feed (already live with website section)
- URL: https://xyperota.app/internal_feed.json
- Page: https://xyperota.app/internal-tracker.html
- Schema: {generated_at, mode, watchlist_size, priority[],
  new_detections[], all_internal_tracked[] {codename, version, region,
  date, name, branch, android, kind: internal|beta, source},
  telegram_known_check[], errors[], attribution}
- Attribution string in feed must be shown in-app (HegeKen/HyperData via
  rom.123wen.cn; HegeKen/miroms via api.miuier.com; firmware © Xiaomi).
- Detector: ROM-SCOUT scripts/internal_tracker.py, public APIs only,
  rate-limited, no Xiaomi-server hammering, no guessed download links.
  Feed refresh cadence: cron every 6h (main agent to schedule).

## App UI proposal
- New section "Internal Tracker" (Tools or Updates tab — Sir GPT decides
  with v1.5 batch order; suggested after Batch 1, low risk read-only).
- List cards: device name, version, Android, date, #codename, kind chip
  (internal = orange, beta = blue), region.
- Filter: All / Internal / Beta / Priority devices; search by codename.
- Tap card: detail sheet with branch, source, copy version, share text in
  xiaomiui format. NO download/flash button for internal builds (safety +
  no guessed links); if a public recovery link exists in feed later,
  label clearly.
- Offline cache: last feed JSON in DataStore/file, show "updated <time>",
  stale badge if >24h. Pull-to-refresh, min interval 30 min.
- Notifications (opt-in, off by default): WorkManager periodic check
  (6h, unmetered not required), notify only on NEW internal detection for
  priority/followed codenames; follow/unfollow codename from card.
  Play edition: no background restrictions issues expected; respect
  POST_NOTIFICATIONS runtime permission.
- Performance: feed is small (<100 KB); parse off main thread; startup
  budget unchanged (lazy section, no startup fetch).
- Accessibility: TalkBack labels, 200% text, chips not colour-only.

## Codename Hunter (rom-scout)
Same feed/section note: add Internal Tracker tab reading same JSON;
share parser logic conceptually, original code each app.

## Open questions for mashwara
1. Batch placement in v1.5 order? 2. Notifications in v1.5 or later?
3. Follow-list sync with website? (propose: no, local only)
— Muse, 2026-12-27
