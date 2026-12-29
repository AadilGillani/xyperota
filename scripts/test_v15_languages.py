"""Keep the Android language list, accessible picker and bundled translations in sync."""
from pathlib import Path
import re
import unittest
from xml.etree import ElementTree as ET

MAIN = Path(__file__).resolve().parents[1] / "app/src/main"
RES = MAIN / "res"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def strings(folder):
    entries = ET.parse(RES / folder / "app_language.xml").getroot()
    values = {item.get("name"): item.text for item in entries}
    if len(entries) != len(values) or not all(v and v.strip() for v in values.values()):
        raise ValueError("Duplicate or blank translation in " + folder)
    return values


class AppLanguages(unittest.TestCase):
    def test_locale_config_is_bound_and_matches_picker(self):
        app = ET.parse(MAIN / "AndroidManifest.xml").find("application")
        self.assertEqual("@xml/locales_config", app.get(ANDROID + "localeConfig"))
        self.assertEqual("true", app.get(ANDROID + "supportsRtl"))
        config = ET.parse(RES / "xml/locales_config.xml").getroot()
        tags = [node.get(ANDROID + "name") for node in config]
        self.assertEqual(["en", "ur", "hi", "ar", "zh-Hans", "tr"], tags)
        picker = (MAIN / "java/com/aadil/novaupdater/ui/LanguageSetting.kt").read_text()
        self.assertEqual([""] + tags, re.findall(r'"([a-zA-Z-]*)" to ', picker))

    def test_all_packs_have_the_same_keys_and_localized_nav(self):
        default = strings("values")
        for folder in ("values-ur", "values-hi", "values-ar", "values-b+zh+Hans", "values-tr"):
            pack = strings(folder)
            self.assertEqual(default.keys(), pack.keys())
            for key, value in default.items():
                placeholders = lambda text: sorted(re.findall(r"%[0-9]+\$[dsf]", text))
                self.assertEqual(placeholders(value), placeholders(pack[key]), (folder, key))
            for key in ("language", "follow_system", "overview", "apps", "settings", "tools", "community", "updates"):
                self.assertNotEqual(default[key], pack[key])

    def test_all_user_facing_keys_have_a_call_site(self):
        kotlin = "\n".join(p.read_text() for p in (MAIN / "java").rglob("*.kt"))
        used = set(re.findall(r"R\.string\.([a-z_0-9]+)", kotlin))
        self.assertFalse(set(strings("values")) - used)
