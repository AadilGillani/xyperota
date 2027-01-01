from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from pages_build import outputs


class BuildBoundary(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.site = Path(work.name)
        self.home = self.site / "index.html"
        self.home.write_text("site")
        self.wanted = {"index.html"}

    def test_site_only(self):
        self.assertEqual(outputs(self.site, self.wanted), {"index.html": self.home})

    def test_extra_file(self):
        (self.site / "app").mkdir()
        (self.site / "app" / "fixture.kt").write_text("synthetic")
        with self.assertRaises(ValueError):
            outputs(self.site, self.wanted)

    def test_omission(self):
        with self.assertRaises(ValueError):
            outputs(self.site, self.wanted | {"privacy.html"})

    def test_unexpected_link(self):
        (self.site / "copy.html").symlink_to(self.home)
        with self.assertRaises(ValueError):
            outputs(self.site, self.wanted | {"copy.html"})
