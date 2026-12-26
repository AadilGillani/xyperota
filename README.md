# XyperOTA

> Independent project, not affiliated with, endorsed or sponsored by Xiaomi, and not part of HyperOS. Xiaomi, MIUI, HyperOS, Redmi and POCO are trademarks of Xiaomi, used only to describe compatible devices.

A free, ad-free app and ROM update checker for Xiaomi, Redmi and POCO phones.

**Editions:** Play (no app installing, no full app list) and Full on GitHub (everything).

## What it does (v0.1)

- **Your phone and ROM:** model, codename, HyperOS/MIUI build, branch (Global, EEA, China…), Android version and security patch.
- **System update check:** compares your build with the newest stable build for your branch, and shows the newest build seen in any branch.
- **System apps:** lists your HyperOS/MIUI system apps, compares them with MobileOS Updates (Global or China), and shows what's newer.
- **All apps:** checks every installed app against APKMirror's public pages and feeds.
- **Inside each app (LibChecker-style):** native libraries, ABIs, frameworks, activities, services, receivers, providers, permissions and known tracker SDKs.
- **Safe install flow:** you download the APK on the source site, pick the file, and XyperOTA checks the package name, version and signing key and shows exactly what changes inside the app before Android asks you to confirm. Root installer appears only on rooted phones.
- **Change history:** records what each app update changed (components, permissions, trackers, libraries).
- **Community reports (optional):** warn before updating a version others report as broken. Needs your own free Supabase project; see `docs/REPORTS_SETUP.md`.
- **Themes:** Nova Dark, Material You and AMOLED true black.

## Build

GitHub Actions builds a debug APK on every push to `main` (Actions tab → latest run → `NovaUpdater-debug-apk`).

Locally: open the folder in Android Studio (Ladybug or newer, JDK 17) and run, or `./gradlew assembleDebug`.

## Safety

- No root tricks, no silent installs, nothing disables Android's protections.
- System app updates install only if the APK is signed with the same key as the installed app; Android enforces this too.
- Installing a modified or wrong-region APK can break apps. Read the check screen before installing.

## Data sources

- [MobileOS Updates](https://mobileosupdates.com) public pages (fan-made site).
- [APKMirror](https://www.apkmirror.com) public pages and RSS feeds, with at least 3 seconds between requests as its robots.txt asks.

## License

Apache License 2.0. See `LICENSE`.
