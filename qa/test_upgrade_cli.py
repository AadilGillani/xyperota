"""Offline POSIX end-to-end checks for the read-only XyperOTA upgrade CLI.

Run python3 -B qa/test_upgrade_cli.py. Only the program under test is real.
The temporary SDK, device, APK contents and certificate reports are synthetic.
"""
from hashlib import sha256
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

HELPER = Path(__file__).resolve().parents[1] / "scripts/v15_baseline.py"
FULL = "com.aadil.turboenhancer.full"
PLAY = "com.aadil.turboenhancer"
PUBLIC_TEST = "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f"


def tool():
    """Accept only the expected read operations. No real device, JDK or SDK."""
    name = Path(sys.argv[0]).name
    args = sys.argv[1:]
    case = os.environ["FIXTURE_CASE"]
    with open("calls", "a") as log:
        print(name, *args, file=log)
    if name == "adb":
        if args == ["devices", "-l"]:
            print("List of devices attached\r")
            serial = "replacement" if case == "swapped" and Path("copied").exists() else "demo-only"
            print(f"{serial}        device product:demo model:demo transport_id:7\r\n")
            if case == "two":
                print("second device transport_id:8")
            return
        if args[:2] != ["-t", "7"]:
            raise SystemExit("Unpinned command")
        cmd = args[2:]
        if cmd == ["get-state"]:
            print("device")
        elif cmd == ["shell", "getprop", "ro.build.version.sdk"]:
            print("32")
        elif cmd == ["shell", "am", "get-current-user"]:
            print("10")
        elif cmd == ["shell", "pm", "list", "packages", "--user", "10", PLAY]:
            print("package:" + FULL)
            if case != "full-only":
                print("package:" + PLAY)
        elif cmd[:-1] == ["shell", "pm", "path", "--user", "10"] and cmd[-1] in (FULL, PLAY):
            folder = "full" if cmd[-1] == FULL else "play"
            print(f"package:/data/app/{folder}/base.apk")
            print(f"package:/data/app/{folder}/split_config.apk")
        elif len(cmd) == 3 and cmd[0] == "pull" and cmd[1] in ("/data/app/full/base.apk", "/data/app/play/base.apk"):
            edition = Path(cmd[1]).parent.name
            Path(cmd[2]).write_text(edition + " 17")
            Path("copied").touch()
        else:
            raise SystemExit("Unexpected device request")
        return
    if name == "aapt" and args[0] == "dump":
        edition, code = Path(args[2]).read_text().split()
        package, suffix = (FULL, "") if edition == "full" else (PLAY, "-play")
        if args[1] == "badging":
            print(f"package: name='{package}' versionCode='{code}' versionName='1.5.0-test.3{suffix}'")
        elif args[1] == "xmltree" and args[3:] == ["AndroidManifest.xml"]:
            print(f"E: manifest\n  A: android:versionCode(0x0101021b)=(type 0x10){int(code):#x}\n  E: application")
        else:
            raise SystemExit("Unexpected manifest command")
        return
    if name == "java" and args[0] == "-jar" and args[2:4] == ["verify", "--print-certs"]:
        if args[4:-1] not in ([], ["--min-sdk-version", "32", "--max-sdk-version", "32"]):
            raise SystemExit("Unexpected verification arguments")
        edition, code = Path(args[-1]).read_text().split()
        cert = PUBLIC_TEST if case == "public" else "ab" * 32
        if case == "rotation" and args[4:-1] and code == "18" and edition == "play":
            cert = "bc" * 32
        print("Signer #1 certificate SHA-256 digest: " + cert)
        return
    raise SystemExit("Unexpected program")


@unittest.skipUnless(os.name == "posix", "POSIX test executables")
class UpgradeProcess(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory(prefix="upgrade cli ")
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        sdk = self.root / "SDK with spaces"
        bt = sdk / "build-tools/35.0.0"
        (bt / "lib").mkdir(parents=True)
        (bt / "lib/apksigner.jar").touch()
        for target in (bt / "aapt", sdk / "platform-tools/adb", self.root / "bin/java"):
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(f"#!{sys.executable} -B\n" + Path(__file__).read_text())
            target.chmod(0o700)
        self.env = dict(HOME=str(self.root), PATH=str(self.root / "bin"), ANDROID_HOME=str(sdk),
                        TMPDIR=str(self.root), PYTHONDONTWRITEBYTECODE="1")
        self.files = [self.root / f"app-{e}-release-test.apk" for e in ("full", "play")]
        for file, edition in zip(self.files, ("full", "play")):
            file.write_text(edition + " 18")

    def compare(self, case, *args, stop=None):
        proc = subprocess.run([sys.executable, "-I", "-B", HELPER, *args], cwd=self.root,
                              env=dict(self.env, FIXTURE_CASE=case), text=True, capture_output=True, timeout=45)
        self.assertNotIn("demo-only", proc.stdout + proc.stderr)
        self.assertNotIn("Traceback", proc.stderr)
        if stop:
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn(stop, proc.stderr)
            for value in ("XY_", "Baseline match", "Both files verified", "fingerprints match"):
                self.assertNotIn(value, proc.stdout)
        else:
            self.assertEqual(proc.returncode, 0, proc.stderr)
        calls = (self.root / "calls").read_text().splitlines()
        self.assertFalse(any(p.name.startswith("tmp") for p in self.root.iterdir()))
        return proc.stdout, calls

    def pair(self, case, stop=None):
        hashes = [sha256(p.read_bytes()).hexdigest() for p in self.files]
        return self.compare(case, "--check", self.root, "--expect-sha256", *hashes, stop=stop)

    def test_full_play_and_split_paths(self):
        output, calls = self.pair("ok")
        self.assertIn("Both files verified", output)
        self.assertEqual(2, sum(line.startswith("adb -t 7 pull ") for line in calls))
        self.assertFalse(any("split_config.apk" in line for line in calls))

    def test_two_devices_stop_before_a_pull(self):
        _, calls = self.pair("two", "exactly one")
        self.assertEqual(["adb devices -l"], calls)

    def test_changed_phone_with_reused_transport_stops(self):
        _, calls = self.pair("swapped", "connection changed")
        self.assertEqual(1, sum(line.startswith("adb -t 7 pull ") for line in calls))

    def test_api_specific_change_on_second_apk(self):
        self.pair("rotation", "key rotation")

    def test_same_version_does_not_qualify(self):
        self.files[0].write_text("full 17")
        self.pair("ok", "wrong package, version or signer")

    def test_public_build_blocks_baseline(self):
        self.compare("public", stop="public test key")

    def test_one_edition_only(self):
        output, _ = self.compare("full-only")
        self.assertEqual(["XY_FULL_BASELINE=17:" + "ab" * 32, "XY_PLAY_BASELINE=absent"],
                         output.splitlines())

    def test_file_only_has_no_adb_calls(self):
        old = self.root / "reference (1).apk"
        old.write_text("full 17")
        output, calls = self.compare("two", "--diagnose", self.files[0], "--against", old)
        self.assertIn("Phone state unknown", output)
        self.assertFalse(any(line.startswith("adb ") for line in calls))


if __name__ == "__main__":
    if Path(sys.argv[0]).name in ("adb", "aapt", "java"):
        tool()
    else:
        unittest.main()
