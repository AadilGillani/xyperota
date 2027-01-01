"""Stage a local Pages build with inert markers for excluded paths. Never publish."""
import io
from pathlib import Path
import subprocess
import sys
import tarfile
import zipfile

from pages_routes import audit
from pages_scope import HERE

GENERATED = "assets/css/style.css"
MARKER = b"Excluded project path. This marker must stay out of the site.\n"
FEEDS = ("internal_feed.json", "data/internal_feed.json", "system-apps/feed.json")


def expected():
    paths = (HERE / "pages-site-paths.txt").read_text(encoding="utf-8").splitlines()
    if len(paths) != len(set(paths)) or GENERATED not in paths or not set(FEEDS) <= set(paths):
        raise ValueError("Review the site path list")
    return set(paths)


def tracked():
    raw = subprocess.check_output(["git", "ls-tree", "-rz", "--full-tree", "HEAD"])
    result = {}
    for line in raw.split(b"\0"):
        if not line:
            continue
        header, path = line.split(b"\t", 1)
        mode, kind, blob = header.split()
        name = path.decode()
        if (kind != b"blob" or mode not in (b"100644", b"100755") or name in result
                or "\\" in name or any(p in ("", ".", "..", ".git") for p in name.split("/"))):
            raise ValueError("Expected ordinary tracked files")
        result[name] = blob.decode()
    return result


def stage(folder):
    sources = (expected() - {GENERATED}) | {"_config.yml", "CNAME"}
    index = tracked()
    if GENERATED in index or not sources <= index.keys():
        raise ValueError("Missing or conflicting build inputs")
    folder.mkdir()
    for name, digest in index.items():
        dest = folder / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        if name not in sources:
            dest.write_bytes(MARKER)
            continue
        src = HERE.parent / name
        if src.is_symlink() or not src.is_file() or src.resolve() != src.absolute():
            raise ValueError("Expected regular site source")
        if subprocess.check_output(["git", "hash-object", "--", name]).decode().strip() != digest:
            raise ValueError("Source differs from the reviewed revision")
        dest.write_bytes(src.read_bytes())
    print(f"Staged {len(sources)-2} website files, config and CNAME, {len(index)-len(sources)} inert markers")


def outputs(folder, wanted):
    actual = {}
    if folder.is_symlink() or not folder.is_dir():
        raise ValueError("Missing output directory")
    for p in folder.rglob("*"):
        if p.is_symlink():
            raise ValueError("Unexpected link")
        if p.is_dir():
            continue
        if not p.is_file() or p.stat().st_size > 16 * 1024 * 1024:
            raise ValueError("Invalid built file")
        actual[p.relative_to(folder).as_posix()] = p
    extra, missing = actual.keys() - wanted, wanted - actual.keys()
    if extra or missing:
        # Only report known public destinations. Never open unexpected output.
        public = {"CNAME", "LICENSE", "vercel.json", "README.md", "CONTRIBUTING.md", "index.html"}
        recognized = sorted(extra & public)
        raise ValueError(f"Review generated inventory. Missing {sorted(missing)}, "
                         f"unexpected {recognized}, other extras {len(extra)-len(recognized)}")
    return actual


def verify(folder):
    files = outputs(folder, expected())
    tar, archive = io.BytesIO(), io.BytesIO()
    with tarfile.open(fileobj=tar, mode="w") as site:
        for name, path in sorted(files.items()):
            data = path.read_bytes()
            if MARKER in data or (name == GENERATED and not data.strip()):
                raise ValueError("Unexpected marker or empty generated stylesheet")
            if name in FEEDS and data != (HERE.parent / name).read_bytes():
                raise ValueError("Build changed a feed")
            info = tarfile.TarInfo(name)
            info.size = len(data)
            site.addfile(info, io.BytesIO(data))
    with zipfile.ZipFile(archive, "w") as z:
        z.writestr("artifact.tar", tar.getvalue())
    archive.seek(0)
    report = audit(archive)
    if report["review"] or report["projection"] or report["pages"] != 102:
        raise ValueError("Review generated site links")
    print(f'{len(files)} built files, {report["pages"]} HTML, {report["references"]} local references, '
          f'zero unresolved destinations, no extra files, {len(FEEDS)} byte-identical feeds')


if __name__ == "__main__":
    if len(sys.argv) != 3 or sys.argv[1] not in ("stage", "verify"):
        raise SystemExit("Expected stage or verify and a folder")
    {"stage": stage, "verify": verify}[sys.argv[1]](Path(sys.argv[2]))
