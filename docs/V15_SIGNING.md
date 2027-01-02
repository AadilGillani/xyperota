# XyperOTA v1.5 in-place test update

**Isolated QA branch.** The phone helper here targets v1.5 code 18 by default, with a higher code required for newer installed copies. This branch only runs unsigned checks. It changes neither the reviewed release branch nor the signing workflow. All signing, installation and release steps below require separate owner approval.

Keep the installed app and its data. A generic Android installation error does not identify the cause. This check compares the installed app's **current signing certificate** with the selected key and both new APKs. A file checksum or Play upload certificate cannot establish that match.

[Candidate workflow](../.github/workflows/v15-release-test.yml) · [Read-only phone check](../scripts/v15_baseline.py)

The candidate is built at its exact event commit on `feat/v15-release-candidate`. Do not rerun the old job pinned to Batch 1. Recheck the installed copies and approve only the intended revision. On a run with no phone settings, CI validates the unsigned packages and tests Gradle signing with a temporary fixture. It discards the fixtures. Neither is an owner-signed update.

## Identify a test download with Python only

This offline check requires Python 3.9+ and the three files `identify_v15.py`, `v15_baseline.py` and `v15_downloads.json` together in `scripts/`. It reads one file or one full file hash. No SDK, phone connection, credentials or APK execution are required. Run from the checkout root.

```sh
python scripts/identify_v15.py "app-full-debug (1).apk"
python scripts/identify_v15.py --sha256 "FULL_FILE_SHA256_HERE"
```

