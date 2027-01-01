"""Fail closed unless this isolated checkout reproduces the earlier unsigned review."""
import subprocess

from check_v15_inputs import ROOT, compare, group, read
from upgrade_preview import COMBINED_SHA, HELPER_SHA, digest, git, require

PARENT = "58dcfc5152b1aab683f656292de9b41585fa1ae1"
EXCLUDED = b"app/debug-test.keystore"


def check_metadata(parent, current):
    require(digest(parent) == HELPER_SHA, "Changed source for the helper checks")
    require(len(current) == 250 and digest(current) == COMBINED_SHA,
            "Android inputs differ from the reviewed combination")
    require(compare(parent, current) == {"main sources": 41, "app tests": 7, "other app inputs": 1},
            "Unexpected review scope")
    require(EXCLUDED in parent and current.get(EXCLUDED) == parent[EXCLUDED], "Unexpected exclusion")


def check_files(root, records):
    paths = []
    for name in sorted(records):
        path = root / name.decode()
        if name == EXCLUDED:
            require(not path.exists() and not path.is_symlink(), "Use a sparse checkout without keys")
            continue
        require(path.resolve() == path and path.is_file(), "Missing or indirect input " + name.decode())
        require(b"\n" not in name and b"\r" not in name, "Unexpected input name")
        paths.append(name)
    blobs = subprocess.check_output(["git", "--no-replace-objects", "hash-object", "--no-filters", "--stdin-paths"],
                                    cwd=root, input=b"\n".join(paths) + b"\n").splitlines()
    require(blobs == [records[name][1] for name in paths], "Changed file contents")
    require(not git(root, "status", "--porcelain=v1", "-z", "--untracked-files=no"), "Dirty index or files")
    others = git(root, "ls-files", "-z", "--others").split(b"\0")
    require(not any(p and group(p) for p in others), "Unexpected untracked build input")
    return len(paths)


if __name__ == "__main__":
    require(git(ROOT, "rev-parse", "HEAD^").decode().strip() == PARENT, "Unexpected QA parent")
    selected = read(git(ROOT, "rev-parse", "HEAD").decode().strip())
    check_metadata(read(PARENT), selected)
    count = check_files(ROOT, selected)
    print("Verified", len(selected), "tracked records,", count, "files checked, one key omitted.", COMBINED_SHA)
    print("Source parity only. Device, installed version, signing and data retention remain unverified.")
