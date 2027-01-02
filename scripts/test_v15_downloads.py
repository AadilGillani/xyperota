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
        self.assertEqual(len(records), 19)
        for digest, record in records.items():
            with self.subTest(digest=digest):
                self.assertEqual(app.identify(digest.upper(), record["bytes"]), record)
                self.assertTrue(record["sources"])
                self.assertTrue(all(set(s) == {"run", "commit", "artifact"} for s in record["sources"]))
                with self.assertRaises(ValueError):
                    app.identify(digest, record["bytes"] + 1)

    def test_separate_sandboxes_never_describe_a_production_update(self):
        for digest, size, package, artifact in (
            ("049ca211697c7f10821ef6c78aba02b46aa0ad423a68603530f88506bdf4bb9f", 82839856, "com.aadil.turboenhancer.full.debug", 18285734646),
            ("cfd534d00f5413e839c9023b702dff735129d517d1cb16a6d37b210c735c834e", 66411691, "com.aadil.turboenhancer.debug", 18287161398),
        ):
            with self.subTest(package=package):
                row = app.identify(digest, size)
                self.assertEqual((package, 30, app.PUBLIC_TEST),
                                 (row["sandbox_package"], row["code"], row["certificate_sha256"]))
                self.assertEqual([{"run": 52861962868, "commit": "94b074b", "artifact": artifact}], row["sources"])
                text = self.cli("--sha256", digest.upper())
                self.assertIn(f"Separate debug sandbox ({package})", text)
                self.assertIn("cannot update the original app", text)
                self.assertIn("public test certificate", text)
                self.assertNotIn("XY_", text)

    def test_older_debug_file_with_production_id_is_not_a_sandbox(self):
        text = self.cli("--sha256", "6131c76d2ae00d9f609c50b966b76fc3ed604c605680b9f4925a34e063ae652a")
        self.assertNotIn("sandbox", text.lower())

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

    def test_foundation_debug_apks_are_distinct_and_identified_as_test_only(self):
        for digest, edition, size in (
            ("6131c76d2ae00d9f609c50b966b76fc3ed604c605680b9f4925a34e063ae652a", "Full", 79776745),
            ("77b895bbee549d70890ec69329733458555c66caba094bfedd37f8e72069f851", "Play", 63364997),
        ):
            with self.subTest(edition=edition):
                row = app.identify(digest, size)
                self.assertEqual((edition, 18), (row["edition"], row["code"]))
                self.assertEqual(app.PUBLIC_TEST, row["certificate_sha256"])
                output = self.cli("--sha256", digest.upper())
                for expected in ("52622123236", "258f55b", "18187082850", "public test certificate",
                                 "Keep the installed copy", "upgrade compatibility remain unknown"):
                    self.assertIn(expected, output)
                self.assertNotIn("XY_", output)

    def test_foundation_archive_is_not_either_edition(self):
        digest = "6caea8f387b2417d3dc10b499467990222cc92434692beb798f4ea596ff1e303"
        self.assertEqual("ZIP", app.identify(digest, 41688517)["edition"])
        output = self.cli("--sha256", digest)
        self.assertIn("Archive only", output)
        self.assertNotIn("code 18", output)
        self.assertNotIn("Debug APK with", output)

    def test_certificate_digest_does_not_identify_a_download(self):
        self.assertIsNone(app.identify(app.PUBLIC_TEST))
        with self.assertRaisesRegex(SystemExit, "Unknown download"):
            self.cli("--sha256", app.PUBLIC_TEST)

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

    def test_archived_assets_have_unambiguous_file_metadata(self):
        data = json.loads(app.ARCHIVE.read_bytes())
        self.assertEqual("AadilGillani/xyperota", data["repository"])
        self.assertEqual("2027-01-02", data["date"])
        ids, tags = set(), set()
        counts = {"sandbox": 0, "unsigned": 0, "test": 0}
        for digest, row in data["files"].items():
            self.assertRegex(digest, r"^[a-f0-9]{64}$")
            self.assertGreater(row["bytes"], 1024)
            self.assertEqual(row, app.archive_match(digest.upper(), row["bytes"]))
            with self.assertRaisesRegex(ValueError, "size"):
                app.archive_match(digest, row["bytes"] + 1)
            counts[row["kind"]] += 1
            self.assertTrue(row["assets"])
            for item in row["assets"]:
                self.assertNotIn(item["id"], ids)
                self.assertIs(type(item["id"]), int)
                self.assertRegex(item["tag"], r"^(ci-[0-9]+|test-build)$")
                self.assertRegex(item["name"], r"^[A-Za-z0-9.-]+[.]apk$")
                self.assertEqual(row["kind"] == "unsigned", item["name"].endswith("-UNSIGNED.apk"))
                self.assertEqual(row["kind"] == "sandbox", item["name"].endswith("-DEBUG-SANDBOX.apk"))
                ids.add(item["id"])
                tags.add(item["tag"])
        self.assertEqual((175, 90), (len(ids), len(tags)))
        self.assertEqual({"sandbox": 24, "unsigned": 28, "test": 54}, counts)

    def test_earlier_reference_and_archive_sizes_agree(self):
        original = json.loads(app.CATALOG.read_bytes())
        combined = json.loads(app.ARCHIVE.read_bytes())["files"]
        shared = original.keys() & combined.keys()
        self.assertEqual(13, len(shared))
        self.assertEqual(109, len(combined.keys() | {k for k, v in original.items() if v["edition"] != "ZIP"}))
        for h in shared:
            self.assertEqual(original[h]["bytes"], combined[h]["bytes"])
            self.assertEqual("sandbox" if "sandbox_package" in original[h] else "test", combined[h]["kind"])

    def test_unchanged_bytes_do_not_identify_a_unique_release(self):
        files = json.loads(app.ARCHIVE.read_bytes())["files"]
        pair = [h for h, row in files.items() if any(a["tag"] == "test-build" for a in row["assets"])]
        self.assertEqual(2, len(pair))
        for h in pair:
            result = self.cli("--sha256", h)
            self.assertIn("28 matching assets", result)
            self.assertIn("test-build / asset", result)
            self.assertIn("Earlier Actions reference", result)
            self.assertIn("remain unknown", result)

    def test_unsigned_and_sandbox_files_have_distinct_warnings(self):
        for h, row in json.loads(app.ARCHIVE.read_bytes())["files"].items():
            if row["kind"] == "test":
                continue
            result = self.cli("--sha256", h.upper())
            self.assertIn("Do not install" if row["kind"] == "unsigned" else "cannot update", result)
            if app.identify(h) is None:
                self.assertNotIn("Version from the reference APK manifest", result)
            else:
                self.assertEqual("sandbox", row["kind"])
                self.assertIn("Version from the reference APK manifest", result)
                self.assertIn("Separate debug sandbox", result)

    def test_archived_lookup_uses_bytes_and_ignores_selected_name(self):
        raw = b"synthetic unsigned example"
        h = app.sha256(raw).hexdigest()
        asset = {"name": "qa-UNSIGNED.apk", "id": 1, "tag": "ci-1"}
        row = {"bytes": len(raw), "assets": [asset], "kind": "unsigned"}
        snapshot = json.dumps({"files": {h: row}}).encode()
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "production.apk"
            apk.write_bytes(raw)
            archive = Path(folder) / "archive.json"
            archive.write_bytes(snapshot)
            with patch.object(app, "ARCHIVE", archive), patch.object(app, "ARCHIVE_SHA256", app.sha256(snapshot).hexdigest()):
                self.assertIn("Do not install", self.cli(apk))
                apk.write_bytes(raw.upper())
                with self.assertRaisesRegex(SystemExit, "Unknown download"):
                    self.cli(apk)

    def test_mismatched_snapshot_stops_but_legacy_kit_still_works(self):
        h = "d1e46c91ba3d677b51a8180e0cb88f1c70ce50c5fd65b5ceb6da956e8a6df1af"
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "missing.json"
            with patch.object(app, "ARCHIVE", path):
                self.assertIn("52172252615", self.cli("--sha256", h))
                path.write_bytes(b"{}")
                with self.assertRaisesRegex(SystemExit, "snapshot changed"):
                    self.cli("--sha256", h)
