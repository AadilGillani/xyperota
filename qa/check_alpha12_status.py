"""Bound the unsigned Alpha 12 comparison to reviewed artwork and upgrade sources."""
from pathlib import Path
import os
import subprocess
import sys
from xml.etree import ElementTree as ET

from verify_pr32 import BASE, cases, require

# Blob IDs from mohaaraa099's PR #33 and the isolated 8bab743 upgrade tests.
REVIEWED = {
    "app/src/main/res/mipmap-hdpi/ic_launcher.png": "97a44be5c5df8b67192ef59cc24841746aab8cc6",
    "app/src/main/res/mipmap-mdpi/ic_launcher.png": "d22817b2d02952e5765fcd64f2afdfc5511faef4",
    "app/src/main/res/drawable/ic_launcher_background.xml": "d7fc2071eab7a309af88efaa5a3f1084070ead35",
    "app/src/main/res/mipmap-hdpi/ic_launcher_round.png": "c21b886628a2698c5e469568b66f4346a80918a1",
    "app/src/main/res/drawable/ic_launcher_monochrome.xml": "fc9b06f7f39d3d808571e8c4217ad6548f235d08",
    "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml": "8fde45638ac86d7eaeea3d6cc170ab0bf8587dd4",
    "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml": "8fde45638ac86d7eaeea3d6cc170ab0bf8587dd4",
    "app/src/main/res/drawable/ic_launcher_foreground.xml": "ba67ce7a1de7becfe26b6004a896835f754dd6c2",
    "app/src/main/res/mipmap-xhdpi/ic_launcher_round.png": "afed41f8a52834ea011638722c6b5c173bab8582",
    "app/src/main/res/mipmap-xxhdpi/ic_launcher_round.png": "172c5f67b3151ba4cb2fa0b11af844df28de576f",
    "app/src/main/res/mipmap-xxhdpi/ic_launcher.png": "a14f1a5ce785b268e85b7cc34d19ddb298c2215d",
    "app/src/main/res/mipmap-mdpi/ic_launcher_round.png": "81a5a56c5344e86cff83ac3e70f0ff9ec500bbdc",
    "app/src/main/res/mipmap-xhdpi/ic_launcher.png": "5f55988e9e00e97784909d6a594ed26b1e3c88a4",
    "app/src/main/res/mipmap-xxxhdpi/ic_launcher.png": "81af6f3089334220d269b88a88325aa500dfeddd",
    "app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png": "696be0db05709d5b1b705e42078a80738eeacda1",
    "app/src/main/res/drawable-nodpi/ic_launcher.png": "4fc240e84bf0f7bbe81147421706b943f3593127",
    "app/src/main/res/drawable-nodpi/xyperota_light.png": "db9b45c330dc71575175636be752b75723914a9a",
    "app/src/main/res/drawable-nodpi/xyperota_dark.png": "8ced76bcac6d97f3bd45921c8c68e2415b842dfa",
    "app/src/main/java/com/aadil/novaupdater/core/ApkInspector.kt": "656bdff047a468199842330f6833c9bb1801ce76",
    "app/src/main/java/com/aadil/novaupdater/core/ApkInstaller.kt": "9317a6de1efb04cf0e09838a8608fc007c7b4423",
    "app/src/main/java/com/aadil/novaupdater/core/ManagedBackupVerification.kt": "d07c94e6697fb5a47ed055b4d2ea8ebb59aee698",
    "app/src/main/java/com/aadil/novaupdater/core/PublicCertificates.kt": "3cc24bdab812afd40bac1fcc8c6676b73e0dc912",
    "app/src/main/java/com/aadil/novaupdater/core/UpdateReview.kt": "524645a80d365fc483000e78514327a6744736ae",
    "app/src/main/java/com/aadil/novaupdater/core/XyperUpgrade.kt": "b3e804ade8f311c5efcd6f1fa114e438a4b69fd4",
    "app/src/test/java/com/aadil/novaupdater/InspectorPhase2Test.kt": "c634e0c2f892814238ab2590d696022cb37485bc",
    "app/src/test/java/com/aadil/novaupdater/InstalledApksTest.kt": "fbb9c3a07adb8b5b8c65a400ae1a6fddbca7dd62",
    "app/src/test/java/com/aadil/novaupdater/XyperUpgradeTest.kt": "4336457487be687da8c1029eb665dc6a4d892088",
    "app/src/test/java/com/aadil/novaupdater/core/ManagedEvidenceTest.kt": "d1a250ea81f2967ac9cf527b4241b5ac30f94019"
}
ANDROID = "{http://schemas.android.com/apk/res/android}"


def check_inputs():
    for path, expected in REVIEWED.items():
        digest = subprocess.check_output(["git", "hash-object", "--", path], text=True).strip()
        require(digest == expected, "Unexpected input " + path)
    manifest = ET.parse("app/src/main/AndroidManifest.xml").getroot()
    app = manifest.find("application")
    for key, name in [("icon", "ic_launcher"), ("roundIcon", "ic_launcher_round")]:
        require(app.get(ANDROID + key) == "@mipmap/" + name, "Wrong manifest icon")
        adaptive = ET.parse(f"app/src/main/res/mipmap-anydpi-v26/{name}.xml").getroot()
        for layer in ["background", "foreground", "monochrome"]:
            require(adaptive.find(layer).get(ANDROID + "drawable") == "@drawable/ic_launcher_" + layer,
                    "Missing adaptive layer")
    print(f"Checked {len(REVIEWED)} artwork and upgrade inputs and both launcher declarations")


def check_results(profile):
    for mode in (["Debug"] if profile == "sandbox" else ["Debug", "Release"]):
        for edition in ("Full", "Play"):
            variant = f"{edition}{mode}"
            rows = cases(Path(f"app/build/test-results/test{variant}UnitTest"))
            for suite, count in [("FirmwareVerdictTest", 11), ("XyperBrandTest", 3),
                                 ("BuildLookupTest", 6), ("RegionalWatchTest", 7), ("ThemeContrastTest", 3), ("ScreenDataTest", 2),
                                 ("XyperUpgradeTest", 22), ("core.ManagedEvidenceTest", 26)]:
                tested = [row for (cls, _), row in rows.items() if cls == BASE + suite]
                require(len(tested) >= count and all(row.find("skipped") is None for row in tested),
                        "Missing tests in " + suite)
                print(variant, suite, len(tested), "passed")
            folder = Path("app/build/outputs/apk") / edition.lower() / mode.lower()
            apk, = folder.glob("*-unsigned.apk")
            aapt = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/aapt"
            resources = subprocess.check_output([aapt, "dump", "resources", apk], text=True)
            for name in ("mipmap/ic_launcher", "mipmap/ic_launcher_round", "drawable/ic_launcher_monochrome",
                         "drawable/xyperota_light", "drawable/xyperota_dark", "drawable/ic_launcher"):
                require(":" + name + ":" in resources, "Compiled resource missing " + name)
            print(variant, "compiled launcher and wordmarks present")


if __name__ == "__main__":
    if sys.argv[1] == "inputs":
        check_inputs()
    else:
        check_results(sys.argv[1])
