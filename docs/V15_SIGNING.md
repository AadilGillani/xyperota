# XyperOTA v1.5 in-place test update

Keep the installed app and its data. A generic Android installation error does not identify the cause. This check compares the installed app's **current signing certificate** with the selected key and both new APKs. A file checksum or Play upload certificate cannot establish that match.

[Candidate workflow](../.github/workflows/v15-release-test.yml) · [Read-only phone check](../scripts/v15_baseline.py)

**Review branch only.** The commands below use the helper in this checkout. The older candidate does not contain the staged checks. Do not trigger a build or approve a different revision to try them.

The candidate is built at its exact event commit on `feat/v15-release-candidate`. Do not rerun the old job pinned to Batch 1. Recheck the installed copies and approve only the intended revision. On a run with no phone settings, CI validates the unsigned packages and tests Gradle signing with a temporary fixture. It discards the fixtures. Neither is an owner-signed update.

## Check the launcher and Communities sign-in return

On this QA branch, both the paired manifest check and the local `--check` verify that the exported, enabled `MainActivity` retains two separate intent filters. One launches the app. The other accepts browser returns at `com.aadil.turboenhancer.full://auth` for Full or `com.aadil.turboenhancer://auth` for Play. A launcher declaration in the package visibility queries cannot satisfy the activity check. A second activity or alias claiming a launcher category or either callback scheme also stops review.

These checks cover the reviewed manifest structure. They do not exercise an account, an OAuth provider, a package installation or device settings. Historical `--diagnose` comparisons still accept older layouts. Run the paired checker with `v15_baseline.py` in the same scripts directory.

## Identify a picked test APK in the inspector

On this review branch, choose **Tools → Inspect APK** and select a single XyperOTA APK. The inspector reuses the SHA-256 it already computed while reading the file. A match also requires the same package name, exact byte count, version code and version name. The displayed GitHub Actions run numbers identify the reference uploads. Some runs produced identical bytes. No network request, installation or new permission is involved.

The Full download from run 52101149610 is labelled separately because only its upload log and source version were available for comparison. Unknown files stay unknown. A conflict means the available evidence disagrees. Keep the installed copy. Neither a matching hash nor a familiar filename establishes signing continuity. Check the current signing certificates and version order separately.

The Android table in `TestApkIndex.kt` contains only the APK entries of `scripts/v15_downloads.json`. Update them together. `TestApkIndexTest` checks all records in the four unsigned unit suites, including ZIP exclusions and duplicate uploads.

## Identify a test download with Python only

This offline check requires Python 3.9+ and the three files `identify_v15.py`, `v15_baseline.py` and `v15_downloads.json` together in `scripts/`. It reads one file or one full file hash. No SDK, phone connection, credentials or APK execution are required. Run from the checkout root.

```sh
python scripts/identify_v15.py "app-full-debug (1).apk"
python scripts/identify_v15.py --sha256 "FULL_FILE_SHA256_HERE"
```

The list covers 16 distinct APK hashes and three ZIPs from nine GitHub Actions runs. Each entry records the source run, artifact ID and commit. For an archive, compare the child APK separately. Some identical files appeared in two runs. The unavailable Batch 1 Full APK has an upload hash and source version only. A matching file never establishes the installed signer, installed version or safe upgrade eligibility.

### Separate alpha.11 sandbox apps

