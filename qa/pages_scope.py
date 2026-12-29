"""Check a locally retained Pages artifact ZIP by file name only.

python3 -B qa/pages_scope.py /path/to/pages.zip
Add --project-exclusions to model the proposed exclusion list on a prior artifact.
Projection is never a site build. No extraction or network access is needed.
"""
import argparse
from fnmatch import fnmatchcase
from pathlib import Path
import tarfile
import zipfile

HERE = Path(__file__).resolve().parent


def inventory(path):
    names = set()
    with zipfile.ZipFile(path) as archive:
        if archive.namelist() != ["artifact.tar"]:
            raise ValueError("Expected a single artifact.tar")
        with archive.open("artifact.tar") as stream, tarfile.open(fileobj=stream, mode="r|") as contents:
            for entry in contents:
                if entry.isdir():
                    continue
                name = entry.name.removeprefix("./")
                if (not entry.isfile() or name in names or "\\" in name or
                        any(piece in ("", ".", "..") for piece in name.split("/"))):
                    raise ValueError("Expected distinct regular files with relative paths")
                names.add(name)
    return names


def proposed(names):
    # Only the simple top-level list in this branch is modeled. No general YAML interpretation.
    lines = [s.strip() for s in (HERE.parent / "_config.yml").read_text().splitlines()
             if s.strip() and not s.lstrip().startswith("#")]
    if not lines or lines[0] != "exclude:" or any(
            not (s.startswith('- "') and s.endswith('"')) for s in lines[1:]):
        raise ValueError("Review the changed exclusion format before projecting")
    patterns = [s[3:-1] for s in lines[1:]]
    return {n for n in names if not any(
        fnmatchcase(n, p) or n.startswith(p + "/") for p in patterns
    )}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--project-exclusions", action="store_true")
    args = parser.parse_args()
    baseline = set((HERE / "pages-site-paths.txt").read_text(encoding="utf-8").splitlines())
    names = inventory(args.archive)
    if args.project_exclusions:
        print("Projection only. Check an actual generated archive separately.")
        names = proposed(names)
    print(f"Files {len(names)}, HTML {sum(n.endswith('.html') for n in names)}, "
          f"missing {len(baseline - names)}, extra {len(names - baseline)}")
    if not baseline or names != baseline:
        raise SystemExit("Review changes against the previous site inventory before publishing.")


if __name__ == "__main__":
    main()
