"""Read only local test reports and the manifest of each unsigned debug sandbox."""
from pathlib import Path
import sys
from xml.etree import ElementTree as ET

BASE = "com.aadil.novaupdater."
LIVE = (BASE + "LiveSourcesTest", "liveCheck")
REGRESSIONS = {
    ("XyperUpgradeTest", "sandboxRotationCannotReachConfirmationOrRetry"),
    ("XyperUpgradeTest", "sandboxSameCodeIsBlockedEvenWithPublicTestKey"),
    ("InstalledApksTest", "installedSandboxCannotSkipLayoutCapture"),
}
CONTROLS = {
    ("XyperUpgradeTest", "firstSandboxInstallIsSeparateFromAnUpgrade"),
    ("InstalledApksTest", "firstSandboxInstallStopsIfAnAppAppearsBeforeStaging"),
}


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


def baseline(directory):
    results = cases(directory)
    require(set(results) == {(BASE + suite, test) for suite, test in REGRESSIONS | CONTROLS},
            "Unexpected pre-fix case list")
    for (suite, test), row in results.items():
        failure = row.find("failure")
        expected = (suite.removeprefix(BASE), test) in REGRESSIONS
        require(row.find("skipped") is None and (failure is not None) == expected, test)
        if expected:
            require(failure.get("type") == "java.lang.AssertionError", "Unexpected failure in " + test)
        print(test, "reproduced on parent" if expected else "control passed on parent")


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
            require(len(rows) >= 511 and all((BASE + suite, test) in rows for suite, test in REGRESSIONS | CONTROLS),
                    "Incomplete regression coverage")
            for suite, minimum in (("SignerMatrixTest", 7), ("XyperUpgradeTest", 22),
                                   ("InstalledApksTest", 14), ("InspectorPhase2Test", 15),
                                   ("core.ManagedEvidenceTest", 26), ("SelfUpdateTest", 16),
                                   ("UpdateReviewTest", 13), ("community.CommunityCatalogTest", 8),
                                   ("FirmwareRegressionTest", 7)):
                require(sum(name == BASE + suite for name, _ in rows) >= minimum, "Missing " + suite)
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
        baseline(Path(sys.argv[2]))
    elif mode in ("regular", "sandbox"):
        verify_tests(mode)
        if mode == "sandbox":
            sandbox_manifests(Path(sys.argv[2]))
    else:
        raise SystemExit("Expected parent, regular or sandbox")
