# GROK-01 firmware scope evidence — 2027-01-01 08:40 PKT

Agent: GROK-01. Not a production release. PR #31 / commit 94b074b stays frozen.
Base: `fix/v20-alpha12-device-feedback` at 64fe81012b4358138a2696d7028ec0e3207c8f05.
Does not include or overwrite `sir-gpt-ii/qa/firmware-evidence-20270101` (handoff-only 6a524e8).

## What was already true

`FirmwareRules.order` already ranks HyperOS above MIUI before comparing digits. `FirmwareRegressionTest.firmwareEraBeforeDigits` covers OS2 versus V14. This patch does not redo that comparator.

## Bug that was still open

`FirmwareRules.firmware` used every version string in the HTML whenever the requested codename had no `/hyperos/{code}/version/` row. Replaying another phone's page therefore imported that phone's builds, plus the page script's example strings `OS3.0.1.0.WOCCNXM` and `V14.0.1.0.TLFMIXM`.

Live public pages fetched once on 2027-01-01 (no ROM bytes):

| Page | HTTP | Scoped version links | Unscoped regex hits | Extra hits |
| --- | --- | --- | --- | --- |
| `/hyperos/moon` | 200, 313426 bytes | 180 | 182 | the two script examples |
| `/hyperos/sapphire` | 200, 222001 bytes | 72 | 74 | the same two script examples |

Those 182 and 74 figures are the unscoped counts before device-code filtering. They match the review note on `sir-gpt-ii/qa/firmware-evidence-20270101`.

## Patch

- A page that already links `/hyperos/{codename}/version/` is evidence only for those codenames. A mismatch returns no builds and `deviceScoped = false`.
- Script blocks are removed only for the plain-text fallback, so the template examples are not builds.
- Stable, non-beta row selection is unchanged when the codename matches.
- Forced HTTP refresh no longer returns a cached body as if the refresh succeeded. A normal cached read can still serve a stale copy when `force` is false.
- A failed refresh keeps the previous firmware card and shows an error, instead of replacing it with an empty success.
- Tracker alerts keep the union of seen builds. An empty or unconfirmed listing does not clear history and does not alert. A build already seen is not alerted again.
- Region rollout uses `FirmwareRules.rolloutPick`, which skips beta rows and does not offer MIUI on a HyperOS phone.

## Verification in this environment

Plain JVM, Kotlin 2.0.21, JUnit 4.13.2, production `Parsers.kt` and patched `FirmwareRules.kt`:

`FirmwareRegressionTest`: 12 tests, 0 failures.

The existing biometric assertion was compiled against a local stub of `DeviceCheck` because the real file needs the Android SDK. That one assertion is not evidence about production `DeviceCheck`. The other 11 tests executed the production parser and rules.

Replay of the two saved public pages through the patched `listing()`:

- moon as moon: device-scoped, 127 stable non-beta builds, neither template string present
- moon as sapphire: 0 builds, not device-scoped
- sapphire as sapphire: device-scoped, 31 stable non-beta builds, neither template string present
- sapphire as moon: 0 builds, not device-scoped

`Http.kt` compiled in the same plain JVM. `Repository.kt`, `MainViewModel.kt`, `BuildWatch.kt` and `RomBrowser.kt` were not compiled here. There is no Android SDK in this environment. No Full/Play APK, no emulator, no phone, no CI run is claimed.

## Not done

No merge, signing, backend edit, or publication. Communities, catalogue, branding assets and the other P0 items are untouched. Physical-device acceptance is still open.
