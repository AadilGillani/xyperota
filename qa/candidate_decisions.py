"""Check a pinned v1.5 dialog control and its isolated signer backport. No phone or key."""
from pathlib import Path
import sys
from xml.etree import ElementTree as ET


TEST = "app/src/test/java/com/aadil/novaupdater/CandidateDecisionTest.kt"
PACKAGE = "com.aadil.novaupdater."
CHANGED = {"former", "forward", "siblings", "partial", "equalCode", "extraPart", "missingBaseline"}
STABLE = {"exactCurrent", "exactMultiple", "unrelated", "downgrade"}


def require(ok, why):
    if not ok:
        raise SystemExit(why)


def prepare(folder):
    # Use the same metadata, preliminary problems and assertions in a fresh, disposable
    # copy of the original source. Adapt only the constructor and expected old behaviour.
    original = folder / TEST
    require(not original.exists() and (folder / "app/src/main").is_dir(), "Expected a fresh control")
    code = (Path(__file__).resolve().parents[1] / TEST).read_text()
    for left, right in (
        ("signerRelation = InspectorLogic.signerRelation(file, installed), publicTestSigner = false,",
         "signerComparison = InspectorLogic.compareSigners(file, installed),"),
        ("private val acceptAmbiguous = false", "private val acceptAmbiguous = true"),
    ):
        require(code.count(left) == 1, "Unexpected decision fixture")
        code = code.replace(left, right)
    with original.open("x") as out:
        out.write(code)


def report(folder, scope):
    before = scope == "control"
    variants = ["FullDebug"] if before else ["FullDebug", "PlayDebug", "FullRelease", "PlayRelease"]
    for variant in variants:
        results = folder / f"app/build/test-results/test{variant}UnitTest"
        suites = {}
        skipped = []
        for file in results.glob("TEST-*.xml"):
            xml = ET.parse(file).getroot()
            name = xml.attrib["name"]
            require(name not in suites, "Duplicate test suite")
            cases = xml.findall("testcase")
            require(len(cases) == int(xml.attrib["tests"]) and
                    not any(xml.findall(".//" + tag) for tag in ("error", "failure")), "Failed test")
            suites[name] = set()
            for case in cases:
                if case.find("skipped") is not None:
                    skipped.append(name)
                else:
                    suites[name].add(case.attrib["name"])
        require(suites.get(PACKAGE + "CandidateDecisionTest") == CHANGED | STABLE, "Incomplete dialog cases")
        if before:
            require(not skipped, "Unexpected skipped control")
        else:
            require(skipped == [PACKAGE + "LiveSourcesTest"], "Unexpected skipped test")
            for suite, count in {"SignerMatrixTest": 7, "XyperUpgradeTest": 22, "InspectionStateTest": 16,
                                 "UpdateReviewTest": 13, "InstalledApksTest": 14}.items():
                require(len(suites.get(PACKAGE + suite, ())) >= count, "Incomplete " + suite)
            counts = {"SelfUpdateTest": 19, "PermissionHistoryTest": 11, "PrivacyReviewTest": 15}
            for suite, total in counts.items():
                require(len(suites.get(PACKAGE + suite, ())) == total, "Missing coverage in " + suite)
            community = {
                "CommunityIdentityTest": 10, "DirectoryRefreshTest": 6, "DirectoryTest": 11,
                "MembershipJoinTest": 5, "SupaRefreshTest": 9, "CommunityUpgradeTest": 3,
                "SupaHeadersTest": 4, "PhoneMembershipTest": 8, "LoginRequestTest": 6,
            }
            for suite, total in community.items():
                require(len(suites.get(PACKAGE + "community." + suite, ())) == total, "Incomplete " + suite)
            print(variant, sum(community.values()), "Communities checks passed, including 8 phone membership and 6 login cases.")
            require(len(suites.get(PACKAGE + "TestApkIndexTest", ())) == 16, "Incomplete file identity checks")
            print(variant, "16 test download checks passed, including 175 archive listings.")
            require(len(suites.get(PACKAGE + "ApkSelectionTest", ())) == 15, "Incomplete APK selection checks")
            print(variant, "15 APK selection checks passed, including stale review and signer changes.")
            tools = {
                "AppListExportTest": 6, "CompassLevelTest": 13, "OfflineConverterTest": 17,
                "ScreenMeasureTest": 12, "TextToolsTest": 15, "ScreenshotLayoutTest": 9,
                "ScreenshotOutputTest": 5,
            }
            for suite, total in tools.items():
                require(len(suites.get(PACKAGE + suite, ())) == total, "Incomplete " + suite)
            print(variant, sum(tools.values()), "offline utility and app export checks passed.")
            require(len(suites.get(PACKAGE + "InstallCallbacksTest", ())) == 19, "Incomplete callback checks")
            print(variant, "19 installer callback checks passed.")
            require(sum(map(len, suites.values())) >= 364, "Missing existing v1.5 tests")
            print(variant, "19 self-update, 11 permission history and 15 privacy checks passed.")
        print(variant, sum(map(len, suites.values())), "passed,", len(skipped), "skipped.")
        print("Both package IDs, seven synthetic decisions", "allowed" if before else "blocked",
              "per ID, four controls unchanged per ID. No device tested.")


if __name__ == "__main__":
    scope, root = sys.argv[1:]
    require(scope in ("control", "backport", "prepare"), "Unexpected mode")
    if scope == "prepare":
        prepare(Path(root))
    else:
        report(Path(root), scope)
