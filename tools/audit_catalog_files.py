"""Read-only local catalogue and file evidence audit. No network, APK execution or publication.

Run python3 -B tools/audit_catalog_files.py [--files DIRECTORY] from the preview checkout.
Optional files are local DIRECTORY/<package>/<literal version>.apk. A file hash comparison
cannot establish a trusted source, signer, licence, hosted response or device compatibility.
"""
import argparse
import hashlib
import json
from pathlib import Path
import stat
from urllib.parse import urlencode

from update_system_apps import BASE, DATA, FEED_FIELDS, FEED_OUT, PACKAGE, identity, own_path, reviewed_url


def local_digest(root, pkg, version):
    # Identity must pass before constructing any paths. Never resolve the URL from a row.
    identity(pkg, version)
    directory = root / pkg
    file = directory / (version + ".apk")
    if directory.is_symlink() or file.is_symlink():
        raise ValueError("Refusing linked catalogue files")
    try:
        before = file.stat()
    except FileNotFoundError:
        return None
    if not stat.S_ISREG(before.st_mode) or not before.st_size:
        raise ValueError("Expected a nonempty regular file")
    h = hashlib.sha256()
    with file.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
    after = file.stat()
    if any(getattr(before, field) != getattr(after, field)
           for field in ("st_dev", "st_ino", "st_size", "st_mtime_ns", "st_ctime_ns")):
        raise ValueError("File changed during review")
    return h.hexdigest()


def audit(catalogue, feed, root=None):
    if root is not None and (not root.is_dir() or root.is_symlink()):
        raise ValueError("Choose a local directory of retained copies")
    apps, empty, versions, selected = set(), [], {}, set()
    for app in catalogue["apps"]:
        pkg = app["package"]
        if not PACKAGE.fullmatch(pkg) or pkg in apps or not isinstance(app["versions"], list):
            raise ValueError("Invalid or duplicate package")
        apps.add(pkg)
        if not app["versions"]:
            empty.append(pkg)
        for row in app["versions"]:
            key = identity(pkg, row["version"])
            if key in versions:
                raise ValueError("Duplicate version")
            versions[key] = row

    if not versions:
        raise ValueError("No catalogue versions")
    for item in feed["items"]:
        key = identity(item["package"], item["version"])
        if item.get("kind") != "system_app" or key in selected or key not in versions:
            raise ValueError("Unknown or duplicate feed identity")
        if any(item.get(field) != versions[key].get(field) for field in FEED_FIELDS):
            raise ValueError("Feed metadata disagrees with catalogue")
        selected.add(key)
        url = BASE + "version.html?" + urlencode({"package": key[0], "version": key[1]})
        if item.get("page_url") != url or item.get("download_url") != reviewed_url(key[0], versions[key]):
            raise ValueError("Feed link disagrees with catalogue")

    eligible = matched = pending = 0
    missing = []
    for (pkg, version), row in versions.items():
        if row.get("own_download_url") != own_path(pkg, version):
            raise ValueError("Mismatched planned path")
        if row.get("download_status") == "pending_own_server" and row.get("download_url") is None:
            pending += 1
            continue
        if not reviewed_url(pkg, row):
            raise ValueError("Incomplete or inconsistent download metadata")
        eligible += 1
        if root is None:
            continue
        digest = local_digest(root, pkg, version)
        if digest is None:
            missing.append([pkg, version])
        elif digest != row["sha256"].lower():
            raise ValueError("File SHA-256 disagrees with catalogue")
        else:
            matched += 1

    return dict(apps=len(apps), without_versions=sorted(empty), versions=len(versions),
                feed_rows=len(selected), feed_apps=len({pkg for pkg, _ in selected}),
                pending=pending, eligible_metadata=eligible, local_files_checked=root is not None,
                exact_local_matches=matched if root is not None else None,
                missing_local_files=missing if root is not None else None,
                scope="Metadata and optional file hashes only. Origin, rights, signer and hosting unverified.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--files", type=Path)
    args = parser.parse_args()
    try:
        result = audit(json.loads(DATA.read_bytes()), json.loads(FEED_OUT.read_bytes()), args.files)
    except (OSError, ValueError, TypeError, KeyError, AttributeError):
        parser.error("Cannot reconcile catalogue, feed or local files. Keep downloads pending.")
    print(json.dumps(result, indent=2))
    if result["missing_local_files"]:
        raise SystemExit("Missing local copies for rows marked verified.")
