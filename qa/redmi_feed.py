"""Read-only public tracker coverage check. No private device data or credentials."""
from urllib.request import Request, urlopen
from urllib.error import URLError
from time import sleep
import re

for path in ("hyperos/moon", "hyperos/sapphire", "hyperos-4-devices", "hyperos-4-1-devices", "android17-devices"):
    sleep(1)
    try:
        with urlopen(Request("https://mobileosupdates.com/" + path,
                             headers={"User-Agent": "XyperOTA/2.0 (public update checker)"}), timeout=15) as response:
            page = response.read(4000000).decode("utf-8", "replace")
    except (OSError, URLError) as e:
        print(path, type(e).__name__, getattr(e, "code", None))
        continue
    print(path, "bytes", len(page), "device links", len(set(re.findall(r'/hyperos/([a-z0-9_]+)/?["\x27]', page))))
    if path.startswith("hyperos/"):
        rows = re.findall("/" + path + r"/version/([A-Za-z0-9._-]+)", page)
        print(len(rows), "rows", [r for r in rows if r.endswith("MIXM")][:5])
    else:
        print("Matching names", set(re.findall(r"\b(?:sapphire|moon|emerald)\b", page)))
        print("Public list references", sorted(set(re.findall(
            r"""['"]([/a-zA-Z0-9_.:-]{1,120}(?:\.json|\.js|\.php))['"]""", page)))[:20])
        if "hyperos" in path:
            for line in page.splitlines():
                if re.search(r'fetch\(|\.json\b|\.csv\b|\.tsv\b|\.getJSON\(|/api/|\.json\?', line):
                    print("Tracker data reference", re.sub(r'\?.*', '', line.strip())[:160])
            for match in re.finditer(r"""["']?apiUrl["']?\s*[:=]\s*["']([^"']{1,300})["']""", page):
                print("Public tracker data path", path, match[1].split("?")[0][:160])
