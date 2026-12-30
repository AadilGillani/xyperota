"""Verify optional Usage Access stays Full-only in actual compiled manifests."""
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
USAGE = "android.permission.PACKAGE_USAGE_STATS"

def verify(path, full):
    root = ET.parse(path).getroot()
    expected = "com.aadil.turboenhancer" + (".full" if full else "")
    actual = root.get("package")
    if actual not in (expected, expected + ".debug"):
        raise SystemExit("Unexpected edition application ID")
    rows = [e for e in root if e.tag in ("uses-permission","uses-permission-sdk-23","uses-permission-sdk-m")
            and e.get(ANDROID+"name") == USAGE]
    if full:
        if len(rows) != 1 or rows[0].tag != "uses-permission" or ANDROID+"maxSdkVersion" in rows[0].attrib:
            raise SystemExit("Full optional Usage Access declaration missing, duplicated or restricted")
    elif rows:
        raise SystemExit("Play must not request Usage Access")
    if not full and any(e.get(ANDROID+"name") in (
        "android.permission.QUERY_ALL_PACKAGES","android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.MANAGE_EXTERNAL_STORAGE") for e in root if e.tag.startswith("uses-permission")):
        raise SystemExit("Play package/storage permission restriction violated")
    print(("Full" if full else "Play") + " Usage Access and edition permission gate passed")

if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Provide compiled Full and Play manifest XML paths")
    verify(sys.argv[1], True)
    verify(sys.argv[2], False)
