"""Offline identification tests. No APK or credentials required."""
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import identify_v15 as app


class DownloadTest(unittest.TestCase):
    def cli(self, *args):
        with patch.object(sys, "argv", ["identify", *map(str, args)]), redirect_stdout(io.StringIO()) as output:
            app.main()
        return output.getvalue()

    def test_exact_catalog_entries_with_source_references(self):
        records = json.loads(app.CATALOG.read_text(encoding="utf-8"))
        self.assertEqual(len(records), 14)
        for digest, record in records.items():
            with self.subTest(digest=digest):
                self.assertEqual(app.identify(digest.upper(), record["bytes"]), record)
                self.assertTrue(record["sources"])
                self.assertTrue(all(set(s) == {"run", "commit", "artifact"} for s in record["sources"]))
                with self.assertRaises(ValueError):
                    app.identify(digest, record["bytes"] + 1)

    def test_three_full_downloads_display_the_same_rounded_size(self):
        records = json.loads(app.CATALOG.read_text(encoding="utf-8"))
        candidates = [r for r in records.values() if r["edition"] == "Full" and
                      f"{r['bytes'] / 1_000_000:.2f}" == "78.07"]
        self.assertEqual(sorted((r["bytes"], r["code"]) for r in candidates),
                         [(78068206, 17), (78068209, 15), (78068210, 17)])

    def test_log_only_record_does_not_claim_manifest_confirmation(self):
        text = self.cli("--sha256", "b09d13fc564d5f2bb311e69bf972473eab57c48be495228661344c2369afc5d1")
        self.assertIn("manifest unverified", text)
        self.assertIn("52101149610", text)

    def test_archive_is_not_a_package(self):
        text = self.cli("--sha256", "cea9816d54cee6935e2f25e0a59156ece1f3557c679ddd8ec530978af7460668")
        self.assertIn("Archive only", text)
        self.assertNotIn("code 16", text)

    def test_one_file_can_have_two_source_runs(self):
        text = self.cli("--sha256", "d1e46c91ba3d677b51a8180e0cb88f1c70ce50c5fd65b5ceb6da956e8a6df1af")
        self.assertIn("52172252615", text)
        self.assertIn("52172236710", text)

    def test_no_byte_count_or_filename_fallback(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "app-full-debug (1).apk"
            path.write_bytes(b"unrecognized")
            self.assertIsNone(app.identify_file(path)[1])
            with self.assertRaisesRegex(SystemExit, "Unknown download"):
                self.cli(path)
        self.assertIsNone(app.identify("0" * 64, 78068210))

    def test_incomplete_hashes_rejected(self):
        for invalid in ("", "z" * 64, "fac75177", "0" * 65):
            with self.assertRaises(ValueError):
                app.identify(invalid)

    def test_changed_file_does_not_yield_a_result(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "app.apk"
            path.write_bytes(b"fixture")
            with patch.object(app, "file_stamp", side_effect=[1, 2]), self.assertRaisesRegex(ValueError, "changed"):
                app.identify_file(path)
