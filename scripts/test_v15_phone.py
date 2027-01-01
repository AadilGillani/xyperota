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
from test_v15_baseline import activity_tree


FULL = "com.aadil.turboenhancer.full"
PLAY = "com.aadil.turboenhancer"
OLD, CURRENT = "ab" * 32, "cd" * 32


class PhoneSignerTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        env = patch.dict(os.environ, {"ANDROID_SERIAL": ""})
        env.start()
        self.addCleanup(env.stop)
        target = check.PhoneTarget(Path("adb"), "42", "fake-identifier")
        self.sdk = check.Sdk(target, Path("aapt"), "java", Path("apksigner.jar"), 32)
        self.device = "fake-identifier device product:sample model:demo transport_id:42"
        self.api = None
        self.user = "10"
        self.after_pair = None
        self.paths = {FULL: "/data/app/full/base.apk", PLAY: "/data/app/play/base.apk"}
        self.installed = {path: b"copied fixture" for path in self.paths.values()}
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
        if executable == self.sdk.adb.path:
            if args == ("devices", "-l"):
                return "List of devices attached\n" + self.device
            self.assertEqual(args[:2], ("-t", "42"))
            args = args[2:]
            if args == ("get-state",):
                return "device"
            if args == ("shell", "getprop", "ro.build.version.sdk"):
                return str(self.api or self.sdk.phone_api)
            if args == ("shell", "am", "get-current-user"):
                return self.user
            if args == ("shell", "pm", "list", "packages", "--user", "10", PLAY):
                return "\n".join("package:" + package for package in self.paths)
            if args[:-1] == ("shell", "pm", "path", "--user", "10"):
                return "package:" + self.paths[args[-1]]
            if args[:3] == ("shell", "toybox", "sha256sum"):
                self.assertIn(args[3], self.paths.values())
                return sha256(self.installed[args[3]]).hexdigest() + "  " + args[3]
            if args[0] == "pull":
                self.assertIn(args[1], self.paths.values())
                self.copies.append(args[2])
                args[2].write_bytes(self.installed[args[1]])
                return ""
        if executable == self.sdk.aapt:
            package, code, version = self.files[args[2].name]
            if args[:2] == ("dump", "badging"):
                return f"package: name='{package}' versionCode='{code}' versionName='{version}'"
            if args[:2] == ("dump", "xmltree") and args[3:] == ("AndroidManifest.xml",):
                if self.after_pair and args[2].name == "app-play-release-test.apk":
                    self.after_pair()
                return (f"E: manifest\n  A: android:versionCode=(type 0x10){code:#x}\n  E: uses-sdk\n"
                        "    A: android:minSdkVersion=(type 0x10)0x1c\n"
                        "    A: android:targetSdkVersion=(type 0x10)0x23\n"
                        + ('  E: uses-permission\n    A: android:name="android.permission.REQUEST_INSTALL_PACKAGES"\n'
                           '  E: uses-permission\n    A: android:name="android.permission.QUERY_ALL_PACKAGES"\n'
                           if package == FULL else "")
                        + f'  E: permission\n    A: android:name="{package}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"\n'
                        + "  E: application\n" + activity_tree(package)
                        + f'    E: provider\n      A: android:authorities="{package}.androidx-startup"\n'
                        + (f'    E: provider\n      A: android:authorities="{package}.shizuku"\n' if package == FULL else "")
                        + ('    E: receiver\n      A: android:name="com.aadil.novaupdater.core.InstallResultReceiver"\n'
                           '      A: android:exported=(type 0x12)0x0\n' if package == FULL else ""))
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
                self.assertNotIn("fingerprints match", output.getvalue())
                self.assertNotIn(".apk SHA-256=", output.getvalue())
            else:
                check.main()
        self.assertNotIn("fake-identifier", output.getvalue())
        return output.getvalue()

    def test_same_size_installed_replacement_during_second_file_blocks_both_editions(self):
        for package in (FULL, PLAY):
            with self.subTest(package=package):
                path = self.paths[package]
                self.after_pair = lambda: self.installed.update({path: b"Copied fixture"})
                self.cli("--check", self.folder, stop="Installed APK content changed")
                self.assertEqual(self.installed[path], b"Copied fixture")
                self.installed[path] = b"copied fixture"

    def test_sandbox_packages_cannot_supply_production_baselines(self):
        originals = self.paths.copy()
        self.paths = {FULL + ".debug": "/data/app/full-test/base.apk",
                      PLAY + ".debug": "/data/app/play-test/base.apk"}
        self.cli(stop="Neither edition found")
        self.assertEqual([], self.copies)
        self.paths.update(originals)
        self.assertEqual(self.cli().splitlines(), [f"XY_FULL_BASELINE=19:{CURRENT}", f"XY_PLAY_BASELINE=16:{CURRENT}"])
        self.assertEqual(2, len(self.copies))

    def test_sandbox_cannot_replace_either_release_file_even_with_mock_matching_signer_and_code(self):
        for edition, package in (("full", FULL), ("play", PLAY)):
            name = f"app-{edition}-release-test.apk"
            original = self.files[name]
            self.files[name] = (package + ".debug", *original[1:])
            output = self.cli("--check", self.folder, stop="separate XyperOTA debug sandbox.*cannot update the original app")
            self.assertNotIn("Baseline match", output)
            self.assertNotIn("Both files verified", output)
            self.files[name] = original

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

    def confirmation(self, edition, previous=None):
        values = previous or (f"19:{CURRENT}", f"16:{CURRENT}")
        file_hash = sha256(b"copied fixture").hexdigest()
        return ["--confirm-installed", edition, "--before", *values, "--expect-sha256",
                *([file_hash, OLD] if edition == "FULL" else [OLD, file_hash])]

    def test_confirm_single_update_checks_the_other_edition_and_uses_maximum_code(self):
        # Full has a higher original version than Play. Updating Play must still use 20.
        self.files["PLAY.apk"] = self.files["app-play-release-test.apk"]
        result = self.cli(*self.confirmation("PLAY"))
        self.assertIn("Installed PLAY matched", result)
        self.assertIn("expected version code 20", result)
        self.assertIn("FULL matched its prior version and signer only", result)
        self.assertIn("whether data survived", result)
        for value in ("XY_", CURRENT, OLD, "copied fixture", "fake-identifier", "/data/app/"):
            self.assertNotIn(value, result)
        self.files["FULL.apk"] = (FULL, 18, "older")
        self.cli(*self.confirmation("PLAY"), stop="FULL version or signer")
        self.files["FULL.apk"] = (FULL, 19, "previous")
        self.reports[("FULL.apk", None)] = self.reports[("FULL.apk", 32)] = [OLD]
        self.cli(*self.confirmation("PLAY"), stop="FULL version or signer")

    def test_single_edition_confirmation_uses_floor_and_never_accepts_an_added_edition(self):
        del self.paths[PLAY]
        args = self.confirmation("FULL", ("12:" + CURRENT.upper(), "absent"))
        self.files["FULL.apk"] = (FULL, 18, "1.5.0-test.3")
        self.assertIn("expected version code 18", self.cli(*args))
        self.paths[PLAY] = "/data/app/play/base.apk"
        self.cli(*args, stop="editions differ")
        del self.paths[FULL]
        self.cli(*self.confirmation("PLAY"), stop="editions differ")

    def test_confirm_checks_target_manifest_and_exact_code_even_when_bytes_match(self):
        args = self.confirmation("FULL")
        for code, name, error in [(20, "preview", "release test version"),
                                  (19, "1.5.0-test.3", "version or signer"),
                                  (21, "1.5.0-test.3", "version or signer")]:
            with self.subTest(code=code, name=name):
                self.files["FULL.apk"] = (FULL, code, name)
                self.assertEqual("", self.cli(*args, stop=error))
        self.files["FULL.apk"] = self.files["app-full-release-test.apk"]
        self.reports[("FULL.apk", None)] = self.reports[("FULL.apk", 32)] = [OLD]
        self.cli(*args, stop="FULL version or signer")

    def test_confirm_rejects_swapped_hash_and_split_before_copying(self):
        args = self.confirmation("FULL")
        self.cli(*args[:-2], args[-1], args[-2], stop="FULL bytes differ")
        split = "/data/app/full/split_config.apk"
        with patch.object(check, "phone_inventory", return_value=check.PhoneInventory("10", {
            "FULL": check.EditionPaths(self.paths[FULL], (split,)),
            "PLAY": check.EditionPaths(self.paths[PLAY], ()),
        }, {})):
            self.cli(*args, stop="FULL has splits")
        self.assertEqual([], self.copies)

    def test_confirmation_arguments_must_be_unambiguous_before_phone_access(self):
        args = self.confirmation("FULL")
        before, hashes = args[2:5], args[5:]
        invalid = [args[:5], args[:2] + hashes, before, args + before, args + args[:2],
                   args + hashes, args + ["--check", "dir"], args + ["--diagnose", "file"],
                   args + ["--against", "file"], ["--confirm-installed", "BOTH", "--before",
                   "19:" + CURRENT, "absent", *hashes]]
        for value in ("absent", "0:" + CURRENT, "019:" + CURRENT, "2100000000:" + CURRENT,
                      "19:" + OLD, "19:" + CURRENT[:-1], "19:" + CURRENT + " "):
            invalid.append([*args[:3], value, before[2], *hashes])
        for first in ("absent", "19:" + check.PUBLIC_TEST):
            invalid.append([*args[:3], first, "absent", *hashes])
        for opts in invalid:
            with self.subTest(opts=opts), patch.object(check, "tools") as tools, redirect_stderr(StringIO()), \
                    patch.object(sys, "argv", ["check", *opts]), self.assertRaises(SystemExit) as error:
                check.main()
            self.assertEqual(2, error.exception.code)
            tools.assert_not_called()

    def expected_pair(self):
        values = []
        for edition in ("full", "play"):
            path = self.folder / f"app-{edition}-release-test.apk"
            path.write_bytes(edition.encode())
            values.append(sha256(path.read_bytes()).hexdigest())
        return ["--check", self.folder, "--expect-sha256", *values]

    def staged_args(self, first):
        # The app's original baselines are 19 and 16. The approved pair is 20.
        args = self.expected_pair() + ["--before", "19:" + CURRENT, "16:" + CURRENT]
        if first:
            filename = f"app-{first.lower()}-release-test.apk"
            self.files[first + ".apk"] = self.files[filename]
            (self.folder / filename).write_bytes(b"copied fixture")
            args[3 if first == "FULL" else 4] = sha256(b"copied fixture").hexdigest()
            args += ["--already-updated", first]
        return args

    def test_bound_pair_before_first_update_detects_drift_below_maximum(self):
        args = self.staged_args(None)
        self.assertIn("Both files verified", self.cli(*args))
        # Changing the smaller code does not change the planned build code.
        self.files["PLAY.apk"] = (PLAY, 17, "another version")
        self.assertEqual("", self.cli(*args, stop="PLAY version or signer"))
        self.files["PLAY.apk"] = (PLAY, 16, "previous-play")
        del self.paths[PLAY]
        self.assertEqual("", self.cli(*args, stop="editions differ"))
        args[-1] = "absent"
        self.assertIn("Both files verified", self.cli(*args))

    def test_first_edition_must_match_and_second_must_still_be_pending(self):
        args = self.staged_args("FULL")
        result = self.cli(*args)
        self.assertIn("Only PLAY remains", result)
        self.assertNotIn("XY_", result)
        self.cli(*args[:-2], stop="FULL version or signer")
        self.cli(*args[:5], stop="wrong package, version or signer")
        self.files["PLAY.apk"] = self.files["app-play-release-test.apk"]
        self.assertEqual("", self.cli(*args, stop="PLAY version or signer"))

    def test_remaining_check_requires_same_current_signers(self):
        args = self.staged_args("PLAY")
        self.assertIn("Only FULL remains", self.cli(*args))
        for name in ("PLAY.apk", "FULL.apk", "app-full-release-test.apk", "app-play-release-test.apk"):
            with self.subTest(name=name):
                self.reports = {(name, level): [OLD] for level in (None, 32)}
                self.assertEqual("", self.cli(*args, stop="signer"))
                self.reports = {(name, 32): [OLD]}
                self.assertEqual("", self.cli(*args, stop="key rotation"))

    def test_staged_pair_does_not_mix_runs_or_skip_rechecking_first_file(self):
        args = self.staged_args("FULL")
        swapped = args.copy()
        swapped[3], swapped[4] = args[4], args[3]
        self.assertEqual("", self.cli(*swapped, stop="FULL bytes differ"))
        for edition in ("full", "play"):
            path = self.folder / f"app-{edition}-release-test.apk"
            data = path.read_bytes()
            path.write_bytes(data + b"!")
            self.assertEqual("", self.cli(*args, stop="file SHA-256"))
            path.write_bytes(data)
        self.files["app-play-release-test.apk"] = (PLAY, 21, "1.5.0-test.3-play")
        self.assertEqual("", self.cli(*args, stop="wrong package, version or signer"))

    def test_staged_pair_no_success_before_final_checks(self):
        args = self.staged_args("FULL")
        self.after_pair = lambda: (self.folder / "app-full-release-test.apk").write_bytes(b"changed")
        self.assertEqual("", self.cli(*args, stop="Local APK changed"))
        args = self.staged_args("PLAY")
        self.files["FULL.apk"] = (FULL, 19, "previous")
        self.after_pair = lambda: self.paths.pop(FULL)
        self.assertEqual("", self.cli(*args, stop="APK paths changed"))

    def test_staged_pair_requires_explicit_unambiguous_history(self):
        args = self.staged_args("PLAY")
        invalid = [args[:5] + args[-2:], args[:-3] + ["absent"] + args[-2:],
                   args[:6] + ["absent"] + args[7:], args[:2] + args[5:],
                   args + args[-2:], args + args[:2], args + args[5:8],
                   args[:-1] + ["BOTH"], args[-2:], self.confirmation("FULL") + args[-2:]]
        for opts in invalid:
            with self.subTest(opts=opts), patch.object(check, "tools") as tools, redirect_stderr(StringIO()), \
                    patch.object(sys, "argv", ["check", *map(str, opts)]), self.assertRaises(SystemExit) as err:
                check.main()
            self.assertEqual(2, err.exception.code)
            tools.assert_not_called()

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
    def test_late_changes_during_last_hash_block_both_phone_modes(self):
        # Even matching supplied hashes do not establish that the phone stayed put.
        for pair in (True, False):
            for change in ("profile", "moved", "added", "removed", "API", "reconnect", "other phone"):
                with self.subTest(pair=pair, change=change):
                    self.user, self.api = "10", None
                    self.paths = {FULL: "/data/app/full/base.apk", PLAY: "/data/app/play/base.apk"}
                    if change == "added":
                        del self.paths[PLAY]
                    self.device = "fake-identifier device transport_id:42"
                    count = len(self.paths)
                    previous = len(self.copies)
                    args = self.expected_pair() if pair else ["--diagnose", self.folder / "app-full-release-test.apk"]
                    digest = check.file_digest

                    def read(path, output=None):
                        value = digest(path, output)
                        if output is None and path.name == ("app-play-release-test.apk" if pair else "app-full-release-test.apk"):
                            if change == "profile":
                                self.user = "11"
                            elif change == "moved":
                                self.paths[FULL] = "/data/app/new/base.apk"
                            elif change == "added":
                                self.paths[PLAY] = "/data/app/added/base.apk"
                            elif change == "removed":
                                del self.paths[PLAY]
                            elif change == "API":
                                self.api = 35
                            elif change == "reconnect":
                                self.device = "fake-identifier device transport_id:43"
                            else:
                                self.device = "another-identifier device transport_id:42"
                        return value

                    stop = {"profile": "profile changed", "moved": "paths changed",
                            "added": "editions", "removed": "editions", "API": "API changed",
                            "reconnect": "connection changed", "other phone": "connection changed"}
                    with patch.object(check, "file_digest", side_effect=read):
                        self.cli(*args, stop=stop[change])
                    self.assertEqual(len(self.copies) - previous, count)

    def test_unplug_before_second_copy_gives_no_settings(self):
        original = check.inspect

        def inspect(*args, **kwargs):
            data = original(*args, **kwargs)
            self.device = "fake-identifier device transport_id:43"
            return data

        with patch.object(check, "inspect", side_effect=inspect):
            self.assertEqual("", self.cli(stop="connection changed"))
        self.assertEqual(len(self.copies), 1)

    def test_file_changed_during_last_phone_read_stops(self):
        original = self.command
        ready = False
        digest = check.file_digest

        def read(path, output=None):
            nonlocal ready
            value = digest(path, output)
            if output is None and "play" in path.name:
                ready = True
            return value

        def command(executable, *args):
            if ready and args == ("devices", "-l"):
                (self.folder / "app-full-release-test.apk").unlink()
            return original(executable, *args)

        self.command = command
        with patch.object(check, "file_digest", side_effect=read):
            self.cli(*self.expected_pair(), stop="Local APK changed")

    def test_stable_single_comparison_has_no_settings(self):
        result = self.cli("--diagnose", self.folder / "app-full-release-test.apk")
        self.assertIn("fingerprints match", result)
        self.assertNotIn("XY_", result)
        self.assertEqual(len(self.copies), 2)

    def test_only_one_authorized_target_with_unambiguous_transport(self):
        for listing in ("", "fake-identifier device", self.device + "\nother device transport_id:7",
                        self.device + " transport_id:9", self.device.replace("42", "0"),
                        self.device.replace("42", "2.5"), self.device.replace("42", "-1"),
                        self.device.replace(" device ", " offline "), self.device.replace(" device ", " unauthorized ")):
            with self.subTest(listing=listing), patch.object(check, "run", side_effect=self.command):
                self.device = listing
                with self.assertRaises(SystemExit) as failure:
                    check.PhoneTarget.select(Path("adb"))
                self.assertNotIn("fake-identifier", str(failure.exception))

    def test_selector_conflict_stops_before_phone_access(self):
        with patch.dict(os.environ, {"ANDROID_SERIAL": "another-identifier"}), \
                patch.object(check, "run", side_effect=self.command) as calls, self.assertRaises(SystemExit):
            check.PhoneTarget.select(Path("adb"))
        calls.assert_called_once_with(Path("adb"), "devices", "-l")

    def test_sdk_discovery_binds_the_transport_only_in_phone_mode(self):
        suffix = ".exe" if os.name == "nt" else ""
        adb = self.folder / "platform-tools" / ("adb" + suffix)
        bt = self.folder / "build-tools/35.0.0"
        for file in (adb, bt / ("aapt" + suffix), bt / "lib/apksigner.jar"):
            file.parent.mkdir(parents=True, exist_ok=True)
            file.touch()
        with patch.dict(os.environ, {"ANDROID_HOME": str(self.folder)}), \
                patch.object(check.shutil, "which", return_value=sys.executable), \
                patch.object(check, "run", side_effect=["List of devices attached\n" + self.device,
                                                       "device", "32"]) as calls:
            self.assertIsNone(check.tools(require_adb=False).adb)
            calls.assert_not_called()
            sdk = check.tools()
        self.assertEqual(sdk.phone_api, 32)
        self.assertEqual(calls.call_count, 3)
        self.assertEqual(calls.call_args_list[0].args, (adb, "devices", "-l"))
        self.assertEqual(calls.call_args_list[1].args, (adb, "-t", "42", "get-state"))
        self.assertEqual(calls.call_args_list[2].args, (adb, "-t", "42", "shell", "getprop", "ro.build.version.sdk"))
        self.assertNotIn("fake-identifier", repr(sdk))
