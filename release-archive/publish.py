"""One immutable, digest-verified APK prerelease for each selected Actions run."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess as sp
import tempfile
import time
from zipfile import ZipFile

REPO = "AadilGillani/xyperota"
API = f"repos/{REPO}"
WEB = f"https://github.com/{REPO}"


def require(ok, why):
    if not ok:
        raise ValueError(why)


def digest(path):
    with path.open("rb") as handle:
        return hashlib.file_digest(handle, "sha256").hexdigest()


def api(path, *args):
    return json.loads(sp.check_output(["gh", "api", API + "/" + path, *args]))


def add_apk(directory, name, stream):
    name = Path(name).name
    require(re.fullmatch(r"[A-Za-z0-9_.+-]+\.apk", name) and not name.startswith(("-", ".")), name)
    dest = directory / name
    with dest.open("xb") as output:
        shutil.copyfileobj(stream, output)
    return dest


def download(row, directory):
    run, sha, artifact, expected, size, name = row
    raw = directory / "input"
    with raw.open("wb") as handle:
        sp.run(["gh", "api", f"{API}/actions/artifacts/{artifact}/zip"], stdout=handle, check=True)
    require(raw.stat().st_size == int(size) and digest(raw) == expected, f"Artifact {artifact} digest")
    with ZipFile(raw) as z:
        if "AndroidManifest.xml" in z.namelist() and name.endswith(".apk"):
            with raw.open("rb") as stream:
                result = [add_apk(directory, name, stream)]
        else:
            entries = [i for i in z.infolist() if i.filename.lower().endswith(".apk")]
            require(0 < len(entries) <= 8 and sum(i.file_size for i in entries) < 500_000_000, artifact)
            result = []
            for item in entries:
                with z.open(item) as stream:
                    result.append(add_apk(directory, item.filename, stream))
    raw.unlink()
    return result


def release(rows, directory, existing):
    run, sha, _, _, _, label = rows[0]
    tag = "ci-" + run
    # Actions can tag its own checkpoint. APK provenance always comes from the pinned run.
    checkpoint = os.environ["GITHUB_SHA"]
    require(all(r[:2] == [run, sha] for r in rows), "Mixed source revisions")
    uns = "UNSIGNED" in label
    alpha = re.search(r"2\.0\.0-alpha\.\d+", label)
    kind = "Unsigned QA only, cannot install" if uns else ("Debug sandbox" if alpha else "Legacy debug")
    product = label.split("-")[0] if label.startswith(("TurboEnhancer", "NovaUpdater")) else "XyperOTA"
    source = f"[Run {run}]({WEB}/actions/runs/{run}) · [Source {sha[:9]}]({WEB}/tree/{sha})"
    title = f"{product} {alpha[0] + ' ' if alpha else ''}· {kind} · {run}"
    previous = existing.get(tag)
    if previous:
        require(previous["prerelease"] and previous["target_commitish"] and
                previous["name"] == title and source in previous["body"], f"Existing tag conflict {tag}")
        if not previous["draft"]:
            require(any(a["name"].endswith(".apk") for a in previous["assets"]), tag)
            print("Already published", tag)
            return
    print("Preparing", tag, label, flush=True)
    apks = sorted(p for row in rows for p in download(row, directory))
    for path in apks:
        with ZipFile(path) as z:
            require({"AndroidManifest.xml", "classes.dex"} <= set(z.namelist()), path)
        tool = os.environ["ANDROID_HOME"] + "/build-tools/35.0.0/apksigner"
        check = sp.run([tool, "verify", "--print-certs", str(path)], capture_output=True, text=True)
        require((check.returncode != 0) == uns and ("UNSIGNED" in path.name) == uns, f"Signature mismatch {path.name}")
        if alpha and not uns:
            require("18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f" in check.stdout,
                    "Unexpected debug certificate")
    sums = directory / "SHA256SUMS.txt"
    hashes = {p.name: digest(p) for p in apks}
    sums.write_text("".join(f"{value}  {name}\n" for name, value in hashes.items()))
    hashes[sums.name] = digest(sums)
    if uns:
        info = "**Unsigned QA archive. Android cannot install these APKs.** For testing choose a Debug sandbox release."
    elif alpha:
        info = ("**Public test build.** Choose Full for the complete toolkit or Play for the restricted edition. "
                "These debug packages install separately from the production app. "
                "They use a public test key. Use a test profile and avoid sensitive data.")
    else:
        info = ("**Historical debug build for testing.** May share an app ID with older installs and use a different "
                "signing key. Use a separate test profile. Keep your existing installation and data.")
    body = info + "\n\n" + source + "\n\nOriginal Actions files. Verify with SHA256SUMS.txt.\n\n"
    body += ("[Original source ZIP](" + WEB + "/archive/" + sha + ".zip). "
             "GitHub’s automatic source archives below contain the publishing checkpoint.\n\n")
    if not uns:
        body += "\n".join(f"* [{p.name}]({WEB}/releases/download/{tag}/{p.name})" for p in apks)
    if not previous:
        previous = api("releases", "-f", "tag_name=" + tag, "-f", "target_commitish=" + checkpoint, "-f",
                       "name=" + title, "-f", "body=" + body, "-F", "draft=true", "-F",
                       "prerelease=true", "-f", "make_latest=false")
    endpoint = "releases/" + str(previous["id"])
    uploaded = {a["name"] for a in previous["assets"]}
    missing = [str(p) for p in apks + [sums] if p.name not in uploaded]
    if missing:
        sp.run(["gh", "release", "upload", tag, "-R", REPO, *missing], check=True)
    draft = api(endpoint)
    require(draft["draft"] and draft["prerelease"] and draft["target_commitish"] == previous["target_commitish"] and source in draft["body"], "Draft changed")
    require({a["name"]: a["digest"] for a in draft["assets"] if a["state"] == "uploaded"} ==
            {key: "sha256:" + value for key, value in hashes.items()}, "Asset verification failed")
    for wait in (0, 60, 120, 180):
        if wait:
            time.sleep(wait)
            public = api(endpoint)
            if not public["draft"]:
                break
            require(public["tag_name"] == tag and public["body"] == draft["body"] and
                    [(a["name"], a["digest"]) for a in public["assets"]] ==
                    [(a["name"], a["digest"]) for a in draft["assets"]], "Draft changed")
        try:
            public = api(endpoint, "-X", "PATCH", "-F", "draft=false", "-F", "prerelease=true",
                         "-f", "make_latest=false", "-f", "target_commitish=" + checkpoint)
            break
        except (sp.CalledProcessError, json.JSONDecodeError):
            print("Publication response missing. Rechecking the exact draft.", flush=True)
    else:
        public = api(endpoint)
    require(not public["draft"] and public["prerelease"], "Publishing failed")
    print("Published", public["html_url"], len(apks), flush=True)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as out:
        print(f"* [{title}]({public['html_url']}) ({len(apks)} APKs)", file=out)
    time.sleep(1)


if __name__ == "__main__":
    require(os.environ["GITHUB_REPOSITORY"] == REPO, "Wrong repository")
    runs = {}
    for line in Path(__file__).with_name("inputs.txt").read_text().splitlines():
        row = line.split()
        require(len(row) == 6 and row[0].isdigit() and row[2].isdigit() and re.fullmatch("[0-9a-f]{40}", row[1]), "Invalid input")
        runs.setdefault(int(row[0]), []).append(row)
    releases = {}
    for page in range(1, 11):
        current = api(f"releases?per_page=100&page={page}")
        releases.update({r["tag_name"]: r for r in current})
        if len(current) < 100:
            break
    for run in sorted(runs):
        with tempfile.TemporaryDirectory() as temp:
            for attempt in range(3):
                try:
                    release(runs[run], Path(temp), releases)
                    break
                except (sp.CalledProcessError, json.JSONDecodeError):
                    if attempt == 2:
                        raise
                    time.sleep(60)
                    tag = "ci-" + str(run)
                    current = api("releases?per_page=100")
                    releases.update({r["tag_name"]: r for r in current})
                    if tag not in releases:
                        # A creation response may be missing. Abort rather than duplicate it.
                        raise
                    for item in Path(temp).iterdir():
                        item.unlink()
