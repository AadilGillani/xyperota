# XyperOTA · System apps and website advertising

Engineering review for 26 December 2026, PKT. This work is private. No APK, account data or advertising credentials belong in this tree. The Android app stays ad-free.

## Findings and limits

| Evidence | What it supports | Missing proof |
| --- | --- | --- |
| [MobileOS Updates policy](https://mobileosupdates.com/dmca) and [Security listing](https://mobileosupdates.com/apps/com.miui.securitycenter/) | The operator describes extracting APKs from public firmware and obtaining files from official servers. | No per-file record of the original ROM, publisher contract or generally available API was found. |
| [MemeOS privacy disclosure](https://ximitimes.com/hyperos-downloader-privacy-policy/) and [APKMirror FAQ](https://www.apkmirror.com/faq/) | The developer describes looking up package names using APKMirror and comparing locally. APKMirror accepts submitted releases and says it checks them. | This historical disclosure does not prove today's binary source, that all apps are fetched there, or that both products share an API. |
| [Security 40001323](https://mobileosupdates.com/apps/com.miui.securitycenter/40001323) | A package page showed a listing, an ad, a countdown and a download button. A third-party tab appeared on the download action during the browser test. | No APK download or definitive delivery host was confirmed. An advertising domain is no evidence of a file source. |
| XyperOTA Android Repository.kt and Parsers.kt | Public pages for system apps, additional APKMirror metadata and feeds for other installed apps. | No independent distribution entitlement. The Android code is untouched. |

The private directory contains nine version references recorded on 26 December. Use the following source pages for manual provenance checks. They are never download targets in the web UI.

- [Security](https://mobileosupdates.com/apps/com.miui.securitycenter/?reg=all), [Gallery](https://mobileosupdates.com/apps/com.miui.gallery/), [Launcher](https://mobileosupdates.com/apps/com.miui.home/801031383)
- [POCO Launcher](https://mobileosupdates.com/apps/com.mi.android.globallauncher/), [Weather](https://mobileosupdates.com/apps/com.miui.weather2/), [Updater](https://mobileosupdates.com/apps/com.android.updater/)
- [Camera](https://mobileosupdates.com/apps/com.android.camera/680032608), [Calendar](https://mobileosupdates.com/apps/com.android.calendar/), [Recorder](https://mobileosupdates.com/apps/com.android.soundrecorder/)

The directory maps 30 local firmware mentions to the existing build pages. An app appearing in a changelog cannot establish which package version was shipped. The seed data is a snapshot. A browser cannot enumerate installed Android packages here. Comparisons accept manually entered numeric codes. The comparison stays local.

## First-party file path

1. Get the owner's release approval and written commercial redistribution rights for each package or a suitable open license. [Xiaomi's terms](https://www.mi.com/global/about/agreement/) restrict commercial use. Public availability alone is insufficient. For unavailable entries use the phone's built-in updater or the original store.
2. Start with a publisher-authorized release or a matching publicly released [Xiaomi ROM](https://new.c.mi.com/global/miuidownload/index). Independently authenticate the archive, record device codename, region, build, archive SHA-256 and provenance, then prepare a read-only extracted directory in an isolated environment. Never run or re-sign a candidate. Preserve packages exactly. Check system, product, system_ext and other relevant app or priv-app directories. Reject modules, split sets and device-specific privileged components until separately reviewed.
3. Establish a trusted signer pin from an independent official baseline. Match the intended package and region, inspect manifest, ABI, SDK, signing history, feature and privilege requirements, scan the file and test on the matching device. An authentic signature alone cannot establish safe installation. Quarantine every mismatch.
4. For an authorized standalone APK run the offline helper below. It verifies the extracted file against the reviewed record. ROM authentication, legal review, safety and device tests are prerequisites handled by a reviewer. No code in this branch authenticates legal rights or automatically downloads firmware.
5. Stage to separate object storage with no anonymous writes, then use a same-site route that returns the original bytes, a fixed attachment filename and no redirect. Recheck the digest and HTTP headers through the public route before activating its manifest. Keep an audit trail, takedown contact and a tested procedure to remove the manifest, block access and purge caches. Do not put the APKs in Git or Pages.
6. A [Cloudflare R2](https://developers.cloudflare.com/r2/pricing/) Standard bucket behind a reviewed same-domain route is one candidate. Free allowances have limits, and serving requests can incur costs. Confirm usage caps, infrastructure and billing with the owner before enabling. [GitHub Pages limits](https://docs.github.com/en/pages/getting-started-with-github-pages/github-pages-limits) include a 100 GB monthly soft bandwidth cap and business restrictions. A thousand 100 MB downloads alone use roughly 100 GB.

## Reproduce the gate checks

Use Python 3.11+ and Android SDK [apksigner](https://developer.android.com/tools/apksigner) plus [apkanalyzer](https://developer.android.com/tools/apkanalyzer) on PATH.

    cd _review
    python3 -m unittest -v
    python3 stage.py /isolated/extracted /private/approvals.json ../data/system-apps.json /private/new-bundle

The approval input is a JSON array shared only with the release reviewer. Each entry needs a relative APK input path in input, exact package, numeric code, version, minSdk, lowercase SHA-256 hex values for sha256, signer and romSha256, plus region, model codename and build. Include private evidence references rightsRef, testRef, reviewRef. The flags commercialRedistribution, ownerRelease, compatibilityTested and securityReviewed must reflect the recorded independent decisions. Do not infer them from source labels. The staging tool does not fetch or authenticate that evidence. Keep the reviewed input separate from the untrusted file source.

Output is a local bundle with downloads/<package>/<code>/<sha256>.apk and a full replacement data/verified-releases.json. Include all intended entries in one reviewed run. It does not deploy or modify the site. The first version accepts only single-signer, standalone, non-debug APKs with one eligible model per version code. It deliberately has no input for an external download URL. Infrastructure must also refuse redirects.

Local testing used mocked Android SDK output and synthetic bytes, never a real Xiaomi APK. Re-run with a permitted real file and trusted pin before relying on the pipeline.

## Website ads and earnings

Use one responsive unit marked Advertisements inside the original explanatory guide. Keep it away from search results, buttons, the APK area and navigation. No timer, forced interaction, incentivized clicks, pop-ups or download lookalikes. Exclude 404, utility redirects, policies, community/account screens and thin download pages. Check [placement guidance](https://support.google.com/adsense/answer/1346295) and [publisher policies](https://support.google.com/adsense/answer/10502938). Avoid enabling another loader if Muse has already inserted one in the serving branch.

The private candidate starts with an empty file manifest and the ad code disabled. Confirm the correct publisher account in Google, validate ads.txt, [connect the site](https://support.google.com/adsense/answer/7584263) and obtain Ready status. Update the website's privacy and cookies disclosure, implement a Google-certified consent flow where required and test acceptance, decline and withdrawal. The browser event in guide-ad.js is an integration point, not a consent manager. Connect it only after actual consent decisions. Use the public publisher and display-unit IDs from that account. Do not place bank, identity, tax or login information in the repo. Retest at mobile and desktop sizes, including blocked ads and layout shift. Review only reports, never click live ads for testing.

[Page RPM](https://support.google.com/adsense/answer/112030) measures estimated revenue per thousand page views. No measured traffic or account revenue is available. These USD examples are sensitivity checks, not forecasts.

| Monthly monetized page views | $0.25 RPM | $1 RPM | $3 RPM |
| ---: | ---: | ---: | ---: |
| 1,000 | $0.25 | $1 | $3 |
| 10,000 | $2.50 | $10 | $30 |
| 100,000 | $25 | $100 | $300 |

Start at zero until approval and ad delivery. Review the first 28 days by page, country and device. Compare real RPM and total earnings against bandwidth cost, layout shift and successful lookups. Google lists a [USD payment threshold](https://support.google.com/adsense/answer/1709871) of $100, subject to verification and holds.