[Run 52861962868](https://github.com/AadilGillani/xyperota/actions/runs/52861962868) at `94b074b` produced two debug APKs with code 30. Full uses `com.aadil.turboenhancer.full.debug` and Play uses `com.aadil.turboenhancer.debug`. Their separate package IDs prevent them from updating the original editions. Keep the original app installed. The public test certificate cannot establish the publisher.

Both file hashes and sizes were checked against the raw APKs, the run’s checksum file and GitHub artifact metadata. Each decoded APK manifest matched its edition, version and package. The offline checker and inspector distinguish these two files by exact identity. Their code and certificate must never be copied into the production baseline. With only sandbox apps present the phone baseline check stops. With both types present it reads only the original editions.

### Earlier debug preview

[PR #30 at `258f55b`](https://github.com/AadilGillani/xyperota/actions/runs/52622123236) produced a debug preview. The two manifests identify code 18, with the Full and Play package IDs preserved. Both APKs use the public test certificate. A recognized file is not an upgrade approval. Keep the installed app and its data.

| File in run 52622123236 | Bytes | File SHA-256 |
| --- | ---: | --- |
| Artifact ZIP 18187082850 | 41,688,517 | `6caea8f387b2417d3dc10b499467990222cc92434692beb798f4ea596ff1e303` |
| XyperOTA-full-DEBUG-TEST-ONLY.apk | 79,776,745 | `6131c76d2ae00d9f609c50b966b76fc3ed604c605680b9f4925a34e063ae652a` |
| XyperOTA-play-DEBUG-TEST-ONLY.apk | 63,364,997 | `77b895bbee549d70890ec69329733458555c66caba094bfedd37f8e72069f851` |

Match the ZIP and each extracted file separately. The file hash identifies the bytes. The signing certificate alone cannot identify a build.

Three Full APKs round to 78.07 MB in decimal units. The [early Batch 2a build](https://github.com/AadilGillani/xyperota/actions/runs/52172252615) is 78,068,206 bytes, just three bytes smaller than the earlier Batch 1 download. Compare the full file SHA-256 before identifying any build. Unknown files stay unknown.

## Identify the two Batch 1 Full downloads

Both files were named `app-full-debug.apk` and both sizes round to **78.07 MB**. A suffix such as `(1)` cannot identify the build. Compare the complete **file** SHA-256 locally. Use your file manager's SHA-256 option if available, or run this in PowerShell from the download folder with your actual filename.

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath '.\app-full-debug (1).apk'
```

| Upload log and source | Bytes | File SHA-256 | Version code |
| --- | ---: | --- | --- |
| [52100326699](https://github.com/AadilGillani/xyperota/actions/runs/52100326699/job/161099498052) · `4cfffbc` | 78,068,209 | `fac75177819ea2a3aeda55e5cdaa8662da6c56ff10be97f86bfe77b71ffdb658` | 15, verified in APK |
| [52101149610](https://github.com/AadilGillani/xyperota/actions/runs/52101149610/job/161102121388) · `444e3c7` | 78,068,210 | `b09d13fc564d5f2bb311e69bf972473eab57c48be495228661344c2369afc5d1` | 17 in source only |

Both jobs uploaded raw APKs with `archive: false`. I checked the first file with Android Build Tools. It reports Full 0.9.1, below the 0.9.2 candidate (16). On 28 Dec 2026 only Play was still listed for the second run. The Full digest there comes from the upload log. Its manifest and certificate remain unverified.

A match identifies a download only. If neither matches, the file is unidentified by this table. Keep the installed copy and check the phone baseline before considering an update. Never use a file digest as a signing fingerprint.

## Diagnose a downloaded APK without installing it

Keep the existing installation. Use Python 3, a JDK and Android SDK Build Tools 35 with `ANDROID_HOME` set. Run the helper from the repository root. The first command compares two files locally. It uses no phone, network connection or signing key.

```sh
python scripts/v15_baseline.py --diagnose "downloaded.apk" --against "previous.apk"
```

The first file is the proposed update. The reference must be the same edition. Its contents cannot establish what is installed. To compare with the active profile on one already authorized phone, use Platform Tools and omit `--against`.

The proposed file must stand alone. The diagnostic stops on split declarations, a shared user ID, a disabled or code-free application, `testOnly` or an unreadable minimum API. If a phone or `--android-api` supplies an API level, it also stops when the declared minimum exceeds that level. An older reference base can still declare split dependencies. You can compare an older layout without imposing the current release name or target SDK.

Both `.debug` sandbox IDs get a separate warning. They cannot update an original edition. The [alpha.12 job](https://github.com/AadilGillani/xyperota/actions/runs/53076228124) logged both sandbox IDs and code 31 but skipped its three artifact uploads. Its log alone cannot verify a downloaded APK. No file from that run was added to the offline catalogue.

```sh
python scripts/v15_baseline.py --diagnose "downloaded.apk"
```

Compare the **APK SHA-256** to the trusted build record for that exact file. The **certificate SHA-256** identifies a signer. Two different APKs can share a certificate. The Android version code determines the order of updates. The Full and Play APKs from test-60 are both code 15, below the 0.9.2 candidate at code 16.

Phone mode reads the Android API level directly. The helper runs [apksigner verification](https://developer.android.com/tools/apksigner) with the default range and then that API level. A difference stops the comparison for manual review.

For a file-only check, the default report alone can miss a difference at a particular API level. If you know the API level, add it once to check **both files** again with the same minimum and maximum API. This example checks API 32. Use an Android API level supported by your local Build Tools, not a HyperOS version.

```sh
python scripts/v15_baseline.py --diagnose "downloaded.apk" --against "previous.apk" --android-api 32
```

This option only works with two files. It cannot override a connected phone or supply a signing baseline. Repeating either file selector or the API option stops the command before SDK access. A match covers only the reports checked. It cannot identify the installed copy, rule out rotation at other levels, or prove that an upgrade will keep data. Keep the current app installed.

A stop result keeps the existing installation in place. A higher code and matching certificate alone cannot establish origin, device compatibility or update eligibility. A changed fingerprint needs separate review of any signing history. A public test key never authorizes use of a private release key. This mode produces no CI settings or installation approval.

### Keep downloads unchanged

Wait for downloads to finish. Both `--diagnose` and `--check` inspect temporary local copies, one APK at a time. Leave enough temporary space for the larger APK. The helper hashes each copy as it reads the original, removes the copy after inspection and rechecks the original files before reporting a match. If an APK disappears, changes or becomes unreadable, repeat the check with stable files. The helper cannot detect changes after its last read.

### Match both downloads to a reviewed run

In the **sign** summary of one approved run, find the two `sha256sum` lines for `signed/app-full-release-test.apk` and `signed/app-play-release-test.apk`. Copy the two **file** hashes, Full first. Replace both placeholders below with the complete 64 hexadecimal digits. A certificate fingerprint, an archive digest or a hash taken from the download itself cannot serve as the reference.

```sh
python v15_baseline.py --check "path-to-folder" --before FULL_BEFORE PLAY_BEFORE --expect-sha256 FULL_FILE_SHA256 PLAY_FILE_SHA256
```

Run this first check **before updating either edition**. Use the two original values from step 1 in place of `FULL_BEFORE` and `PLAY_BEFORE`, excluding everything through the first equals sign. Keep `absent` for a missing edition. The installed editions, their codes and their current signers must still match. With `--before`, both file hashes are mandatory.

Without `--before`, the helper calculates a new plan from whatever is installed now. Never use that mode between two updates from one build. It cannot detect all changes since the original check. It runs locally and cannot authenticate the run you chose. Without `--expect-sha256`, a baseline match still requires manual comparison of **both** hashes. Stop if the summary is missing, either file differs or you cannot verify the run. Repeat the check if you move or replace a file.

### What the manifest check covers

Full and Play each need a standalone APK. A file can have the expected signer and version yet still depend on missing parts. Both the decoded XML and the local release check reject a split identity, a configuration target, a component assigned to a split, a uses-split dependency or a declared split type. Android distinguishes [types a file requires from types it offers](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/res/res/values/attrs_manifest.xml). This project expects neither in its single-file pair. The feature and split-required flags must be absent or explicitly false.

These checks apply before an update, between editions and when confirming an updated edition. An older installed edition with splits can still supply the baseline. If the check stops, leave the original app installed and confirm the intended build with the reviewer.

The helper checks the version against the compiled manifest. It combines `versionCodeMajor` and `versionCode` to match [Android's long version code](https://developer.android.com/reference/android/content/pm/PackageInfo#getLongVersionCode()). The current CI plan accepts installed codes from 1 through 2,099,999,999. Outside that range the helper stops before printing CI settings.

`--diagnose` can identify debug downloads. The stricter `--check` also requires the pinned Full and Play names `1.5.0-test.3` and `1.5.0-test.3-play`. It stops on debug, test-only or split-required flags and unreadable version evidence. This release pair must declare a minimum SDK of 28, target SDK of 35, no application-wide maximum SDK, no split identity and no shared user ID. The paired build and local release checks require one application with `android:enabled` and `android:hasCode` omitted or explicitly true. A disabled component alone does not disable its application. The local release check and the paired build check require exactly one uncapped declaration each for `REQUEST_INSTALL_PACKAGES` and `QUERY_ALL_PACKAGES` on Full and neither on Play. SDK-specific permission tags count toward those two permissions. On this review branch, Full must also declare optional Usage Access (`PACKAGE_USAGE_STATS`) once with a standard, uncapped `uses-permission` tag. Play must omit Usage Access. Neither edition may request all-files access (`MANAGE_EXTERNAL_STORAGE`). These checks inspect declarations only. They cannot grant access or establish whether the user enabled it. The local check stops if Build Tools cannot show an unambiguous literal permission name. Both checks require exactly one enabled `com.aadil.novaupdater.core.InstallResultReceiver` with explicit `android:exported="false"` on Full. Play must omit this receiver. Both checks also require each edition’s own AndroidX Startup authority and dynamic receiver permission, plus the Shizuku authority for Full only. Missing, repeated or unexpected declarations stop the check. This comparison cannot detect a name already held by an unrelated app on the phone. The phone helper applies these release restrictions to the proposed files and editions explicitly marked updated. Older installed editions remain readable. The diagnostic applies the narrower checks described above. These manifest checks do not prove runtime behavior. A second signer record, even an incomplete one, stops verification. These checks cannot establish what is installed without a phone baseline. A passing check still requires an independent file hash comparison and a physical upgrade test. No mode signs or installs an APK.

## 1. Read the phone first

Use a trusted computer with Python 3, JDK 17, Android SDK Platform Tools and Build Tools 35.0.0. Connect one authorized Android phone by USB with the relevant user profile active. Review and save the linked Python file locally. In a terminal in that folder, run the following command. On Windows you can replace `python` with `py`.

```sh
python v15_baseline.py
```

The helper reads the installed APK paths for both editions in the active profile. It checks SHA-256 for each base and split on the phone with `toybox sha256sum` and compares the results again before reporting success. It copies only the bases to a temporary directory, checks each copy against its phone hash, verifies its signing certificate and removes the temporary files. Splits stay on the phone. Their hashes check continuity only. The helper does not verify individual split signatures.

A reordered path list is allowed. Missing, duplicate or changed paths, changed file content, a mismatched transfer or unavailable checksum evidence stop the check. Keep the installed app. Do not bypass the stop. These are snapshots. Changes after the last read, or changes reverted between reads, can go undetected. No uploads, app data changes or installs. Disconnect USB debugging when finished.

Connect just one authorized phone and keep the profile active. Use current Platform Tools with [ADB transport selection](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/docs/user/adb.1.md). All phone reads use the same transport. The device identifier is compared in memory only. If selection is ambiguous, the phone reconnects or a different device is selected, stop and repeat the check. Do not share ADB device listings.

After copying each installed base APK once, the helper rechecks the connection, Android API, profile, editions and APK paths. Both phone-based `--diagnose` and `--check` repeat these checks after the final download hashes, then compare local file metadata again. File-only `--against` stays independent of ADB. These snapshots cannot rule out every intervening change. Wait for updates to finish and repeat the check after any change. A match does not authorize installation.

Only a successful phone check without arguments prints the two `XY_…_BASELINE` settings. If signing certificates differ or the public test key is present, the helper displays the installed version codes and public certificate fingerprints for diagnosis and stops. Never turn those diagnostic lines into settings. Neither `--diagnose` nor `--check` produces CI settings.

* If it prints **STOP**, do not enter credentials or uninstall anything. The public test certificate is `18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f`. A different release key cannot directly update a copy signed with it. Keep the existing install and obtain a same-signer diagnosis.
* If the two installed editions use different certificates, separate signing arrangements need review. If Google Play manages signing, compare against the **app signing** certificate, not an upload key.
* Verify the selected key locally before storing it in GitHub. Run `keytool -list -v -keystore "path-to-existing-keystore"` on your own computer. Enter the password only at its local prompt. Find the private-key entry and compare the leaf certificate SHA-256 with the installed value, ignoring case and colons. Stop on any mismatch. Never commit, send or paste the key, alias, passwords or Base64 into chat.

## 2. Set two public GitHub Actions variables

In [Settings → Secrets and variables → Actions → Variables](https://github.com/AadilGillani/xyperota/settings/variables/actions), choose **New repository variable** twice. Put only the text after the equals sign in each value.

| Variable | Value |
| --- | --- |
| `XY_FULL_BASELINE` | Full version code, a colon and its 64-digit certificate hash, or `absent` if verified absent |
| `XY_PLAY_BASELINE` | Play version code, a colon and its 64-digit certificate hash, or `absent` if verified absent |

At least one edition must be installed. Never mark an unknown or inaccessible edition absent. Use the phone's current values. The runner picks one above the highest of 17 and the two installed codes. With both variables empty it builds and tests unsigned packages only.

## 3. Protect the release key

This repository is public. Signed artifacts here can be downloaded by signed-in users with repository read access during their one-day retention. There is no release, store upload or deployment step. If the APKs must stay private, stop before signing.

Open [Settings → Environments](https://github.com/AadilGillani/xyperota/settings/environments). Create or select `xyperota-release-test`. Under **Deployment branches and tags**, choose **Selected branches and tags** and allow only the branch `feat/v15-release-candidate`. Configure yourself as **Required reviewer** and save. Review the exact workflow commit before approving any run. Do not approve an unrelated change.

Under **Environment secrets** select **Add environment secret** once per row. Keep these values scoped to this protected environment. Do not put them in repository variables or any file.

| Secret | Value to enter yourself |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Single-line Base64 of the existing matching keystore |
| `RELEASE_KEYSTORE_PASSWORD` | Existing store password |
| `RELEASE_KEY_ALIAS` | Exact matching private-key alias |
| `RELEASE_KEY_PASSWORD` | Password for the selected key, even if the same as the store password |

On a trusted Windows PC with clipboard history and sync disabled, replace the sample path and use PowerShell. This copies the encoded value without writing it to the console. Paste directly into the first secret, save, then clear the clipboard with the second command.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:\keys\existing.jks')) | Set-Clipboard
# After saving the secret
Set-Clipboard -Value ''
```

On macOS use `base64 < existing.jks | tr -d '\n' | pbcopy`, then clear with `printf '' | pbcopy`. On Linux with Wayland use `base64 -w0 existing.jks | wl-copy`, then `wl-copy --clear`. Base64 is sensitive. Never use an online encoder or a shared clipboard.

## 4. Build, verify and test

1. In [Actions](https://github.com/AadilGillani/xyperota/actions/workflows/v15-release-test.yml), open the reviewed candidate commit on `feat/v15-release-candidate`. After setting both variables and the protected environment secrets, select **Re-run all jobs**. Check the SHA before approving the environment. Keep debug logging off. A failed signing job also needs a full rerun because its unsigned inputs belong to a single run attempt.
2. Check that **plan**, **build** and **sign** all succeed. A skipped signing job means no signed APKs. The signing runner matches the configured key before signing and verifies both APKs with Android Build Tools before uploading either. It does not run Gradle or check out project code. The summary records package IDs, versions, certificate and file SHA-256 values.
3. Download only `app-full-release-test.apk` and `app-play-release-test.apk` from that run into one folder. Ignore any unsigned staging files. With the phone connected, [check the pair using the hashes from that run](#match-both-downloads-to-a-reviewed-run) before opening either APK.
4. Only after both checks pass, open the APK for the **already installed** edition on the phone. Full is `com.aadil.turboenhancer.full`. Play is `com.aadil.turboenhancer`. Proceed only if Android offers **Update**. Stop on any conflict, security warning or request to remove data. Verify launch, existing settings and saved data, then try Tools → Inspect APK. Record any exact installer error without personal information. Physical testing remains pending until confirmed.

[GitHub environment controls](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments) · [Artifact access](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts) · [Android signing](https://developer.android.com/studio/publish/app-signing) · [apksigner](https://developer.android.com/tools/apksigner)


### Confirm the installed copy after an approved manual test

This review branch adds a read-only check for the original Full and Play package IDs. It never installs an update. Keep the two original baseline values from step 1 and the two **file** SHA-256 values from the approved run. Use the same phone and Android profile. Never substitute a new baseline read after installation.

After updating Full only, run the following from the repository root. Replace the four placeholders with the original values in Full then Play order. Each baseline is the text after the equals sign, either `versionCode:certificateSHA256` or `absent`. No passwords or signing files are involved.

```sh
python scripts/v15_baseline.py --confirm-installed FULL --before FULL_BEFORE PLAY_BEFORE --expect-sha256 FULL_FILE_SHA256 PLAY_FILE_SHA256
```

Use `PLAY` for a Play-only update. Use `BOTH` only when both were already present and have now been updated from the same run. An absent edition cannot qualify as an update. If updating one at a time, confirm the first step before continuing, then use `BOTH` with the original values.

If **both** editions were installed originally, recheck both downloads before considering the second update. For example, if Full has been updated and Play is still pending, run this from the repository root.

```sh
python scripts/v15_baseline.py --check "path-to-folder" --already-updated FULL --before FULL_BEFORE PLAY_BEFORE --expect-sha256 FULL_FILE_SHA256 PLAY_FILE_SHA256
```

For the opposite order, use `--already-updated PLAY`. Keep the original baseline and file hashes in Full then Play order in both cases. The already updated edition must match the exact approved file. The remaining edition must still match its original signer and version. Both downloads must still match the original plan. With original codes 18 and 15, that means code 19 for **both** files, even after one reaches 19. Stop if the expected remaining edition is not named. After two approved updates, use `--confirm-installed BOTH` as above. Never uninstall to resolve an error.

The selected base APK must be a single file with the supplied hash, expected next code, prior signer and reviewed release manifest. Both default and device-specific certificate checks must agree. An unselected edition is checked against its earlier version and signer only. A missing or newly present edition stops the check. The tool cannot authenticate the source of the inputs, link two different sessions to the same device, distinguish a fresh installation from an update, or verify app data. Check launch, preferences and saved items separately. Stop on errors and keep the installed copy.

## Optional signing on the owner’s computer

CI keeps the real key away from Gradle. For a trusted local checkout only, set `XY_KEYSTORE_PATH` to the absolute path of the existing keystore outside the checkout, and set the two phone baselines, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` as local environment variables. Use your credential manager. No Base64 value is needed locally. Keep all values out of project files, shell history and logs.

Set `CODE` to one above the maximum of 17 and the installed codes. Run the following in Bash.

```sh
bash gradlew --no-daemon --no-configuration-cache -PxyReleaseSigning=true -PxyVersionCode="$CODE" :app:assembleFullRelease :app:assemblePlayRelease
```

The release build stays unsigned without the switch. The local path checks the configured key against both baselines and rejects the public test certificate. Copy `app/build/outputs/apk/{full,play}/release/app-<edition>-release.apk` to a private folder under the two `app-<edition>-release-test.apk` names. Run the same phone check before installing and clear the local signing environment afterwards.
