"""Use synthetic files only. No Android SDK, network or device required."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from check_unsigned_snapshot import EXCLUDED, check_files


class FilesTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.folder = self.root / "app"
        self.folder.mkdir()
        self.file = self.folder / "example.txt"
        self.file.write_bytes(b"original\n")
        self.git("init", "-q")
        self.git("add", "app")
        self.git("-c", "user.email=test@example.invalid", "-c", "user.name=fixture",
                 "-c", "commit.gpgsign=false", "commit", "-qm", "fixture")
        self.records = {b"app/example.txt": (b"100644", self.git("hash-object", "app/example.txt").strip()),
                        EXCLUDED: (b"100644", b"0"*40)}

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root)

    def verify(self):
        return check_files(self.root, self.records)

    def test_sparse_clean(self):
        self.assertEqual(1, self.verify())

    def test_extra_ignored_input(self):
        with (self.root / ".git/info/exclude").open("a") as f:
            f.write("\n*.kt\n")
        (self.folder / "new.kt").write_bytes(b"")
        with self.assertRaisesRegex(SystemExit, "untracked"):
            self.verify()

    def test_modified_and_staged(self):
        self.file.write_bytes(b"changed\n")
        with self.assertRaisesRegex(SystemExit, "contents"):
            self.verify()
        self.git("add", "app")
        with self.assertRaisesRegex(SystemExit, "contents"):
            self.verify()

    def test_indirect_or_missing(self):
        self.file.rename(self.folder / "other.txt")
        with self.assertRaisesRegex(SystemExit, "Missing"):
            self.verify()
        self.file.symlink_to("other.txt")
        with self.assertRaisesRegex(SystemExit, "indirect"):
            self.verify()

    def test_unexpected_excluded_path(self):
        (self.root / EXCLUDED.decode()).mkdir()
        with self.assertRaisesRegex(SystemExit, "sparse"):
            self.verify()
