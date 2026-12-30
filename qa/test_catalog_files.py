"""Offline catalogue checks using synthetic bytes only."""
import hashlib
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
from audit_catalog_files import audit


class FileReview(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.path = self.root / "example.app" / "2+1.apk"
        self.path.parent.mkdir()
        self.body = b"test fixture"
        self.url = "https://xyperota.app/system-apps/download/example.app/2%2B1.apk"
        self.row = dict(version="2+1", own_download_url=self.url, download_status="pending_own_server",
                        download_url=None, sha256=None)
        self.app = dict(package="example.app", versions=[self.row])
        self.data = dict(apps=[self.app, dict(package="empty.app", versions=[])])
        self.item = dict(kind="system_app", package="example.app", version="2+1", download_url=None,
                         page_url="https://xyperota.app/system-apps/version.html?package=example.app&version=2%2B1")
        self.feed = dict(items=[self.item])

    def mark(self):
        self.row.update(download_status="verified", download_url=self.url,
                        sha256=hashlib.sha256(self.body).hexdigest().upper())
        self.item["download_url"] = self.url

    def test_pending_has_no_file_or_network_lookup(self):
        with patch("urllib.request.urlopen", side_effect=AssertionError), \
                patch("audit_catalog_files.local_digest", side_effect=AssertionError):
            result = audit(self.data, self.feed, self.root)
        self.assertEqual((2, 1, 1, 0), tuple(result[k] for k in ("apps", "versions", "pending", "eligible_metadata")))
        self.assertEqual(["empty.app"], result["without_versions"])

    def test_eligible_metadata_does_not_imply_local_files(self):
        self.mark()
        self.assertIsNone(audit(self.data, self.feed)["exact_local_matches"])
        self.assertEqual([["example.app", "2+1"]], audit(self.data, self.feed, self.root)["missing_local_files"])

    def test_correct_file_and_no_publication_inference(self):
        self.mark()
        self.path.write_bytes(self.body)
        result = audit(self.data, self.feed, self.root)
        self.assertEqual(1, result["exact_local_matches"])
        self.assertIn("unverified", result["scope"])
        self.assertEqual(self.body, self.path.read_bytes())

    def test_same_size_substitution_or_empty_file(self):
        self.mark()
        for data in (self.body[::-1], b""):
            self.path.write_bytes(data)
            with self.assertRaises(ValueError):
                audit(self.data, self.feed, self.root)

    def test_stale_feed_and_swapped_version(self):
        for field, value in (("version", "other"), ("page_url", self.url), ("download_url", self.url),
                             ("page_url", self.item["page_url"].replace("%2B", "+"))):
            with self.assertRaises(ValueError):
                audit(self.data, dict(items=[dict(self.item, **{field: value})]))

    def test_stale_feed_metadata_is_not_validated_by_a_correct_url(self):
        for name, value in (("region", "China"), ("size_mb", 42), ("date", "2026-12-20")):
            with self.subTest(name=name):
                with self.assertRaises(ValueError):
                    audit(self.data, dict(items=[dict(self.item, **{name: value})]))
        self.row["region"] = "China"
        with self.assertRaises(ValueError):
            audit(self.data, self.feed)

    def test_duplicate_rows_do_not_overwrite_others(self):
        for rows in (self.app["versions"], self.data["apps"], self.feed["items"]):
            rows.append(rows[0])
            with self.assertRaises(ValueError):
                audit(self.data, self.feed)
            rows.pop()

    def test_wrong_path_or_incomplete_metadata_stops(self):
        for field, value in (("sha256", "0"*64), ("own_download_url", "https://example.org/app.apk"),
                             ("download_url", "https://example.org/app.apk"), ("download_status", "unknown")):
            self.mark()
            self.row[field] = value
            with self.assertRaises(ValueError):
                audit(self.data, dict(items=[]), self.root)
            self.row["own_download_url"] = self.url

    def test_links_are_never_opened(self):
        self.mark()
        real = self.root / "fixture"
        real.write_bytes(self.body)
        self.path.symlink_to(real)
        with self.assertRaises(ValueError):
            audit(self.data, self.feed, self.root)

    def test_malformed_path_components_stop_before_file_access(self):
        self.mark()
        self.row["version"] = "../fixture"
        with patch("audit_catalog_files.local_digest", side_effect=AssertionError), self.assertRaises(ValueError):
            audit(self.data, dict(items=[]), self.root)


if __name__ == "__main__":
    unittest.main()
