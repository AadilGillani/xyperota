"""Check decoded APK manifests from the v1.5 Batch 1 review builds, without installing."""
from argparse import ArgumentParser
from os import environ
from pathlib import Path
from xml.etree import ElementTree as ET

if __package__:
    from .v15_baseline import require_entry_points
else:
    from v15_baseline import require_entry_points

ANDROID = "{http://schemas.android.com/apk/res/android}"
BASE = "com.aadil.turboenhancer"
RECEIVER = "com.aadil.novaupdater.core.InstallResultReceiver"
FULL_ONLY = {"android.permission.QUERY_ALL_PACKAGES", "android.permission.REQUEST_INSTALL_PACKAGES"}


def require(ok, label):
    if not ok:
        raise ValueError(label)


def names(nodes, key):
    entries = [value.strip() for node in nodes for value in node.get(ANDROID + key, "").split(";")]
    require(all(entries) and len(entries) == len(set(entries)), f"missing or duplicate {key}")
    return set(entries)


def check_edition(root, full, debug):
    pkg = BASE + (".full" if full else "")
    version = "1.5.0-test.3" + ("" if full else "-play")
    require(root.tag == "manifest" and root.get("package") == pkg, f"unexpected application ID for {pkg}")
    require(root.get(ANDROID + "versionName") == version, f"{pkg} version name")
    # Use the code chosen by the phone-aware plan.
    require(root.get(ANDROID + "versionCode") == environ.get("CODE", "18") and
            root.get(ANDROID + "versionCodeMajor", "0") == "0", f"{pkg} version code")
    require("split" not in root.attrib and ANDROID + "sharedUserId" not in root.attrib,
            f"{pkg} unexpected split or shared UID")
    # Match v15_baseline.require_release_contract without rejecting limits on permissions.
    sdk_nodes = root.findall("uses-sdk")
    require(len(sdk_nodes) == 1, f"{pkg} expected one SDK declaration")
    sdk = sdk_nodes[0]
    require(sdk.get(ANDROID + "minSdkVersion") == "28" and
            sdk.get(ANDROID + "targetSdkVersion") == "35" and
            ANDROID + "maxSdkVersion" not in sdk.attrib, f"{pkg} SDK range changed")
    require(len(root.findall("application")) == 1, f"{pkg} application element")
    app = root.find("application")
    require(app.get(ANDROID + "debuggable", "false") == str(debug).lower(), f"{pkg} debug flag")
    for flag in ("isSplitRequired", "testOnly"):
        require(app.get(ANDROID + flag, "false") == "false", f"{pkg} {flag}")
    for flag in ("enabled", "hasCode"):
        require(app.get(ANDROID + flag, "true") == "true", f"{pkg} application needs {flag}")
    # Full needs both capabilities across its entire supported range. A set of names
    # alone would hide a duplicate or a permission that expires before minSdk.
    capabilities = [node for node in root
                    if node.tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")
                    and node.get(ANDROID + "name") in FULL_ONLY]
    require(len(capabilities) == (len(FULL_ONLY) if full else 0)
            and {n.get(ANDROID + "name") for n in capabilities} == (FULL_ONLY if full else set())
            and all(ANDROID + "maxSdkVersion" not in n.attrib for n in capabilities),
            f"{pkg} installer or inventory permission")
    receivers = [r for r in app.findall("receiver") if r.get(ANDROID + "name") == RECEIVER]
    require(len(receivers) == int(full) and all(
        r.get(ANDROID + "exported") == "false" and r.get(ANDROID + "enabled", "true") == "true"
        for r in receivers), f"{pkg} installer receiver")
    require_entry_points(app, pkg)
    return names(app.findall("provider"), "authorities"), names(root.findall("permission"), "name")


def check_pair(full, play, debug):
    f_providers, f_permissions = check_edition(full, True, debug)
    p_providers, p_permissions = check_edition(play, False, debug)
    require(f_providers.isdisjoint(p_providers), "shared provider authority")
    require(f_permissions.isdisjoint(p_permissions), "shared permission declaration")
    # Preserve the edition-specific declarations in the 0.9.2 pair (run 52009029545).
    for pkg, providers, permissions in ((BASE + ".full", f_providers, f_permissions),
                                        (BASE, p_providers, p_permissions)):
        expected = {pkg + ".androidx-startup"}
        if pkg.endswith(".full"):
            expected.add(pkg + ".shizuku")
        require(providers == expected, f"{pkg} provider set changed")
        require(permissions == {pkg + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"},
                f"{pkg} custom permission set changed")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("build", choices=("debug", "release"))
    parser.add_argument("full", type=Path)
    parser.add_argument("play", type=Path)
    args = parser.parse_args()
    check_pair(ET.parse(args.full).getroot(), ET.parse(args.play).getroot(), args.build == "debug")
    print(f"{args.build} Full and Play passed package, version, SDK, provider, receiver, permission and entry point checks")
