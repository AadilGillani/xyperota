# Roadmap

Working name: Turbo Enhancer. "HyperLens" is a candidate name; its trademark and store availability haven't been checked.

Principles: free, no ads, no account, local-first. Every install is user-confirmed and passes the safety checks. No firmware flashing, no bootloader or anti-rollback tricks, no spoofed requests to Xiaomi's servers.

## Install safety checks (every install)
1. Source shown (MobileOS Updates, APKMirror, local file)
2. APK readable and signed
3. Signing key matches the installed app (Android also enforces this)
4. Compatible: package, version not lower, min SDK (next: ABI, region, codename)
5. What changes: permissions, components, trackers, libraries (done in 0.1)
6. Community reports for that version (needs backend)
7. Recovery: keep the previous APK where readable (rollback vault, planned)
8. User confirms; Android confirms again

A matching signature means the same developer, not that an update is safe. The app says so.

## v0.1 (this build)
- Device and ROM info, system update check by branch
- System apps vs MobileOS Updates (Global/China)
- All apps vs APKMirror (search + feed, 3 s between requests)
- LibChecker-style analysis; pre-install diff; change history
- Package installer + optional root installer; split bundles (APKS/APKM/XAPK zips)
- Themes: Nova Dark, Material You, AMOLED
- Optional community reports (Supabase, off by default)

## v0.2 (next)
- SHA-256 shown and compared where the source lists one
- Certificate inspector (fingerprints, signing lineage)
- Version pinning / ignore a release
- Warning when the ROM's Android letter doesn't match the running Android version
- Two flavors: Full (GitHub, QUERY_ALL_PACKAGES) and Play (<queries>, limited inventory)
- Signed GitHub releases with a private release key (GitHub secret)

## v0.5
- Update rules: daily background check (WorkManager), Wi-Fi only, notifications
- Rollback vault: copy current APK and splits before each update
- Permission timeline per app
- Backup and restore of settings and app list
- Shizuku installer as an optional path with a clear fallback when Shizuku can't start
- Home screen widget: updates available

## v1.0
- Battery health and thermal info where Android exposes them
- Offline device database (codename lookup)
- Tools: hidden settings shortcuts (allowlist per device), safe debloat via Shizuku/ADB with a restore journal
- News (licensed feeds or source links only), upcoming updates by codename
- Report moderation and abuse protection; stability view per version (counts only, no scores until there's enough data)
- Localisation (English, Urdu, Hindi, Chinese, Indonesian, Spanish, Russian, Arabic)

## Later
- Exported-component audit, dangerous-permission dashboard, accessibility/device-admin audit
- Diagnostics (sensors, display, touch, audio)
- App freezer, batch APK export/install (Shizuku/root, journaled)
- Experimental: "what changed for me" plain-language summary, update risk from report patterns, tracker trend per app

## Requests received (backlog)
- Signature check, rollback vault, update rules, hash check, permission timeline, split APK support, backup and restore, battery health, widget, offline device database.
- The 100-feature strategy plan and the technical review are tracked here by phase; claims in them are unverified until checked.

## Plan after test build 4 (Dec 26)
- Build 5: home screen widget (update status, patch age, EOL countdown); update size and time estimate for app and ROM updates; changelog digest (plain-English summary of long ROM changelogs, shown on the build page); "Is it safe to update?" score from community reports (needs the reports server switched on); two-phone comparison; camera app finder.
- Build 6: spec database for many phones (format in docs/SPECS_FORMAT.md, shared with the website); rankings only from data we may use (benchmark and popularity need a licensed source); bootloader and flashing guides matched to the phone (read-only guides, the app never flashes).
- "More from us" section for future companion apps: plain descriptions, no fear-based ads.

## Build 5 decoder design (Aadil, Dec 26)
- Colour-coded pills with "?" tooltips: OS and version, Android letter, device code (codename plus every retail name), region (and what differs), channel (unlocked XM vs carrier), and the suffix after the build such as .C07 / .D02 (meaning to be verified before it ships).
- One shared data file with the website: android_letters, codename_map (codename, device code, marketing names, model numbers), region_codes.
- Tooltips must warn that flashing another region's ROM can need an unlocked bootloader, wipe data or hit anti-rollback. Never call it safe.
- Secret codes: only codes verified on Xiaomi/HyperOS; red warning on anything that resets, wipes or changes settings; show and copy only, never dial.

## Build 6 (Aadil picked all six, Dec 26)
- Anti-rollback check before installing an older ROM.
- ROM download verifier (MD5 against the published value).
- Bootloader unlock guide for the user's phone, with Xiaomi's waiting period (guide only).
- Screen and hardware tests: dead pixels, burn-in, touch, speakers, sensors.
- Heat and throttling test.
- Rollout alerts by region (notify when HyperOS 4 reaches the user's region).
- Also carried over: "Is it safe to update?" score (needs reports server), benchmark scores from a source we may use.
