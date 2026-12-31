"""Compare tracked inputs at two local commits. No checkout, fetch, signing or build."""
import argparse
from collections import Counter
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[1]
RELEASE = b".github/workflows/v15-release-test.yml"
REQUIRED = (b"app/build.gradle.kts", b"app/src/main/AndroidManifest.xml", b"gradlew",
            b"gradle/wrapper/gradle-wrapper.properties", b"gradle.properties", b"build.gradle.kts",
            b"settings.gradle.kts", b"scripts/v15_baseline.py", b"scripts/check_v15_packages.py", RELEASE)


def group(path):
    if path == RELEASE:
        return "release workflow"
    if path.startswith(b"app/src/main/"):
        return "main sources"
    if path.startswith((b"app/src/test/", b"app/src/androidTest/")):
        return "app tests"
    if path.startswith(b"app/"):
        return "other app inputs"
    if path.startswith(b"scripts/"):
        return "scripts"
    if path.startswith((b"docs/", b"qa/", b".github/", b"backend/")) or path in (
            b"README.md", b"LICENSE", b"CONTRIBUTING.md", b"vercel.json", b".gitignore"):
        return None
    # Include new root build files, wrapper changes and buildSrc or included builds.
    return "build inputs"


def parse(raw):
    inputs = {}
    for line in raw.split(b"\0"):
        if not line:
            continue
        header, path = line.split(b"\t", 1)
        mode, kind, digest = header.split()
        if group(path) is None:
            continue
        if (not path or path in inputs or kind != b"blob" or mode not in (b"100644", b"100755")
                or not re.fullmatch(rb"[0-9a-f]{40}", digest)):
            raise ValueError("Unexpected tracked build input")
        inputs[path] = (mode, digest)
    if any(path not in inputs for path in REQUIRED):
        raise ValueError("Incomplete Android or release tree")
    return inputs


def read(commit):
    if not re.fullmatch(r"[a-f0-9]{40}", commit):
        raise ValueError("Supply a full lowercase Git commit ID")
    git = ["git", "--no-replace-objects"]
    if subprocess.check_output(git + ["cat-file", "-t", commit], cwd=ROOT).strip() != b"commit":
        raise ValueError("Expected a commit object")
    return parse(subprocess.check_output(git + ["ls-tree", "-rz", "--full-tree", commit], cwd=ROOT))


def compare(reviewed, proposed):
    return Counter(group(p) for p in reviewed.keys() | proposed.keys() if reviewed.get(p) != proposed.get(p))


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("reviewed")
    parser.add_argument("proposed")
    args = parser.parse_args()
    try:
        baseline = read(args.reviewed)
        delta = compare(baseline, read(args.proposed))
    except (ValueError, OSError, subprocess.CalledProcessError):
        parser.exit(2, "Cannot compare. Check both full commit IDs and local history.\n")
    if delta:
        for label, count in sorted(delta.items()):
            print(f"{label} changed: {count}")
        parser.exit(1, "Different tracked inputs. Review the proposed revision before use.\n")
    print(f"Matched {len(baseline)} tracked inputs from {args.reviewed} at {args.proposed}.")
    print("Source comparison only. No signer, device or release approval checked.")


if __name__ == "__main__":
    main()
