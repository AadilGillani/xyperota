# XyperOTA 2.0 sandbox physical-phone acceptance checklist

Use **latest independently verified** DEBUG sandbox Full (GitHub) or Play build linked in [AI_HANDOFF](AI_HANDOFF.md). These are separate development apps, not production upgrades. Keep the installed production app and its data untouched; do not uninstall. Download authenticated GitHub raw APK artifact, verify exact file SHA-256 and package/version before install. Debug certificate public/test-only; don't enable OAuth or trust for production.

## Quick 10-minute smoke test
- [ ] Install chosen DEBUG sandbox alongside original. It should visibly identify itself as a test edition. Open both apps and verify production still opens.
- [ ] Open update watcher for the known Xiaomi device; the 10-regions selection and action should respond. Which region is selected? Screenshot actual result/error, not just displayed count.
- [ ] Open the all-app update page, trigger scan, compare scanned count with inventory count. Play visibility intentionally differs from Full. Unknown/unavailable should be explicit, never invented count.
- [ ] Communities → discovery: search device model/codename and an alias; tap the result. Open Android 17, HyperOS 4, EOL and Unknown sections. A directory suggestion is not a confirmed server room. Exact source support status only.
- [ ] Inside group, choose New post. Create private draft, add up to 4 harmless test images, use editable template, save, back, open Private drafts, reopen and delete test draft. Nothing should appear as live posted. No Google/Apple login expected in separate debug sandbox.
- [ ] Communities feed: try Cards/Compact, All flairs or a tag, Refresh, then local Hide and Unhide if real public posts appear. No hidden post should be removed server-side.
- [ ] Tools → battery: compare live source/unit labels and unsupported values. Test dark/light contrast and toggles. In bugreport import use harmless copied fixture; do not upload personal raw logs.
- [ ] Tools → App manager: check visible app count, search/sort/filter, multi-select, inspect declared components/cert/revisions, select metadata JSON export. Full only: test backup on one small app to a temporary local folder; ensure manifest/digest. Never uninstall or attempt restore from test archive.
- [ ] Tools → Inspect APK: pick harmless local test APK; inspect manifest/cert, public PEM report, archive entry comparison. Do not install the selected app or change its signatures.
- [ ] Tools → Dual-pane file workspace (alpha.6+ verified only): pick two **new empty disposable test folders** in Documents, not important data. Put one harmless TXT and one tiny ZIP in source. Copy then compare hashes; verify no overwrite on duplicate destination. Edit text and save NEW copy; source should stay unchanged. Extract one benign entry to destination. Rename/delete/move only disposable test files when the preview matches; do not select system, private or valuable files. Confirm destination and source outcome. Folder deletion deliberately refused.

## Report
Edition/version, Android and HyperOS build, screenshot/description of each failed step, observed expected vs actual. Do not provide passwords, signing files, device identifiers, full bugreports or private APKs in chat. A verified CI pass is not a physical phone pass. Production release needs separate owner baseline signer/version match, auth/backend staging and approved release workflow.
