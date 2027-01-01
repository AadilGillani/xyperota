"""Rehearse CommunityState's blocked read with a disposable test source only."""
import sys
from pathlib import Path
from textwrap import dedent, indent
from xml.etree import ElementTree as ET

from upgrade_preview import ROOT, require

PACKAGE = "com.aadil.novaupdater.community"
FOLDER = Path(*PACKAGE.split("."))
NAME = "DirectoryDeadlineProbeTest"
SOURCE = ROOT / "app/src/main/java" / FOLDER / "CommunityState.kt"
TARGET = ROOT / "app/src/test/java" / FOLDER / (NAME + ".kt")
EXPECTED = """val result = kotlinx.coroutines.withTimeoutOrNull(12_000) {
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { loadDirectory() }
} ?: Directory.Browse(bundledGroups, Directory.Failure.UNAVAILABLE)"""
TESTS = {"currentDeadlineWaitsForNonCooperativeIo", "retryWinsBeforeFirstReadReturns",
         "callerCancellationNeverPublishesFallback", "stalledReadsAreBoundedAndSlotsReopen"}


def generate():
    lines = SOURCE.read_text().splitlines()
    starts = [i for i, line in enumerate(lines) if line.strip() == EXPECTED.splitlines()[0]]
    require(len(starts) == 1, "Review changed timeout")
    expr = dedent("\n".join(lines[starts[0]:starts[0]+3]))
    require(expr == EXPECTED, "Review changed directory expression")
    trial = expr.replace("12_000", "150").replace("loadDirectory()", "loadDirectory(read)")
    template = (ROOT / "qa" / (NAME + ".kt.in")).read_text()
    marker = "        __DIRECTORY_EXPRESSION__"
    require(template.count(marker) == 1, "Missing test placeholder")
    return template.replace(marker, indent(trial, "        "))


def verify():
    for edition in ("Full", "Play"):
        folder = ROOT / "app/build/test-results" / ("test" + edition + "DebugUnitTest")
        suite = ET.parse(folder / f"TEST-{PACKAGE}.{NAME}.xml").getroot()
        cases = suite.findall("testcase")
        require(len(cases) == len(TESTS) and {c.get("name") for c in cases} == TESTS and
                all(not len(c) and c.get("classname") == PACKAGE + "." + NAME for c in cases),
                "Missing or failed deadline checks")
        print(edition, "4/4 synthetic directory checks passed")
        for line in suite.findtext("system-out", "").splitlines():
            if line.startswith(("Current expression still", "QA fallback after")):
                print(edition, line)


if __name__ == "__main__":
    if sys.argv[1:] == ["prepare"]:
        require(TARGET.parent.is_dir() and TARGET.resolve() == TARGET, "Missing or indirect test path")
        source = generate()
        with TARGET.open("x") as out:
            out.write(source)
    elif sys.argv[1:] == ["verify"]:
        verify()
    else:
        raise SystemExit("Expected prepare or verify")
