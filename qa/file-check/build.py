"""Generate the standalone diagnostic from this checkout without network or APK access.

Run python3 -B qa/file-check/build.py from the repository root. Open the resulting
XyperOTA-Offline-Check.html locally. This helper has no install or signing functions.
"""
import base64
import hashlib
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "qa"))
sys.path.insert(0, str(ROOT / "scripts"))
from render_test_index import read, render
from v15_baseline import PUBLIC_TEST


def records():
    # Validate both pins, download labels, sizes and source fields with the Android generator.
    render()
    archive = read("archived_apks.json")["files"]
    actions = read("v15_downloads.json")
    index = {
        key: dict(size=row["bytes"], kind=row["kind"], copies=len(row["assets"]))
        for key, row in archive.items()
    }
    for key, item in actions.items():
        row = index.setdefault(key, dict(size=item["bytes"], kind="test"))
        if item["edition"] == "ZIP":
            row["kind"] = "zip"
        if "sandbox_package" in item:
            row["kind"] = "sandbox"
            row["sandbox"] = item["sandbox_package"]
        row.update(label=item["label"], edition=item["edition"], version=item.get("version"),
                   code=item.get("code"), evidence=item["evidence"], runs=[s["run"] for s in item["sources"]])
        if item.get("certificate_sha256") == PUBLIC_TEST:
            row["publicTest"] = True
    if (len(index) != 112 or len(actions) != 19 or sum(row.get("copies", 0) for row in index.values()) != 175
            or sum(row["kind"] == "zip" for row in index.values()) != 3
            or any(not 0 < row["size"] <= 100 * 1024 * 1024 for row in index.values())):
        raise ValueError("Review the snapshot, size limit and displayed totals")
    return index


def build():
    payload = json.dumps(records(), ensure_ascii=True, separators=(",", ":")).replace("<", r"\u003c")
    script = (HERE / "checker.js").read_text(encoding="utf-8")
    script = script.replace("__INDEX__", payload).replace("__PUBLIC_TEST__", PUBLIC_TEST)
    if "</script" in script.lower():
        raise ValueError("Unexpected script terminator")
    allowed = base64.b64encode(hashlib.sha256(script.encode()).digest()).decode()
    template = (HERE / "index.html.in").read_text(encoding="utf-8")
    return template.replace("__SRI__", allowed).replace("__SCRIPT__", script)


if __name__ == "__main__":
    path = Path("XyperOTA-Offline-Check.html")
    data = build().encode()
    with path.open("xb") as output:
        output.write(data)
    print(path.name, hashlib.sha256(path.read_bytes()).hexdigest())
