"""Exercise the phone helper against Build Tools output from manifest-only unsigned fixtures."""
from copy import deepcopy
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from xml.etree import ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import check_v15_packages as pair
import v15_baseline as phone
from test_v15_packages import fixture


def variants():
    code = os.environ.get("CODE", "18")
    full, play = fixture(True, False, code), fixture(False, False, code)
    yield "Full unchanged", full, True
    yield "Play unchanged", play, True
    for template in (full, play):
        for marker in ("requiredSplitTypes", "splitTypes", "uses-split", "splitName",
                       "isSplitRequired", "explicit-false"):
            root = deepcopy(template)
            if marker == "uses-split":
                root.insert(1, ET.Element(marker, {pair.ANDROID + "name": "extra"}))
            elif marker == "splitName":
                root.find("application/activity").set(pair.ANDROID + marker, "extra")
            elif marker in ("isSplitRequired", "explicit-false"):
                root.find("application").set(pair.ANDROID + "isSplitRequired",
                                             "false" if marker == "explicit-false" else "true")
            else:
                root.set(pair.ANDROID + marker, "base__density")
            yield "standalone " + marker + " " + root.get("package"), root, marker == "explicit-false"
    for name in sorted(pair.FULL_ONLY):
        for mutation in ("missing", "capped", "duplicate", "in-play"):
            root = deepcopy(full)
            node = next(n for n in root.findall("uses-permission") if n.get(pair.ANDROID + "name") == name)
            if mutation == "missing":
                root.remove(node)
            elif mutation == "capped":
                node.set(pair.ANDROID + "maxSdkVersion", "34")
            elif mutation == "duplicate":
                ET.SubElement(root, "uses-permission-sdk-23", {pair.ANDROID + "name": name})
            else:
                root = deepcopy(play)
                root.append(deepcopy(node))
            yield name + " " + mutation, root, False
    restricted = deepcopy(full)
    next(n for n in restricted if n.get(pair.ANDROID + "name") == phone.USAGE).tag = "uses-permission-sdk-23"
    yield "SDK-only Usage Access", restricted, False
    for template in (full, play):
        for tag in ("uses-permission", "uses-permission-sdk-23"):
            root = deepcopy(template)
            ET.SubElement(root, tag, {pair.ANDROID + "name": "android.permission.MANAGE_EXTERNAL_STORAGE"})
            yield "all-files " + tag + " in " + root.get("package"), root, False
    limited = deepcopy(full)
    node = ET.SubElement(limited, "uses-permission", {pair.ANDROID + "name": "android.permission.READ_EXTERNAL_STORAGE"})
    node.set(pair.ANDROID + "maxSdkVersion", "32")
    yield "unrelated limited permission", limited, True

    for change in ("missing", "exported", "implicit", "disabled", "duplicate", "in-play", "enabled"):
        root = deepcopy(full)
        app = root.find("application")
        receiver = app.find("receiver")
        if change == "missing":
            app.remove(receiver)
        elif change == "exported":
            receiver.set(pair.ANDROID + "exported", "true")
        elif change == "implicit":
            del receiver.attrib[pair.ANDROID + "exported"]
        elif change == "duplicate":
            app.append(deepcopy(receiver))
        elif change == "in-play":
            root = deepcopy(play)
            root.find("application").append(deepcopy(receiver))
        else:
            receiver.set(pair.ANDROID + "enabled", str(change == "enabled").lower())
        yield "receiver " + change, root, change == "enabled"
    for root in (deepcopy(full), deepcopy(play)):
        ET.SubElement(root.find("application"), "receiver", {
            pair.ANDROID + "name": "demo.OtherReceiver",
            pair.ANDROID + "enabled": "false", pair.ANDROID + "exported": "false",
        })
        yield "unrelated receiver for " + root.get("package"), root, True

    for template, other in ((full, play), (play, full)):
        pkg, peer = template.get("package"), other.get("package")
        for change in ("shared-provider", "missing-provider", "extra-provider",
                       "shared-permission", "missing-permission", "extra-permission"):
            root = deepcopy(template)
            app = root.find("application")
            if change == "shared-provider":
                app.find("provider").set(pair.ANDROID + "authorities", peer + ".androidx-startup")
            elif change == "missing-provider":
                app.remove(app.find("provider"))
            elif change == "extra-provider":
                ET.SubElement(app, "provider", {pair.ANDROID + "authorities": pkg + ".extra"})
            elif change == "shared-permission":
                root.find("permission").set(pair.ANDROID + "name", peer + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
            elif change == "missing-permission":
                root.remove(root.find("permission"))
            else:
                ET.SubElement(root, "permission", {pair.ANDROID + "name": pkg + ".extra"})
            yield change + " " + pkg, root, False
    for template, peer in ((full, play), (play, full)):
        for change in ("removed", "hidden", "disabled", "split-filters", "wrong-scheme", "restricted-path",
                       "missing-browsable", "other-launcher", "other-callback", "reordered"):
            root = deepcopy(template)
            app = root.find("application")
            main = app.find("activity")
            launcher, callback = main.findall("intent-filter")
            if change == "removed":
                app.remove(main)
            elif change == "hidden":
                main.set(pair.ANDROID + "exported", "false")
            elif change == "disabled":
                main.set(pair.ANDROID + "enabled", "false")
            elif change == "split-filters":
                category = launcher.find("category")
                launcher.remove(category)
                callback.append(category)
            elif change == "wrong-scheme":
                callback.find("data").set(pair.ANDROID + "scheme", peer.get("package"))
            elif change == "restricted-path":
                callback.find("data").set(pair.ANDROID + "path", "/other")
            elif change == "missing-browsable":
                callback.remove(callback.findall("category")[1])
            elif change in ("other-launcher", "other-callback"):
                alias = ET.SubElement(app, "activity-alias", {
                    pair.ANDROID + "name": "demo.Alias", pair.ANDROID + "exported": "true",
                    pair.ANDROID + "targetActivity": main.get(pair.ANDROID + "name"),
                })
                alias.append(deepcopy(launcher if change == "other-launcher" else callback))
            elif change == "reordered":
                main[:] = [callback, launcher]
                callback[:] = list(reversed(callback))
            yield "entry points " + change + " " + root.get("package"), root, change == "reordered"

    combined = deepcopy(full)
    app = combined.find("application")
    first, second = app.findall("provider")
    key = pair.ANDROID + "authorities"
    first.set(key, first.get(key) + ";" + second.get(key))
    app.remove(second)
    yield "combined Full authorities", combined, True


def main():
    sdk = Path(os.environ["ANDROID_HOME"])
    tools = sdk / "build-tools/35.0.0"
    platform = sdk / "platforms/android-35/android.jar"
    ET.register_namespace("android", pair.ANDROID[1:-1])
    with tempfile.TemporaryDirectory() as work:
        manifest = Path(work) / "AndroidManifest.xml"
        for number, (label, root, expected) in enumerate(variants(), 1):
            package = root.get("package")
            full = package == phone.PACKAGES["FULL"]
            # The XML-only unit fixtures omit class names. AAPT2 requires a name per provider.
            for index, provider in enumerate(root.findall("application/provider")):
                provider.set(pair.ANDROID + "name", f"{package}.FixtureProvider{index}")
            # Compile the same manifest that the paired XML check examines.
            try:
                other = fixture(not full, False, os.environ.get("CODE", "18"))
                left, right = (root, other) if full else (other, root)
                pair.check_pair(left, right, False)
            except ValueError as error:
                if expected or (label.startswith("standalone ") and "split" not in str(error)):
                    raise
            else:
                if not expected:
                    raise SystemExit(f"Paired check unexpectedly allowed {label}")
            ET.ElementTree(root).write(manifest, encoding="utf-8", xml_declaration=True)
            apk = Path(work) / f"manifest-{number}.apk"
            subprocess.run([tools / "aapt2", "link", "-I", platform, "--manifest", manifest, "-o", apk], check=True)
            tree = phone.run(tools / "aapt", "dump", "xmltree", apk, "AndroidManifest.xml")
            try:
                phone.require_release_contract(tree)
                phone.require_edition_permissions(tree, package)
                phone.require_installer_receiver(tree, package)
                phone.require_package_namespaces(tree, package)
                phone.require_compiled_entry_points(tree, package)
            except SystemExit as error:
                reason = "receiver" if label.startswith("receiver ") else "permission"
                if label.startswith("standalone "):
                    reason = "isSplitRequired" if "isSplitRequired" in label else "split"
                if label.startswith("entry points "):
                    reason = "entry points"
                if "-provider " in label:
                    reason = "provider"
                if expected or reason not in str(error):
                    raise
            else:
                if not expected:
                    raise SystemExit(f"Phone check unexpectedly allowed {label}")
            print(f"Compiled manifest check passed for {label}")


if __name__ == "__main__":
    main()
