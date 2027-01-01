"""Run with python -m unittest discover -s scripts -p test_v15_baseline.py."""
from contextlib import redirect_stdout, redirect_stderr
from hashlib import sha256
from io import StringIO
from pathlib import Path
import sys
import os
import tempfile
import unittest
from unittest.mock import patch

import v15_baseline as check


FULL, PLAY = check.PACKAGES["FULL"], check.PACKAGES["PLAY"]
SIGNER = "ab" * 32
TREE_TEMPLATE = """E: manifest (line=1)
  A: android:versionCode(0x0101021b)=(type 0x10)0x10
  E: uses-sdk (line=2)
    A: android:minSdkVersion(0x0101020c)=(type 0x10)0x1c
    A: android:targetSdkVersion(0x01010270)=(type 0x10)0x23
  E: application (line=3)
"""
INSTALL = '  E: uses-permission (line=3)\n    A: android:name(0x01010003)="android.permission.REQUEST_INSTALL_PACKAGES" (Raw: "android.permission.REQUEST_INSTALL_PACKAGES")\n'
QUERY = '  E: uses-permission-sdk-23\n    A: android:name="android.permission.QUERY_ALL_PACKAGES"\n'
USAGE = '  E: uses-permission\n    A: android:name="android.permission.PACKAGE_USAGE_STATS"\n'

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


def package_tree(pkg):
    declaration = f'  E: permission\n    A: android:name="{pkg}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"\n'
    providers = f'    E: provider\n      A: android:authorities(0x01010018)="{pkg}.androidx-startup" (Raw: "{pkg}.androidx-startup")\n'
    if pkg == FULL:
        providers += f'    E: provider\n      A: android:authorities="{pkg}.shizuku"\n'
    return TREE_TEMPLATE.replace("  E: application", declaration + "  E: application") + activity_tree(pkg) + providers


PLAY_TREE = package_tree(PLAY)
RECEIVER = """    E: receiver (line=4)
      A: android:name(0x01010003)="com.aadil.novaupdater.core.InstallResultReceiver" (Raw: "com.aadil.novaupdater.core.InstallResultReceiver")
      A: android:exported(0x01010010)=(type 0x12)0x0
"""
TREE = package_tree(FULL).replace("  E: application", INSTALL + QUERY + "  E: application") + RECEIVER


class DiagnosticCandidateTest(unittest.TestCase):
    def test_only_exact_sandbox_ids_get_the_specific_explanation(self):
        for pkg in (FULL, PLAY):
            name = f"package: name='{pkg}.debug' versionCode='31'"
            with self.assertRaisesRegex(SystemExit, "sandbox.*cannot update"):
                check.package_header(name)
            for other in (".debug.extra", ".DEBUG", ".beta"):
                with self.assertRaisesRegex(SystemExit, "Expected a Full or Play"):
                    check.package_header(name.replace(".debug", other))
            self.assertEqual((pkg, 31), check.package_header(name.replace(".debug", "")))

    def test_flags_belong_to_application_not_components(self):
        for tree in (TREE, PLAY_TREE):
            component = tree + "    E: receiver\n      A: android:enabled=(type 0x12)0x0\n"
            check.require_diagnostic_candidate(component, 28)
            for name in ("enabled", "hasCode", "testOnly", "isSplitRequired", "isFeatureSplit"):
                for val in ("(type 0x12)0x0", "(type 0x12)0xffffffff", "@0x7f000001"):
                    key = "  E: application (line=3)\n"
                    changed = tree.replace(key, key + f"    A: android:{name}={val}\n")
                    allowed = "(type 0x12)0xffffffff" if name in ("enabled", "hasCode") else "(type 0x12)0x0"
                    with self.subTest(name=name, value=val):
                        if val == allowed:
                            check.require_diagnostic_candidate(changed, 28)
                        else:
                            with self.assertRaisesRegex(SystemExit, name):
                                check.require_diagnostic_candidate(changed, 28)

    def test_minimum_is_checked_against_only_the_selected_api(self):
        for tree in (TREE, PLAY_TREE):
            changed = tree.replace("0x1c", "0x22")
            for api in (None, 34, 35):
                check.require_diagnostic_candidate(changed, api)
            with self.assertRaisesRegex(SystemExit, "API 34.*API is 33"):
                check.require_diagnostic_candidate(changed, 33)
            for bad in (tree.replace("0x1c", "0x0"), tree.replace("minSdkVersion", "unknown"),
                        tree.replace("0x1c", "unreadable"), tree + "  E: uses-sdk\n"):
                with self.assertRaises(SystemExit):
                    check.require_diagnostic_candidate(bad, 33)

    def test_candidate_check_does_not_impose_the_release_name_or_target(self):
        for tree in (TREE, PLAY_TREE):
            debug = tree.replace("0x23", "0x21").replace("  E: application (line=3)\n",
                "  E: application (line=3)\n    A: android:debuggable=(type 0x12)0xffffffff\n")
            check.require_diagnostic_candidate(debug, 33)
            with self.assertRaisesRegex(SystemExit, "SDK range"):
                check.require_release_contract(debug)


class UpgradeCheckTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        self.apk = self.folder / "app-full-debug (1).apk"
        self.apk.write_bytes(b"synthetic input")
        self.reference = self.folder / "previous.apk"
        self.reference.write_bytes(b"previous input")
        self.output = StringIO()
        self.sdk = check.Sdk(Path("adb"), Path("aapt"), "java", Path("apksigner.jar"))

    def cli(self, *args):
        with patch.object(sys, "argv", ["check", *map(str, args)]), redirect_stdout(self.output):
            check.main()

    def test_file_only_is_independent_of_adb_and_prints_no_ci_settings(self):
        with patch.object(check, "tools", return_value=self.sdk) as tools, \
                patch.object(check, "baseline") as phone, \
                patch.object(check, "identity", side_effect=[(FULL, 17, SIGNER), (FULL, 16, SIGNER)]):
            self.cli("--diagnose", self.apk, "--against", self.reference)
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
            check.diagnose(self.apk, self.reference, self.sdk)

    @patch.object(check, "phone_inventory")
    def test_phone_diagnostics_stop_on_each_blocker(self, inventory):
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
            check.diagnose(self.apk, self.reference, self.sdk)

    def test_no_positive_comparison_for_a_blocked_pair(self):
        for pkg in (FULL, PLAY):
            for code, cert, prior, reason in (
                (15, SIGNER, SIGNER, "downgrade"),
                (16, SIGNER, SIGNER, "Same version"),
                (17, "cd" * 32, SIGNER, "fingerprints differ"),
                (17, check.PUBLIC_TEST, check.PUBLIC_TEST, "Public test"),
            ):
                reports = [(pkg, code, cert), (pkg, 16, prior)]
                stream = StringIO()
                with self.subTest(pkg=pkg, reason=reason), patch.object(check, "identity", side_effect=reports), \
                        redirect_stdout(stream), self.assertRaisesRegex(SystemExit, reason):
                    check.diagnose(self.apk, self.reference, self.sdk)
                for word in ("fingerprints match", "higher version code", "XY_"):
                    self.assertNotIn(word, stream.getvalue())

    def test_newer_same_signer_reports_both_metadata_results(self):
        for pkg in (FULL, PLAY):
            reports = [(pkg, 17, SIGNER), (pkg, 16, SIGNER)]
            stream = StringIO()
            with patch.object(check, "identity", side_effect=reports), redirect_stdout(stream):
                check.diagnose(self.apk, self.reference, self.sdk)
            self.assertIn("fingerprints match", stream.getvalue())
            self.assertIn("higher version code", stream.getvalue())
            self.assertNotIn("XY_", stream.getvalue())

    def test_diagnostics_stop_on_changed_candidate_or_reference(self):
        for changed in (self.apk, self.reference):
            copies = []

            def read(copy, sdk, *, candidate=False):
                self.assertEqual(candidate, not copies)
                copies.append(copy)
                if len(copies) == 2:
                    changed.write_bytes(b"replacement")
                return FULL, 18 - len(copies), SIGNER

            with self.subTest(name=changed.name), patch.object(check, "identity", side_effect=read), \
                    redirect_stdout(self.output):
                with self.assertRaisesRegex(SystemExit, "Local APK changed"):
                    check.diagnose(self.apk, self.reference, self.sdk)
                self.assertEqual(len(copies), 2)
                self.assertFalse(any(copy.exists() for copy in copies))
                self.assertNotIn("fingerprints match", self.output.getvalue())

    def test_diagnostic_snapshot_is_stable_on_error_and_removed(self):
        original = self.apk.read_bytes()
        copies = []

        def read(copy, sdk, *, candidate=False):
            self.assertTrue(candidate)
            copies.append(copy)
            self.apk.write_bytes(b"new download")
            self.assertEqual(copy.read_bytes(), original)
            raise SystemExit("SDK rejected input")

        with patch.object(check, "identity", side_effect=read), self.assertRaisesRegex(SystemExit, "SDK rejected"):
            check.diagnose(self.apk, self.reference, self.sdk)
        self.assertFalse(copies[0].exists())
        self.assertEqual(self.apk.read_bytes(), b"new download")

    @patch.object(check, "phone_inventory")
    def test_phone_diagnosis_stops_if_download_changes_during_baseline(self, inventory):
        def phone(sdk, *, inventory):
            self.apk.unlink()
            return {"FULL": (16, SIGNER)}

        with patch.object(check, "identity", return_value=(FULL, 17, SIGNER)), \
                patch.object(check, "baseline", side_effect=phone), redirect_stdout(self.output), \
                self.assertRaisesRegex(SystemExit, "Local APK changed"):
            check.diagnose(self.apk, None, self.sdk)
        self.assertNotIn("fingerprints match", self.output.getvalue())

    def test_package_and_digest_come_from_tools_not_filename(self):
        row = f"package: name='{PLAY}' versionCode='16' versionName='0.9.2-play'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER.upper()}"
        with patch.object(check, "run", side_effect=[row, cert, TREE]) as command:
            self.assertEqual(check.identity(self.apk, self.sdk), (PLAY, 16, SIGNER))
        self.assertEqual(command.call_args_list[1].args[3:5], ("verify", "--print-certs"))
        self.assertEqual(command.call_args_list[2].args[1:3], ("dump", "xmltree"))

    def test_manifest_preserves_version_code_major(self):
        row = f"package: name='{PLAY}' versionCode='16' versionName='0.9.2-play'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER}"
        tree = TREE.replace("  E: application", "  A: android:versionCodeMajor(0x01010576)=(type 0x10)0x1\n  E: application")
        with patch.object(check, "run", side_effect=[row, cert, tree]):
            self.assertEqual(check.identity(self.apk, self.sdk), (PLAY, (1 << 32) + 16, SIGNER))

    def test_invalid_manifest_evidence_stops(self):
        for tree in ["", "E: manifest", TREE * 2, TREE.replace(")0x10", ")0xf"),
                     TREE + "  A: android:versionCodeMajor=(type 0x1)0x123\n"]:
            with self.subTest(tree=tree), self.assertRaises(SystemExit):
                check.manifest_version(tree, "", FULL, 16, False)

    def test_release_flags_are_checked_without_blocking_debug_diagnostics(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for flag in ["debuggable", "testOnly", "isSplitRequired"]:
            attr = f"    A: android:{flag}(0x0101000f)=(type 0x12)0xffffffff\n"
            tree = TREE.replace("  E: application (line=3)\n", "  E: application (line=3)\n" + attr)
            with self.subTest(flag=flag):
                self.assertEqual(check.manifest_version(tree, header, FULL, 16, False), 16)
                with self.assertRaisesRegex(SystemExit, flag):
                    check.manifest_version(tree, header, FULL, 16, True)
                self.assertEqual(check.manifest_version(tree.replace("0xffffffff", "0x0"), header, FULL, 16, True), 16)
                with self.assertRaisesRegex(SystemExit, flag):
                    check.manifest_version(tree.replace(attr, attr.replace("0x12", "0x1")), header, FULL, 16, True)

    def test_release_sdk_matches_the_pair_workflow(self):
        for pkg, name in check.RELEASE_VERSIONS.items():
            header = f"package: name='{pkg}' versionCode='16' versionName='{name}'"
            for tree in (TREE.replace("0x1c", "0x21"), TREE.replace("0x23", "0x22"),
                         TREE.replace("E: uses-sdk", "E: uses-feature"),
                         TREE.replace("  E: application", "  E: uses-sdk\n  E: application"),
                         TREE.replace("A: android:targetSdkVersion", "A: android:other"),
                         TREE.replace("  E: application", "    A: android:maxSdkVersion=(type 0x10)0x20\n  E: application")):
                with self.subTest(pkg=pkg, tree=tree), self.assertRaises(SystemExit):
                    check.manifest_version(tree, header, pkg, 16, True)

    def test_release_sdk_ignores_permission_scoped_max_and_allows_old_diagnostics(self):
        tree = TREE.replace("  E: application", '  E: uses-permission\n    A: android:name="android.permission.READ_EXTERNAL_STORAGE"\n    A: android:maxSdkVersion=(type 0x10)0x20\n  E: application')
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        self.assertEqual(check.manifest_version(tree, header, FULL, 16, True), 16)
        self.assertEqual(check.manifest_version(tree.replace("0x23", "0x20"), "", FULL, 16, False), 16)

    def test_release_rejects_shared_uid_and_split_evidence_in_manifest(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for attr in ("android:sharedUserId(0x0101000b)", "split"):
            tree = TREE.replace("  E: uses-sdk", f'  A: {attr}="fixture"\n  E: uses-sdk')
            with self.subTest(attr=attr), self.assertRaises(SystemExit):
                check.manifest_version(tree, header, FULL, 16, True)

    def test_single_file_check_rejects_split_dependencies_but_baseline_remains_readable(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for marker in ('A: android:requiredSplitTypes(0x0101064e)="base__density"',
                       'A: android:splitTypes(0x0101064f)="base__abi"',
                       'A: configForSplit="extra"', 'E: uses-split (line=4)\n    A: android:name="extra"',
                       'A: android:splitName(0x01010549)="extra"'):
            with self.subTest(marker=marker):
                anchor = "  E: uses-sdk"
                if "splitName" in marker:
                    anchor = "      A: android:exported"
                self.assertIn(anchor, TREE)
                indent = "      " if "splitName" in marker else "  "
                tree = TREE.replace(anchor, indent + marker + "\n" + anchor, 1)
                self.assertEqual(check.manifest_version(tree, header, FULL, 16, False), 16)
                with self.assertRaisesRegex(SystemExit, "split"):
                    check.manifest_version(tree, header, FULL, 16, True)

    def test_feature_flag_rejects_true_and_unreadable_but_allows_explicit_false(self):
        for value in ("(type 0x12)0xffffffff", "@0x7f010000", "(type 0x12)0x0"):
            flag = "  A: android:isFeatureSplit(0x0101055b)=" + value + "\n"
            tree = TREE.replace("  E: uses-sdk", flag + "  E: uses-sdk")
            if value.endswith("0x0"):
                check.require_release_contract(tree)
            else:
                with self.assertRaisesRegex(SystemExit, "isFeatureSplit"):
                    check.require_release_contract(tree)

    def test_partial_extra_or_misnumbered_signer_evidence_stops(self):
        valid = "Signer #1 certificate SHA-256 digest: " + SIGNER
        for report in (valid.replace("#1", "#2"), valid + "\nSigner #2 certificate DN: incomplete",
                       valid + "\nSigner #2 certificate SHA-256 digest: unreadable",
                       valid + "\nSigner #1 certificate SHA-256 digest: incomplete",
                       valid + "\nSigner #1 certificate SHA-256 digest: " + SIGNER):
            with self.subTest(report=report), patch.object(check, "run", return_value=report), self.assertRaises(SystemExit):
                check.certificate(self.apk, self.sdk, 35)

    def test_one_signer_with_other_metadata_is_accepted(self):
        report = ("Signer #1 certificate DN: fixture\nSigner #1 certificate SHA-256 digest: " + SIGNER +
                  "\nSigner #1 public key SHA-256 digest: " + "12" * 32)
        with patch.object(check, "run", return_value=report):
            self.assertEqual(check.certificate(self.apk, self.sdk), SIGNER)

    def test_release_requires_edition_specific_entry_points(self):
        for pkg, other, tree in ((FULL, PLAY, TREE), (PLAY, FULL, PLAY_TREE)):
            header = f"package: name='{pkg}' versionCode='16' versionName='{check.RELEASE_VERSIONS[pkg]}'"
            original = activity_tree(pkg)
            for bad in ("", original * 2, activity_tree(other),
                        original.replace("0x12)0x1", "0x12)0x0"),
                        original.replace("action.MAIN", "action.VIEW"),
                        original.replace("category.LAUNCHER", "category.DEFAULT"),
                        original.replace("category.BROWSABLE", "category.DEFAULT"),
                        original.replace('host="auth"', 'host="other"'),
                        original.replace('host="auth"', 'host="auth"\n          A: android:port="1234"'),
                        original.replace('host="auth"', 'host="auth" (Raw: "elsewhere")')):
                changed = tree.replace(original, bad)
                with self.subTest(pkg=pkg, bad=bad), self.assertRaises(SystemExit):
                    check.manifest_version(changed, header, pkg, 16, True)
                self.assertEqual(16, check.manifest_version(changed, "", pkg, 16, False))

    def test_check_pins_version_name_per_edition(self):
        for pkg, name in [(FULL, "1.5.0-test.3"), (PLAY, "1.5.0-test.3-play")]:
            header = f"package: name='{pkg}' versionCode='16' versionName='{name}'"
            tree = TREE if pkg == FULL else PLAY_TREE
            self.assertEqual(check.manifest_version(tree, header, pkg, 16, True), 16)
            with self.assertRaisesRegex(SystemExit, "Expected release test"):
                check.manifest_version(tree, header.replace(name, "0.9.1"), pkg, 16, True)

    def test_full_requires_uncapped_unique_permissions(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for permission in (INSTALL, QUERY):
            for replacement in ("", permission * 2, permission + "    A: android:maxSdkVersion(0x01010271)=(type 0x10)0x23\n"):
                tree = TREE.replace(permission, replacement)
                with self.subTest(replacement=replacement), self.assertRaisesRegex(SystemExit, "permission"):
                    check.manifest_version(tree, header, FULL, 16, True)
                self.assertEqual(check.manifest_version(tree, header, FULL, 16, False), 16)

    def test_full_cannot_add_usage_access_to_this_candidate(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        tree = TREE.replace(QUERY, QUERY + USAGE)
        with self.assertRaisesRegex(SystemExit, "Usage Access permission"):
            check.manifest_version(tree, header, FULL, 16, True)
        self.assertEqual(check.manifest_version(tree, header, FULL, 16, False), 16)

    def test_play_rejects_full_permissions_across_sdk_forms(self):
        header = f"package: name='{PLAY}' versionCode='16' versionName='1.5.0-test.3-play'"
        for tag in ("uses-permission", "uses-permission-sdk-m", "uses-permission-sdk-23"):
            for name in ("QUERY_ALL_PACKAGES", "REQUEST_INSTALL_PACKAGES", "PACKAGE_USAGE_STATS"):
                permission = f'  E: {tag}\n    A: android:name="android.permission.{name}"\n'
                tree = PLAY_TREE.replace("  E: application", permission + "  E: application")
                with self.subTest(tag=tag, name=name), self.assertRaisesRegex(SystemExit, "permission"):
                    check.manifest_version(tree, header, PLAY, 16, True)

    def test_permission_evidence_must_be_unambiguous(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for bad in ('  E: uses-permission\n', '  E: uses-permission\n    A: android:name=@0x7f010000\n',
                    INSTALL.replace('(Raw: "android.permission.', '(Raw: "other.permission.'),
                    QUERY + '    A: android:name="android.permission.INTERNET"\n'):
            tree = TREE.replace("  E: application", bad + "  E: application")
            with self.subTest(bad=bad), self.assertRaisesRegex(SystemExit, "permission"):
                check.manifest_version(tree, header, FULL, 16, True)

    def test_full_needs_one_private_enabled_installer_receiver(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        for bad in ("", RECEIVER * 2, RECEIVER.replace("InstallResultReceiver", "Other"),
                    RECEIVER.replace("0x12)0x0", "0x12)0xffffffff"),
                    RECEIVER.split("      A: android:exported")[0],
                    RECEIVER.replace("=(type 0x12)0x0", "=@0x7f010002"),
                    RECEIVER + "      A: android:enabled=(type 0x12)0x0\n",
                    RECEIVER + "      A: android:exported=(type 0x12)0x0\n",
                    RECEIVER.replace('Raw: "com.', 'Raw: "other.'),
                    "    E: activity\n" + "\n".join("  " + line for line in RECEIVER.splitlines())):
            tree = TREE.replace(RECEIVER, bad)
            with self.subTest(bad=bad), self.assertRaises(SystemExit):
                check.manifest_version(tree, header, FULL, 16, True)
            self.assertEqual(check.manifest_version(tree, "", FULL, 16, False), 16)

    def test_play_must_omit_install_result_receiver_even_when_disabled(self):
        header = f"package: name='{PLAY}' versionCode='16' versionName='1.5.0-test.3-play'"
        for extra in ("", "      A: android:enabled=(type 0x12)0x0\n"):
            with self.subTest(extra=extra), self.assertRaisesRegex(SystemExit, "receiver"):
                check.manifest_version(PLAY_TREE + RECEIVER + extra, header, PLAY, 16, True)

    def test_scoped_receiver_flags_and_unrelated_components(self):
        other = RECEIVER.replace("InstallResultReceiver", "Alarms") + "      A: android:enabled=(type 0x12)0x0\n"
        nested = '      E: meta-data\n        A: android:name="other"\n'
        for flag in ("", "      A: android:enabled=(type 0x12)0x1\n", "      A: android:enabled=(type 0x12)0xffffffff\n"):
            for pkg, tree in ((FULL, TREE + flag + nested + other), (PLAY, PLAY_TREE + other)):
                header = f"package: name='{pkg}' versionCode='16' versionName='{check.RELEASE_VERSIONS[pkg]}'"
                self.assertEqual(check.manifest_version(tree, header, pkg, 16, True), 16)

    def test_release_blocks_shared_or_substituted_names_without_blocking_diagnosis(self):
        for pkg, other, tree in ((FULL, PLAY, TREE), (PLAY, FULL, PLAY_TREE)):
            header = f"package: name='{pkg}' versionCode='16' versionName='{check.RELEASE_VERSIONS[pkg]}'"
            for suffix in (".androidx-startup", ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"):
                for replacement in (other + suffix, "unrelated.other"):
                    changed = tree.replace(pkg + suffix, replacement)
                    with self.subTest(pkg=pkg, name=replacement), self.assertRaises(SystemExit):
                        check.manifest_version(changed, header, pkg, 16, True)
                    self.assertEqual(check.manifest_version(changed, header, pkg, 16, False), 16)

    def test_missing_extra_and_ambiguous_declarations_stop(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        shizuku = f'    E: provider\n      A: android:authorities="{FULL}.shizuku"\n'
        declared = f'  E: permission\n    A: android:name="{FULL}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"\n'
        for bad in (TREE.replace(shizuku, ""), TREE + shizuku, TREE + shizuku.replace(FULL, PLAY),
                    TREE.replace(declared, ""), TREE.replace(declared, declared * 2),
                    TREE.replace(declared, declared + declared.replace(FULL, PLAY)),
                    TREE.replace('Raw: "com.', 'Raw: "bad.', 1),
                    TREE.replace(shizuku, '    E: provider\n      A: android:authorities=@0x7f010002\n'),
                    TREE.replace(shizuku, shizuku.replace(".shizuku", ".shizuku;")),
                    TREE.replace(shizuku, shizuku.replace(".shizuku", ".shizuku;" + FULL + ".androidx-startup")),
                    TREE.replace(declared, "").replace("  E: application", "  E: application\n    " + declared),
                    TREE.replace(shizuku, '    E: activity\n      E: provider\n        A: android:authorities="' + FULL + '.shizuku"\n')):
            self.assertNotEqual(TREE, bad)
            with self.subTest(tree=bad), self.assertRaises(SystemExit):
                check.manifest_version(bad, header, FULL, 16, True)

    def test_semicolon_authorities_and_unrelated_metadata(self):
        header = f"package: name='{FULL}' versionCode='16' versionName='1.5.0-test.3'"
        start = TREE.index("    E: provider")
        end = TREE.index("    E: receiver")
        tree = TREE[:start] + (f'    E: provider\n      A: android:authorities="{FULL}.shizuku;{FULL}.androidx-startup"\n'
                               '      E: meta-data\n        A: android:name="unrelated"\n') + TREE[end:]
        self.assertEqual(check.manifest_version(tree, header, FULL, 16, True), 16)

    def test_workflow_unsupported_codes_stop_before_printing_baselines(self):
        for code in (0, 2_100_000_000, (1 << 32) + 15):
            with self.subTest(code=code), patch.object(check, "tools", return_value=self.sdk), \
                    patch.object(check, "baseline", return_value={"FULL": (code, SIGNER)}), \
                    self.assertRaisesRegex(SystemExit, "workflow"):
                self.cli()
        self.assertNotIn("XY_", self.output.getvalue())

    def test_setup_emits_a_pair_only_for_an_eligible_baseline(self):
        for installed, full, play in [
            ({"FULL": (16, SIGNER)}, f"16:{SIGNER}", "absent"),
            ({"PLAY": (17, SIGNER)}, "absent", f"17:{SIGNER}"),
            ({"FULL": (18, SIGNER), "PLAY": (17, SIGNER)}, f"18:{SIGNER}", f"17:{SIGNER}"),
        ]:
            self.output = StringIO()
            with self.subTest(editions=list(installed)), patch.object(check, "tools", return_value=self.sdk), \
                    patch.object(check, "baseline", return_value=installed):
                self.cli()
                self.assertEqual(self.output.getvalue().splitlines(), [
                    f"XY_FULL_BASELINE={full}", f"XY_PLAY_BASELINE={play}",
                ])

    def test_ineligible_signers_produce_no_copyable_ci_settings(self):
        for installed, reason in [
            ({"FULL": (16, check.PUBLIC_TEST)}, "public test key"),
            ({"PLAY": (17, check.PUBLIC_TEST)}, "public test key"),
            ({"FULL": (16, SIGNER), "PLAY": (17, "cd" * 32)}, "different signers"),
        ]:
            self.output = StringIO()
            with self.subTest(editions=list(installed)), patch.object(check, "tools", return_value=self.sdk), \
                    patch.object(check, "baseline", return_value=installed):
                with self.assertRaisesRegex(SystemExit, reason):
                    self.cli()
                self.assertNotIn("XY_", self.output.getvalue())
                for edition, (code, digest) in installed.items():
                    self.assertIn(f"Installed {edition} versionCode={code}", self.output.getvalue())
                    self.assertIn(digest, self.output.getvalue())

    @patch.object(check, "phone_inventory")
    def test_mismatched_second_file_emits_no_settings_or_success(self, inventory):
        for edition in ("full", "play"):
            (self.folder / f"app-{edition}-release-test.apk").touch()
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"FULL": (16, SIGNER)}), \
                patch.object(check, "inspect", side_effect=[(18, SIGNER), (18, "cd" * 32)]), \
                self.assertRaisesRegex(SystemExit, "PLAY missing or wrong"):
            self.cli("--check", self.folder)
        self.assertNotIn("XY_", self.output.getvalue())
        self.assertNotIn("Both files verified", self.output.getvalue())
        self.assertNotIn("Baseline match", self.output.getvalue())

    @patch.object(check, "phone_inventory")
    def test_check_applies_release_policy_to_both_files(self, inventory):
        for ed in ("full", "play"):
            (self.folder / f"app-{ed}-release-test.apk").touch()
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"PLAY": (16, SIGNER)}), \
                patch.object(check, "identity", side_effect=[(FULL, 18, SIGNER), (PLAY, 18, SIGNER)]) as read:
            self.cli("--check", self.folder)
        inventory.return_value.require_unchanged.assert_called_once_with(self.sdk)
        self.assertEqual([c.kwargs for c in read.call_args_list], [{"release": True}, {"release": True}])
        self.assertIn("Baseline match only", self.output.getvalue())
        self.assertNotIn("Both files verified", self.output.getvalue())
        self.assertNotIn("XY_", self.output.getvalue())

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
                check.phone_api(check.PhoneTarget(Path("adb"), "1", "fixture"))

    def test_api_dependent_signer_stops_before_issuing_a_baseline(self):
        row = f"package: name='{FULL}' versionCode='16'"
        cert = f"Signer #1 certificate SHA-256 digest: {SIGNER}"
        sdk = self.sdk._replace(phone_api=32)
        with patch.object(check, "run", side_effect=[row, cert, cert.replace(SIGNER, "cd" * 32)]) as command, \
                self.assertRaisesRegex(SystemExit, "key rotation"):
            check.identity(self.apk, sdk)
        self.assertEqual(command.call_args.args[5:9], ("--min-sdk-version", 32, "--max-sdk-version", 32))

    @patch.object(check, "phone_inventory")
    def test_release_mode_still_stops_for_public_key(self, inventory):
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"FULL": (16, check.PUBLIC_TEST)}), \
                patch.object(check, "inspect") as inspect, self.assertRaisesRegex(SystemExit, "public test key"):
            self.cli("--check", self.folder)
        inspect.assert_not_called()
        self.assertNotIn("XY_", self.output.getvalue())

    @patch.object(check, "phone_inventory")
    def test_release_mode_still_requires_both_editions(self, inventory):
        (self.folder / "app-full-release-test.apk").touch()
        with patch.object(check, "tools", return_value=self.sdk), \
                patch.object(check, "baseline", return_value={"FULL": (16, SIGNER)}), \
                patch.object(check, "inspect", return_value=(18, SIGNER)), self.assertRaisesRegex(SystemExit, "PLAY missing"):
            self.cli("--check", self.folder)
        self.assertNotIn("XY_", self.output.getvalue())


class PhoneInventoryTest(unittest.TestCase):
    def setUp(self):
        env = patch.dict(os.environ, {"ANDROID_SERIAL": ""})
        env.start()
        self.addCleanup(env.stop)
        target = check.PhoneTarget(Path("adb"), "1", "fixture")
        self.sdk = check.Sdk(target, Path("aapt"), "java", Path("apksigner.jar"), 35)
        self.user = "10"
        self.paths = {FULL: "/data/app/a/base.apk", PLAY: "/data/app/b/base.apk"}
        self.pulls = []

    def adb(self, executable, *args):
        self.assertEqual(executable, self.sdk.adb.path)
        if args == ("devices", "-l"):
            return "List of devices attached\nfixture device transport_id:1"
        self.assertEqual(args[:2], ("-t", "1"))
        args = args[2:]
        if args == ("get-state",):
            return "device"
        if args == ("shell", "getprop", "ro.build.version.sdk"):
            return "35"
        if args == ("shell", "am", "get-current-user"):
            return self.user
        if args == ("shell", "pm", "list", "packages", "--user", "10", PLAY):
            return "\n".join("package:" + name for name in [*self.paths, PLAY + ".other"])
        if args[:-1] == ("shell", "pm", "path", "--user", "10"):
            return "package:" + self.paths[args[-1]] + "\npackage:/data/app/split_config.apk"
        if args[:3] == ("shell", "toybox", "sha256sum"):
            self.assertIn(args[3], [*self.paths.values(), "/data/app/split_config.apk"])
            return sha256(b"fixture").hexdigest() + "  " + args[3]
        if args[0] == "pull":
            self.assertIn(args[1], self.paths.values())
            self.pulls.append(args[2])
            args[2].write_bytes(b"fixture")
            return ""
        self.fail("Unexpected ADB operation")

    def read(self, on_copy=None):
        def inspect(apk, package, sdk, *, release=False):
            self.assertFalse(release, "Historical baseline copies do not need the candidate manifest")
            self.assertEqual(apk.read_bytes(), b"fixture")
            if on_copy:
                on_copy(package)
            return 16, SIGNER

        with patch.object(check, "run", side_effect=self.adb), patch.object(check, "inspect", side_effect=inspect):
            return check.baseline(self.sdk)

    def tearDown(self):
        self.assertFalse(any(p.exists() for p in self.pulls))

    def test_device_digest_binds_the_exact_path_and_digest(self):
        path = "/data/app/~~demo-9==/com.example-a_b==/base.apk"
        value = "AB" * 32
        for reply in ("", value, value + "  /data/app/other/base.apk",
                      value[1:] + "  " + path, "g" * 64 + "  " + path,
                      value + "\n" + path, (value + "  " + path + "\n") * 2):
            with self.subTest(reply=reply), self.assertRaisesRegex(SystemExit, "Cannot verify"):
                check.device_digest(lambda *args: reply, path)
        self.assertEqual(value.lower(), check.device_digest(lambda *args: value + "  " + path, path))

    def test_reject_nonliteral_paths_before_shell(self):
        for path in ("base.apk", "/a/../base.apk", "/a/./base.apk", "/a//base.apk", "/a/base.jar",
                     "/a/part 2.apk", "/a/part*.apk", "/a/$part.apk", "/a/part;name.apk",
                     "/a/a\nb.apk", "/a/'b'.apk", "/" + "x" * 4096 + ".apk"):
            with self.subTest(path=path), self.assertRaises(SystemExit):
                check.device_digest(lambda *args: self.fail("No command expected"), path)

    def test_changed_profile_during_last_device_digest_blocks_baseline(self):
        original = self.adb

        def changed(executable, *args):
            result = original(executable, *args)
            if len(self.pulls) == 2 and "sha256sum" in args:
                self.user = "11"
            return result

        self.adb = changed
        with self.assertRaisesRegex(SystemExit, "profile changed"):
            self.read()

    def test_stable_inventory_pulls_only_bases_and_ignores_similar_package_names(self):
        self.assertEqual(self.read(), {"FULL": (16, SIGNER), "PLAY": (16, SIGNER)})
        self.assertEqual(len(self.pulls), 2)
        del self.paths[FULL]
        self.assertEqual(self.read(), {"PLAY": (16, SIGNER)})
        self.assertEqual(len(self.pulls), 3)

    def test_profile_switch_stops_before_copying_second_edition(self):
        def switch(package):
            self.user = "11"

        with self.assertRaisesRegex(SystemExit, "profile changed"):
            self.read(switch)
        self.assertEqual(len(self.pulls), 1)

    def test_replaced_apk_is_rejected(self):
        def update(package):
            self.paths[package] = "/data/app/new/base.apk"

        with self.assertRaisesRegex(SystemExit, "paths changed"):
            self.read(update)

    def test_new_or_removed_edition_invalidates_baseline(self):
        play_path = self.paths.pop(PLAY)
        with self.assertRaisesRegex(SystemExit, "editions"):
            self.read(lambda package: self.paths.update({PLAY: play_path}))
        with self.assertRaisesRegex(SystemExit, "editions"):
            self.read(lambda package: self.paths.pop(package))

    def test_ambiguous_or_partial_phone_output_stops(self):
        full = "package:" + FULL
        base = "package:/data/app/a/base.apk"
        for rows in [[full + "\n" + full], [full + "\npackage:" + PLAY + " pending"],
                     [full, base + "\nerror"], [full, base + "\n" + base], [full, ""]]:
            with self.subTest(rows=rows), patch.object(check, "run", side_effect=rows), self.assertRaises(SystemExit):
                check.installed_paths(self.sdk.adb, self.user)
