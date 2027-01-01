"""Check the isolated source changes and exercise aapt on unsigned QA outputs only."""
from pathlib import Path
import sys

from check_unsigned_snapshot import PARENT, check_files, check_metadata
from check_v15_inputs import ROOT, compare, read
from upgrade_preview import digest, git, require

sys.path.insert(0, str(ROOT / "scripts"))
import v15_baseline as phone

BASE = "8acf6a881d3b5b9f3b1b235e921a946c714cfbdf"
REVIEWED = "ddc0cc94d097db1600a32ca29d974930f579be79beff26b0c07449122c4840e3"


def inputs():
    require(git(ROOT, "rev-parse", "HEAD~2").decode().strip() == BASE, "Unexpected diagnostic base")
    previous = read(BASE)
    check_metadata(read(PARENT), previous)
    current = read(git(ROOT, "rev-parse", "HEAD").decode().strip())
    changed = {p for p in previous.keys() | current.keys() if previous.get(p) != current.get(p)}
    require(changed == {b"scripts/v15_baseline.py", b"scripts/test_v15_baseline.py", b"scripts/test_v15_phone.py"}
            and compare(previous, current) == {"scripts": 3} and digest(current) == REVIEWED,
            "Review changed build inputs")
    print("Verified", len(current), "input records with one helper and two test changes and",
          check_files(ROOT, current), "files checked. Key excluded.")


def expect_stop(reason, action, *args):
    try:
        action(*args)
    except SystemExit as stop:
        require(reason in str(stop), "Unexpected stop reason")
        return
    raise SystemExit("Expected a stop for " + reason)


def compiled(aapt, folder, profile):
    require(profile in ("regular", "sandbox"), "Unknown profile")
    for edition, package in phone.PACKAGES.items():
        flavor = edition.lower()
        for mode in (["debug"] if profile == "sandbox" else ["debug", "release"]):
            apk = folder / flavor / mode / f"app-{flavor}-{mode}-unsigned.apk"
            header = phone.run(aapt, "dump", "badging", apk).splitlines()[0]
            if profile == "sandbox":
                require(header.startswith(f"package: name='{package}.debug' versionCode='31'"),
                        "Unexpected simulated sandbox ID")
                expect_stop("separate XyperOTA debug sandbox", phone.package_header, header)
                print(edition, "sandbox excluded from original upgrades")
                continue
            require(phone.package_header(header) == (package, 19), "Expected the simulated original ID and code")
            tree = phone.run(aapt, "dump", "xmltree", apk, "AndroidManifest.xml")
            # Read the real compiled declaration first. Change only the in-memory text for controls.
            phone.require_diagnostic_candidate(tree, 28)
            phone.require_diagnostic_candidate(tree, 35)
            expect_stop("split", phone.require_diagnostic_candidate, tree + "\n  E: uses-split\n", 35)
            marker = "android:minSdkVersion"
            require(tree.count(marker) == 1, "Expected one minimum")
            changed = tree.replace(marker, "android:unusedMinimum")
            expect_stop("minSdkVersion", phone.require_diagnostic_candidate, changed, 35)
            print(edition, mode, "accepted API 28 and 35, rejected both altered reports")


if __name__ == "__main__":
    if sys.argv[1:] == ["inputs"]:
        inputs()
    elif len(sys.argv) == 4:
        compiled(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
    else:
        raise SystemExit("Expected inputs or AAPT APK_FOLDER PROFILE")
