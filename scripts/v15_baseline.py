"""Read XyperOTA package metadata from one authorized Android phone. No installs or network uploads."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

PACKAGES = {"FULL": "com.aadil.turboenhancer.full", "PLAY": "com.aadil.turboenhancer"}
PUBLIC_TEST = "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f"


def run(*args):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, errors="replace")
    if result.returncode:
        raise SystemExit(f"{Path(args[0]).name} failed. Check the SDK, Java and USB authorization. No installation attempted.")
    return result.stdout.strip()


def tools():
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
        versions = sorted((sdk / "build-tools").glob("*"), reverse=True)
        for bt in versions:
            aapt = bt / ("aapt" + exe)
            signer = bt / "lib/apksigner.jar"
            if adb.is_file() and aapt.is_file() and signer.is_file() and re.fullmatch(r'\d+\.\d+\.\d+', bt.name):
                return adb, aapt, java, signer
    raise SystemExit("Set ANDROID_HOME to the SDK with Platform Tools and Build Tools 35.0.0.")


def inspect(apk, package, sdk):
    _, aapt, java, signer = sdk
    row = run(aapt, "dump", "badging", apk)
    info = re.search(r"^package: name='([^']+)' versionCode='(\d+)'", row, re.M)
    if not info or info[1] != package:
        raise SystemExit(f"Could not verify the expected package {package}.")
    report = run(java, "-jar", signer, "verify", "--print-certs", apk)
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})$", report, re.M)
    if len(digests) != 1:
        raise SystemExit("Expected one current signer. Stop for a manual review.")
    return int(info[2]), digests[0].lower()


def baseline(sdk):
    adb = sdk[0]
    if run(adb, "get-state") != "device":
        raise SystemExit("Connect just one authorized device.")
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", type=Path, help="Folder containing both signed test APKs")
    args = parser.parse_args()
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
