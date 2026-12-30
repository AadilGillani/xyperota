# Managed app workspace — App Manager-inspired implementation

Part of XyperOTA 2.0 alpha integration; independent implementation using Android public APIs. Branch `dot/v20-managed-apps`. Base `3cff13c` (alpha.2). No production merge, manifest, release signing or broader permissions changed.

Credit: [App Manager by MuntashirAkon](https://github.com/MuntashirAkon/AppManager) (GPLv3+), [LibChecker](https://github.com/LibChecker/LibChecker), and public Android [PackageManager](https://developer.android.com/reference/android/content/pm/PackageManager), [PackageInfo](https://developer.android.com/reference/android/content/pm/PackageInfo), [package visibility](https://developer.android.com/training/package-visibility), [storage access framework](https://developer.android.com/training/data-storage/shared/documents-files) and [Play package visibility policy](https://support.google.com/googleplay/android-developer/answer/10158779). No competitor source, assets, UI, tracker data or GPL implementation copied. The first-party research register lives at [2409724/docs/V20_TOOLS_RESEARCH_100.md](https://github.com/AadilGillani/xyperota/blob/24097243ef36f69791f778ea37fa88b6399553ce/docs/V20_TOOLS_RESEARCH_100.md).

## User entry point
Tools → Health → App manager. Features:
- Local visible app inventory and refresh, explicit limited Play scope, search label/package/version, All/User/System/Disabled/Split filters, name/package/update/install/target SDK/split sorting; selection persists through filters until clear or refresh.
- User-initiated per-app details: package, version+SDKs, first/last dates, installer and source code where visible, base/split revision mapping, observed current signer fingerprint, reported activity/service/receiver/provider export/enable status, required component permissions, requested/granted/unknown runtime flag summary.
- Public launcher (validated actual component package) and OS App Info, notifications, and open-link settings. No automatic package writes.
- CreateDocument: selected metadata JSON (both editions). User explicitly picks destination. No app inventory in logs or auto upload. Metadata is a read snapshot—not an all-device census.
- Full/GitHub only verified APK backup of selected currently visible packages: actual original base/split files copied to private temp ZIP, 20-app and 512 MiB uncompressed caps, layout and signature evidence, safe numeric archive names, original split identity/revision, hash per part, post-copy requery and file snapshot checks, exact entry/hash verification, manifest, archive SHA-256, then write to user-picked destination. Destination is not called complete until output stream closes. Temp ZIP deleted in finally. No arbitrary extraction, application data, silent install, downgrade or restore. Backup readiness is observational, not a guarantee of install eligibility; never uninstall the existing app. On failure destination may be incomplete and must not be used.

## Register crosswalk (no double counting)
- T017/T018 component metadata and exported counts (partial: detailed filters/global search remain).
- T023 installer/source metadata (overlaps separate phase2 inspector; one acceptance, not two).
- T024 first/last dates (UI acceptance pending actual device QA).
- T027 open-link Settings route, not manifest hostname listing; partial.
- T029 public launcher action only, **not** pinned shortcut creation; partial.
- T030 OS settings hub routes with fallbacks; actual device route acceptance pending.
- T031 base/split revision details.
- T033 original APK backup archive + readiness metadata; no installer/downgrade/restore claim.
- T034 backup manifests split identity, not arbitrary picked APK bundle explorer.
- T067 selected metadata JSON report (distinct from existing export-all list).
- Additional core App Manager-style inventory/filter/sort/batch-select and safe public launch. Existing functioning XyperOTA basic package analyzer, version diff and certificate summary are not new features. No claim "all App Manager features"; advanced privileged actions and private data operations excluded.
- Twelve offline fixtures: filter/search/sort, hidden selections, grants, Full-only backup gate, path-independent names, byte caps, digest and cancellation, archive verification, metadata privacy. Await CI readback and real Full/Play physical phone smoke tests.

## Integration
Small APP_MANAGER route hunk in ToolsScreen.kt (enum, one tool row, one host case); all other app files new. If another branch adds routes, retain all independent route changes. Do not change Full/Play permissions and sandbox IDs. CI is branch-only and release-disabled. 