The optional fourth file, [archived_apks.json](../scripts/archived_apks.json), adds a snapshot from [GitHub Releases](https://github.com/AadilGillani/xyperota/releases) on 2 January 2027. It covers 175 uploaded APK assets across 90 test releases, representing 106 distinct SHA-256 values. Thirteen also appear in the Actions table. The combined lookup recognizes 109 distinct APK hashes and three ZIPs. Each snapshot entry records the release tag, asset ID, name and size. A tag can change later. The two test build 72 digests each match 28 assets, including earlier labels. The checker lists every matching source.

The snapshot uses GitHub's asset metadata. It does not execute downloads, read a phone or authenticate signing certificates. A file listed as unsigned QA must stay out of the installer. A sandbox APK has a separate identity. Never uninstall the original to make a test build fit.

The Actions list covers 16 APKs and three ZIPs, including the PR #30 preview and separate PR #31 sandboxes. Each entry records the source run, artifact ID and commit. For an archive, compare the child APK separately. Some identical files appeared in two runs. The unavailable Batch 1 Full APK has an upload hash and source version only. A matching file never establishes the installed signer, installed version or safe upgrade eligibility.

Three Full APKs round to 78.07 MB in decimal units. The [early Batch 2a build](https://github.com/AadilGillani/xyperota/actions/runs/52172252615) is 78,068,206 bytes, just three bytes smaller than the earlier Batch 1 download. Compare the full file SHA-256 before identifying any build. Unknown files stay unknown.

## Identify a selected file in the v1.5 inspector

On the isolated QA branch, opening a single XyperOTA APK in the inspector compares the existing file hash and byte count locally. The 16 Actions entries also compare the package, version name and code. The source version of the log-only upload remains unverified. The other 93 hashes carry release labels only. When several listings share a file, the digest cannot identify the download source. No match grants trust or changes an installation decision. Continue to check current signers and the installed version separately. Keep the existing app installed.

The compact Kotlin table omits URLs and release filenames. To refresh it after checking the public snapshot and updating the corresponding pins and tests, run `python3 qa/render_test_index.py` and review the diff. Use `--check` for a read-only comparison. No APK downloads are needed.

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

The first file is the candidate. The reference must be the same edition. Its contents cannot establish what is installed. To compare with the active profile on one already authorized phone, use Platform Tools and omit `--against`.

```sh
python scripts/v15_baseline.py --diagnose "downloaded.apk"
```

Compare the **APK SHA-256** to the trusted build record for that exact file. The **certificate SHA-256** identifies a signer. Two different APKs can share a certificate. The Android version code determines the order of updates. The Full and Play APKs from test-60 are both code 15, below the 0.9.2 candidate at code 16.

In phone mode the helper also reads the Android API level. It runs [apksigner verification](https://developer.android.com/tools/apksigner) with the default range and again for that API level. Different certificate results stop the check for manual review. File-only mode uses the default range. With `--diagnose` and `--against` together, add `--android-api 35` to also check both files at API 35, for example. Neither result establishes the installed signer.

A stop result keeps the existing installation in place. A higher code and matching certificate alone cannot establish origin, device compatibility or update eligibility. A changed fingerprint needs separate review of any signing history. A public test key never authorizes use of a private release key. This mode produces no CI settings or installation approval.

### Keep downloads unchanged

Wait for downloads to finish. Both `--diagnose` and `--check` inspect temporary local copies, one APK at a time. Leave enough temporary space for the larger APK. The helper hashes each copy as it reads the original, removes the copy after inspection and rechecks the original files before reporting a match. If an APK disappears, changes or becomes unreadable, repeat the check with stable files. The helper cannot detect changes after its last read.

On success, `--check` prints a file SHA-256 for each edition. Compare **both** with the matching filenames in the approved run summary. Stop if either differs or the summary is missing. These checks cannot prove where a file came from. Repeat them if you move or replace a file.

### What the manifest check covers

The helper checks the version against the compiled manifest. It combines `versionCodeMajor` and `versionCode` to match [Android's long version code](https://developer.android.com/reference/android/content/pm/PackageInfo#getLongVersionCode()). The current CI plan accepts installed codes from 1 through 2,099,999,999. Outside that range the helper stops before printing CI settings.

`--diagnose` can identify debug downloads. The stricter `--check` also requires the pinned Full and Play names `1.5.0-test.3` and `1.5.0-test.3-play`. It stops on debug, test-only or split-required flags and unreadable version evidence. The v1.5 candidate must retain the launcher and per-edition auth callback, SDK range, provider authorities and custom permissions. Only Full can request package installation and broad package visibility. Both editions must omit Usage Access and all-files access. A passing check still requires an independent file hash comparison and a physical upgrade test. No mode signs or installs an APK.

## 1. Read the phone first

Use a trusted computer with Python 3, JDK 17, Android SDK Platform Tools and Build Tools 35.0.0. Connect one authorized Android phone by USB with the relevant user profile active. Review and save the linked Python file locally. In a terminal in that folder, run the following command. On Windows you can replace `python` with `py`.

```sh
python v15_baseline.py
```

The helper checks all base and split APK paths in the active profile for these two packages. It copies only their base APKs to a temporary local directory. It verifies their signatures and removes the temporary copies. It does not upload anything or touch your app data. Disconnect USB debugging when finished.

Keep one authorized phone and profile active. The helper pins the ADB connection, verifies each base copy against the phone's SHA-256 and rechecks the installed base and split files, paths, profile and Android API. A missing or ambiguous device hash stops the check. Wait for any app updates to finish. A file can still change after its last read, so repeat the check immediately before each approved update.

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
3. Download only `app-full-release-test.apk` and `app-play-release-test.apk` from that run into one folder. Ignore any unsigned staging files. Verify the file hashes against the summary. Use the original phone values and both file hashes as shown below before opening either APK.
4. Only after both checks pass, open the APK for the **already installed** edition on the phone. Full is `com.aadil.turboenhancer.full`. Play is `com.aadil.turboenhancer`. Proceed only if Android offers **Update**. Stop on any conflict, security warning or request to remove data. Verify launch, existing settings and saved data, then try Tools → Inspect APK. Record any exact installer error without personal information. Physical testing remains pending until confirmed.

### Recheck the same pair between updates

Run from the folder containing the reviewed helper. Replace `FULL_BEFORE` and `PLAY_BEFORE` with the original printed values after the equals signs (`code:certificateSHA256` or `absent`). Use the two **file** hashes from the same approved run in Full then Play order. Never use a certificate hash as the file hash.

```sh
python v15_baseline.py --check "path-to-folder" --before FULL_BEFORE PLAY_BEFORE --expect-sha256 FULL_HASH PLAY_HASH
```

If both editions were originally installed and Full was updated first, recheck both files and the remaining Play copy before proceeding. Use `PLAY` instead if Play was updated first. Keep the **original** values across both checks.

```sh
python v15_baseline.py --check "path-to-folder" --before FULL_BEFORE PLAY_BEFORE --already-updated FULL --expect-sha256 FULL_HASH PLAY_HASH
```

After an approved manual test, select `FULL`, `PLAY` or `BOTH` to match exactly the editions updated from that original pair. Stop on any discrepancy. An edition that was absent cannot be confirmed as an upgrade.

```sh
python v15_baseline.py --confirm-installed BOTH --before FULL_BEFORE PLAY_BEFORE --expect-sha256 FULL_HASH PLAY_HASH
```

Updated editions must match the expected bytes, code, signer and manifest. For an untouched sibling, only its code and signer are compared with the original baseline across sessions. Confirm the active profile manually and verify saved data and settings separately. No command here installs or removes anything.

[GitHub environment controls](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments) · [Artifact access](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/download-workflow-artifacts) · [Android signing](https://developer.android.com/studio/publish/app-signing) · [apksigner](https://developer.android.com/tools/apksigner)


## Optional signing on the owner’s computer

CI keeps the real key away from Gradle. For a trusted local checkout only, set `XY_KEYSTORE_PATH` to the absolute path of the existing keystore outside the checkout, and set the two phone baselines, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD` as local environment variables. Use your credential manager. No Base64 value is needed locally. Keep all values out of project files, shell history and logs.

Set `CODE` to one above the maximum of 17 and the installed codes. Run the following in Bash.

```sh
bash gradlew --no-daemon --no-configuration-cache -PxyReleaseSigning=true -PxyVersionCode="$CODE" :app:assembleFullRelease :app:assemblePlayRelease
```

The release build stays unsigned without the switch. The local path checks the configured key against both baselines and rejects the public test certificate. Copy `app/build/outputs/apk/{full,play}/release/app-<edition>-release.apk` to a private folder under the two `app-<edition>-release-test.apk` names. Run the same phone check before installing and clear the local signing environment afterwards.
