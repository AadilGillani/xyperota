"""Local controls only. Do not follow URLs or execute HTML."""
from collections import Counter, defaultdict
from unittest.mock import patch
import unittest

from pages_routes import Links, audit, classify, resolve


class SiteRoutes(unittest.TestCase):
    def setUp(self):
        self.names = {"index.html", "roms.html", "decode.html", "phones/demo/index.html", "news.html"}
        self.devices = {"roms.html": {"known", "available"}, "news.html": {"known", "phone-id"}}
        self.ids = defaultdict(Counter)

    def kind(self, page, fragment):
        return classify(page, fragment, self.names, self.ids, self.devices, {"available"})

    def test_clean_and_relative_routes(self):
        self.assertEqual(("roms.html", "known"), resolve("phones/demo/index.html", "../../roms#%6Bnown", self.names))
        self.assertEqual(("phones/demo/index.html", ""), resolve("index.html", "/phones/demo/", self.names))
        self.assertEqual(("index.html", ""), resolve("news.html", "/", self.names))
        self.assertIsNone(resolve("index.html", "https://example.invalid/roms#known", self.names))

    def test_script_markup_is_inert_and_refresh_is_counted(self):
        p = Links("index.html", self.names)
        p.feed("""<script>fetch('/ignored')</script><a href="#a"></a><span id="a"></span>
                  <meta http-equiv="refresh" content="0; url=/news#phone-id">""")
        p.close()
        self.assertEqual([("index.html", "a"), ("news.html", "phone-id")], p.links)
        self.assertEqual(1, p.ids["a"])

    def test_page_and_static_id_failures(self):
        self.assertEqual("missing_path", self.kind("other.html", "known"))
        self.ids["index.html"]["faq"] = 1
        self.assertEqual("static", self.kind("index.html", "faq"))
        self.ids["index.html"]["faq"] += 1
        self.assertEqual("ambiguous_id", self.kind("index.html", "faq"))

    def test_empty_is_different_from_unknown_or_available(self):
        self.assertEqual("rom_with_rows", self.kind("roms.html", "available"))
        self.assertEqual("rom_empty", self.kind("roms.html", "known"))
        self.assertEqual("unknown_fragment", self.kind("roms.html", "phone-id"))
        self.assertEqual("catalogue", self.kind("news.html", "phone-id"))
        self.assertEqual("unknown_fragment", self.kind("roms.html", "typo"))

    def test_decoder_input_does_not_claim_a_successful_decode(self):
        self.assertEqual("decoder_input", self.kind("decode.html", "OS4.1"))
        self.assertEqual("unknown_fragment", self.kind("decode.html", "OS!"))

    def test_extra_paths_stop_before_opening_content(self):
        with patch("pages_routes.inventory", return_value=self.names | {"app/fixture.kt"}), \
                patch("pages_routes.zipfile.ZipFile", side_effect=AssertionError):
            with self.assertRaises(ValueError):
                audit("not-opened.zip")
