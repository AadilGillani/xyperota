"""Offline, read-only preflight of one unpacked XyperOTA-debug-apk artifact.

Provide the GitHub Actions run JSON, exact source ID, reviewed commit, version
and unpacked folder. The checksum list checks file consistency only. This does
not verify an Android signer, authorize installation or send any messages.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import stat


REPO = "AadilGillani/xyperota"
LIMIT = 50 * 1024 * 1024  # Current local policy in telegram/ci_upload.py.


def require(ok, message):
    if not ok:
        raise ValueError(message)


def stamp(path):
    info = path.lstat()
    require(stat.S_ISREG(info.st_mode) and info.st_size > 0, "Expected nonempty regular files")
    return info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, info.st_ctime_ns


def review(run, run_id, commit, version, folder):
    """Validate a specific build and its two files. Do not select by directory order."""
    require(isinstance(run, dict) and type(run_id) is int and run_id > 0 and run.get("id") == run_id,
            "Wrong source run")
    require(re.fullmatch("[a-f0-9]{40}", commit) and run.get("head_sha") == commit, "Wrong source commit")
    require(all(isinstance(run.get(k), dict) and run[k].get("full_name") == REPO
                for k in ("repository", "head_repository")), "Unexpected source repository")
    require(run.get("path") == ".github/workflows/build.yml" and run.get("head_branch") == "main"
            and run.get("event") in ("push", "workflow_dispatch"), "Expected main debug build workflow")
    require(run.get("status") == "completed" and run.get("conclusion") == "success", "Build not successful")
    number = run.get("run_number")
    require(type(number) is int and number > 0, "Missing build number")
    require(re.fullmatch(r"[0-9]+(?:\.[0-9]+){2}(?:-test\.[0-9]+)?", version), "Invalid source version")
    files = {
        "Full": f"XyperOTA-{version}-test-{number}.apk",
        "Play": f"XyperOTA-{version}-play-test-{number}.apk",
    }
    require(folder.is_dir() and not folder.is_symlink(), "Expected a single unpacked artifact directory")
    names = {*files.values(), "SHA256.txt"}
    require({p.name for p in folder.iterdir()} == names, "Expected exactly Full, Play and SHA256.txt")
    before = {name: stamp(folder / name) for name in names}
    require(before["SHA256.txt"][2] <= 1024, "Oversized checksum list")
    sums = {}
    for line in (folder / "SHA256.txt").read_text(encoding="ascii").splitlines():
        match = re.fullmatch(r"([a-f0-9]{64})  out/([^/]+)", line)
        require(match and match[2] in files.values() and match[2] not in sums, "Ambiguous checksum list")
        sums[match[2]] = match[1]
    require(len(set(sums.values())) == 2, "Both distinct file hashes required")
    sizes = {}
    for edition, name in files.items():
        digest = hashlib.sha256()
        with (folder / name).open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(chunk)
        require(digest.hexdigest() == sums[name], f"{edition} checksum mismatch")
        sizes[edition] = before[name][2]
    require({p.name for p in folder.iterdir()} == names and
            before == {name: stamp(folder / name) for name in names}, "Artifact changed during verification")
    return sizes


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("run_json", type=Path)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--run-id", type=int, required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--version", required=True)
    args = parser.parse_args()
    try:
        run = json.loads(args.run_json.read_text(encoding="utf-8"))
        sizes = review(run, args.run_id, args.commit, args.version, args.folder)
    except (OSError, ValueError) as exc:
        raise SystemExit(f"STOP. {exc}") from None
    print(f"Debug run {args.run_id} at {args.commit}. File checksums agree. Signers unverified.")
    for edition, size in sizes.items():
        print(f"{edition}: {size} bytes")
    if any(size > LIMIT for size in sizes.values()):
        raise SystemExit("STOP. Pair exceeds the current per-file limit. No delivery attempted.")
    print("Offline preflight only. Nothing sent.")


if __name__ == "__main__":
    main()
