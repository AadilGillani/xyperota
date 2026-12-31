# XyperOTA 2.0 tooling implementation matrix

Source registry: [V20_TOOLS_RESEARCH_100.md (research commit)](https://github.com/AadilGillani/xyperota/blob/24097243ef36f69791f778ea37fa88b6399553ce/docs/V20_TOOLS_RESEARCH_100.md). This matrix distinguishes implemented demonstrations from complete acceptance. **Alpha.2 CI** at `3cff13c` passed both sandbox builds, including 23 new tool cases in each variant ([run 52856090551](https://github.com/AadilGillani/xyperota/actions/runs/52856090551)). Phase 2 changes below require their own integrated CI and phone verification.

| T-ID | Status | Evidence / remaining acceptance gap |
|---|---|---|
| T001 | Partial alpha.2 | Live voltage, instantaneous/average current, remaining charge/energy; units and source/unsupported label. Explicit sample timestamp not shown yet. |
| T002 | Implemented alpha.2 | Android plug source AC/USB/wireless/dock/unplugged/unknown; no cable-protocol inference. |
| T003 | Implemented alpha.2 | Android charging-only time-to-full, unknown for unsupported/negative values. |
| T004 | Partial alpha.2 | Capacity-driver SOH/full-design vs Android condition labelled; no side-by-side conflicting source/timestamp comparison yet. |
| T005 | Implemented alpha.2 | User-picked report TXT/ZIP local bounded stream; no extraction/upload. |
| T006 | Partial alpha.2 | Numeric allowlist from recognized Battery Service and explicit driver paths; units and snapshot source, ambiguous fields ignored. Detailed field-specific raw context intentionally omitted for privacy. |
| T007–T009 | Pending | Sanitized battery export, cross-source comparison and charging-session detail still planned. |
| T010 | Partial alpha.2 | Local history recording toggle, count/temperature summary and delete; missing-interval/retention controls incomplete. |
| T011–T015 | Pending | Evidence trend, charger sessions, thermal headroom, capability matrix and battery CSV. |
| T016 | Partial alpha.2 | Read-only Android PackageManager manifest metadata; no independent binary XML intent-filter parser. |
| T017 | Phase 2 implemented | Component type/name, export/enabled flags, process, provider/permission, direct boot and split name; no launch. |
| T018 | Phase 2 implemented | Filter by export, declared permission, type and text; no vulnerability inference. |
| T019 | Implemented alpha.2 | Provider authority, read/write protection and URI flags; no content access. |
| T020 | Phase 2 implemented | Required vs optional feature + Android reported support; named required version and reported GL ES; unknown distinct. |
| T021 | Phase 2 partial | Resolved framework shared-library filenames when Android exposes them; not a full required/optional declaration parser. |
| T022 | Phase 2 implemented | Debug, backup, test-only, has-code, cleartext, RTL and extract-native-libs flags; no change to flags. |
| T023 | Phase 2 implemented | Android installer/initiator/originating package/source enum and update owner when supported; null/unspecified not evidence of risk. |
| T024 | Implemented alpha.2 | First installation and last update reported by Android; no invented history. |
| T025–T029 | Pending | Global component finder, intent filters, links/default handler/shortcut features not completed. |
| T030 | Partial alpha.2 | Opens official App info for a selected installed app. Other settings routes pending. |
| T031 | Phase 2 implemented | Base and split revision evidence; mismatched arrays yield unknown revisions, not guessed associations. |
| T032–T033 | Pending | Inventory tags and actual backup/restore readiness. |
| T034 | Partial alpha.2 | Bounded picked APK central-directory browser; split configuration details not complete. |
| T035 | Phase 2 partial | One selected entry exact digests + same path in second chosen APK/ZIP, first APK revalidated SHA-256; no exhaustive archive diff. |
| T036 | Phase 2 implemented | Android-exposed public X.509 subject/issuer, dates, key and cert algorithms, SHA-256, user-picked local PEM bundle and JSON evidence. No private keys or CA-trust claim. |
| T037 | Pending | Cryptographic v1/v2/v3 signature-scheme verifier not added. |
| T038 | Phase 2 implemented | Indexed code/resources/assets/libs/manifest/metadata category counts and compressed/uncompressed sizes, unknown/overflow explicit; not installed footprint. |
| T039 | Phase 2 implemented | Independent selected left/right SAF trees, path histories, navigation, filtering and actions; panes side-by-side on wide screens, stacked on narrow. |
| T040 | Phase 2 partial | Session bookmarks with add/open/remove/clear and bounded navigation; no persistable permission or permanent bookmark grant. |
| T041 | Phase 2 implemented | Selected file name/MIME/size/modified and provider rename/delete/write flags; unknown explicit. |
| T042 | Phase 3 implementation | Single and confirmed batch copy/move (up to 20 known-size files and 512 MiB reviewed total), per-file progress and results, cancellation and verification; no overwrite or recursive moves. Source deletion requires verified digest and unchanged known metadata. |
| T043 | Phase 2 implemented | New folder and selected file/folder rename using provider capabilities, validated single names/no overwrite. Regular-file delete separately confirmed; folder delete refused to avoid provider recursive deletion. |
| T044 | Phase 3 implementation | Select/deselect regular files manually, select shown, invert shown, same extension, clear queue; cap 20 and no unseen bulk selection. |
| T045 | Phase 3 partial | Literal replacement and numbered batch rename preserving extensions; dry-run conflict/invalid/duplicate detection and explicit confirmation. No regex, chained overwrite, or folder batch rename. |
| T046 | Phase 2 implemented | Bounded selected-tree recursive name/path, MIME and optional recent-date search; no device-wide index. |
| T047 | Implemented alpha.2 + Phase 2 | Bounded exact SHA-256/SHA-512/MD5 (legacy), expected digest and both selected-file cryptographic hash comparison from independent panes. |
| T048 | Phase 2 implemented | Compare bounded selected trees by exact relative display path and provider size/modified metadata; partial/unknown/duplicate paths differentiated, equal metadata is not claimed to prove identical content. |
| T049 | Phase 2 implemented | ZIP/APK inventory from selected file, verify source SHA again, user-reviewed single regular entry extraction to selected destination; reject traversal, duplicate name, CRC/size/ratio failures; verified readback, no overwrite or bulk extraction. |
| T050 | Phase 2 implemented (new-copy only) | Strict bounded UTF-8 text editing, find within lines, undo last/revert, bounded change preview, explicitly save a NEW verified copy; existing document is never overwritten. |

| T071 | Phase 4 implemented | Read-only first 64 KiB hex + ASCII view with byte offsets, 256-byte paged navigation, explicit complete/prefix status. No binary writes. |
| Extra MT-style text diff | Phase 4 implemented | Independently read two chosen UTF-8 files up to 64 KiB each, compare full byte SHA-256 and bounded changed line alignment including line-ending evidence. Fallback explicitly marks replaced middle; no writes. |

| T088 | Phase 5 partial, requires device verification | Explicit user-owned standalone SQLite copy (32 MiB maximum, rollback header; WAL excluded). Private read-only copy cleaned after each request, verified modern SQLite trusted_schema and table classification, fixed allowlisted table/column queries, max 200 catalog tables, 16 stored columns, 50 rows, 200 characters per value, BLOB metadata only. No arbitrary SQL, writes, view/virtual/shadow table reads, CSV export, live apps or private databases. Older platform SQLite may be unsupported. |

| T072 | Phase 6 partial | Exact byte-pattern search in the capped 64 KiB selected-file snapshot, max 32-byte literal pattern, cancellable and first 128 offsets link to hex pages; not a whole-file scan, no patching. |
| T073 | Phase 6 implementation | Filtered archive path/size index saved only as a confirmed newly created verified plain-text copy to selected SAF folder. Cap 500 entries / 60 KiB data; explicitly filtered/partial, escaped paths, snapshot SHA, no entry data or source writes. |

Reserve T051–T100 are research candidates unless subsequently documented here. **No claim that all 50 selected or 100 total tools are implemented.** All measurements and declarations remain Android/driver/provider evidence; no database, production-signing, OAuth registration, broad package visibility, root or unrestricted write access added. Scoped file workspace write actions always require the user's selected folder and an explicit in-app confirmation.

## Source credit / license integrity

App Manager by MuntashirAkon: https://github.com/MuntashirAkon/AppManager (GPL; independently implemented feature ideas only).
MT Manager: https://mt.cc/guide/ · https://mt.cc/vip/ · https://mt.cc/releases/ (proprietary; independently implemented file/archive/inspection concepts only).
MemeOS Enhancer: https://play.google.com/store/apps/details?id=en.hyperosdownloader (battery diagnostics inspiration; no proprietary health algorithm copied).
Primary APIs: Android [BatteryManager](https://developer.android.com/reference/android/os/BatteryManager), [Bugreport](https://developer.android.com/studio/debug/bug-report), [PackageInfo](https://developer.android.com/reference/android/content/pm/PackageInfo), [ApplicationInfo](https://developer.android.com/reference/android/content/pm/ApplicationInfo), [InstallSourceInfo](https://developer.android.com/reference/android/content/pm/InstallSourceInfo), [ComponentInfo](https://developer.android.com/reference/android/content/pm/ComponentInfo), [PackageManager](https://developer.android.com/reference/android/content/pm/PackageManager), [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files). SQLite safety guidance: https://developer.android.com/reference/android/database/sqlite/SQLiteDatabase and https://www.sqlite.org/security.html. No source, resources, private keys, VIP rights bypass or proprietary assets copied. The only certificate test fixture is a locally generated public self-signed certificate.
