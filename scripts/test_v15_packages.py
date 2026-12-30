"""Exercise the paired manifest checker with synthetic Full and Play XML."""
import copy
from os import environ
import unittest
from unittest.mock import patch
from xml.etree import ElementTree as ET

import check_v15_packages as packages
import v15_baseline as phone

A = packages.ANDROID


def fixture(full, debug, code="18"):
    pkg = packages.BASE + (".full" if full else "")
    version = "1.5.0-test.3" + ("" if full else "-play")
    root = ET.Element("manifest", {"package": pkg, A + "versionName": version, A + "versionCode": code})
    ET.SubElement(root, "uses-sdk", {A + "minSdkVersion": "28", A + "targetSdkVersion": "35"})
    ET.SubElement(root, "uses-permission", {A + "name": "android.permission.INTERNET"})
    ET.SubElement(root, "permission", {A + "name": pkg + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"})
    app = ET.SubElement(root, "application", {A + "debuggable": str(debug).lower()})
    ET.SubElement(app, "provider", {A + "authorities": pkg + ".androidx-startup"})
    if full:
        for name in packages.FULL_ONLY:
            ET.SubElement(root, "uses-permission", {A + "name": name})
        ET.SubElement(app, "provider", {A + "authorities": pkg + ".shizuku"})
        ET.SubElement(app, "receiver", {A + "name": packages.RECEIVER, A + "exported": "false"})
    return root


def sdk_tree(root):
    """Render only the SDK-related facts in the phone helper's aapt input format."""
    elements = ["E: manifest"]
    for node in root:
        if node.tag in ("uses-sdk", "uses-permission"):
            elements.append("  E: " + node.tag + " (line=2)")
            for field in ("minSdkVersion", "targetSdkVersion", "maxSdkVersion"):
                if A + field in node.attrib:
                    elements.append(f"    A: android:{field}=(type 0x10){int(node.get(A + field)):#x}")
    return "\n".join(elements + ["  E: application"])


@patch.dict(environ, {"CODE": "18"})
class ManifestPair(unittest.TestCase):
    def both(self, change, *, permitted=False, sdk=False):
        for debug in (False, True):
            for index in (0, 1):
                roots = [fixture(True, debug), fixture(False, debug)]
                with self.subTest(debug=debug, index=index):
                    target = roots[index]
                    change(target)
                    if sdk and not debug:
                        if permitted:
                            phone.require_release_contract(sdk_tree(target))
                        else:
                            with self.assertRaises(SystemExit):
                                phone.require_release_contract(sdk_tree(target))
                    if permitted:
                        packages.check_pair(*roots, debug)
                    else:
                        with self.assertRaises(ValueError):
                            packages.check_pair(*roots, debug)

    def test_unchanged_pair(self):
        self.both(lambda r: None, sdk=True, permitted=True)

    def test_no_platform_ceiling(self):
        self.both(lambda r: r.find("uses-sdk").set(A + "maxSdkVersion", "34"), sdk=True)

    def test_duplicate_sdk_even_if_identical(self):
        self.both(lambda r: r.append(copy.deepcopy(r.find("uses-sdk"))), sdk=True)

    def test_permission_limit_is_local_to_the_permission(self):
        self.both(lambda r: r.find("uses-permission").set(A + "maxSdkVersion", "29"),
                  sdk=True, permitted=True)

    def test_missing_or_changed_range(self):
        self.both(lambda r: r.remove(r.find("uses-sdk")), sdk=True)
        for field in ("minSdkVersion", "targetSdkVersion"):
            self.both(lambda r: r.find("uses-sdk").set(A + field, "30"), sdk=True)

    def test_split_or_shared_identity(self):
        for name in ("split", A + "sharedUserId"):
            self.both(lambda r: r.set(name, "example"))

    def test_application_id_may_not_change(self):
        self.both(lambda r: r.set("package", "example.other"))

    def test_code_and_major_must_match_plan(self):
        self.both(lambda r: r.set(A + "versionCode", "17"))
        self.both(lambda r: r.set(A + "versionCodeMajor", "1"))
        with patch.dict(environ, {"CODE": "42"}):
            packages.check_pair(fixture(True, False, "42"), fixture(False, False, "42"), False)

    def test_install_flags(self):
        for name in ("isSplitRequired", "testOnly"):
            self.both(lambda r: r.find("application").set(A + name, "true"))

    def test_wrong_mode_rejected(self):
        self.both(lambda r: r.find("application").set(A + "debuggable", "unknown"))

    def test_provider_and_permission_collisions(self):
        self.both(lambda r: r.find("application/provider").set(A + "authorities", "example.shared"))
        self.both(lambda r: r.find("permission").set(A + "name", "example.wrong"))

    def test_install_receiver_stays_full_only_and_private(self):
        full, play = fixture(True, False), fixture(False, False)
        receiver = full.find("application/receiver")
        play.find("application").append(copy.deepcopy(receiver))
        with self.assertRaises(ValueError):
            packages.check_pair(full, play, False)
        receiver.set(A + "exported", "true")
        with self.assertRaises(ValueError):
            packages.check_pair(full, fixture(False, False), False)
