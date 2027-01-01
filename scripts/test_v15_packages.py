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
    main = ET.SubElement(app, "activity", {A + "name": "com.aadil.novaupdater.MainActivity", A + "exported": "true"})
    launcher = ET.SubElement(main, "intent-filter")
    ET.SubElement(launcher, "action", {A + "name": "android.intent.action.MAIN"})
    ET.SubElement(launcher, "category", {A + "name": "android.intent.category.LAUNCHER"})
    auth = ET.SubElement(main, "intent-filter")
    ET.SubElement(auth, "action", {A + "name": "android.intent.action.VIEW"})
    for name in ("DEFAULT", "BROWSABLE"):
        ET.SubElement(auth, "category", {A + "name": "android.intent.category." + name})
    ET.SubElement(auth, "data", {A + "scheme": pkg, A + "host": "auth"})
    ET.SubElement(app, "provider", {A + "authorities": pkg + ".androidx-startup"})
    if full:
        for name in packages.FULL_ONLY:
            ET.SubElement(root, "uses-permission", {A + "name": name})
        ET.SubElement(app, "provider", {A + "authorities": pkg + ".shizuku"})
        ET.SubElement(app, "receiver", {A + "name": packages.RECEIVER, A + "exported": "false"})
    return root


def sdk_tree(root):
    """Render the SDK and application facts in the phone helper's aapt input format."""
    elements = ["E: manifest"]
    for node in root:
        if node.tag in ("uses-sdk", "uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
            elements.append("  E: " + node.tag + " (line=2)")
            if A + "name" in node.attrib:
                elements.append(f'    A: android:name(0x01010003)="{node.get(A + "name")}"')
            for field in ("minSdkVersion", "targetSdkVersion", "maxSdkVersion"):
                if A + field in node.attrib:
                    elements.append(f"    A: android:{field}=(type 0x10){int(node.get(A + field)):#x}")
    for app in root.findall("application"):
        elements.append("  E: application (line=10)")
        for field in ("enabled", "hasCode"):
            if A + field in app.attrib:
                flag = app.get(A + field)
                literal = {"true": "(type 0x12)0xffffffff", "false": "(type 0x12)0x0"}.get(flag, "@0x7f010000")
                elements.append(f"    A: android:{field}={literal}")
    return "\n".join(elements)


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

    def test_launcher_cannot_be_disabled_removed_or_restricted(self):
        for key, value in (("enabled", "false"), ("exported", "false"), ("permission", "demo.access")):
            self.both(lambda r: r.find("application/activity").set(A + key, value))
        self.both(lambda r: r.find("application").remove(r.find("application/activity")))

    def test_queries_and_separate_filters_cannot_supply_the_launcher(self):
        def split(root):
            main = root.find("application/activity")
            launcher, auth = main.findall("intent-filter")
            queries = ET.SubElement(root, "queries")
            declaration = ET.SubElement(queries, "intent")
            declaration.extend(copy.deepcopy(list(launcher)))
            category = launcher.find("category")
            launcher.remove(category)
            auth.append(category)
        self.both(split)

    def test_filter_order_and_unrelated_components_do_not_matter(self):
        def reorder(root):
            main = root.find("application/activity")
            main[:] = list(reversed(main))
            for intent in main:
                intent[:] = list(reversed(intent))
            ET.SubElement(root.find("application"), "activity", {A + "name": "demo.Other", A + "enabled": "false"})
        self.both(reorder, permitted=True)

    def test_browser_callback_is_per_edition(self):
        for key, value in (("host", "elsewhere"), ("scheme", "demo"), ("path", "/restricted")):
            self.both(lambda r: r.find(".//data").set(A + key, value))

    def test_no_platform_ceiling(self):
        self.both(lambda r: r.find("uses-sdk").set(A + "maxSdkVersion", "34"), sdk=True)

    def test_duplicate_sdk_even_if_identical(self):
        self.both(lambda r: r.append(copy.deepcopy(r.find("uses-sdk"))), sdk=True)

    def test_permission_limit_is_local_to_the_permission(self):
        self.both(lambda r: r.find("uses-permission").set(A + "maxSdkVersion", "29"),
                  sdk=True, permitted=True)

    def test_permission_checks_agree_for_both_editions_and_all_tags(self):
        for tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
            for name in packages.FULL_ONLY:
                for variant in ("unchanged", "duplicate", "capped", "missing", "play"):
                    with self.subTest(tag=tag, name=name, variant=variant):
                        full, play = fixture(True, False), fixture(False, False)
                        entry = next(n for n in full if n.get(A + "name") == name)
                        entry.tag = tag
                        if variant == "unchanged":
                            packages.check_pair(full, play, False)
                            for root in (full, play):
                                phone.require_edition_permissions(sdk_tree(root), root.get("package"))
                            continue
                        if variant == "duplicate":
                            ET.SubElement(full, "uses-permission", {A + "name": name})
                        elif variant == "capped":
                            entry.set(A + "maxSdkVersion", "35")
                        elif variant == "missing":
                            full.remove(entry)
                        elif variant == "play":
                            play.append(copy.deepcopy(entry))
                        root = play if variant == "play" else full
                        with self.assertRaises(ValueError):
                            packages.check_pair(full, play, False)
                        with self.assertRaises(SystemExit):
                            phone.require_edition_permissions(sdk_tree(root), root.get("package"))

    def test_candidate_permissions_exclude_usage_and_all_files(self):
        self.assertEqual(packages.FULL_ONLY, {
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.REQUEST_INSTALL_PACKAGES",
        })
        for full in (True, False):
            for tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
                with self.subTest(full=full, tag=tag):
                    root = fixture(full, False)
                    ET.SubElement(root, tag, {A + "name": "android.permission.MANAGE_EXTERNAL_STORAGE"})
                    with self.assertRaisesRegex(ValueError, "all-files permission"):
                        packages.check_edition(root, full, False)
                    with self.assertRaisesRegex(SystemExit, "all-files permission"):
                        phone.require_edition_permissions(sdk_tree(root), root.get("package"))

    def test_usage_access_stops_both_manifest_readers_for_each_edition(self):
        for full in (True, False):
            for tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
                with self.subTest(full=full, tag=tag):
                    root = fixture(full, False)
                    ET.SubElement(root, tag, {A + "name": "android.permission.PACKAGE_USAGE_STATS"})
                    with self.assertRaisesRegex(ValueError, "Usage Access permission"):
                        packages.check_edition(root, full, False)
                    with self.assertRaisesRegex(SystemExit, "Usage Access permission"):
                        phone.require_edition_permissions(sdk_tree(root), root.get("package"))

    def test_nested_permission_is_not_a_manifest_declaration(self):
        root = fixture(True, False)
        ET.SubElement(root.find("application"), "uses-permission", {A + "name": phone.USAGE})
        tree = sdk_tree(root) + '\n    E: uses-permission\n      A: android:name="' + phone.USAGE + '"'
        with self.assertRaisesRegex(ValueError, "permission location"):
            packages.check_edition(root, True, False)
        with self.assertRaisesRegex(SystemExit, "permission location"):
            phone.require_edition_permissions(tree, root.get("package"))

    def test_full_permissions_cannot_be_capped(self):
        for debug in (False, True):
            for name in packages.FULL_ONLY:
                for cap in ("27", "34", "35"):
                    with self.subTest(debug=debug, name=name, cap=cap):
                        full = fixture(True, debug)
                        node = next(n for n in full.findall("uses-permission") if n.get(A + "name") == name)
                        node.set(A + "maxSdkVersion", cap)
                        with self.assertRaises(ValueError):
                            packages.check_pair(full, fixture(False, debug), debug)

    def test_full_permissions_cannot_repeat_between_sdk_tags(self):
        for tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
            for name in packages.FULL_ONLY:
                with self.subTest(tag=tag, name=name):
                    full = fixture(True, False)
                    ET.SubElement(full, tag, {A + "name": name})
                    with self.assertRaises(ValueError):
                        packages.check_pair(full, fixture(False, False), False)

    def test_play_rejects_even_a_capped_full_permission(self):
        for tag in ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m"):
            play = fixture(False, False)
            ET.SubElement(play, tag, {A + "name": "android.permission.REQUEST_INSTALL_PACKAGES",
                                     A + "maxSdkVersion": "27"})
            with self.assertRaises(ValueError):
                packages.check_pair(fixture(True, False), play, False)

    def test_enabled_application_required(self):
        self.both(lambda r: r.find("application").set(A + "enabled", "false"))
        self.both(lambda r: r.find("application").set(A + "enabled", "true"), permitted=True)

    def test_application_flags_agree_with_phone_check(self):
        for field in ("enabled", "hasCode"):
            for value in ("true", "false", "@bool/unknown"):
                self.both(lambda r: r.find("application").set(A + field, value),
                          permitted=value == "true", sdk=True)

    def test_both_checks_require_exactly_one_application(self):
        self.both(lambda r: r.remove(r.find("application")), sdk=True)
        self.both(lambda r: r.append(copy.deepcopy(r.find("application"))), sdk=True)

    def test_phone_does_not_apply_component_flags_to_application(self):
        for full in (True, False):
            tree = sdk_tree(fixture(full, False))
            nested = "\n    E: receiver\n      A: android:enabled(0x0101000e)=(type 0x12)0x0"
            phone.require_release_contract(tree + nested)
            with self.assertRaises(SystemExit):
                phone.require_release_contract(tree + "\n    A: android:enabled=(type 0x12)0x0" + nested)

    def test_phone_rejects_ambiguous_application_boolean(self):
        tree = sdk_tree(fixture(True, False))
        for field in ("enabled", "hasCode"):
            label = f"\n    A: android:{field}="
            ok = label + "(type 0x12)0x1"
            phone.require_release_contract(tree + ok)
            for bad in (ok + ok, label + "(type 0x10)0x1", label + "(type 0x12)0x2"):
                with self.assertRaises(SystemExit):
                    phone.require_release_contract(tree + bad)

    def test_install_receiver_must_be_enabled(self):
        for debug in (False, True):
            full, play = fixture(True, debug), fixture(False, debug)
            receiver = full.find("application/receiver")
            receiver.set(A + "enabled", "false")
            with self.assertRaises(ValueError):
                packages.check_pair(full, play, debug)
            receiver.set(A + "enabled", "true")
            packages.check_pair(full, play, debug)

    def test_missing_or_changed_range(self):
        self.both(lambda r: r.remove(r.find("uses-sdk")), sdk=True)
        for field in ("minSdkVersion", "targetSdkVersion"):
            self.both(lambda r: r.find("uses-sdk").set(A + field, "30"), sdk=True)

    def test_split_or_shared_identity(self):
        for name in ("split", A + "sharedUserId"):
            self.both(lambda r: r.set(name, "example"))

    def test_one_file_contract_rejects_split_declarations_in_either_edition(self):
        for key in ("configForSplit", A + "requiredSplitTypes", A + "splitTypes"):
            self.both(lambda r: r.set(key, "base__density"))
        self.both(lambda r: ET.SubElement(r, "uses-split", {A + "name": "extra"}))
        for node in ("activity", "provider"):
            self.both(lambda r: r.find("application/" + node).set(A + "splitName", "extra"))

    def test_flags_must_be_literal_false_if_declared(self):
        for path, flag in ((".", "isFeatureSplit"), ("application", "isSplitRequired")):
            for value in ("true", "@bool/feature", "false"):
                self.both(lambda r: r.find(path).set(A + flag, value), permitted=value == "false")

    def test_split_words_in_unrelated_metadata_are_harmless(self):
        self.both(lambda r: ET.SubElement(r.find("application"), "meta-data",
                  {A + "name": "requiredSplitTypes", A + "value": "uses-split"}), permitted=True)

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
