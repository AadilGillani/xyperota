"""Build a small display-only APK lookup from the two pinned offline tables."""
import argparse
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "app/src/main/java/com/aadil/novaupdater/core/RecordedApks.kt"
PINS = {
    "archived_apks.json": "415bb30385bee529574c4e7c796e63e3b9a4c5ded79133b928900107a5abe5ea",
    "v15_downloads.json": "0ff8cdda41cbac895064f65ded5da2e91799d8db6d4f74a19b11aee4f3832df8",
}
PACKAGES = {"Full": "com.aadil.turboenhancer.full", "Play": "com.aadil.turboenhancer"}


def require(ok):
    if not ok:
        raise ValueError("Unexpected evidence. Check the reviewed download tables.")


def read(name):
    data = (ROOT / "scripts" / name).read_bytes()
    require(hashlib.sha256(data).hexdigest() == PINS[name])
    return json.loads(data)


def render():
    archive = read("archived_apks.json")["files"]
    actions = read("v15_downloads.json")
    rows = []
    for digest in sorted(archive.keys() | actions.keys()):
        require(re.fullmatch("[a-f0-9]{64}", digest))
        listing = archive.get(digest)
        action = actions.get(digest)
        if action and action["edition"] == "ZIP":
            require(not listing)
            continue
        size = (action or listing)["bytes"]
        require(type(size) is int and size > 0)
        copies = 0
        extra = ""
        if listing:
            copies = len(listing["assets"])
            require(copies > 0 and listing["bytes"] == size)
            kind = {"test": "ARCHIVED_TEST", "sandbox": "ARCHIVED_SANDBOX",
                    "unsigned": "ARCHIVED_UNSIGNED"}[listing["kind"]]
        if action:
            package = PACKAGES[action["edition"]]
            code, version = action["code"], action["version"]
            runs = [src["run"] for src in action["sources"]]
            require(type(code) is int and code > 0 and re.fullmatch("[a-zA-Z0-9.-]+", version))
            require(runs and all(type(r) is int and r > 0 for r in runs))
            sandbox = "sandbox_package" in action
            require(not listing or listing["kind"] == ("sandbox" if sandbox else "test"))
            kind = {"APK manifest": "MANIFEST", "upload log": "UPLOAD_ONLY"}[action["evidence"]]
            if sandbox:
                package += ".debug"
                require(action["sandbox_package"] == package and kind == "MANIFEST")
                kind = "SANDBOX"
            ids = ", ".join(map(str, runs))
            extra = f', "{package}", {code}L, "{version}", "{ids}"'
        rows.append(f'    "{digest}" to Record(Evidence.{kind}, {size}L, {copies}{extra}),')
    return """// Generated offline by qa/render_test_index.py. Do not edit by hand.
package com.aadil.novaupdater.core

import com.aadil.novaupdater.core.TestApkIndex.Evidence
import com.aadil.novaupdater.core.TestApkIndex.Record

internal val recordedApks = mapOf(
""" + "\n".join(rows) + "\n)\n"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    rendered = render().encode()
    if args.check:
        if OUTPUT.read_bytes() != rendered:
            raise SystemExit("APK lookup differs from the reviewed tables.")
    else:
        OUTPUT.write_bytes(rendered)
