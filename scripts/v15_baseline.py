"""Compare XyperOTA APKs locally or read one authorized phone. No installs or uploads."""
import argparse
from contextlib import contextmanager
from dataclasses import dataclass, field
import hashlib
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import tempfile
from typing import NamedTuple, Optional

PACKAGES = {"FULL": "com.aadil.turboenhancer.full", "PLAY": "com.aadil.turboenhancer"}
# Keep the local artifact check aligned with the pinned v15-release-test workflow.
RELEASE_VERSIONS = {PACKAGES["FULL"]: "1.5.0-test.3", PACKAGES["PLAY"]: "1.5.0-test.3-play"}
PUBLIC_TEST = "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f"


@dataclass(frozen=True)
class PhoneTarget:
    """One local ADB session. Never print or persist the device identifier."""
    path: Path
    transport: str
    serial: str = field(repr=False)

    @classmethod
    def select(cls, path):
        lines = run(path, "devices", "-l").splitlines()
        if len(lines) != 2 or lines[0].strip() != "List of devices attached":
            raise SystemExit("STOP. Connect exactly one authorized phone and repeat the check.")
        columns = lines[1].split()
        ids = [c for c in columns[2:] if c.startswith("transport_id:")]
        if (len(columns) < 3 or columns[1] != "device" or len(ids) != 1
                or not re.fullmatch(r"transport_id:[1-9][0-9]{0,18}", ids[0])
                or columns[0] == "unknown" or "?" in columns[0] or "\ufffd" in columns[0]
                or (os.getenv("ANDROID_SERIAL") and os.getenv("ANDROID_SERIAL") != columns[0])):
            raise SystemExit("STOP. Cannot select one phone. Check Platform Tools and USB authorization.")
        return cls(path, ids[0].split(":")[1], columns[0])

    def __call__(self, *args):
        return run(self.path, "-t", self.transport, *args)

    def require_same(self):
        if self.select(self.path) != self:
            raise SystemExit("STOP. Phone connection changed. Repeat the check.")


class Sdk(NamedTuple):
    adb: Optional[PhoneTarget]
    aapt: Path
    java: str
    signer: Path
    phone_api: Optional[int] = None


def run(*args):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, errors="replace")
    if result.returncode:
        raise SystemExit(f"{Path(args[0]).name} failed. Check the SDK, Java and USB authorization. No installation attempted.")
    return result.stdout.strip()


def phone_api(adb):
    if adb("get-state") != "device":
        raise SystemExit("Connect just one authorized device.")
    level = adb("shell", "getprop", "ro.build.version.sdk")
    if not re.fullmatch(r"[1-9][0-9]{1,2}", level) or int(level) < 28:
        raise SystemExit("STOP. Cannot confirm a supported Android API level (28 or newer).")
    return int(level)


def tools(require_adb=True):
    exe = ".exe" if os.name == "nt" else ""
    home = Path.home()
    roots = [os.getenv("ANDROID_HOME"), os.getenv("ANDROID_SDK_ROOT"),
             home / "AppData/Local/Android/Sdk", home / "Library/Android/sdk", home / "Android/Sdk"]
    java = shutil.which("java")
    if not java and os.getenv("JAVA_HOME"):
        java = Path(os.environ["JAVA_HOME"]) / "bin" / ("java" + exe)
    if not java or not Path(java).is_file():
        raise SystemExit("Java 17 is required. Set JAVA_HOME or add Java to PATH.")
    for root in filter(None, roots):
        sdk = Path(root)
        adb = sdk / "platform-tools" / ("adb" + exe)
        versions = (p for p in (sdk / "build-tools").glob("*") if re.fullmatch(r'\d+\.\d+\.\d+', p.name))
        for bt in sorted(versions, key=lambda p: tuple(map(int, p.name.split("."))), reverse=True):
            aapt = bt / ("aapt" + exe)
            signer = bt / "lib/apksigner.jar"
            if (not require_adb or adb.is_file()) and aapt.is_file() and signer.is_file():
                target = PhoneTarget.select(adb) if require_adb else None
                return Sdk(target, aapt, java, signer, phone_api(target) if target else None)
    if not require_adb:
        raise SystemExit("Set ANDROID_HOME to the SDK with Build Tools 35.0.0.")
    raise SystemExit("Set ANDROID_HOME to the SDK with Platform Tools and Build Tools 35.0.0.")


def certificate(apk, sdk, api=None):
    options = [] if api is None else ["--min-sdk-version", api, "--max-sdk-version", api]
    report = run(sdk.java, "-jar", sdk.signer, "verify", "--print-certs", *options, apk)
    # Count signer evidence before validating the digest. A malformed second
    # signer must not disappear because only the first digest was parseable.
    rows = [line.strip() for line in report.splitlines() if line.lstrip().startswith("Signer #")]
    evidence = [line for line in rows if "certificate SHA-256 digest" in line]
    if len(evidence) != 1 or any(not line.startswith("Signer #1 ") for line in rows):
        raise SystemExit("Expected one signer. Stop for a manual review.")
    match = re.fullmatch(r"Signer #1 certificate SHA-256 digest: ([a-fA-F0-9]{64})", evidence[0])
    if not match:
        raise SystemExit("Expected one signer. Stop for a manual review.")
    return match[1].lower()


