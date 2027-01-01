"""Exercise previously reviewed changes together in an empty CI temp directory.

No checkout, git edits, device, signing or upload. The source repository keeps
its own Android tree. Only the isolated unit test probe uses the older catalog.
"""
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
from xml.etree import ElementTree as ET

from check_v15_inputs import ROOT, compare, parse, read

BASE = "1c87fd925e5b2ff70e692165454431099eb70711"
FIRMWARE = "a208bf9307f7953ab67dc7e1436612a6c3ebb61e"
SIGNERS = "8bab743cdc1357517af1ae40413bc0f1e3613310"
HELPER_SHA = "844f68f348eefa5689f2a54a76e4dee127c6d3c8e9eb736e90c9b54497052e81"
COMBINED_SHA = "da6e02a517ee360b2f93c2051f0104c7e60f76d2b2e1e4f778bbc297e5c5f877"
CATALOG = "app/src/main/java/com/aadil/novaupdater/community/CommunityCatalog.kt"
CARRY = [
    "app/src/main/java/com/aadil/novaupdater/community/CommunityCatalog.kt",
    "app/src/main/java/com/aadil/novaupdater/core/TestApkIndex.kt",
    "app/src/main/java/com/aadil/novaupdater/ui/Sheets.kt",
    "app/src/main/res/values-ar/app_language.xml",
    "app/src/main/res/values-b+zh+Hans/app_language.xml",
    "app/src/main/res/values-hi/app_language.xml",
    "app/src/main/res/values-tr/app_language.xml",
    "app/src/main/res/values-ur/app_language.xml",
    "app/src/main/res/values/app_language.xml",
    "app/src/test/java/com/aadil/novaupdater/TestApkIndexTest.kt",
    "app/src/test/java/com/aadil/novaupdater/community/CommunityCatalogTest.kt"
]
ROTATION = [
    "app/src/main/java/com/aadil/novaupdater/core/ApkInspector.kt",
    "app/src/main/java/com/aadil/novaupdater/core/ApkInstaller.kt",
    "app/src/main/java/com/aadil/novaupdater/core/ManagedBackupVerification.kt",
    "app/src/main/java/com/aadil/novaupdater/core/PublicCertificates.kt",
    "app/src/main/java/com/aadil/novaupdater/core/UpdateReview.kt",
    "app/src/main/java/com/aadil/novaupdater/core/XyperUpgrade.kt",
    "app/src/test/java/com/aadil/novaupdater/InspectorPhase2Test.kt",
    "app/src/test/java/com/aadil/novaupdater/InstalledApksTest.kt",
    "app/src/test/java/com/aadil/novaupdater/XyperUpgradeTest.kt",
    "app/src/test/java/com/aadil/novaupdater/core/ManagedEvidenceTest.kt"
]
PACKAGE = "com.aadil.novaupdater."
ROOM_SUITE = PACKAGE + "community.CommunityCatalogTest"


def require(ok, reason):
    if not ok:
        raise SystemExit(reason)


def git(folder, *args):
    return subprocess.check_output(["git", "--no-replace-objects", *args], cwd=folder)


def snapshot(folder, expected):
    require(git(folder, "rev-parse", "HEAD").decode().strip() == expected, "Wrong checkout")
    return parse(git(folder, "ls-tree", "-rz", "--full-tree", expected))


def digest(rows):
    data = b"".join(mode + b" " + blob + b"\t" + p + b"\0"
                    for p, (mode, blob) in sorted(rows.items()))
    return hashlib.sha256(data).hexdigest()


def verified_copy(folder, dest, path, expected):
    source = folder / path
    require(source.resolve() == source.absolute() and source.is_file(), "Missing or indirect input " + path)
    require(git(folder, "hash-object", "--", path).strip() == expected, "Changed input " + path)
    target = dest / path
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, target)


