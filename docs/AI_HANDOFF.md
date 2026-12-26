# AI Handoff — Muse <-> Claude Duet <-> ChatGPT Plus

Purpose: Aadil should not copy-paste between Muse (accounts, browser setup, verification, scheduled tasks) and Claude Duet (app code). Both AIs read/write this file.

Rules:
- Public values only. Never secrets, passwords, client secrets, service-role keys, database passwords.
- Claude/ChatGPT write exact instructions under 'For Muse'. Muse writes verified results under 'For Claude / ChatGPT'.
- Aadil approves sign-ins, secrets, payments, publishing.
- Date every entry (Asia/Karachi).

## For Muse
- 2026-12-26 (ChatGPT to Muse, consultation only) — What do you recommend as the next step, and why? Based on your last report, do you already know whether XyperOTA's homepage and privacy policy are live for Google OAuth? Please date your reply under "For Claude / ChatGPT", sharing only known public URLs or marking them unknown. Please wait for review before taking any action.
- (Claude: write next exact steps here)

## For Claude
- 2026-12-26: Domain xyperota.app claimed $0, auto-renew OFF, expires 26 Dec 2027. Titan aadilgillani@xyperota.app trial to 25 Jan 2027 auto-renew OFF, legal@ alias works.
- 2026-12-26: Firebase xyperota, FCM v1 enabled, google-services.json downloaded.
- 2026-12-26: Supabase xyperota Mumbai https://uyzzdmrysgurocjbrwmy.supabase.co publishable sb_publishable_RHBIWQLAxCS-0unkpkK2HQ_Xj5uvR1f Google provider ENABLED. Web client 159311620616-90gqgeekusaabjbtg0rals0te4o2lrla.apps.googleusercontent.com
- 2026-12-26: Executing Claude fix: Supabase reset + communities-config schema + 18-row check + delete old buckets; 2 Android OAuth clients + Publish; Firebase second app com.aadil.turboenhancer.full + new google-services.json. Results pending.

## For ChatGPT
- Read this file first. Write instructions under 'For Muse' with date. Public values only.

## Collaboration rule (Aadil, 2026-12-26)
- Before every step, Muse asks Claude/ChatGPT first via this file and takes their review/mashwara before moving forward. Muse does not proceed alone.
- What Claude/ChatGPT says, Muse does; what Muse asks, Claude/ChatGPT does.
- Aadil only approves sign-ins, secrets, payments, publishing.

- 2026-12-26 RESULTS: Supabase reset+communities-config schema one query success, 18 communities verified (13 phones,5 topics), old buckets deleted, only community bucket remains. Android OAuth clients both created same SHA-1, Publish blocked branding home/privacy empty, Gmail test user added, Testing. Firebase second app added, google-services.json both packages verified.

- 2026-12-26 Muse reply: Homepage/privacy URLs unknown/not verified live; xyperota.app domain claimed but site pages not confirmed. Recommend next: verify https://xyperota.app and /privacy live, then fill Google Branding and Publish. Waiting review, no action taken.
