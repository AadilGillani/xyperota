# XyperOTA 2.0 alpha.3 — implementation versus researched candidates

Inputs: [100 Communities candidates](communities-v2-100-feature-research.md) (C01–C100, top 50 selected), [100 Tools candidates](V20_TOOLS_RESEARCH_100.md) (T001–T100, top 50 selected). **200 researched; 100 prioritized, not 100 delivered.** This alpha integrates reviewed code from the isolated tools branch through `f780072`, not the proprietary source/UI of Reddit, Mi Community, App Manager, MT Manager or MemeOS. Details: [tools diagnostics](V20_TOOLS_DIAGNOSTICS.md).

| Registry | Alpha implementation status (CI required) |
| --- | --- |
| C01–C06 | Expanded directory with 348 unique observed ROM codenames from the bundled 2026-12-26 catalog (200 exact single names, 100 alias sets, 48 ambiguous codename-only entries) plus featured groups and up to 2,000 real server rows. Alias/brand search; deduplication keeps distinct hardware/server IDs; supported/EOL/unknown exact official evidence; Android 8–17, HyperOS 1–4, MIUI legacy and topics. No promise of complete marketed-model list or regional eligibility. |
| C07–C12 | Contextual post button, searchable legacy composer, private text+four-image drafts, central draft search/delete/autosave and account-scoped signed-in legacy draft storage; local-only debug disclosures, account/rules preflight, retry, and section proposal screen. Existing numeric admin RPC can create live custom topics. UUID text/photo publication and media-read compatibility are capability-gated by reviewed contract, not deployed; no fictional server post. |
| C14–C16 | Existing feed navigation preserved; original catalog/room cards with local bookmarks and description. Feed compact/card preference in alpha.4 (await CI). |
| C18, C20–C22, C28–C29, C50 | Existing flair/build context preserved, clear device/build field, bug/update templates, bounded directory pagination, retry and local suggested topic/catalog fallback; server-sourced allowlisted flair filtering and stable page offsets in alpha.4 (await CI) with official support source/date. No cache of private server posts. |
| Remaining C IDs | Backlog, not delivered. Existing legacy votes/comments/join/report/moderation/image features are not counted as new work and not verified against deployed UUID backend. |
| T001–T006 | Live platform battery readings, distinct condition vs driver SOH/capacity ratio, charging source and ETA where exposed, bounded selected bugreport TXT/ZIP and recognized battery-only fields. |
| T007–T010, T014 | Partial: sanitized local report results, separate live/import evidence, history summaries/deletion, unknown states and source distinction. No unsupported health inference, log upload, source averaging, complete retention/pause/export suite or exact interval promises. |
| T016–T019, T022–T024, T026, T030, T034, T038 | Partial: declared manifest metadata/components/export filters, provider declarations, app flags/metadata names, installer/dates, Android App Info shortcut, bounded APK archive entries and categories. No hidden component execution, cryptographic scheme claim, full dependency or deep-link matcher. |
| T041, T046–T047 | SAF read-only selected folder and file metadata, immediate within-folder search/sort, SHA-256/SHA-512/legacy MD5 with expected hash compare, bounded text preview. No recursive device-wide scan, broad root access, file mutation or persistent grant. |
| T049–T050 | Partial read-only archive and text preview only; no extraction or editor/save. |
| Remaining T IDs | Backlog, not delivered. |

## Backend review gates and sources

- Official Xiaomi support/EOL: https://trust.mi.com/misrc/updates/phone and https://trust.mi.com/misrc/updates/phone?tab=eol ; snapshot checked 2026-12-31, Xiaomi listed last update 2026-12-15. Exact marketed model matches only; ambiguous variants and a passed policy date remain unknown unless explicitly EOL.
- HyperOS 4 public rollout/beta discussion reference: https://www.mi.com/global/hyperos/ ; Android 17 release https://developer.android.com/blog/posts/android-17-is-here .
- [Staged topic seed](../backend/supabase/migrations/20261231_community_topics_review.sql) is not deployed.
- [Staged UUID post contract](../backend/supabase/migrations/20261231_uuid_post_contract_REVIEW.sql) intentionally fails if existing UUID tables, RLS, can_post(uuid), storage contract are missing. Authenticated SECURITY INVOKER RPC preserves RLS, limits input/photos/rate, checks image path/ownership prefix/existence and returns exact publication receipt. Requires owner-approved actual schema/policy review, transactional staging and authenticated test accounts before rollout. No production database writes or OAuth reconfiguration were performed by this branch. Debug OAuth remains disabled until separately registered.
- Test gates: unit tests on catalog categorization, pagination, drafts, UUID capability/receipt, palette, battery parser, manifest/archive and file audit; exact debug package namespace, signer, artifact hash and ZIP checks. Physical phone, live network/account/backend, actual installation and production release remain separate verification steps.


## Verification checkpoint
Alpha.3 code 22 at `bfd82577` [sandbox CI succeeded](https://github.com/AadilGillani/xyperota/actions/runs/52857432920), with 383/384 unit tests executed per edition and 1 deliberate live-source skip. Full and Play sandbox artifact links, byte sizes, digest and signature in [handoff](AI_HANDOFF.md). Alpha.4 contains additional inspector evidence and feed controls, pending independent CI; they are not yet verified in this alpha.3 status.