def manifest_number(tree, field, types, default=None):
    """Read a literal Android integer or boolean from Build Tools' aapt dump xmltree."""
    rows = re.findall(rf"^[ \t]*A: android:{field}\b(.*)$", tree, re.M)
    if not rows and default is not None:
        return default
    if len(rows) == 1:
        match = re.fullmatch(
            r"(?:\(0x[\da-fA-F]+\))?=\(type (0x[\da-fA-F]+)\)(0x[\da-fA-F]{1,8})", rows[0].strip())
        if match and int(match[1], 16) in types:
            return int(match[2], 16)
    raise SystemExit(f"STOP. Cannot verify manifest attribute {field}.")


SPLIT_FLAGS = ("isSplitRequired", "isFeatureSplit")


def check_single_apk(tags, attributes):
    """Both reviewed editions ship one complete file. Reject changes to that layout."""
    markers = {"split", "configForSplit", "android:configForSplit", "android:requiredSplitTypes",
               "android:splitTypes", "android:splitName", "android:sharedUserId"}
    if "uses-split" in tags or not markers.isdisjoint(attributes):
        raise ValueError("Unexpected split declaration or shared user ID in the standalone APK")


def standalone_layout(tree):
    """Read the candidate's app and SDK blocks without applying a release version policy."""
    tags = (tag for _, tag, _ in manifest_elements(tree))
    attrs = re.findall(r"(?m)^[ \t]*A: ([\w:.-]+)", tree)
    try:
        check_single_apk(tags, attrs)
    except ValueError as error:
        raise SystemExit(f"STOP. {error}.") from None
    for field in SPLIT_FLAGS:
        if manifest_number(tree, field, (0x12,), default=0):
            raise SystemExit(f"STOP. The proposed APK has {field} enabled. Keep the installed copy.")
    # Scope maxSdkVersion to uses-sdk. Permissions may have their own SDK limits.
    elements = re.split(r"(?m)^[ \t]*E: ", tree)[1:]
    sdks = [block for block in elements if re.match(r"uses-sdk(?:\s|$)", block)]
    if len(sdks) != 1:
        raise SystemExit("STOP. Cannot confirm a single manifest SDK range.")
    apps = [block for block in elements if re.match(r"application(?:\s|$)", block)]
    if len(apps) != 1:
        raise SystemExit("STOP. Cannot confirm a single application in this APK.")
    # An individual component may be disabled by design. Read only application attributes.
    # Both flags default to true. AAPT typically prints a literal true as all bits set.
    for field in ("enabled", "hasCode"):
        if manifest_number(apps[0], field, (0x12,), default=1) not in (1, 0xffffffff):
            raise SystemExit(f"STOP. The proposed application must have {field} enabled.")
    return apps[0], sdks[0]


def require_diagnostic_candidate(tree, api):
    """A lone file must be usable on its own. The reference may be an older installed base."""
    app, sdk = standalone_layout(tree)
    if manifest_number(app, "testOnly", (0x12,), default=0):
        raise SystemExit("STOP. This APK is marked testOnly. Keep the installed copy.")
    minimum = manifest_number(sdk, "minSdkVersion", (0x10, 0x11))
    if minimum < 1:
        raise SystemExit("STOP. Cannot confirm a valid minimum Android API.")
    if api is not None and minimum > api:
        raise SystemExit(f"STOP. This APK requires Android API {minimum} or newer. "
                         f"The selected API is {api}. Keep the installed copy.")


def require_release_contract(tree):
    """Match check_v15_packages.py for the release-test SDK and package layout."""
    _, sdk = standalone_layout(tree)
    if (manifest_number(sdk, "minSdkVersion", (0x10, 0x11)) != 28
            or manifest_number(sdk, "targetSdkVersion", (0x10, 0x11)) != 35
            or re.search(r"^[ \t]*A: android:maxSdkVersion\b", sdk, re.M)):
        raise SystemExit("STOP. Release test SDK range changed. Check both APKs.")


def literal_name(block, kind, attribute="name"):
    rows = re.findall(rf"^[ \t]*A: android:{attribute}\b(.*)$", block, re.M)
    match = re.fullmatch(r'(?:\(0x[\da-fA-F]+\))?="([^"]+)"(?:[ \t]+\(Raw: "\1"\))?',
                         rows[0].strip()) if len(rows) == 1 else None
    if not match:
        raise SystemExit(f"STOP. Cannot confirm a literal {kind} name.")
    return match[1]


