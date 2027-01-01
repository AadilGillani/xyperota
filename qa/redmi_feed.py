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
        import html
        import json
        from urllib.parse import urlsplit
        urls = re.findall(r"""["']?apiUrl["']?\s*[:=]\s*["']([^"']{1,300})["']""", page)
        for address in set(urls):
            address = html.unescape(address.replace("\\/", "/").replace("\\u0026", "&"))
            parts = urlsplit(address)
            if (parts.scheme, parts.netloc, parts.path) != (
                "https", "mobileosupdates.com", "/wp-content/themes/hos2025/api_hyperos_devices.php"
            ) or not re.fullmatch(r"[a-zA-Z0-9&=_.-]{0,80}", parts.query):
                continue
            print("Public tracker", path, parts.query)
            sleep(1)
            with urlopen(Request(address, headers={"User-Agent": "XyperOTA/2.0 (public update checker)"}), timeout=15) as result:
                data = json.loads(result.read(4000000))
            codes = {row.get("base_codename"): row.get("is_eligible") for row in data}
            print("Live entries", len(data), "codes", len(codes),
                  "invalid", sum(1 for c in codes if not re.fullmatch("[a-z0-9_-]{2,60}", str(c))),
                  {c: codes.get(c) for c in ("moon", "sapphire", "emerald")})
