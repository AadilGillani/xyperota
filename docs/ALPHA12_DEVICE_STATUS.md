# XyperOTA 2.0 Alpha 12 device checks

This review branch is `qa/alpha12-device-status`. The Android source checkpoint is [68bada3](https://github.com/AadilGillani/xyperota/commit/68bada3a67596a0ddb6f50472ed875346eef386f), based on [a208bf9](https://github.com/AadilGillani/xyperota/commit/a208bf9307f7953ab67dc7e1436612a6c3ebb61e). Alpha 11 remains the frozen owner-test candidate.

## What changed

- Home and the widget now distinguish a verified regional update, an exact match, an older listing, a missing regional build, and an unverified or failed check. Both home layouts use the same decision. A refresh withdraws the previous update prompt while it runs. Eligibility waits for the same device lookup.
- Build search accepts a numeric version or an exact stable build ID. The Android field starts empty so a later Android generation can appear in the same region. Editing a field cancels a pending result. A version with a different device suffix cannot satisfy an exact ID search.
- On the regional alerts screen, **Check now** refreshes the phone’s listing and counts selected regions with a verified stable row. **Select all** selects the regions shown. **Save selection** changes the hourly background watch. The foreground refresh time and last background check are separate. The first background observation in each region establishes its baseline. A manual check does not send notifications or consume pending alerts.
- The picker and worker use the same ordering for stable builds. The worker ignores older restored rows and beta entries. If Android blocks delivery, the build remains eligible on a later check.
- New installations use the XyperOTA colours. Explicit colour settings survive, including HyperOS blue and Monet. The launcher, intro, About and Home use artwork from [Mohamed (@mohaaraa099), PR #33](https://github.com/AadilGillani/xyperota/pull/33). See [brand guide and credit](../brand/README.md).
- The ten previously reviewed upgrade and backup files are pinned to the same Git blobs as [8bab743](https://github.com/AadilGillani/xyperota/commit/8bab743cdc1357517af1ae40413bc0f1e3613310). The production signing configuration is unchanged.

## Why draft #32 is insufficient on its own

Commit `2c36bdd` fixed the stray brace. [Run 53104300819](https://github.com/AadilGillani/xyperota/actions/runs/53104300819/job/164443914400) reproduced 12 behavioural failures and passed four controls against that Android tree. Examples included commented links, conflicting beta labels, unrelated page text, and empty alert baselines. The follow-up `a208bf9` fixed those cases. Its sandbox job also rehearsed the ten separate upgrade files. This branch includes both changes directly. Preserve those fixes during review.

## Automated evidence

[GitHub Actions run 53195249351](https://github.com/AadilGillani/xyperota/actions/runs/53195249351) passed for the source checkpoint above.

| Configuration | Full | Play |
| --- | --- | --- |
| Alpha 12 sandbox debug | 558 passed, 1 skipped | 558 passed, 1 skipped |
| Regular debug | 558 passed, 1 skipped | 558 passed, 1 skipped |
| Regular release, unsigned | 558 passed, 1 skipped | 558 passed, 1 skipped |

Each suite includes 27 new tests covering firmware state (11), exact build search (6), regional watches and alert delivery (7), and colour and preference behaviour (3). The same cases are repeated across variants. The sole skip per variant is `LiveSourcesTest.liveCheck`. The regular job also passed 114 script tests and 9 input checks.

The workflow checks the launcher declarations and 28 pinned inputs, rejects signing tasks, runs JVM tests and inspects the compiled packages. Full and Play keep separate IDs and permissions. The sandbox uses version code 31 and the suffix `.debug`. Regular checks exercise the existing 1.5 configuration, not an Alpha 12 distribution. No installable APK is attached to this check.

## Public tracker spot checks

On 2 January 2027 PKT the public tracker linked both [MIUI 14](https://mobileosupdates.com/hyperos/sapphire/version/V14.0.10.0.TNGMIXM) and [HyperOS 2](https://mobileosupdates.com/hyperos/sapphire/version/OS2.0.213.0.VNGMIXM) on the [sapphire device page](https://mobileosupdates.com/hyperos/sapphire). The [moon page](https://mobileosupdates.com/hyperos/moon) linked [OS3.0.306.0.WNTMIXM](https://mobileosupdates.com/hyperos/moon/version/OS3.0.306.0.WNTMIXM). These are reference cases for the parser. Tracker listings do not establish that a particular phone is eligible for an OTA. The network-dependent JVM test was excluded. No live Android request or OTA installation was tested.

## Pending device acceptance

Use an approved Alpha 12 test build for these checks. Do not remove an installed app or clear its storage.

| Check | Expected result |
| --- | --- |
| Search for `14.0.10.0` on `sapphire`, region `MI`, Android blank | If both reference entries are still listed, the MIUI row matches the search and the regional newest row is HyperOS or a later eligible build. Entering Android 13 limits the results to that generation. |
| Paste a complete Global ID with region `EU` | Resolve the conflicting filters before search. A missing device page should give an unverified status. |
| Start an update check, go offline and retry | No stale primary update action, green check or stale update in the widget. The manual system updater remains independently accessible. |
| Select all, remove one region, save and reopen | Only the saved selection is restored. Check now shows coverage for the selected regions. A missing or beta-only region does not count as stable. |
| Block notifications and restore access | Settings remains reachable. The first observation seeds the region. Verify a later genuine rollout only alerts once after access returns. |
| Switch layout, theme and language | Check both wordmarks, themed launcher, default accent and retained custom colours. Check large text and Urdu RTL with narrow widths. |
| Compare Full and Play | Check separate installs, sandbox labels and launcher entries. No Full-only permission or installer on Play. |

Record device model, codename, ROM, region, edition, test commit, result and any redacted screenshots. Keep account and device identifiers private.
