"""Check static site links and selected browser fragments in a retained Pages artifact offline."""
import argparse
from collections import Counter, defaultdict
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import tarfile
from urllib.parse import unquote, urljoin, urlsplit
import zipfile

from pages_scope import HERE, inventory, proposed

BASE = "https://xyperota.app/"
DATA = {"data/phones.json", "data/roms.json", "data/codenames.json"}


def resolve(page, value, names):
    if not value:
        return None
    url = urlsplit(urljoin(BASE + page, value))
    if url.scheme not in ("http", "https") or url.hostname not in ("xyperota.app", "www.xyperota.app"):
        return None
    path = unquote(url.path).lstrip("/")
    if not path or path.endswith("/"):
        path += "index.html"
    route = next((p for p in (path, path + "/index.html", path + ".html") if p in names), path)
    return route, unquote(url.fragment)


class Links(HTMLParser):
    def __init__(self, page, names):
        super().__init__()
        self.page, self.names = page, names
        self.ids, self.links = Counter(), []

    def handle_starttag(self, tag, attrs):
        fields = dict(attrs)
        key = fields.get("id") or (fields.get("name") if tag == "a" else None)
        if key:
            self.ids[key] += 1
        for attr, value in attrs:
            if tag == "meta" and attr == "content" and (fields.get("http-equiv") or "").lower() == "refresh":
                match = re.search(r"url\s*=\s*(.+)", value or "", re.I)
                if not match:
                    continue
                value = match[1].strip("'\" ")
            elif attr not in ("href", "src", "poster", "action"):
                continue
            link = resolve(self.page, value, self.names)
            if link:
                self.links.append(link)


def classify(page, fragment, names, ids, devices, releases):
    if page not in names:
        return "missing_path"
    if not fragment or fragment.lower() == "top" or fragment.startswith(":~:") or not page.endswith(".html"):
        return "path"
    count = ids[page][fragment]
    if count:
        return "static" if count == 1 else "ambiguous_id"
    if page == "roms.html":
        if fragment in releases:
            return "rom_with_rows"
        if fragment in devices["roms.html"]:
            return "rom_empty"
    if page == "decode.html" and re.match(r"^(OS|V)\d|^[0-9A-Z]{6,12}$", fragment.strip().upper()):
        return "decoder_input"
    if fragment in devices.get(page, set()):
        return "catalogue"
    return "unknown_fragment"


def audit(archive, project=False):
    names = inventory(archive)
    if project:
        names = proposed(names)
    baseline = set((HERE / "pages-site-paths.txt").read_text(encoding="utf-8").splitlines())
    if not baseline or names != baseline:
        raise ValueError("Check the artifact inventory first. Unexpected site paths.")
    ids, refs, data = defaultdict(Counter), [], {}
    with zipfile.ZipFile(archive) as z, z.open("artifact.tar") as raw, tarfile.open(fileobj=raw, mode="r|") as site:
        for entry in site:
            name = entry.name.removeprefix("./")
            if not entry.isfile() or name not in baseline or not (name.endswith(".html") or name in DATA):
                continue
            if entry.size > 16 * 1024 * 1024 or name in data or name in ids:
                raise ValueError("Unexpected page or data entry")
            body = site.extractfile(entry).read().decode("utf-8")
            if name in DATA:
                data[name] = json.loads(body)
            else:
                parser = Links(name, names)
                parser.feed(body)
                parser.close()
                ids[name] = parser.ids
                refs.extend((name, path, fragment) for path, fragment in parser.links)
    if set(ids) != {p for p in baseline if p.endswith(".html")} or set(data) != DATA:
        raise ValueError("Incomplete artifact")
    phones = data["data/phones.json"]
    phone_ids = {p["id"] for p in phones}
    codes = {p["code"] for p in phones if p.get("code")}
    devices = {"phones.html": phone_ids, "news.html": phone_ids | codes, "roms.html": codes,
               "codenames.html": {p["code"] for p in data["data/codenames.json"]["codenames"]}}
    releases = {row["codename"] for row in data["data/roms.json"]["releases"]}
    counts, attention = Counter(), []
    for origin, path, fragment in refs:
        kind = classify(path, fragment, names, ids, devices, releases)
        counts[kind] += 1
        if kind in ("missing_path", "unknown_fragment", "ambiguous_id", "rom_empty"):
            attention.append((kind, origin, path, fragment))
    return dict(projection=project, pages=len(ids), references=len(refs), counts=dict(counts), review=attention)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--project-exclusions", action="store_true")
    args = parser.parse_args()
    result = audit(args.archive, args.project_exclusions)
    print(json.dumps(result, indent=2))
    if any(row[0] != "rom_empty" for row in result["review"]):
        raise SystemExit("Unresolved local references")
