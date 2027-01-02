"""Identify known XyperOTA test downloads without SDK tools, network, signing or installs."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import re

from v15_baseline import PUBLIC_TEST, file_digest, file_stamp


CATALOG = Path(__file__).with_name("v15_downloads.json")


def identify(digest, size=None):
    if not re.fullmatch(r"[0-9a-fA-F]{64}", digest):
        raise ValueError("Expected the complete 64-character file SHA-256.")
    record = json.loads(CATALOG.read_text(encoding="utf-8")).get(digest.lower())
    if record is not None and size is not None and record["bytes"] != size:
        raise ValueError("File size disagrees with the matched record.")
    return record


ARCHIVE = CATALOG.with_name("archived_apks.json")
# Keep this snapshot and the corresponding tests together on refresh.
ARCHIVE_SHA256 = "415bb30385bee529574c4e7c796e63e3b9a4c5ded79133b928900107a5abe5ea"


def archive_match(digest, size=None):
    # Preserve compatibility with the original three-file offline kit.
    try:
        data = ARCHIVE.read_bytes()
    except FileNotFoundError:
        return None
    if sha256(data).hexdigest() != ARCHIVE_SHA256:
        raise ValueError("Archive snapshot changed. Restore the reviewed copy.")
    index = json.loads(data)
    row = index["files"].get(digest.lower())
    if row is not None and size is not None and row["bytes"] != size:
        raise ValueError("File size disagrees with the archived digest.")
    return row


def describe_archive(row):
    assets = row["assets"]
    print(f"GitHub release metadata · 2027-01-02 · {row['bytes']:,} bytes")
    if row["kind"] == "unsigned":
        print("STOP. Listed as unsigned QA. Do not install.")
    elif row["kind"] == "sandbox":
        print("Debug sandbox. This cannot update the original app.")
    else:
        print("Test APK. Keep the installed app until the signer and version are checked.")
    if len(assets) > 1:
        print(f"{len(assets)} matching assets. The hash cannot distinguish their download sources.")
    for asset in assets:
        print(f"{asset['tag']} / asset {asset['id']} / {asset['name']}")
    print("Labels come from release metadata. No signature verification or installation performed.")


def read_file(path):
    before = file_stamp(path)
    digest = file_digest(path)
    size = path.stat().st_size
    if file_stamp(path) != before:
        raise ValueError("Download changed. Wait for it to finish and repeat.")
    return digest, size


def identify_file(path):
    digest, size = read_file(path)
    return digest, identify(digest, size)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("download", type=Path, nargs="?")
    source.add_argument("--sha256", help="Exact file digest, without a filename or prefix")
    args = parser.parse_args()
    try:
        if args.download is not None:
            digest, size = read_file(args.download)
        else:
            digest = args.sha256.strip().lower()
            size = None
        row = identify(digest, size)
        archived = archive_match(digest, size)
    except OSError:
        raise SystemExit("Could not read the file or reference list.") from None
    except ValueError as exc:
        raise SystemExit(str(exc)) from None
    print(f"File SHA-256 {digest}")
    if archived is not None:
        describe_archive(archived)
        if row is None:
            return
        print("Earlier Actions reference for the same bytes")
    if row is None:
        raise SystemExit("Unknown download. Keep the installed app.")
    print(f"{row['label']} / {row['edition']} / {row['bytes']:,} bytes")
    if row["edition"] == "ZIP":
        print("Archive only. Compare the extracted APK separately.")
    else:
        print(f"Version {row['version']} / code {row['code']}")
        if row["evidence"] == "upload log":
            print("Upload digest only. Version from source, APK manifest unverified.")
        else:
            print("Version from the reference APK manifest.")
        if "sandbox_package" in row:
            print(f"Separate debug sandbox ({row['sandbox_package']}).")
            print("This file cannot update the original app. Do not use its code or signer as a release baseline.")
        if row.get("debuggable") and row.get("certificate_sha256") == PUBLIC_TEST:
            print("Debug APK with the public test certificate. Keep the installed copy.")
            print("This is not a release or evidence of a signer match on your phone.")
    for item in row["sources"]:
        print(f"Run {item['run']} / commit {item['commit']} / artifact {item['artifact']}")
    print("File identity only. Installed version, signer and upgrade compatibility remain unknown.")


if __name__ == "__main__":
    main()
