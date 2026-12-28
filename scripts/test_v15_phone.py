"""Offline CLI tests. Only SDK discovery and external command output are simulated."""
from contextlib import redirect_stderr, redirect_stdout
from hashlib import sha256
from io import StringIO
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import v15_baseline as check


FULL = "com.aadil.turboenhancer.full"
PLAY = "com.aadil.turboenhancer"
OLD, CURRENT = "ab" * 32, "cd" * 32


class PhoneSignerTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        self.sdk = check.Sdk(Path("adb"), Path("aapt"), "java", Path("apksigner.jar"), 32)
        self.user = "10"
        self.after_pair = None
        self.paths = {FULL: "/data/app/full/base.apk", PLAY: "/data/app/play/base.apk"}
        self.copies = []
        self.checks = []
        self.reports = {}
        self.files = {
            "FULL.apk": (FULL, 19, "previous"),
            "PLAY.apk": (PLAY, 16, "previous-play"),
            "app-full-release-test.apk": (FULL, 20, "1.5.0-test.3"),
            "app-play-release-test.apk": (PLAY, 20, "1.5.0-test.3-play"),
        }
        for name in self.files:
            if name.startswith("app-"):
                (self.folder / name).write_bytes(b"fixture")

    def tearDown(self):
        self.assertFalse(any(p.exists() for p in self.copies))

    def command(self, executable, *args):
        if executable == self.sdk.adb:
            if args == ("shell", "am", "get-current-user"):
                return self.user
            if args == ("shell", "pm", "list", "packages", "--user", "10", PLAY):
                return "\n".join("package:" + package for package in self.paths)
            if args[:-1] == ("shell", "pm", "path", "--user", "10"):
                return "package:" + self.paths[args[-1]]
            if args[0] == "pull":
                self.assertIn(args[1], self.paths.values())
                self.copies.append(args[2])
                args[2].write_bytes(b"copied fixture")
                return ""
        if executable == self.sdk.aapt:
            package, code, version = self.files[args[2].name]
            if args[:2] == ("dump", "badging"):
                return f"package: name='{package}' versionCode='{code}' versionName='{version}'"
            if args[:2] == ("dump", "xmltree") and args[3:] == ("AndroidManifest.xml",):
                if self.after_pair and args[2].name == "app-play-release-test.apk":
                    self.after_pair()
                return f"E: manifest\n  A: android:versionCode=(type 0x10){code:#x}\n  E: application"
        if executable == self.sdk.java:
            self.assertEqual(args[:4], ("-jar", self.sdk.signer, "verify", "--print-certs"))
            api = self.sdk.phone_api if args[4:-1] else None
            if api is not None:
                self.assertEqual(args[4:-1], ("--min-sdk-version", api, "--max-sdk-version", api))
            target = (args[-1].name, api)
            self.checks.append(target)
            signers = self.reports.get(target, [CURRENT])
            return "\n".join(f"Signer #{i} certificate SHA-256 digest: {s}" for i, s in enumerate(signers, 1))
        self.fail("Unexpected external operation")

    def cli(self, *args, stop=None):
        output = StringIO()
        with patch.object(sys, "argv", ["check", *map(str, args)]), redirect_stdout(output), \
                patch.object(check, "tools", return_value=self.sdk), patch.object(check, "run", side_effect=self.command):
            if stop:
                with self.assertRaisesRegex(SystemExit, stop):
                    check.main()
                self.assertNotIn("XY_", output.getvalue())
                self.assertNotIn("Both files verified", output.getvalue())
                self.assertNotIn("Baseline match", output.getvalue())
                self.assertNotIn(".apk SHA-256=", output.getvalue())
            else:
                check.main()
        return output.getvalue()

    def test_both_installed_and_both_candidates_use_device_and_default_signers(self):
        for api in (28, 32, 35):
            with self.subTest(api=api):
                self.sdk = self.sdk._replace(phone_api=api)
                self.checks.clear()
                previous = len(self.copies)
                result = self.cli("--check", self.folder)
                self.assertIn("Baseline match only", result)
                self.assertIn("manually", result)
                self.assertNotIn("Both files verified", result)
                self.assertEqual(len(self.copies) - previous, 2)
                self.assertNotIn("XY_", result)
                self.assertCountEqual(self.checks, [(name, level) for name in self.files for level in (None, api)])

    def test_installed_rotation_stops_setup_for_either_edition(self):
        for name in ("FULL.apk", "PLAY.apk"):
            with self.subTest(name=name):
                self.reports = {(name, 32): [OLD]}
                self.cli(stop="key rotation")

    def test_pair_hashes_match_original_bytes_and_snapshots_are_removed(self):
        expected = []
        for edition in ("full", "play"):
            path = self.folder / f"app-{edition}-release-test.apk"
            payload = edition.encode() * 300_000
            path.write_bytes(payload)
            expected.append(f"{path.name} SHA-256={sha256(payload).hexdigest()}")
        with patch.object(check, "inspect", wraps=check.inspect) as inspect:
            result = self.cli("--check", self.folder)
        self.assertEqual(result.splitlines()[:2], expected)
        self.assertEqual(len(self.copies), 2)
        for call in inspect.call_args_list:
            self.assertFalse(call.args[0].exists())

    def test_pair_stops_on_changed_local_files_even_with_preserved_size_and_mtime(self):
        for edition in ("full", "play"):
            path = self.folder / f"app-{edition}-release-test.apk"
            for operation in ("remove", "replace", "truncate", "rewrite"):
                path.write_bytes(b"fixture")

                def change():
                    if operation == "remove":
                        path.unlink()
                    elif operation == "replace":
                        new = self.folder / "other.apk"
                        new.write_bytes(b"updated")
                        new.replace(path)
                    elif operation == "truncate":
                        path.write_bytes(b"")
                    else:
                        previous = path.stat()
                        path.write_bytes(b"Fixture")
                        os.utime(path, ns=(previous.st_atime_ns, previous.st_mtime_ns))

                with self.subTest(edition=edition, operation=operation):
                    self.after_pair = change
                    self.cli("--check", self.folder, stop="Local APK changed")

    def test_full_disappears_during_final_play_hash(self):
        digest = check.file_digest

        def read(path, output=None):
            if output is None and path.name == "app-play-release-test.apk":
                (self.folder / "app-full-release-test.apk").unlink()
            return digest(path, output)

        with patch.object(check, "file_digest", side_effect=read):
            self.cli("--check", self.folder, stop="Local APK changed")

    def test_candidate_rotation_stops_the_pair_even_when_default_matches(self):
        for name in ("app-full-release-test.apk", "app-play-release-test.apk"):
            with self.subTest(name=name):
                self.reports = {(name, 32): [OLD]}
                self.cli("--check", self.folder, stop="key rotation")

    def test_ambiguous_or_missing_device_signer_stops(self):
        for report in ([], [OLD, CURRENT], [CURRENT, CURRENT]):
            with self.subTest(count=len(report)):
                self.reports = {("app-play-release-test.apk", 32): report}
                self.cli("--check", self.folder, stop="one signer")

    def test_different_current_signers_stop_before_checking_local_pair(self):
        self.reports = {("PLAY.apk", level): [OLD] for level in (None, 32)}
        self.cli("--check", self.folder, stop="different signers")
        self.assertFalse(any(name.startswith("app-") for name, _ in self.checks))

    def test_public_test_signer_never_emits_settings(self):
        self.reports = {(name, level): [check.PUBLIC_TEST] for name in self.files for level in (None, 32)}
        self.cli(stop="public test key")

    def test_version_must_beat_highest_installed_edition(self):
        self.files["app-play-release-test.apk"] = (PLAY, 18, "1.5.0-test.3-play")
        self.cli("--check", self.folder, stop="PLAY missing or wrong")

    def test_single_installed_edition_uses_correct_baseline_slot(self):
        del self.paths[FULL]
        self.assertEqual(self.cli().splitlines(), ["XY_FULL_BASELINE=absent", f"XY_PLAY_BASELINE=16:{CURRENT}"])
        self.assertEqual(len(self.copies), 1)

    def test_profile_switch_during_last_file_stops(self):
        def switch():
            self.user = "11"

        self.after_pair = switch
        self.cli("--check", self.folder, stop="profile changed")
        self.assertEqual(len(self.copies), 2)

    def test_replacement_during_last_file_stops(self):
        def replace():
            self.paths[FULL] = "/data/app/updated/base.apk"

        self.after_pair = replace
        self.cli("--check", self.folder, stop="paths changed")

    def test_removal_during_last_file_stops(self):
        self.after_pair = lambda: self.paths.pop(PLAY)
        self.cli("--check", self.folder, stop="editions")

    def test_new_edition_during_last_file_stops(self):
        del self.paths[PLAY]
        self.after_pair = lambda: self.paths.update({PLAY: "/data/app/new/base.apk"})
        self.cli("--check", self.folder, stop="editions")
        self.assertEqual(len(self.copies), 1)

    def expected_pair(self):
        values = []
        for edition in ("full", "play"):
            path = self.folder / f"app-{edition}-release-test.apk"
            path.write_bytes(edition.encode())
            values.append(sha256(path.read_bytes()).hexdigest())
        return ["--check", self.folder, "--expect-sha256", *values]

    def test_exact_hashes_are_compared_with_the_original_verified_copies(self):
        args = self.expected_pair()
        args[-2] = args[-2].upper()
        result = self.cli(*args)
        self.assertIn("Both files verified against the baseline and supplied file hashes", result)
        self.assertIn(args[-2].lower(), result)
        self.assertIn(args[-1], result)
        self.assertNotIn("XY_", result)

    def test_different_build_with_identical_metadata_stops_for_either_edition(self):
        for edition in ("full", "play"):
            with self.subTest(edition=edition):
                args = self.expected_pair()
                # Same byte count, package, version and reported certificate as before.
                (self.folder / f"app-{edition}-release-test.apk").write_bytes(edition.upper().encode())
                self.assertEqual("", self.cli(*args, stop=edition.upper() + " file SHA-256"))

    def test_swapped_hashes_and_certificate_in_place_of_file_hash_stop(self):
        args = self.expected_pair()
        for pair in ([args[-1], args[-2]], [CURRENT, args[-1]], [args[-2], CURRENT]):
            with self.subTest(pair=pair):
                self.assertEqual("", self.cli(*args[:-2], *pair, stop="file SHA-256"))

    def test_invalid_expected_hash_options_never_read_the_device(self):
        args = self.expected_pair()
        for opts in [
            args[2:], ["--diagnose", "other.apk", *args[2:]], args[:-1], args + args[2:],
            args[:-1] + [args[-2].upper()], args[:-1] + ["a" * 63], args[:-1] + ["b" * 65],
            args[:-1] + ["g" * 64], args[:-1] + [" " + args[-1]],
        ]:
            with self.subTest(opts=opts), patch.object(check, "tools") as tools, redirect_stderr(StringIO()), \
                    patch.object(sys, "argv", ["check", *map(str, opts)]), self.assertRaises(SystemExit) as error:
                check.main()
            self.assertEqual(error.exception.code, 2)
            tools.assert_not_called()

    def test_matching_file_hashes_never_override_signer_or_version_stop(self):
        args = self.expected_pair()
        play = "app-play-release-test.apk"
        self.reports[(play, 32)] = [OLD]
        self.assertEqual("", self.cli(*args, stop="key rotation"))
        self.reports.clear()
        self.files[play] = (PLAY, 19, "1.5.0-test.3-play")
        self.assertEqual("", self.cli(*args, stop="PLAY missing or wrong"))

    def test_supplied_hashes_do_not_replace_final_recheck(self):
        args = self.expected_pair()
        full = self.folder / "app-full-release-test.apk"
        self.after_pair = lambda: full.write_bytes(b"FULL")
        self.assertEqual("", self.cli(*args, stop="Local APK changed"))