PERMISSION_TAGS = ("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")
USAGE = "android.permission.PACKAGE_USAGE_STATS"
FULL_ONLY = frozenset(("android.permission.REQUEST_INSTALL_PACKAGES",
                       "android.permission.QUERY_ALL_PACKAGES"))


def check_permissions(rows, full):
    """Apply the candidate permission policy to decoded XML and aapt output alike."""
    seen = set()
    for tag, name, capped in rows:
        if not name or not name.strip():
            raise ValueError("Missing permission name.")
        if name == "android.permission.MANAGE_EXTERNAL_STORAGE":
            raise ValueError("Neither edition should request the all-files permission.")
        # The v1.5 release candidate has no Usage Access feature in either edition.
        if name == USAGE:
            raise ValueError("Unexpected Usage Access permission in v1.5.")
        if name not in FULL_ONLY:
            continue
        if not full:
            raise ValueError("Play must omit Full-only permissions.")
        if name in seen or capped:
            raise ValueError("Duplicate or capped Full-only permission.")
        seen.add(name)
    if full and seen != FULL_ONLY:
        raise ValueError("Missing Full permission: " + ", ".join(sorted(FULL_ONLY - seen)))


def require_edition_permissions(tree, package):
    rows = []
    for parents, tag, block in manifest_elements(tree):
        if tag in PERMISSION_TAGS:
            if parents != ("manifest",):
                raise SystemExit("STOP. Unexpected permission location.")
            capped = re.search(r"^[ \t]*A: android:maxSdkVersion\b", block, re.M) is not None
            rows.append((tag, literal_name(block, "permission"), capped))
    try:
        check_permissions(rows, package == PACKAGES["FULL"])
    except ValueError as error:
        raise SystemExit(f"STOP. {error}") from None


def manifest_elements(tree):
    """Yield the parent tags, tag and immediate attributes of each aapt XML element."""
    elements = list(re.finditer(r"(?m)^([ \t]*)E: ([^\s(]+)", tree))
    parents = []
    for i, element in enumerate(elements):
        indent = len(element[1].expandtabs())
        while parents and parents[-1][0] >= indent:
            parents.pop()
        end = elements[i + 1].start() if i + 1 < len(elements) else len(tree)
        yield tuple(tag for _, tag in parents), element[2], tree[element.end():end]
        parents.append((indent, element[2]))


