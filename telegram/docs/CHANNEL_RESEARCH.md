# Channel / source research (formats & mechanisms, original implementation)

Rule: learn formats/mechanisms only. Never copy other channels' posts, posters,
media or text; never scrape Telegram channels as a feed. Use structured public
feeds/APIs or our own tracker output, credit the source in every post.

## XiaomiGeeksBot / Uranus (@XiaomiGeeksBot)
Public command list (xmfirmwareupdater.com/projects/uranus-chatbot):
recovery, fastboot, latest, archive, firmware, eu, twrp, of (OrangeFox),
pb (PitchBlack), specs, models, whatis/codename, oss, subscribe
firmware|rom, subscriptions, set_codename (preferred device, also per-group),
set_lang (10+ languages), settings, guides, unlockbl, tools, arb.
Mechanism: codename-first lookup, preferred device fallback, subscriptions
push new builds, works in PM + groups. XyperUpdateBot implements all of these
in original code plus XyperOTA extras. Their code is GPL-3.0 — not copied.

## XiaomiTime / XimiTimes network
- @xiaomiui (news, ~135k): launches, leaks, HyperOS rollout, several posts/day,
  network footer linking group/photography/download/mods/Turkish branch.
- @miui_download (~145k): OTA posts = device poster + "Device - Region -
  Build (Android)" + date + #codename_region tag + Recovery ROM + changelog
  excerpt + network footer. Internal posts: "🚨 New internal test version
  detected! #internal" + date + codename tag, no download.
- @hyperosfirmware: system-app posts = "New <App> Update 👇 / 🗞 version /
  🌏 Region / 🗃 Size / 🔗 Download APK" + network footer.
Mechanism: one purpose per channel, same footer everywhere, poster per device,
hashtag per codename for search. We adopt purpose-split + footer + hashtags
with our own templates/posters.

## XM Firmware Updater / MIUI Updates Tracker (yshalsager)
- @MIUIUpdatesTracker: "#HyperOS New update available! Device / Codename
  #tag / Type Stable Recovery|Fastboot / Version build | Android / Size" +
  footer. Compact, machine-generated.
- Mechanism: miui-updates-tracker script watches Xiaomi servers, posts to
  Telegram/Discord, publishes public YAML + per-device RSS feeds reusable
  with attribution. Our automation has an RSS adapter for such feeds
  (TRACKER_RSS_URL) and credits the source; download buttons only from
  structured verified URLs, never guessed.
- @XiaomiFirmwareUpdater: firmware/vendor packages (device/codename/version/
  Android/region/filename/size/MD5/download).

## Xiaomi Certification Tracker (@XiaomiCertificationTracker)
Scrapers over TENAA, FCC, BIS, TÜV SÜD, EEC/EAEU, IMDA, SDPPI/POSTEL, NBTC,
TKDN, Bluetooth SIG, Wi-Fi Alliance, GCF, Google Play, Xiaomi Global/India.
Post: "New <authority> certificate added! Model / Device / Codename / Type /
Certification / Date". Our certification kind mirrors fields with provisional
identity warning. Feed = our own scraper JSON (CERTIFICATION_FEED_URL).

## XTB (@XTN_channel, Russian, ~90k)
News/reviews/firmware/guides + YouTube; system-app posts with changelog
bullets + compatibility warning ("Android 15+, not POCO") + discussion.
Lesson: always add compatibility warning + what's-new bullets. Our system_app
and news templates include warnings; news = own summary + source link only.

## Other popular Xiaomi/HyperOS channels (inspiration / audience)
@XiaomiSystemAppsUpdates, @MiuiSystemUpdater (system apps), @xiaomihsu,
@Mi_Updates, @XHyperOS, Ferch Tech HyperOS updates, @xiaomiuimods (mods),
device update channels (e.g. Redmi Note 10 Pro Updates) with discussion +
photography + cloud + off-topic spokes. Lesson: device spokes only with a
maintainer; shared rules/Rose federation; off-topic separated.

## Verified feed plan
1. XyperOTA GitHub releases — live now (github_releases adapter).
2. OTA/tracker — own tracker JSON (OTA_TRACKER_FEED_URL) and/or XMFU RSS
   with credit (TRACKER_RSS_URL). Buttons: Recovery ZIP / Incremental OTA
   (exact from_build) / Fastboot TGZ, allowlisted Xiaomi/XMFU domains.
3. Internal — owner-only JSON feed, hard-routed to private chat.
4. System apps — own tracker JSON linking hyperosupdates.com/ximitimes.com
   APK pages; link only, no re-hosted APKs.
5. Certification — own scraper JSON.
6. News — RSS headline+link+own summary.
Backfill: workflow mode=backfill days=120 (3–4 months), dedupe state persisted.
