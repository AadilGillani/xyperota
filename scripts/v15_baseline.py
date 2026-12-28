"""Compare XyperOTA APKs locally or read one authorized phone. No installs or uploads."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from typing import NamedTuple, Optional

PACKAGES = {"FULL": "com.aadil.turboenhancer.full", "PLAY": "com.aadil.turboenhancer"}
PUBLIC_TEST = "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f"


class Sdk(NamedTuple):
    adb: Path
    aapt: Path
    java: str
    signer: Path
    phone_api: Optional[int] = None


def run(*args):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, errors="replace")
    if result.returncode:
        raise SystemExit(f"{Path(args[0]).name} failed. Check the SDK, Java and USB authorization. No installation attempted.")
    return result.stdout.strip()


def phone_api(adb):
    if run(adb, "get-state") != "device":
        raise SystemExit("Connect just one authorized device.")
    level = run(adb, "shell", "getprop", "ro.build.version.sdk")
    if not re.fullmatch(r"[1-9][0-9]{1,2}", level) or int(level) < 28:
        raise SystemExit("STOP. Cannot confirm a supported Android API level (28 or newer).")
    return int(level)


def tools(require_adb=True):
    exe = ".exe" if os.name == "nt" else ""
    home = Path.home()
    roots = [os.getenv("ANDROID_HOME"), os.getenv("ANDROID_SDK_ROOT"),
             home / "AppData/Local/Android/Sdk", home / "Library/Android/sdk", home / "Android/Sdk"]
    java = shutil.which("java")
    if not java and os.getenv("JAVA_HOME"):
        java = Path(os.environ["JAVA_HOME"]) / "bin" / ("java" + exe)
    if not java or not Path(java).is_file():
        raise SystemExit("Java 17 is required. Set JAVA_HOME or add Java to PATH.")
    for root in filter(None, roots):
        sdk = Path(root)
        adb = sdk / "platform-tools" / ("adb" + exe)
        versions = (p for p in (sdk / "build-tools").glob("*") if re.fullmatch(r'\d+\.\d+\.\d+', p.name))
        for bt in sorted(versions, key=lambda p: tuple(map(int, p.name.split("."))), reverse=True):
            aapt = bt / ("aapt" + exe)
            signer = bt / "lib/apksigner.jar"
            if (not require_adb or adb.is_file()) and aapt.is_file() and signer.is_file():
                return Sdk(adb, aapt, java, signer, phone_api(adb) if require_adb else None)
    if not require_adb:
        raise SystemExit("Set ANDROID_HOME to the SDK with Build Tools 35.0.0.")
    raise SystemExit("Set ANDROID_HOME to the SDK with Platform Tools and Build Tools 35.0.0.")


def certificate(apk, sdk, api=None):
    options = [] if api is None else ["--min-sdk-version", api, "--max-sdk-version", api]
    report = run(sdk.java, "-jar", sdk.signer, "verify", "--print-certs", *options, apk)
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$", report, re.M)
    if len(digests) != 1:
        raise SystemExit("Expected one signer. Stop for a manual review.")
    return digests[0].lower()


def identity(apk, sdk):
    """Read the actual application ID and version code, regardless of file name."""
    if not apk.is_file():
        raise SystemExit("STOP. Expected a local APK file.")
    try:
        apk = apk.resolve()
        row = run(sdk.aapt, "dump", "badging", apk)
        default = certificate(apk, sdk)
        # An APK with key rotation can use different keys on different Android releases.
        device = certificate(apk, sdk, sdk.phone_api) if sdk.phone_api is not None else default
    except (OSError, SystemExit):
        raise SystemExit("STOP. Could not read and verify the APK with one signer. Check the file and Build Tools.") from None
    if default != device:
        raise SystemExit("STOP. Signing evidence varies by Android API level. Review key rotation before proceeding.")
    info = re.match(r"package: name='([^']+)' versionCode='([0-9]+)'", row)
    if not info or info[1] not in PACKAGES.values():
        raise SystemExit("STOP. Expected a Full or Play XyperOTA APK.")
    if " split='" in row.splitlines()[0]:
        raise SystemExit("STOP. A split APK cannot be checked on its own.")
    return info[1], int(info[2]), default


def inspect(apk, package, sdk):
    actual, code, signer = identity(apk, sdk)
    if actual != package:
        raise SystemExit(f"Could not verify the expected package {package}.")
    return code, signer


def baseline(sdk):
    if sdk.phone_api is None:
        raise SystemExit("STOP. A phone baseline requires an authorized device.")
    adb = sdk.adb
    user = run(adb, "shell", "am", "get-current-user")
    if not user.isdecimal():
        raise SystemExit("Cannot determine the active Android profile.")
    packages = run(adb, "shell", "pm", "list", "packages", "--user", user, "com.aadil.turboenhancer").splitlines()
    if any(not line.startswith("package:") for line in packages):
        raise SystemExit("Cannot check installed applications in this profile.")
    result = {}
    with tempfile.TemporaryDirectory() as temp:
        for edition, package in PACKAGES.items():
            if "package:" + package not in packages:
                continue
            paths = run(adb, "shell", "pm", "path", "--user", user, package).splitlines()
            base = [s[8:] for s in paths if s.startswith("package:/") and s.endswith("/base.apk")]
            if len(base) != 1:
                raise SystemExit("Cannot identify one installed base APK. Stop here.")
            apk = Path(temp) / (edition + ".apk")
            run(adb, "pull", base[0], apk)
            result[edition] = inspect(apk, package, sdk)
    if not result:
        raise SystemExit("Neither edition found. Check the active phone profile.")
    return result


def diagnose(candidate, reference, sdk):
    """Explain a single download without authorizing an install or entering the signing flow."""
    package, code, signer = identity(candidate, sdk)
    edition = next(key for key, name in PACKAGES.items() if package == name)
    digest = hashlib.sha256()
    with candidate.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    print(f"Candidate {edition} ({package}) versionCode={code}")
    print(f"APK SHA-256={digest.hexdigest()}")
    print(f"Certificate SHA-256={signer}")
    if reference is not None:
        print("Comparing local files only. Phone state unknown.")
        old_package, old_code, old_signer = identity(reference, sdk)
        if package != old_package:
            raise SystemExit("STOP. Different editions. One cannot update the other.")
    else:
        installed = baseline(sdk)
        if edition not in installed:
            raise SystemExit(f"STOP. {edition} is absent from the active profile. No in-place comparison.")
        old_code, old_signer = installed[edition]
    print(f"Reference versionCode={old_code}")
    reasons = []
    if code < old_code:
        reasons.append("Lower version code (downgrade).")
    elif code == old_code:
        reasons.append("Same version code. This is not a newer build.")
    else:
        print("Candidate has a higher version code.")
    if signer != old_signer:
        reasons.append("Certificate fingerprints differ. Any key rotation needs separate review.")
    else:
        print("Reported certificate fingerprints match.")
    if PUBLIC_TEST in (old_signer, signer):
        reasons.append("Public test certificate detected. Do not enter release credentials.")
    if reasons:
        raise SystemExit("STOP. " + " ".join(reasons) + " Keep the installed copy.")
    print("Metadata comparison only. Origin, device compatibility and installation remain unverified.")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", type=Path, help="Folder containing both signed test APKs")
    mode.add_argument("--diagnose", type=Path, metavar="APK", help="Compare one download with the installed edition")
    parser.add_argument("--against", type=Path, metavar="REFERENCE_APK", help="Use a local reference instead of a phone with --diagnose")
    args = parser.parse_args()
    if args.against is not None and args.diagnose is None:
        parser.error("--against requires --diagnose")
    if args.diagnose is not None:
        return diagnose(args.diagnose, args.against, tools(require_adb=args.against is None))
    sdk = tools()
    installed = baseline(sdk)
    for edition in PACKAGES:
        val = "{}:{}".format(*installed[edition]) if edition in installed else "absent"
        print(f"XY_{edition}_BASELINE={val}")
    signers = {cert for _, cert in installed.values()}
    if PUBLIC_TEST in signers:
        raise SystemExit("STOP. Installed public test key. Do not enter a different release key or uninstall.")
    if len(signers) != 1:
        raise SystemExit("STOP. Installed editions use different signers. No shared-key build.")
    if args.check is not None:
        expected = max([17] + [code for code, _ in installed.values()]) + 1
        for edition, package in PACKAGES.items():
            apk = args.check / f"app-{edition.lower()}-release-test.apk"
            if not apk.is_file() or inspect(apk, package, sdk) != (expected, next(iter(signers))):
                raise SystemExit(f"STOP. {edition} missing or wrong package, version or signer.")
        print("Both files verified against the baseline. Update only an installed edition. No install performed.")


if __name__ == "__main__":
    main()
