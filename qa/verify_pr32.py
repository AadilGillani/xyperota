"""Check local Android results for the isolated firmware and signer review."""
from pathlib import Path
import sys
from xml.etree import ElementTree as ET

BASE = "com.aadil.novaupdater."
LIVE = (BASE + "LiveSourcesTest", "liveCheck")


def require(ok, reason):
    if not ok:
        raise SystemExit(reason)


def cases(directory):
    entries = {}
    for file in directory.glob("TEST-*.xml"):
        suite = ET.parse(file).getroot()
        rows = suite.findall("testcase")
        require(int(suite.get("tests")) == len(rows), "Missing test rows")
        for row in rows:
            key = row.get("classname"), row.get("name")
            require(all(key) and key not in entries and row.find("error") is None, "Invalid test result")
            entries[key] = row
    require(entries, "Missing test results")
    return entries


def parent_probe(folder):
    regressions = {
        "scriptCannotSupplyAPhoneLink",
        "commentAndTemplateAreInert",
        "foreignHostAndQueryTextAreNotBuildLinks",
        "attributesAndPlainPathsCannotImpersonateDeviceRows",
        "blankOrMalformedRowsCannotConfirmThePhone",
        "plainTextRemainsDiagnosticOnly",
        "anotherDevicesBetaCannotHideStable",
        "conflictingChannelsCannotPromoteBetaInEitherOrder",
        "footerCannotChangeTheLastTableRow",
        "emptyFirstReadDoesNotSeedAReplay",
        "previouslySavedEmptySetNeedsAnInitialSnapshot",
        "incompleteCardNeverAnnouncesAnUpdate",
    }
    controls = {
        "stableDeviceRowsRemainActionable",
        "previewAndBetaAreVisibleButIneligible",
        "missingThenRestoredListingDoesNotNotifyTwice",
        "staleReadDoesNotConsumeANewAlert",
    }
    rows = cases(folder)
    require(set(rows) == {(BASE + "FirmwareBoundaryTest", n) for n in regressions | controls},
            "Unexpected controls or missing cases on the original PR")
    for (_, name), row in rows.items():
        failure = row.find("failure")
        require(row.find("skipped") is None, "Skipped probe " + name)
        if name in controls:
            require(failure is None, "Unexpected control failure " + name)
            print("Control passed", name)
        else:
            require(failure is not None and failure.get("type") == "java.lang.AssertionError",
                    "Review parent observation " + name)
            print("Reproduced on PR 32", name)


def verify_tests(profile):
    reference = None
    for mode in (["Debug"] if profile == "sandbox" else ["Debug", "Release"]):
        for edition in ("Full", "Play"):
            path = Path(f"app/build/test-results/test{edition}{mode}UnitTest")
            rows = cases(path)
            require(not any(row.find("failure") is not None for row in rows.values()), "Failure")
            require({key for key, row in rows.items() if row.find("skipped") is not None} == {LIVE},
                    "Only the live-source check may be skipped")
            require(reference is None or reference == set(rows), "Test list differs between variants")
            reference = set(rows)
            require(len(rows) >= (532 if profile == "sandbox" else 515), "Incomplete PR 32 coverage")
            counts = {}
            expected = {"SignerMatrixTest": 7, "XyperUpgradeTest": 19, "InstalledApksTest": 12,
                        "InspectorPhase2Test": 9, "core.ManagedEvidenceTest": 20, "SelfUpdateTest": 16,
                        "UpdateReviewTest": 13, "community.CommunityCatalogTest": 8,
                        "FirmwareRegressionTest": 12, "FirmwareBoundaryTest": 16}
            if profile == "sandbox":
                expected.update({"XyperUpgradeTest": 22, "InstalledApksTest": 14,
                                 "InspectorPhase2Test": 15, "core.ManagedEvidenceTest": 26})
            for suite, minimum in expected.items():
                counts[suite] = sum(name == BASE + suite for name, _ in rows)
                require(counts[suite] >= minimum, "Missing " + suite)
            print("Executed suites", counts)
            rooms = sum(name.startswith(BASE + "community.") for name, _ in rows)
            print(f"{profile} {edition} {mode} {len(rows)-1}/{len(rows)} passed, one live skip, "
                  f"{rooms} Communities tests")


def sandbox_manifests(folder):
    # The production checker must continue to require unsuffixed package IDs.
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
    from scripts.check_v15_packages import ANDROID as a, BASE as package, names, require_entry_points
    for edition in ("full", "play"):
        root = ET.parse(folder / f"{edition}.xml").getroot()
        full = edition == "full"
        pkg = package + (".full" if full else "") + ".debug"
        version = "2.0.0-alpha.12" + ("" if full else "-play") + "-debug"
        require(root.get("package") == pkg and root.get(a + "versionCode") == "31"
                and root.get(a + "versionCodeMajor", "0") == "0" and root.get(a + "versionName") == version,
                "Sandbox package or version changed")
        app, = root.findall("application")
        require(app.get(a + "debuggable") == "true" and app.get(a + "testOnly", "false") == "false",
                "Unexpected debug attributes")
        require_entry_points(app, pkg)
        require(names(app.findall("provider"), "authorities") ==
                {pkg + ".androidx-startup"} | ({pkg + ".shizuku"} if full else set()), "Provider changed")
        require(names(root.findall("permission"), "name") == {pkg + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"},
                "Permission changed")
        print(pkg, version, "code 31, distinct declarations passed")


if __name__ == "__main__":
    mode = sys.argv[1]
    if mode == "parent":
        parent_probe(Path(sys.argv[2]))
        raise SystemExit(0)
    if mode not in ("regular", "sandbox"):
        raise SystemExit("Expected regular or sandbox")
    verify_tests(mode)
    if mode == "sandbox":
        sandbox_manifests(Path(sys.argv[2]))
