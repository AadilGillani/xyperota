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


def activity_tree(pkg):
    return f"""    E: activity
      A: android:name="com.aadil.novaupdater.MainActivity"
      A: android:exported=(type 0x12)0x1
      E: intent-filter
        E: action
          A: android:name="android.intent.action.MAIN"
        E: category
          A: android:name="android.intent.category.LAUNCHER"
      E: intent-filter
        E: action
          A: android:name="android.intent.action.VIEW"
        E: category
          A: android:name="android.intent.category.DEFAULT"
        E: category
          A: android:name="android.intent.category.BROWSABLE"
        E: data
          A: android:scheme="{pkg}"
          A: android:host="auth"
"""


def tool():
    """Accept only the expected read operations. No real device, JDK or SDK."""
    name = Path(sys.argv[0]).name
    args = sys.argv[1:]
    case = os.environ["FIXTURE_CASE"]
    api = os.environ["FIXTURE_API"]
    installed = {"full": os.environ["FIXTURE_FULL"], "play": os.environ["FIXTURE_PLAY"]}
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
            print(api)
        elif cmd == ["shell", "am", "get-current-user"]:
            print("10")
        elif cmd == ["shell", "pm", "list", "packages", "--user", "10", PLAY]:
            if installed["full"] != "absent":
                print("package:" + FULL)
            if installed["play"] != "absent":
                print("package:" + PLAY)
        elif cmd[:-1] == ["shell", "pm", "path", "--user", "10"] and cmd[-1] in (FULL, PLAY):
            folder = "full" if cmd[-1] == FULL else "play"
            selected = os.environ.get("FIXTURE_UPDATED")
            parts = ["base"] if selected in ("BOTH", folder.upper()) else ["base", "split_config"]
            if case == "split-duplicate":
                parts.append("split_config")
            if Path("copied").exists():
                if case == "split-added" and folder == "play":
                    parts.append("split_en")
                if case == "split-removed" and folder == "full":
                    parts.remove("split_config")
                if case == "split-replaced" and folder == "play":
                    parts[1] = "split_fr"
                if case == "split-reordered":
                    parts.reverse()
            for part in parts:
                print(f"package:/data/app/{folder}/{part}.apk")
        elif cmd[:3] == ["shell", "toybox", "sha256sum"] and len(cmd) == 4:
            part = Path(cmd[3])
            edition = part.parent.name
            if edition not in installed or part.name not in ("base.apk", "split_config.apk"):
                raise SystemExit("Unexpected APK path")
            data = edition + " " + installed[edition] if part.name == "base.apk" else "split"
            if case == "changed-base" and edition == "full" and part.name == "base.apk" and Path("copied").exists():
                data += " changed"
            if case == "changed-split" and edition == "play" and part.name == "split_config.apk" and Path("pair").exists():
                data += " changed"
            if case == "hash-absent":
                raise SystemExit("Command unavailable")
            print(sha256(data.encode()).hexdigest(), " " + str(part))
        elif len(cmd) == 3 and cmd[0] == "pull" and cmd[1] in ("/data/app/full/base.apk", "/data/app/play/base.apk"):
            edition = Path(cmd[1]).parent.name
            payload = edition + " " + installed[edition]
            if case == "bad-copy" and edition == "play":
                payload += " "
            Path(cmd[2]).write_text(payload)
            Path("copied").touch()
        else:
            raise SystemExit("Unexpected device request")
        return
    if name == "aapt" and args[0] == "dump":
        edition, code = Path(args[2]).read_text().split()
        package, suffix = (FULL, "") if edition == "full" else (PLAY, "-play")
        if case == "sandbox-" + edition + "-" + code:
            package += ".debug"
        if args[1] == "badging":
            print(f"package: name='{package}' versionCode='{code}' versionName='1.5.0-test.3{suffix}'")
        elif args[1] == "xmltree" and args[3:] == ["AndroidManifest.xml"]:
            minimum = 34 if case == "sdk-drift" and edition == "play" and code != installed[edition] else 28
            print(f"E: manifest\n  A: android:versionCode(0x0101021b)=(type 0x10){int(code):#x}")
            # Keep both the file and certificate digests unchanged for these manifest checks.
            if case == "old-base" and code == "17":
                print('  A: android:requiredSplitTypes(0x0101064e)="base__density"')
            if case == "requires-" + edition and code == "18":
                print('  A: android:requiredSplitTypes(0x0101064e)="base__density"')
            if case == "depends-" + edition and code == "18":
                print('  E: uses-split\n    A: android:name="extra"')
            print(f"  E: uses-sdk\n    A: android:minSdkVersion=(type 0x10){minimum:#x}")
            print("    A: android:targetSdkVersion=(type 0x10)0x23")
            if edition == "full":
                for name in ("REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES", "PACKAGE_USAGE_STATS"):
                    print(f'  E: uses-permission\n    A: android:name(0x01010003)="android.permission.{name}"')
                    if case == "capped-" + name and code != installed[edition]:
                        print("    A: android:maxSdkVersion=(type 0x10)0x22")
            elif case == "play-installer" and code != installed[edition]:
                print('  E: uses-permission-sdk-m\n    A: android:name="android.permission.REQUEST_INSTALL_PACKAGES"')
            updating = code != installed[edition]
            if updating and edition == "play" and case == "play-usage":
                print('  E: uses-permission\n    A: android:name="android.permission.PACKAGE_USAGE_STATS"')
            if updating and case == "all-files-" + edition:
                print('  E: uses-permission\n    A: android:name="android.permission.MANAGE_EXTERNAL_STORAGE"')
            authority = PLAY if updating and case == "shared-provider" else package
            owner = FULL if updating and case == "shared-permission" else package
            print(f'  E: permission\n    A: android:name="{owner}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"')
            print("  E: application")
            if case == "test-only" and code == "18":
                print("    A: android:testOnly=(type 0x12)0xffffffff")
            if code != installed[edition] and case == "disabled-" + edition:
                print("    A: android:enabled(0x0101000e)=(type 0x12)0x0")
            if code != installed[edition] and case == "no-code-" + edition:
                print("    A: android:hasCode(0x0101000c)=(type 0x12)0x0")
            print(f'    E: provider\n      A: android:authorities="{authority}.androidx-startup"')
            if edition == "full":
                print(f'    E: provider\n      A: android:authorities="{package}.shizuku"')
            if case == "disabled-component":
                print('    E: receiver\n      A: android:name="demo.Other"\n      A: android:enabled=(type 0x12)0x0')
            entry = activity_tree(package)
            if updating and case == "wrong-callback-" + edition:
                entry = activity_tree(PLAY if edition == "full" else FULL)
            if updating and case == "lost-launcher-" + edition:
                entry = entry.replace("category.LAUNCHER", "category.DEFAULT")
            print(entry, end="")
            candidate = code != installed[edition]
            if (edition == "full" and not (candidate and case == "missing-receiver")) or (
                    edition == "play" and candidate and case == "play-receiver"):
                print('    E: receiver\n      A: android:name="com.aadil.novaupdater.core.InstallResultReceiver"')
                exported = "0xffffffff" if candidate and case == "exported-receiver" else "0x0"
                print(f"      A: android:exported=(type 0x12){exported}")
                if candidate and case == "disabled-receiver":
                    print("      A: android:enabled=(type 0x12)0x0")
        else:
            raise SystemExit("Unexpected manifest command")
        return
    if name == "java" and args[0] == "-jar" and args[2:4] == ["verify", "--print-certs"]:
        if args[4:-1] not in ([], ["--min-sdk-version", api, "--max-sdk-version", api]):
            raise SystemExit("Unexpected verification arguments")
        edition, code = Path(args[-1]).read_text().split()
        cert = PUBLIC_TEST if case == "public" else "ab" * 32
        # Vary only the API-specific report. The bytes and their hashes stay identical.
        role = "installed" if code == installed[edition] else "candidate"
        if role == "candidate" and edition == "play":
            Path("pair").touch()
        if case == f"rotate-{role}-{edition}" and args[4:-1]:
            cert = "bc" * 32
        print("Signer #1 certificate SHA-256 digest: " + cert)
        if case == "partial-report" and role == "installed" and edition == "full" and args[4:-1]:
            print("Signer #2 certificate SHA-256 digest: missing")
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
                        TMPDIR=str(self.root), PYTHONDONTWRITEBYTECODE="1",
                        FIXTURE_API="32", FIXTURE_FULL="17", FIXTURE_PLAY="17")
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

    def staged_pair(self, first, case="ok", stop=None):
        self.env.update(FIXTURE_UPDATED=first)
        self.env["FIXTURE_" + first] = "18"
        cert = "ab" * 32
        hashes = [sha256(p.read_bytes()).hexdigest() for p in self.files]
        return self.compare(case, "--check", self.root, "--before", "17:" + cert, "17:" + cert,
                            "--already-updated", first, "--expect-sha256", *hashes, stop=stop)

    def test_recheck_original_pair_between_updates_in_either_order(self):
        for first, remaining in (("FULL", "PLAY"), ("PLAY", "FULL")):
            with self.subTest(first=first):
                self.env["FIXTURE_" + remaining] = "17"
                out, _ = self.staged_pair(first)
                self.assertIn(f"Only {remaining} remains", out)
                self.assertIn("Both files verified", out)
                self.assertNotIn("XY_", out)

    def test_one_file_pair_stops_on_missing_dependencies_despite_matching_signers_and_hashes(self):
        for case in ("requires-full", "depends-play"):
            with self.subTest(case=case):
                output, _ = self.pair(case, "split")
                self.assertEqual("", output)

    def test_first_and_second_edition_cannot_require_another_apk_during_staging(self):
        for case in ("requires-full", "requires-play"):
            with self.subTest(case=case):
                output, _ = self.staged_pair("FULL", case, "split")
                self.assertEqual("", output)

    def test_confirmation_checks_the_installed_manifest_for_dependencies(self):
        self.env.update(FIXTURE_PLAY="18", FIXTURE_UPDATED="PLAY")
        cert = "ab" * 32
        args = ["--confirm-installed", "PLAY", "--before", "17:" + cert, "17:" + cert,
                "--expect-sha256", *(sha256(f.read_bytes()).hexdigest() for f in self.files)]
        output, _ = self.compare("depends-play", *args, stop="split")
        self.assertEqual("", output)

    def test_changed_pending_split_while_reading_downloads_stops_without_success(self):
        out, _ = self.staged_pair("FULL", "changed-split", "content changed")
        self.assertEqual("", out)

    def test_remaining_file_cannot_switch_signers_on_the_device_api(self):
        out, _ = self.staged_pair("PLAY", "rotate-candidate-full", "key rotation")
        self.assertEqual("", out)

    def test_manual_update_confirmation_uses_the_original_pair_and_installed_bytes(self):
        cert = "ab" * 32
        before = ["--before", "17:" + cert, "17:" + cert]
        hashes = ["--expect-sha256", *(sha256(f.read_bytes()).hexdigest() for f in self.files)]
        for selection in ("FULL", "PLAY", "BOTH"):
            with self.subTest(selection=selection):
                for edition in ("FULL", "PLAY"):
                    self.env["FIXTURE_" + edition] = "18" if selection in (edition, "BOTH") else "17"
                self.env["FIXTURE_UPDATED"] = selection
                text, _ = self.compare("ok", "--confirm-installed", selection, *before, *hashes)
                self.assertIn("expected version code 18", text)
                self.assertIn("whether data survived", text)
                self.assertNotIn(cert, text)
                self.assertNotIn("XY_", text)

    def test_installed_confirmation_stops_on_rotation_or_a_late_content_change(self):
        self.env.update(FIXTURE_FULL="18", FIXTURE_UPDATED="FULL")
        cert = "ab" * 32
        args = ["--confirm-installed", "FULL", "--before", "17:" + cert, "17:" + cert,
                "--expect-sha256", *(sha256(f.read_bytes()).hexdigest() for f in self.files)]
        for case, stop in (("rotate-installed-full", "key rotation"),
                           ("rotate-installed-play", "key rotation"),
                           ("changed-base", "content changed")):
            with self.subTest(case=case):
                # Each simulated session starts before its first pull.
                (self.root / "copied").unlink(missing_ok=True)
                output, _ = self.compare(case, *args, stop=stop)
                self.assertEqual("", output)

    def test_full_play_and_split_paths(self):
        output, calls = self.pair("ok")
        self.assertIn("Both files verified", output)
        self.assertEqual(2, sum(line.startswith("adb -t 7 pull ") for line in calls))
        self.assertFalse(any(" pull " in line and "split_config.apk" in line for line in calls))
        self.assertTrue(any("sha256sum /data/app/play/split_config.apk" in line for line in calls))

    def test_split_added_blocks_setup(self):
        self.compare("split-added", stop="APK paths changed")

    def test_split_removed_blocks_phone_diagnosis(self):
        self.compare("split-removed", "--diagnose", self.files[0], stop="APK paths changed")

    def test_split_replaced_blocks_pair_even_with_correct_hashes(self):
        self.pair("split-replaced", "APK paths changed")

    def test_split_duplicate_blocks_before_copy(self):
        _, calls = self.compare("split-duplicate", stop="Duplicate APK path")
        self.assertFalse(any(" pull " in line for line in calls))

    def test_split_reordering_allows_the_same_files(self):
        output, calls = self.pair("split-reordered")
        self.assertIn("Both files verified", output)
        self.assertEqual(2, sum(" pull " in line for line in calls))
        self.assertFalse(any(" pull " in line and "split_config.apk" in line for line in calls))
        self.assertTrue(any("sha256sum /data/app/play/split_config.apk" in line for line in calls))

    def test_base_changed_at_the_same_path_blocks_setup(self):
        self.compare("changed-base", stop="Installed APK content changed")

    def test_split_changed_during_pair_blocks_even_when_path_is_identical(self):
        self.pair("changed-split", "Installed APK content changed")

    def test_wrong_copy_with_same_metadata_blocks_diagnosis(self):
        self.compare("bad-copy", "--diagnose", self.files[0], stop="Base copy differs")

    def test_unavailable_device_digest_never_falls_back_to_path_only(self):
        _, calls = self.compare("hash-absent", stop="Cannot verify installed APK content")
        self.assertFalse(any(" pull " in line for line in calls))

    def test_two_devices_stop_before_a_pull(self):
        _, calls = self.pair("two", "exactly one")
        self.assertEqual(["adb devices -l"], calls)

    def test_changed_phone_with_reused_transport_stops(self):
        _, calls = self.pair("swapped", "connection changed")
        self.assertEqual(1, sum(line.startswith("adb -t 7 pull ") for line in calls))

    def test_api_specific_change_on_second_apk(self):
        self.pair("rotate-candidate-play", "key rotation")

    def test_wrong_callback_stops_pair_even_with_correct_hashes(self):
        for edition in ("full", "play"):
            self.pair("wrong-callback-" + edition, "entry points")

    def test_missing_launcher_stops_pair_even_with_correct_hashes(self):
        for edition in ("full", "play"):
            self.pair("lost-launcher-" + edition, "entry points")

    def test_expiring_full_permissions_stop_pair_even_with_correct_hashes(self):
        for name in ("REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES", "PACKAGE_USAGE_STATS"):
            with self.subTest(name=name):
                self.pair("capped-" + name, "permission")

    def test_installer_in_play_stops_pair_even_with_correct_hashes(self):
        self.pair("play-installer", "permission")

    def test_excessive_permissions_stop_even_with_correct_hashes(self):
        for case in ("play-usage", "all-files-full", "all-files-play"):
            with self.subTest(case=case):
                self.pair(case, "permission")

    def test_shared_provider_stops_even_when_both_hashes_match(self):
        self.pair("shared-provider", "provider")

    def test_shared_custom_permission_stops_even_when_both_hashes_match(self):
        self.pair("shared-permission", "custom permission")

    def test_receiver_restrictions_apply_even_when_both_hashes_match(self):
        for case in ("missing-receiver", "disabled-receiver", "exported-receiver", "play-receiver"):
            with self.subTest(case=case):
                self.pair(case, "receiver")

    def test_disabled_application_stops_approval_for_either_edition(self):
        for name in ("full", "play"):
            with self.subTest(edition=name):
                self.pair("disabled-" + name, "enabled")

    def test_no_application_code_stops_approval_for_either_edition(self):
        for name in ("full", "play"):
            with self.subTest(edition=name):
                self.pair("no-code-" + name, "hasCode")

    def test_disabled_component_does_not_disable_the_application(self):
        output, _ = self.pair("disabled-component")
        self.assertIn("Both files verified", output)

    def test_changed_play_sdk_stops_even_if_both_file_hashes_match(self):
        self.pair("sdk-drift", "SDK range")

    def test_incomplete_device_signer_stops_before_setup(self):
        self.compare("partial-report", stop="one signer")

    def test_same_version_does_not_qualify(self):
        self.files[0].write_text("full 17")
        self.pair("ok", "wrong package, version or signer")

    def test_public_build_blocks_baseline(self):
        self.compare("public", stop="public test key")

    def test_one_edition_only(self):
        self.env["FIXTURE_PLAY"] = "absent"
        output, _ = self.compare("ok")
        self.assertEqual(["XY_FULL_BASELINE=17:" + "ab" * 32, "XY_PLAY_BASELINE=absent"],
                         output.splitlines())

    def test_api_specific_installed_and_candidate_signers(self):
        # Expected release codes for the floor, Play-only and mixed-version installs.
        scenarios = (("16", "absent", 18), ("absent", "19", 20), ("20", "19", 21))
        for api in ("28", "32", "33", "35"):
            for full, play, code in scenarios:
                self.env.update(FIXTURE_API=api, FIXTURE_FULL=full, FIXTURE_PLAY=play)
                builds = {"full": full, "play": play}
                for file, edition in zip(self.files, builds):
                    file.write_text(f"{edition} {code}")
                with self.subTest(api=api, full=full, play=play, signer="stable"):
                    output, _ = self.compare("ok")
                    self.assertEqual([
                        f"XY_{edition.upper()}_BASELINE=" +
                        (value if value == "absent" else value + ":" + "ab" * 32)
                        for edition, value in builds.items()
                    ], output.splitlines())
                    verified, _ = self.pair("ok")
                    self.assertIn("Both files verified", verified)
                for edition, value in builds.items():
                    if value != "absent":
                        with self.subTest(api=api, full=full, play=play, installed=edition):
                            self.compare(f"rotate-installed-{edition}", stop="key rotation")
                    with self.subTest(api=api, full=full, play=play, candidate=edition):
                        self.pair(f"rotate-candidate-{edition}", stop="key rotation")

    def local_pair(self, edition):
        reference = self.root / "older copy.apk"
        reference.write_text(edition + " 17")
        return ("--diagnose", self.files[0 if edition == "full" else 1], "--against", reference)

    def test_incomplete_candidate_stops_even_with_matching_signers_and_newer_code(self):
        for edition in ("full", "play"):
            for case, reason in (("requires-" + edition, "split"), ("depends-" + edition, "split"),
                                 ("no-code-" + edition, "hasCode"), ("disabled-" + edition, "enabled"),
                                 ("test-only", "testOnly"), ("public", "Public test certificate")):
                with self.subTest(edition=edition, case=case):
                    output, calls = self.compare(case, *self.local_pair(edition), "--android-api", "32", stop=reason)
                    self.assertNotIn("higher version code", output)
                    self.assertFalse(any(c.startswith("adb ") for c in calls))

    def test_old_installed_base_can_still_be_used_as_a_reference(self):
        for edition in ("full", "play"):
            with self.subTest(edition=edition):
                output, calls = self.compare("old-base", *self.local_pair(edition))
                self.assertIn("fingerprints match", output)
                self.assertNotIn("XY_", output)
                self.assertFalse(any(c.startswith("adb ") for c in calls))

    def test_exact_sandbox_names_stop_in_either_file_position(self):
        for edition in ("full", "play"):
            for code in ("17", "18"):
                with self.subTest(edition=edition, code=code):
                    args = self.local_pair(edition)
                    _, calls = self.compare(f"sandbox-{edition}-{code}", *args, stop="separate XyperOTA debug sandbox")
                    self.assertFalse(any(c.startswith("adb ") for c in calls))

    def test_too_new_for_requested_api_or_phone(self):
        args = self.local_pair("play")
        _, calls = self.compare("sdk-drift", *args, "--android-api", "32", stop="requires Android API 34")
        self.assertFalse(any(c.startswith("adb ") for c in calls))
        self.compare("sdk-drift", "--diagnose", self.files[1], stop="requires Android API 34")
        self.env["FIXTURE_API"] = "34"
        output, _ = self.compare("sdk-drift", *args, "--android-api", "34")
        self.assertIn("fingerprints match", output)

    def test_phone_candidate_stops_before_pulling_an_installed_copy(self):
        for edition, file in zip(("full", "play"), self.files):
            with self.subTest(edition=edition):
                _, calls = self.compare("depends-" + edition, "--diagnose", file, stop="split")
                self.assertFalse(any(" pull " in line for line in calls))

    def test_local_api_reads_both_files_without_a_device(self):
        for edition in ("full", "play"):
            for api in ("28", "32", "33", "35"):
                self.env["FIXTURE_API"] = api
                with self.subTest(edition=edition, api=api):
                    (self.root / "calls").unlink(missing_ok=True)
                    output, calls = self.compare("two", *self.local_pair(edition), "--android-api", api)
                    self.assertIn(f"requested Android API {api}", output)
                    self.assertIn("Phone state unknown", output)
                    self.assertIn("fingerprints match", output)
                    self.assertNotIn("XY_", output)
                    self.assertFalse(any(line.startswith("adb ") for line in calls))
                    reports = [line for line in calls if line.startswith("java ")]
                    self.assertEqual(4, len(reports))
                    self.assertEqual(2, sum(f"--min-sdk-version {api} --max-sdk-version {api} " in line
                                            for line in reports))

    def test_local_api_detects_rotation_in_either_copy_of_each_edition(self):
        for edition in ("full", "play"):
            for role in ("installed", "candidate"):
                with self.subTest(edition=edition, role=role):
                    args = self.local_pair(edition)
                    case = f"rotate-{role}-{edition}"
                    default, _ = self.compare(case, *args)
                    self.assertIn("No specific Android API checked", default)
                    self.assertIn("fingerprints match", default)
                    output, calls = self.compare(case, *args, "--android-api", "32", stop="key rotation")
                    self.assertIn("Phone state unknown", output)
                    self.assertFalse(any(line.startswith("adb ") for line in calls))

    def test_local_api_rejects_ambiguous_signer_on_reference(self):
        _, calls = self.compare("partial-report", *self.local_pair("full"), "--android-api", "32",
                                stop="one signer")
        self.assertFalse(any(line.startswith("adb ") for line in calls))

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
