"""Run with python -m unittest discover -s scripts -p test_v15_baseline.py."""
from contextlib import redirect_stdout, redirect_stderr
from hashlib import sha256
from io import StringIO
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import v15_baseline as check


FULL, PLAY = check.PACKAGES["FULL"], check.PACKAGES["PLAY"]
SIGNER = "ab" * 32


class UpgradeCheckTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        self.apk = self.folder / "app-full-debug (1).apk"
        self.apk.write_bytes(b"synthetic input")
        self.output = StringIO()
        self.sdk = check.Sdk(Path("adb"), Path("aapt"), "java", Path("apksigner.jar"))

    def cli(self, *args):
        with patch.object(sys, "argv", ["check", *map(str, args)]), redirect_stdout(self.output):
            check.main()

    def test_file_only_is_independent_of_adb_and_prints_no_ci_settings(self):
        with patch.object(check, "tools", return_value=self.sdk) as tools, \
                patch.object(check, "baseline") as phone, \
                patch.object(check, "identity", side_effect=[(FULL, 17, SIGNER), (FULL, 16, SIGNER)]):
            self.cli("--diagnose", self.apk, "--against", "old.apk")
        phone.assert_not_called()
        tools.assert_called_once_with(require_adb=False)
        output = self.output.getvalue()
        self.assertIn(sha256(self.apk.read_bytes()).hexdigest(), output)
        self.assertIn("Phone state unknown", output)
        self.assertIn("remain unverified", output)
        self.assertNotIn("XY_", output)

    def test_bad_options_do_not_read_phone(self):
        for options in [("--against", "old.apk"), ("--diagnose", "a.apk", "--check", "folder")]:
            with self.subTest(options=options), patch.object(check, "tools") as tools, \
                    redirect_stderr(StringIO()), self.assertRaises(SystemExit) as err:
                self.cli(*options)
            self.assertEqual(err.exception.code, 2)
            tools.assert_not_called()

    def test_cross_edition_is_rejected_before_comparing_codes(self):
        with patch.object(check, "identity", side_effect=[(FULL, 17, SIGNER), (PLAY, 16, SIGNER)]), \
                redirect_stdout(self.output), self.assertRaisesRegex(SystemExit, "Different editions"):
            check.diagnose(self.apk, Path("reference.apk"), self.sdk)

    def test_phone_diagnostics_stop_on_each_blocker(self):
        for installed, message in [
            ({"PLAY": (15, SIGNER)}, "absent"),
            ({"FULL": (16, SIGNER)}, "Same version"),
            ({"FULL": (17, SIGNER)}, "downgrade"),
            ({"FULL": (15, "cd" * 32)}, "fingerprints differ"),
            ({"FULL": (15, check.PUBLIC_TEST)}, "Public test certificate"),
        ]:
            with self.subTest(message=message), patch.object(check, "baseline", return_value=installed), \
                    patch.object(check, "identity", return_value=(FULL, 16, SIGNER)), \
                    redirect_stdout(self.output), self.assertRaisesRegex(SystemExit, message):
                check.diagnose(self.apk, None, self.sdk)

    def test_public_test_certificate_reports_both_problems(self):
        with patch.object(check, "identity", side_effect=[(PLAY, 15, check.PUBLIC_TEST), (PLAY, 16, check.PUBLIC_TEST)]), \
                redirect_stdout(self.output), self.assertRaisesRegex(SystemExit, "downgrade.*Public test"):
            check.diagnose(self.apk, Path("old.apk"), self.sdk)

    def test_package_and_digest_come_from_tools_not_filename(self):
        row = f"package: name='{PLAY}' versionCode='16' versionName='0.9.2-play'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER.upper()}"
        with patch.object(check, "run", side_effect=[row, cert]) as command:
            self.assertEqual(check.identity(self.apk, self.sdk), (PLAY, 16, SIGNER))
        self.assertEqual(command.call_args_list[1].args[3:5], ("verify", "--print-certs"))

    def test_incomplete_and_ambiguous_inputs_stop(self):
        row = f"package: name='{FULL}' versionCode='16'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER}"
        for package, evidence in [
            ("", cert), (row + " split='config.en'", cert), (row.replace(FULL, "other.app"), cert),
            (row, ""), (row, cert + "\n" + cert.replace("#1", "#2")), (row, SystemExit("not verified")),
        ]:
            with self.subTest(package=package), patch.object(check, "run", side_effect=[package, evidence]), \
                    self.assertRaises(SystemExit):
                check.identity(self.apk, self.sdk)

    def test_device_api_must_be_known_and_supported(self):
        for level in ("", "unknown", "27", "35-preview"):
            with self.subTest(level=level), patch.object(check, "run", side_effect=["device", level]), \
                    self.assertRaises(SystemExit):
                check.phone_api("adb")

    def test_api_dependent_signer_stops_before_issuing_a_baseline(self):
        row = f"package: name='{FULL}' versionCode='16'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER}"
        sdk = self.sdk._replace(phone_api=32)
        with patch.object(check, "run", side_effect=[row, cert, cert.replace(SIGNER, "cd" * 32)]) as command, \
                self.assertRaisesRegex(SystemExit, "key rotation"):
            check.identity(self.apk, sdk)
        self.assertEqual(command.call_args.args[5:9], ("--min-sdk-version", 32, "--max-sdk-version", 32))

    def test_release_mode_still_stops_for_public_key(self):
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"FULL": (16, check.PUBLIC_TEST)}), \
                patch.object(check, "inspect") as inspect, self.assertRaisesRegex(SystemExit, "public test key"):
            self.cli("--check", self.folder)
        inspect.assert_not_called()

    def test_release_mode_still_requires_both_editions(self):
        (self.folder / "app-full-release-test.apk").touch()
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"FULL": (16, SIGNER)}), \
                patch.object(check, "inspect", return_value=(18, SIGNER)), self.assertRaisesRegex(SystemExit, "PLAY missing"):
            self.cli("--check", self.folder)
