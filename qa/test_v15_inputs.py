"""Offline source and release-manifest checks with synthetic inputs only."""
from pathlib import Path
import unittest
from unittest.mock import patch

import check_v15_inputs as inputs
import rehearse_v15_manifests as rehearsal


def row(path, mode=b"100644", digest=b"1"):
    return mode + b" blob " + digest * 40 + b"\t" + path + b"\0"


class InputsTest(unittest.TestCase):
    base = b"".join(row(p) for p in inputs.REQUIRED)

    def test_qa_or_docs_alone_do_not_change_package_inputs(self):
        self.assertFalse(inputs.compare(inputs.parse(self.base), inputs.parse(
            self.base + row(b"qa/read.py") + row(b"docs/AI_HANDOFF.md") +
            row(b".github/workflows/self-update-qa.yml") + row(b"vercel.json"))))

    def test_changed_wrapper_mode_is_an_input_change(self):
        other = self.base.replace(row(b"gradlew"), row(b"gradlew", b"100755"))
        self.assertEqual({"build inputs": 1}, inputs.compare(inputs.parse(self.base), inputs.parse(other)))

    def test_changes_across_groups_are_counted_in_both_directions(self):
        more = self.base + row(b"app/src/test/old.kt") + row(b"app/src/main/new.xml") + row(b"buildSrc/new.kt")
        other = self.base + row(b"app/src/full/AndroidManifest.xml") + row(b"scripts/a.py")
        other = other.replace(row(inputs.RELEASE), row(inputs.RELEASE, digest=b"a"))
        expected = {"app tests": 1, "main sources": 1, "other app inputs": 1, "build inputs": 1,
                    "release workflow": 1, "scripts": 1}
        for a, b in ((more, other), (other, more)):
            self.assertEqual(expected, inputs.compare(inputs.parse(a), inputs.parse(b)))

    def test_path_bytes_and_rename_are_preserved(self):
        a = inputs.parse(self.base + row(b"app/src/main/a\nb\tc"))
        b = inputs.parse(self.base + row(b"app/src/main/a\nb\td"))
        self.assertEqual({"main sources": 2}, inputs.compare(a, b))

    def test_reject_missing_duplicate_or_linked_entries(self):
        for raw in (b"", self.base * 2, self.base + row(b"app/linked", mode=b"120000"),
                    self.base.replace(row(inputs.RELEASE), b"")):
            with self.assertRaises(ValueError):
                inputs.parse(raw)

    def test_no_branch_or_partial_commit(self):
        for value in ["HEAD", "f4d995f", "--help", "f" * 41, "x" * 40]:
            with self.assertRaises(ValueError):
                inputs.read(value)


class ManifestRehearsalTest(unittest.TestCase):
    def test_require_higher_simulated_code(self):
        with patch.object(rehearsal.phone, "run") as run:
            for code in [15, 18, 20]:
                with self.assertRaises(ValueError):
                    rehearsal.check("aapt", Path("."), code)
            run.assert_not_called()

    def test_both_editions_and_release_checks(self):
        with patch("builtins.print"), patch.object(rehearsal.phone, "run", side_effect=["Full", "tree1", "Play", "tree2"]), \
                patch.object(rehearsal.phone, "manifest_version", return_value=19) as verify:
            rehearsal.check("aapt", Path("."), 19)
        self.assertEqual(2, verify.call_count)
        for call, package in zip(verify.call_args_list, rehearsal.phone.PACKAGES.values()):
            self.assertEqual((package, 19), call.args[2:])
            self.assertEqual({"release": True}, call.kwargs)

    def test_long_version_drift_stops(self):
        with patch.object(rehearsal.phone, "run", return_value="fixture"), \
                patch.object(rehearsal.phone, "manifest_version", return_value=(1 << 32) + 19):
            with self.assertRaises(ValueError):
                rehearsal.check("aapt", Path("."), 19)
