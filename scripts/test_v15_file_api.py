"""Read-only comparison arguments must never change the connected-device checks."""
from contextlib import redirect_stderr
from io import StringIO
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

import v15_baseline as check

LOCAL = ["--diagnose", "new.apk", "--against", "old.apk"]


class FileApiTest(unittest.TestCase):
    def rejected(self, options):
        with patch.object(sys, "argv", ["check", *options]), patch.object(check, "tools") as tools, \
                redirect_stderr(StringIO()), self.assertRaises(SystemExit) as stopped:
            check.main()
        self.assertEqual(2, stopped.exception.code)
        tools.assert_not_called()

    def test_duplicate_selections_stop_before_accessing_files(self):
        for flag in ("--diagnose", "--against"):
            for name in ("new.apk", "old.apk", "other.apk"):
                with self.subTest(flag=flag, name=name):
                    self.rejected([flag, name, *LOCAL])

    def test_selected_level_cannot_override_any_device_path(self):
        for mode in ([], ["--diagnose", "new.apk"], ["--against", "old.apk"], ["--check", "pair"],
                     ["--confirm-installed", "BOTH"], ["--check", "pair", "--already-updated", "FULL"]):
            with self.subTest(mode=mode):
                self.rejected([*mode, "--android-api", "32"])

    def test_ambiguous_or_invalid_levels_stop_before_sdk_discovery(self):
        for args in ([], ["27"], ["0"], ["032"], ["+32"], ["32.0"], ["35 "], ["٣٢"], ["1000"],
                     ["33", "--android-api", "33"], ["32", "--android-api", "35"]):
            with self.subTest(args=args):
                self.rejected([*LOCAL, "--android-api", *args])

    def test_target_scoped_to_copy_only(self):
        sdk = check.Sdk(None, Path("aapt"), "java", Path("apksigner.jar"))
        for api in (28, 32, 33, 35):
            with self.subTest(api=api), patch.object(sys, "argv", ["check", *LOCAL, "--android-api", str(api)]), \
                    patch.object(check, "tools", return_value=sdk) as tools, patch.object(check, "diagnose") as job:
                check.main()
                tools.assert_called_once_with(require_adb=False)
                job.assert_called_once_with(Path("new.apk"), Path("old.apk"), sdk._replace(phone_api=api))
                self.assertIsNone(sdk.phone_api)

    def test_refuse_to_substitute_for_observed_api(self):
        sdk = check.Sdk(Path("adb"), Path("aapt"), "java", Path("apksigner.jar"), 35)
        with patch.object(sys, "argv", ["check", *LOCAL, "--android-api", "32"]), \
                patch.object(check, "tools", return_value=sdk), patch.object(check, "diagnose") as job, \
                self.assertRaisesRegex(SystemExit, "without a device"):
            check.main()
        job.assert_not_called()
