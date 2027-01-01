"""Rehearse the phone helper's compiled release manifest checks on real unsigned APKs."""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import v15_baseline as phone


def check(aapt, folder, code):
    # QA-only synthetic installed codes. Never inspect a live phone or read repository variables.
    if code != phone.next_code({"FULL": (17, ""), "PLAY": (16, "")}):
        raise ValueError("Expected the next code after the simulated 17 and 16 pair")
    for edition, package in phone.PACKAGES.items():
        flavor = edition.lower()
        apk = folder / flavor / "release" / f"app-{flavor}-release-unsigned.apk"
        header = phone.run(aapt, "dump", "badging", apk).splitlines()[0]
        tree = phone.run(aapt, "dump", "xmltree", apk, "AndroidManifest.xml")
        actual = phone.manifest_version(tree, header, package, code, release=True)
        if actual != code:
            raise ValueError("Unexpected long version code")
        print(f"Phone manifest checks passed for {edition} code {actual} (unsigned)")


if __name__ == "__main__":
    check(Path(sys.argv[1]), Path(sys.argv[2]), int(sys.argv[3]))