def require_package_namespaces(tree, package):
    """Mirror the reviewed Full and Play provider authorities and declared permissions."""
    expected = {package + ".androidx-startup"}
    if package == PACKAGES["FULL"]:
        expected.add(package + ".shizuku")
    authorities, permissions = [], []
    for parents, tag, block in manifest_elements(tree):
        if tag == "provider":
            if parents != ("manifest", "application"):
                raise SystemExit("STOP. Unexpected provider location.")
            value = literal_name(block, "provider", "authorities")
            authorities.extend(name.strip() for name in value.split(";"))
        elif tag == "permission":
            if parents != ("manifest",):
                raise SystemExit("STOP. Unexpected custom permission location.")
            permissions.append(literal_name(block, "custom permission"))
    if len(authorities) != len(expected) or set(authorities) != expected:
        raise SystemExit("STOP. Missing, repeated or unexpected provider authority for this edition.")
    if permissions != [package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"]:
        raise SystemExit("STOP. Unexpected custom permission declarations for this edition.")


def require_installer_receiver(tree, package):
    """Check the install callback on the release pair. Other components have their own flags."""
    receiver = "com.aadil.novaupdater.core.InstallResultReceiver"
    found = 0
    for parents, tag, block in manifest_elements(tree):
        if tag == "receiver" and literal_name(block, "receiver") == receiver:
            found += 1
            if (parents != ("manifest", "application")
                    or manifest_number(block, "exported", (0x12,), default=1) != 0
                    or manifest_number(block, "enabled", (0x12,), default=1) not in (1, 0xffffffff)):
                raise SystemExit("STOP. Full requires a private, enabled installer receiver.")
    if found != int(package == PACKAGES["FULL"]):
        raise SystemExit("STOP. Installer receiver does not match this edition.")


MAIN_ACTIVITY = "com.aadil.novaupdater.MainActivity"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def require_entry_points(app, package):
    """Pin the two reviewed filters. Do not combine separate intents or count queries."""
    def require(ok):
        if not ok:
            raise ValueError("Unexpected launcher or browser sign-in entry points")

    def signature(intent):
        return sorted((item.tag, tuple(sorted(item.attrib.items()))) for item in intent)

    main = [a for a in app.findall("activity") if a.get(ANDROID + "name") == MAIN_ACTIVITY]
    require(len(main) == 1)
    activity = main[0]
    require(activity.get(ANDROID + "exported") == "true"
            and activity.get(ANDROID + "enabled", "true") == "true"
            and all(ANDROID + "permission" not in node.attrib for node in (app, activity)))
    key = ANDROID + "name"
    launcher = [("action", ((key, "android.intent.action.MAIN"),)),
                ("category", ((key, "android.intent.category.LAUNCHER"),))]
    callback = [("action", ((key, "android.intent.action.VIEW"),)),
                ("category", ((key, "android.intent.category.BROWSABLE"),)),
                ("category", ((key, "android.intent.category.DEFAULT"),)),
                ("data", ((ANDROID + "host", "auth"), (ANDROID + "scheme", package)))]
    require(sorted(signature(f) for f in activity.findall("intent-filter")) == [launcher, callback])
    for other in app.findall("activity") + app.findall("activity-alias"):
        if other is activity:
            continue
        for intent in other.findall("intent-filter"):
            require(all(c.get(key) != "android.intent.category.LAUNCHER" for c in intent.findall("category")))
            require(all(d.get(ANDROID + "scheme") not in PACKAGES.values() for d in intent.findall("data")))


def require_compiled_entry_points(tree, package):
    """Read only the application, activity and filter fields used in the paired XML check."""
    from xml.etree import ElementTree as ET

    app = ET.Element("application")
    prefix = ("manifest", "application")
    for parents, tag, block in manifest_elements(tree):
        fields = re.findall(r"(?m)^[ \t]*A: android:(\w+)", block)
        if parents + (tag,) == prefix:
            if "permission" in fields:
                app.set(ANDROID + "permission", "restricted")
        elif parents == prefix and tag in ("activity", "activity-alias"):
            name = literal_name(block, "activity")
            current = ET.SubElement(app, tag, {ANDROID + "name": name})
            if name == MAIN_ACTIVITY:
                for field, default in (("enabled", 1), ("exported", 0)):
                    value = manifest_number(block, field, (0x12,), default=default)
                    current.set(ANDROID + field, "true" if value in (1, 0xffffffff) else "false")
                if "permission" in fields:
                    current.set(ANDROID + "permission", "restricted")
        elif parents[:2] == prefix and len(parents) >= 3 and parents[2] in ("activity", "activity-alias"):
            if len(parents) == 3 and tag == "intent-filter":
                intent = ET.SubElement(current, tag)
            elif parents[3:] == ("intent-filter",):
                attrs = {ANDROID + key: literal_name(block, "intent filter", key) for key in fields}
                ET.SubElement(intent, tag, attrs)
    try:
        require_entry_points(app, package)
    except ValueError as error:
        raise SystemExit(f"STOP. {error}.") from None


def manifest_version(tree, header, package, code, release):
    if not all(re.search(rf"^[ \t]*E: {element}\b", tree, re.M) for element in ("manifest", "application")):
        raise SystemExit("STOP. Incomplete APK manifest.")
    # aapt badging can omit versionCodeMajor. Android places it in the upper 32 bits.
    low = manifest_number(tree, "versionCode", (0x10, 0x11))
    high = manifest_number(tree, "versionCodeMajor", (0x10, 0x11), default=0)
    if low != code or high > 0x7fffffff:
        raise SystemExit("STOP. Inconsistent or unsupported APK version code.")
    if release:
        require_release_contract(tree)
        require_edition_permissions(tree, package)
        require_installer_receiver(tree, package)
        require_package_namespaces(tree, package)
        require_compiled_entry_points(tree, package)
        expected = RELEASE_VERSIONS[package]
        if not header.startswith(f"package: name='{package}' versionCode='{code}' versionName='{expected}'"):
            raise SystemExit(f"STOP. Expected release test version {expected}.")
        for field in ("debuggable", "testOnly"):
            if manifest_number(tree, field, (0x12,), default=0):
                raise SystemExit(f"STOP. Release test APK has {field} enabled.")
    return (high << 32) | low


def package_header(row):
    info = re.match(r"package: name='([^']+)' versionCode='([0-9]+)'", row)
    if info and info[1] in {pkg + ".debug" for pkg in PACKAGES.values()}:
        raise SystemExit("STOP. This is a separate XyperOTA debug sandbox. It cannot update the original app. "
                         "Keep the original installed and do not use this file as a release baseline.")
    if not info or info[1] not in PACKAGES.values():
        raise SystemExit("STOP. Expected a Full or Play XyperOTA APK.")
    if " split='" in row.splitlines()[0]:
        raise SystemExit("STOP. A split APK cannot be checked on its own.")
    return info[1], int(info[2])


def identity(apk, sdk, *, release=False, candidate=False):
    """Read the actual application ID and version code, regardless of file name."""
    if not apk.is_file():
        raise SystemExit("STOP. Expected a local APK file.")
    try:
        apk = apk.resolve()
        row = run(sdk.aapt, "dump", "badging", apk)
        default = certificate(apk, sdk)
        # An APK with key rotation can use different keys on different Android releases.
        device = certificate(apk, sdk, sdk.phone_api) if sdk.phone_api is not None else default
    except (OSError, SystemExit):
        raise SystemExit("STOP. Could not read and verify the APK with one signer. Check the file and Build Tools.") from None
    if default != device:
        raise SystemExit("STOP. Signing evidence varies by Android API level. Review key rotation before proceeding.")
    package, low = package_header(row)
    try:
        manifest = run(sdk.aapt, "dump", "xmltree", apk, "AndroidManifest.xml")
    except (OSError, SystemExit):
        raise SystemExit("STOP. Cannot read the APK manifest with Android Build Tools.") from None
    code = manifest_version(manifest, row.splitlines()[0], package, low, release)
    if candidate:
        require_diagnostic_candidate(manifest, sdk.phone_api)
    return package, code, default


def inspect(apk, package, sdk, *, release=False):
    actual, code, signer = identity(apk, sdk, release=release)
    if actual != package:
        raise SystemExit(f"Could not verify the expected package {package}.")
    return code, signer


def active_user(adb):
    user = adb("shell", "am", "get-current-user")
    if not re.fullmatch(r"[0-9]+", user):
        raise SystemExit("STOP. Cannot determine the active Android profile.")
    return user


class EditionPaths(NamedTuple):
    base: str
    splits: tuple


def installed_paths(adb, user):
    """Include all reported paths in comparisons, but copy only the base."""
    packages = adb("shell", "pm", "list", "packages", "--user", user, "com.aadil.turboenhancer").splitlines()
    if any(not re.fullmatch(r"package:[A-Za-z0-9_.]+", line) for line in packages):
        raise SystemExit("STOP. Cannot check installed applications in this profile.")
    editions = {}
    for edition, package in PACKAGES.items():
        count = packages.count("package:" + package)
        if not count:
            continue
        if count != 1:
            raise SystemExit("STOP. Duplicate package in phone inventory.")
        paths = adb("shell", "pm", "path", "--user", user, package).splitlines()
        if any(not re.fullmatch(r"package:/\S+\.apk", line) for line in paths):
            raise SystemExit("STOP. Cannot read installed APK paths.")
        base = [line[8:] for line in paths if line.endswith("/base.apk")]
        if len(base) != 1:
            raise SystemExit("STOP. Cannot identify one installed base APK.")
        if len(set(paths)) != len(paths):
            raise SystemExit("STOP. Duplicate APK path in phone inventory.")
        splits = tuple(sorted(line[8:] for line in paths if line[8:] != base[0]))
        editions[edition] = EditionPaths(base[0], splits)
    return editions


def device_digest(adb, path):
    """Only accept a single absolute APK path with literal shell-safe components."""
    error = "STOP. Cannot verify installed APK content. Keep the installed copy."
    if (len(path) > 4096 or not re.fullmatch(r"(?:/[A-Za-z0-9_.=~+-]+)+\.apk", path)
            or any(part in (".", "..") for part in path.split("/"))):
        raise SystemExit(error)
    try:
        report = adb("shell", "toybox", "sha256sum", path)
    except (OSError, SystemExit):
        raise SystemExit(error) from None
    fields = report.split()
    if (len(fields) != 2 or fields[1] != path or "\n" in report or "\r" in report
            or not re.fullmatch(r"[0-9a-fA-F]{64}", fields[0])):
        raise SystemExit(error)
    return fields[0].lower()


def installed_digests(adb, editions):
    return {path: device_digest(adb, path)
            for paths in editions.values() for path in (paths.base, *paths.splits)}


@dataclass(frozen=True)
class PhoneInventory:
    user: str = field(repr=False)
    editions: dict = field(repr=False)
    digests: dict = field(repr=False)

    def require_same_profile(self, adb):
        if active_user(adb) != self.user:
            raise SystemExit("STOP. Active Android profile changed. Repeat the check.")

    def require_same_layout(self, sdk):
        adb = sdk.adb
        self.require_same_profile(adb)
        if installed_paths(adb, self.user) != self.editions:
            raise SystemExit("STOP. Installed editions or APK paths changed. Repeat the check.")
        self.require_same_profile(adb)
        if phone_api(adb) != sdk.phone_api:
            raise SystemExit("STOP. Android API changed. Repeat the check.")
        adb.require_same()

    def require_unchanged(self, sdk):
        # Bracket the slower reads with phone, profile and package checks.
        self.require_same_layout(sdk)
        if installed_digests(sdk.adb, self.editions) != self.digests:
            raise SystemExit("STOP. Installed APK content changed. Repeat the check.")
        self.require_same_layout(sdk)


def phone_inventory(sdk):
    if sdk.phone_api is None or sdk.adb is None:
        raise SystemExit("STOP. A phone baseline requires an authorized device.")
    user = active_user(sdk.adb)
    editions = installed_paths(sdk.adb, user)
    if not editions:
        raise SystemExit("Neither edition found. Check the active phone profile.")
    return PhoneInventory(user, editions, installed_digests(sdk.adb, editions))


def baseline(sdk, *, inventory=None, release_editions=()):
    if inventory is None:
        inventory = phone_inventory(sdk)
    result = {}
    with tempfile.TemporaryDirectory() as temp:
        for edition, paths in inventory.editions.items():
            sdk.adb.require_same()
            inventory.require_same_profile(sdk.adb)
            apk = Path(temp) / (edition + ".apk")
            sdk.adb("pull", paths.base, apk)
            try:
                copied = file_digest(apk)
            except OSError:
                raise SystemExit("STOP. Cannot read the copied base APK.") from None
            if copied != inventory.digests[paths.base]:
                raise SystemExit("STOP. Base copy differs from installed APK content. Repeat the check.")
            result[edition] = inspect(apk, PACKAGES[edition], sdk, release=edition in release_editions)
    inventory.require_unchanged(sdk)
    return result


def file_digest(apk, output=None):
    """Hash the bytes being inspected, optionally writing them to a private copy."""
    if not apk.is_file():
        raise OSError("Expected a local APK file.")
    digest = hashlib.sha256()
    with apk.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
            if output is not None:
                output.write(chunk)
    return digest.hexdigest()


@contextmanager
def download_snapshot(apk):
    """All SDK reads of one download must refer to the same bytes."""
    if not apk.is_file():
        raise SystemExit("STOP. Expected a local APK file.")
    try:
        with tempfile.TemporaryDirectory() as temp:
            copy = Path(temp) / apk.name
            with copy.open("xb") as output:
                digest = file_digest(apk, output)
            yield copy, digest
    except OSError:
        raise SystemExit("STOP. Cannot check the local APK. Check access and temporary space.") from None


def file_stamp(apk):
    info = apk.stat()
    if not stat.S_ISREG(info.st_mode):
        raise OSError("Expected a regular file.")
    return info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, info.st_ctime_ns


def recheck_downloads(files, *, inventory=None, sdk=None):
    try:
        # A file already hashed may disappear or be replaced while we hash its peer.
        before = [file_stamp(apk) for apk, _ in files]
        if all(file_digest(apk) == expected for apk, expected in files):
            # Hashing can take time. Re-read phone state afterwards, then make
            # sure the downloads stayed unchanged during those ADB calls too.
            if inventory is not None:
                inventory.require_unchanged(sdk)
            if before == [file_stamp(apk) for apk, _ in files]:
                return
    except OSError:
        pass
    raise SystemExit("STOP. Local APK changed or became unavailable. Repeat the check.")


def diagnose(candidate, reference, sdk):
    """Explain a single download without authorizing an install or entering the signing flow."""
    if reference is not None:
        print("Comparing local files only. Phone state unknown.")
        if sdk.phone_api is None:
            print("Default signer report only. No specific Android API checked.")
        else:
            print(f"Checking default signer reports and requested Android API {sdk.phone_api} for both files.")
    with download_snapshot(candidate) as (copy, digest):
        package, code, signer = identity(copy, sdk, candidate=True)
    edition = next(key for key, name in PACKAGES.items() if package == name)
    print(f"Candidate snapshot {edition} ({package}) versionCode={code}")
    print(f"APK SHA-256={digest}")
    print(f"Certificate SHA-256={signer}")
    files = [(candidate, digest)]
    inventory = None
    if reference is not None:
        with download_snapshot(reference) as (copy, old_digest):
            old_package, old_code, old_signer = identity(copy, sdk)
        files.append((reference, old_digest))
        if package != old_package:
            raise SystemExit("STOP. Different editions. One cannot update the other.")
    else:
        inventory = phone_inventory(sdk)
        installed = baseline(sdk, inventory=inventory)
        if edition not in installed:
            raise SystemExit(f"STOP. {edition} is absent from the active profile. No in-place comparison.")
        old_code, old_signer = installed[edition]
    recheck_downloads(files, inventory=inventory, sdk=sdk)
    print(f"Reference versionCode={old_code}")
    reasons = []
    if code < old_code:
        reasons.append("Lower version code (downgrade).")
    elif code == old_code:
        reasons.append("Same version code. This is not a newer build.")
    if signer != old_signer:
        reasons.append("Certificate fingerprints differ. Any key rotation needs separate review.")
    if PUBLIC_TEST in (old_signer, signer):
        reasons.append("Public test certificate detected. Do not enter release credentials.")
    if reasons:
        raise SystemExit("STOP. " + " ".join(reasons) + " Keep the installed copy.")
    print("Candidate has a higher version code.")
    print("Reported certificate fingerprints match.")
    print("Metadata comparison only. Origin, device compatibility and installation remain unverified.")


def next_code(installed):
    """Match the release-test plan, using both original editions and its version floor."""
    return max([17] + [code for code, _ in installed.values()]) + 1


def previous_editions(parser, values):
    """Use only the two public values from the original successful phone baseline."""
    before = {}
    for edition, value in zip(PACKAGES, values):
        if value == "absent":
            continue
        match = re.fullmatch(r"([1-9][0-9]{0,9}):([a-fA-F0-9]{64})", value)
        if not match or int(match[1]) >= 2_100_000_000:
            parser.error("Expected each earlier baseline as versionCode:certificateSHA256 or absent.")
        before[edition] = (int(match[1]), match[2].lower())
    signers = {cert for _, cert in before.values()}
    if len(signers) != 1 or PUBLIC_TEST in signers:
        parser.error("Need one shared, non-test certificate from the earlier baseline.")
    return before


def checked_progress(sdk, before, updated, hashes):
    """Check the current phone against an earlier baseline and independently supplied file hashes."""
    inventory = phone_inventory(sdk)
    if inventory.editions.keys() != before.keys():
        raise SystemExit("STOP. Installed editions differ from the earlier baseline. Check the active profile.")
    for edition in sorted(updated):
        paths = inventory.editions[edition]
        if paths.splits:
            raise SystemExit(f"STOP. {edition} has splits. Expected the single release-test APK.")
        if inventory.digests[paths.base] != hashes[edition]:
            raise SystemExit(f"STOP. Installed {edition} bytes differ from the supplied file hash.")
    # Read the actual copies, including the unselected sibling. Only the requested
    # updates must use the new manifest. Older editions can have a different layout.
    current = baseline(sdk, inventory=inventory, release_editions=updated)
    expected = next_code(before)
    for edition, (code, cert) in before.items():
        if current[edition] != (expected if edition in updated else code, cert):
            raise SystemExit(f"STOP. Unexpected {edition} version or signer. Keep the installed app.")
    return inventory


def confirm_installed(sdk, before, updated, hashes):
    checked_progress(sdk, before, updated, hashes)
    expected = next_code(before)
    for edition in sorted(updated):
        print(f"Installed {edition} matched the supplied file hash, prior signer "
              f"and expected version code {expected}.")
    for edition in before.keys() - updated:
        print(f"{edition} matched its prior version and signer only.")
    print("This does not prove how the app was installed or whether data survived. "
          "Check launch, settings and saved items on the phone. No installation performed.")


def check_pair(sdk, folder, hashes, inventory, original, updated=()):
    """Validate the entire pair against one plan, including any already applied file."""
    expected = next_code(original)
    signer, = {cert for _, cert in original.values()}
    files = []
    for edition, package in PACKAGES.items():
        apk = folder / f"app-{edition.lower()}-release-test.apk"
        if not apk.is_file():
            raise SystemExit(f"STOP. {edition} missing.")
        with download_snapshot(apk) as (copy, digest):
            if hashes and digest != hashes[edition]:
                raise SystemExit(f"STOP. {edition} file SHA-256 differs from the supplied value. Keep the installed app.")
            if inspect(copy, package, sdk, release=True) != (expected, signer):
                raise SystemExit(f"STOP. {edition} missing or wrong package, version or signer.")
        files.append((apk, digest))
    recheck_downloads(files, inventory=inventory, sdk=sdk)
    for apk, digest in files:
        print(f"{apk.name} SHA-256={digest}")
    if hashes:
        print("Both files verified against the baseline and supplied file hashes. Confirm the source of those hashes.")
    else:
        print("Baseline match only. Compare both file hashes manually with the approved run before continuing.")
    if updated:
        remaining, = original.keys() - updated
        print(f"Only {remaining} remains at its original version and signer. No install performed.")
    else:
        print("Update only an installed edition. No install performed.")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", type=Path, action="append", help="Folder containing both signed test APKs")
    mode.add_argument("--diagnose", action="append", type=Path, metavar="APK", help="Compare one download with the installed edition")
    mode.add_argument("--confirm-installed", choices=("FULL", "PLAY", "BOTH"), action="append",
                      help="Check exactly which editions were updated after an approved manual test")
    parser.add_argument("--before", nargs=2, action="append", metavar=("FULL", "PLAY"),
                        help="Original baseline values for --check or --confirm-installed, Full then Play")
    parser.add_argument("--already-updated", choices=("FULL", "PLAY"), action="append",
                        help="Recheck both files between updates. Name the one already updated using this pair.")
    parser.add_argument("--against", action="append", type=Path, metavar="REFERENCE_APK", help="Use a local reference instead of a phone with --diagnose")
    parser.add_argument("--android-api", action="append", metavar="LEVEL",
                        help="Also verify both local files at one Android API level (only with --diagnose and --against)")
    parser.add_argument("--expect-sha256", nargs=2, action="append", metavar=("FULL", "PLAY"),
                        help="Compare both APK file hashes from the same approved run for --check or --confirm-installed")
    args = parser.parse_args()
    # Never let argparse silently replace the selected candidate or reference.
    for name in ("diagnose", "against"):
        paths = getattr(args, name)
        if paths is not None:
            if len(paths) != 1:
                parser.error(f"Use --{name} once with one APK.")
            setattr(args, name, paths[0])
    target_api = None
    if args.android_api is not None:
        if args.diagnose is None or args.against is None:
            parser.error("--android-api requires both --diagnose and --against. Phone checks read the API directly.")
        if (len(args.android_api) != 1 or not re.fullmatch(r"[1-9][0-9]{1,2}", args.android_api[0])
                or int(args.android_api[0]) < 28):
            parser.error("Use --android-api once with a decimal Android API level of 28 or newer.")
        target_api = int(args.android_api[0])
    if args.check is not None:
        if len(args.check) != 1:
            parser.error("Use --check once with one folder.")
        args.check = args.check[0]
    if args.already_updated and (args.check is None or not args.before or len(args.already_updated) != 1):
        parser.error("Use --already-updated once with --check, --before and --expect-sha256.")
    hashes = {}
    if args.expect_sha256 is not None:
        if (args.check is None and not args.confirm_installed) or len(args.expect_sha256) != 1:
            parser.error("Use --expect-sha256 once with --check or --confirm-installed and both file hashes.")
        full, play = args.expect_sha256[0]
        if not all(re.fullmatch(r"[0-9a-fA-F]{64}", value) for value in (full, play)):
            parser.error("Expected two complete hexadecimal SHA-256 file hashes, Full then Play.")
        if full.lower() == play.lower():
            parser.error("Full and Play need distinct APK file hashes. Check the approved run.")
        hashes = {"FULL": full.lower(), "PLAY": play.lower()}
    if args.against is not None and args.diagnose is None:
        parser.error("--against requires --diagnose")
    if args.confirm_installed:
        if len(args.confirm_installed) != 1 or len(args.before or []) != 1 or not hashes:
            parser.error("Use --confirm-installed once with --before and --expect-sha256.")
        before = previous_editions(parser, args.before[0])
        selection = args.confirm_installed[0]
        updated = set(PACKAGES) if selection == "BOTH" else {selection}
        if not updated.issubset(before):
            parser.error("An update requires an earlier installed copy of each selected edition.")
        return confirm_installed(tools(), before, updated, hashes)
    if args.before is not None:
        if args.check is None or len(args.before) != 1 or not hashes:
            parser.error("Use --before once with --check or --confirm-installed and --expect-sha256.")
        before = previous_editions(parser, args.before[0])
        updated = set(args.already_updated or ())
        if updated and before.keys() != PACKAGES.keys():
            parser.error("A remaining update requires both editions in the original baseline.")
        sdk = tools()
        inventory = checked_progress(sdk, before, updated, hashes)
        return check_pair(sdk, args.check, hashes, inventory, before, updated)
    if args.diagnose is not None:
        sdk = tools(require_adb=args.against is None)
        if target_api is not None:
            # Scope the additional apksigner verification to these two file snapshots.
            # Never change a phone-derived level or allow this value in an upgrade plan.
            if sdk.adb is not None or sdk.phone_api is not None:
                raise SystemExit("STOP. Expected file-only verification without a device.")
            sdk = sdk._replace(phone_api=target_api)
        return diagnose(args.diagnose, args.against, sdk)
    sdk = tools()
    inventory = phone_inventory(sdk) if args.check is not None else None
    installed = baseline(sdk, inventory=inventory)
    if any(not 1 <= code < 2_100_000_000 for code, _ in installed.values()):
        raise SystemExit("STOP. Installed version code is outside the test workflow's range. Keep the installed copy.")
    signers = {cert for _, cert in installed.values()}
    if PUBLIC_TEST in signers or len(signers) != 1:
        # Keep the local diagnosis available without emitting workflow assignments.
        for edition, (code, cert) in installed.items():
            print(f"Installed {edition} versionCode={code}, certificate SHA-256={cert}")
        if PUBLIC_TEST in signers:
            raise SystemExit("STOP. Installed public test key. Do not enter a different release key or uninstall.")
        raise SystemExit("STOP. Installed editions use different signers. No shared-key build.")
    if args.check is not None:
        return check_pair(sdk, args.check, hashes, inventory, installed)

    # Only a successful, standalone phone check should supply CI settings.
    for edition in PACKAGES:
        val = "{}:{}".format(*installed[edition]) if edition in installed else "absent"
        print(f"XY_{edition}_BASELINE={val}")


if __name__ == "__main__":
    main()
