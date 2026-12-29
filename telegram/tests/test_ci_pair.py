"""Synthetic files only. No Telegram or GitHub connections."""
from contextlib import redirect_stdout
from hashlib import sha256
from io import StringIO
from pathlib import Path
import json
import sys
import tempfile
import unittest
from unittest.mock import patch

import check_ci_pair as check


class PairTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name) / "XyperOTA-debug-apk"
        self.folder.mkdir()
        self.run = dict(id=123, head_sha="a" * 40, run_number=17, path=".github/workflows/build.yml",
                        status="completed", conclusion="success", event="push", head_branch="main",
                        repository={"full_name": check.REPO}, head_repository={"full_name": check.REPO})
        self.full, self.play = ("XyperOTA-0.9.1-test-17.apk", "XyperOTA-0.9.1-play-test-17.apk")
        self.sums = self.folder / "SHA256.txt"
        for name, payload in [(self.play, b"play"), (self.full, b"full!")]:
            (self.folder / name).write_bytes(payload)
            with self.sums.open("a") as out:
                out.write(f"{sha256(payload).hexdigest()}  out/{name}\n")

    def review(self, **changes):
        return check.review(dict(self.run, **changes), 123, "a" * 40, "0.9.1", self.folder)

    def test_play_first_still_verifies_both(self):
        self.assertEqual(self.review(), {"Full": 5, "Play": 4})

    def test_wrong_source_stops(self):
        for key, value in (("id", 456), ("run_number", 18), ("head_sha", "b" * 40), ("event", "pull_request"),
                           ("path", ".github/workflows/ci.yml"), ("head_branch", "other"), ("status", "in_progress"),
                           ("conclusion", "failure"), ("head_repository", {}), ("repository", {})):
            with self.subTest(key=key), self.assertRaises(ValueError):
                self.review(**{key: value})

    def test_missing_or_extra_file_stops(self):
        extra = self.folder / "old.apk"
        extra.write_bytes(b"old")
        with self.assertRaises(ValueError):
            self.review()
        extra.unlink()
        (self.folder / self.full).unlink()
        with self.assertRaises(ValueError):
            self.review()

    def test_hashes_cannot_be_repeated_or_omitted(self):
        a, b = self.sums.read_text().splitlines()
        for value in (a, a + "\n" + a, a + "\n" + a[:64] + b[64:], a + "\n" + b.replace("out/", "../")):
            self.sums.write_text(value)
            with self.assertRaises(ValueError):
                self.review()

    def test_changed_bytes_in_either_edition_stop(self):
        for name in (self.play, self.full):
            file = self.folder / name
            old = file.read_bytes()
            file.write_bytes(old.upper())
            with self.assertRaisesRegex(ValueError, "checksum mismatch"):
                self.review()
            file.write_bytes(old)

    def test_link_in_place_of_regular_apk_stops(self):
        real = self.folder.parent / "other"
        (self.folder / self.full).rename(real)
        (self.folder / self.full).symlink_to(real)
        with self.assertRaises(ValueError):
            self.review()

    def test_one_oversized_edition_blocks_the_pair(self):
        meta = self.folder.parent / "run.json"
        meta.write_text(json.dumps(self.run))
        args = ["check", str(meta), str(self.folder), "--run-id", "123", "--commit", "a"*40, "--version", "0.9.1"]
        with patch.object(check, "LIMIT", 4), patch.object(sys, "argv", args), redirect_stdout(StringIO()), \
                self.assertRaisesRegex(SystemExit, "per-file limit"):
            check.main()