def stage(out, probe):
    parent = git(ROOT, "rev-parse", "HEAD^").decode().strip()
    require(parent == BASE, "Review the helper parent")
    local = read(git(ROOT, "rev-parse", "HEAD").decode().strip())
    require(digest(local) == HELPER_SHA and compare(read(BASE), local) == {"scripts": 2},
            "Unexpected helper inputs")
    fw_dir, cert_dir = ROOT / "qa/firmware", ROOT / "qa/signer"
    fw, cert = snapshot(fw_dir, FIRMWARE), snapshot(cert_dir, SIGNERS)
    inputs = {p: row for p, row in local.items() if not p.startswith(b"app/")}
    origins = {}
    for p, row in fw.items():
        if p.startswith(b"app/"):
            inputs[p], origins[p] = row, fw_dir
    for names, rows, folder in ((CARRY, local, ROOT), (ROTATION, cert, cert_dir)):
        for name in names:
            key = name.encode()
            require(key in origins and inputs[key] != rows[key], "Unexpected overlay " + name)
            inputs[key], origins[key] = rows[key], folder
    require(digest(inputs) == COMBINED_SHA, "Combined Android inputs changed")
    if probe:
        # Test only the effect of reverting the catalog implementation, keeping all 14 tests.
        origins[CATALOG.encode()] = fw_dir
        inputs[CATALOG.encode()] = fw[CATALOG.encode()]
    out.mkdir()
    for p, (_, blob) in inputs.items():
        if p.startswith(b".github/") or p.endswith((b".keystore", b".jks")):
            continue
        verified_copy(origins.get(p, ROOT), out, p.decode(), blob)
    require(len(list(f for f in (out / "app").rglob("*") if f.is_file())) == 230,
            "Unexpected app file count")
    print("Verified", len(inputs), "selected input records. Staged 230 app files without keystores.")
    print("Room identity probe" if probe else "Combined review", digest(inputs))


def results(out, variant):
    folder = out / "app/build/test-results" / ("test" + variant + "UnitTest")
    return [c for file in folder.glob("TEST-*.xml") for c in ET.parse(file).getroot().findall("testcase")]


def finish_probe(out):
    added = {"oneAmbiguousLiveNameCannotAbsorbSeveralDevices", "exactHardwareMatchWinsAgainstEarlierMarketName",
             "duplicateLiveNamesPreserveBothRoomsAndTheLocalSuggestion",
             "sameMarketNameWithOneKnownCodeOnlyEnrichesThatCode",
             "sharedHardwareDoesNotAcquireOneOfTwoFeaturedModelIds", "duplicateHardwareCodesNeverSelectAnArbitraryRoom"}
    previous = None
    for variant in ("FullDebug", "PlayDebug"):
        rows = results(out, variant)
        names = {c.get("name") for c in rows}
        require(len(rows) == len(names) == 14 and added <= names and all(
            c.get("classname") == ROOM_SUITE and c.find("error") is None and c.find("skipped") is None
            for c in rows), "Expected all 14 isolated room identity checks")
        failures = {c.get("name") for c in rows if c.find("failure") is not None}
        print(variant, "before catalog correction", 14 - len(failures), "passed. Failed", sorted(failures))
        require(failures and failures <= added and (previous is None or failures == previous),
                "Review unexpected room results")
        previous = failures
    verified_copy(ROOT, out, CATALOG, read(BASE)[CATALOG.encode()][1])
    print("Restored reviewed catalog in disposable build only")


def coverage(out, profile):
    for edition in ("Full", "Play"):
        for mode in (("Debug",) if profile == "sandbox" else ("Debug", "Release")):
            rows = results(out, edition + mode)
            rooms = sum(row.get("classname", "").startswith(PACKAGE + "community.") for row in rows)
            counts = {}
            for suite, minimum in {"community.CommunityCatalogTest": 14, "TestApkIndexTest": 12,
                                   "XyperUpgradeTest": 22, "InspectorPhase2Test": 15, "InstalledApksTest": 14,
                                   "core.ManagedEvidenceTest": 26, "PermissionHistoryTest": 11,
                                   "PrivacyReviewTest": 12, "DexSdkHintsTest": 10, "AppListExportTest": 6}.items():
                counts[suite] = sum(c.get("classname") == PACKAGE + suite and not len(c) for c in rows)
                require(counts[suite] >= minimum, "Missing " + suite)
            require(len(rows) >= 540 and rooms >= 95, "Missing Android tests")
            print(edition, mode, "verified", counts)


if __name__ == "__main__":
    action, path, profile = sys.argv[1:]
    require(profile in ("regular", "sandbox"), "Unknown profile")
    if action == "stage":
        stage(Path(path), profile == "sandbox")
    elif action == "probe" and profile == "sandbox":
        finish_probe(Path(path))
    elif action == "coverage":
        coverage(Path(path), profile)
    else:
        raise SystemExit("Unknown operation")
