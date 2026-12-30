"""Exercise the feed generator in a temporary checkout with local JSON only."""
import json
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from urllib.parse import parse_qs, urlsplit

ROOT = Path(__file__).resolve().parents[1]
CAT = "data/system-apps.json"
FEED = "system-apps/feed.json"
TOOL = "tools/update_system_apps.py"
PKG = "example.reader"
ROW = {"package": PKG, "name": "Reader", "version": "2.0+1", "date": "2026-12-28"}
OWN = "https://xyperota.app/system-apps/download/example.reader/2.0%2B1.apk"


class FeedTest(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        for rel in (CAT, FEED, TOOL):
            dest = self.root / rel
            dest.parent.mkdir(exist_ok=True)
            shutil.copyfile(ROOT / rel, dest)
        self.before = self.snapshot()
        self.initial = self.read(FEED)["items"]

    def snapshot(self):
        return [(self.root / path).read_bytes() for path in (CAT, FEED)]

    def read(self, path):
        return json.loads((self.root / path).read_bytes())

    def write(self, path, data):
        (self.root / path).write_text(json.dumps(data), encoding="utf-8")

    def generate(self, updates, fail=False):
        self.write("fixture.json", updates)
        result = subprocess.run([sys.executable, "-IB", TOOL, "fixture.json"],
                                cwd=self.root, capture_output=True, timeout=10)
        self.assertEqual(result.returncode != 0, fail)

    def added(self):
        app, = [a for a in self.read(CAT)["apps"] if a["package"] == PKG]
        return app["versions"][0], next(i for i in self.read(FEED)["items"] if i["package"] == PKG)

    def test_existing_selection_refreshes_only_from_catalogue(self):
        feed = self.read(FEED)
        for item in feed["items"]:
            item.update(region="obsolete", date="1970-01-01", size_mb=1)
        self.write(FEED, feed)
        self.generate([dict(feed["items"][0], region="incoming", date="2099-12-31")])
        self.assertEqual(self.initial, self.read(FEED)["items"])

    def test_empty_content_digest_cannot_enable_a_link(self):
        from hashlib import sha256
        self.generate([ROW])
        data = self.read(CAT)
        app = next(a for a in data["apps"] if a["package"] == PKG)
        app["versions"][0].update(download_url=OWN, sha256=sha256(b"").hexdigest().upper(),
                                  download_status="verified")
        self.write(CAT, data)
        self.generate([])
        self.assertIsNone(self.added()[1]["download_url"])

    def test_empty_input_is_byte_identical(self):
        self.generate([])
        self.assertEqual(self.before, self.snapshot())

    def test_only_new_rows_extend_the_existing_selection(self):
        self.generate([ROW, ROW])
        rows = self.read(FEED)["items"]
        self.assertEqual(len(rows), len(self.initial)+1)
        self.assertEqual([item for item in rows if item["package"] != PKG], self.initial)
        first = self.snapshot()
        self.generate([ROW])
        self.assertEqual(self.snapshot(), first)

    def test_version_query_round_trips_plus_sign(self):
        self.generate([ROW])
        _, item = self.added()
        url = urlsplit(item["page_url"])
        self.assertEqual((url.scheme, url.netloc), ("https", "xyperota.app"))
        self.assertEqual(parse_qs(url.query), {"package": [PKG], "version": ["2.0+1"]})

    def test_source_link_is_not_a_public_download(self):
        self.generate([dict(ROW, download_url="https://www.apkmirror.com/example.apk")])
        version, item = self.added()
        self.assertIsNone(version["download_url"])
        self.assertIsNone(item["download_url"])
        self.assertEqual("pending_own_server", version["download_status"])
        self.assertEqual(OWN, version["own_download_url"])

    def test_import_cannot_certify_itself(self):
        self.generate([dict(ROW, own_download_url=OWN, download_url=OWN,
                            sha256="ab"*32, download_status="verified")])
        version, item = self.added()
        self.assertIsNone(version["download_url"])
        self.assertIsNone(version["sha256"])
        self.assertIsNone(item["download_url"])

    def test_existing_catalogue_evidence_is_required_to_link(self):
        self.generate([ROW])
        data = self.read(CAT)
        app = next(a for a in data["apps"] if a["package"] == PKG)
        version = app["versions"][0]
        version.update(own_download_url=OWN, download_url=OWN, sha256="12"*32, download_status="verified")
        self.write(CAT, data)
        self.generate([])
        self.assertEqual(OWN, self.added()[1]["download_url"])
        for change in ({"sha256": "0"*64}, {"sha256": "bad"}, {"own_download_url": OWN+"?other"},
                       {"download_status": "pending_own_server"}, {"download_url": OWN.replace("2.0", "1.0")}):
            app["versions"][0] = dict(version, **change)
            self.write(CAT, data)
            self.generate([])
            self.assertIsNone(self.added()[1]["download_url"])

    def test_duplicate_catalogue_identity_stops_before_either_write(self):
        data = self.read(CAT)
        data["apps"].append(data["apps"][0])
        self.write(CAT, data)
        before = self.snapshot()
        self.generate([ROW], fail=True)
        self.assertEqual(before, self.snapshot())

    def test_unlisted_or_duplicate_feed_rows_stop_before_writing(self):
        for bad in (self.initial[0], dict(self.initial[0], package=PKG)):
            data = self.read(FEED)
            data["items"] = self.initial + [bad]
            self.write(FEED, data)
            before = self.snapshot()
            self.generate([ROW], fail=True)
            self.assertEqual(before, self.snapshot())

    def test_older_version_can_be_added_without_replacing_the_latest(self):
        self.generate([ROW])
        self.generate([dict(ROW, version="1.9", date="2026-07-01")])
        app, = [a for a in self.read(CAT)["apps"] if a["package"] == PKG]
        self.assertEqual(["2.0+1", "1.9"], [v["version"] for v in app["versions"]])
        self.assertEqual(len(self.initial)+2, len(self.read(FEED)["items"]))

    def test_existing_version_cannot_be_promoted_by_an_import(self):
        self.generate([ROW])
        before = self.snapshot()
        self.generate([dict(ROW, own_download_url=OWN, download_url=OWN,
                            sha256="cd"*32, download_status="verified")])
        self.assertEqual(before, self.snapshot())

    def test_invalid_identity_never_creates_a_partial_import(self):
        self.generate([ROW, dict(ROW, version="invalid version")], fail=True)
        self.assertEqual(self.before, self.snapshot())


if __name__ == "__main__":
    unittest.main()
