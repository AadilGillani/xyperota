import os,sys,json
sys.path.insert(0, os.path.join(os.path.dirname(__file__),"..","src"))
from xyper import fmt, validate, buttons, load
D=load("config/sources.json")["allowlist_domains"]
items=json.load(open(os.path.join(os.path.dirname(__file__),"..","data/feed-examples.json")))["items"]
for it in items:
    assert validate(it,D) is None, (it,validate(it,D))
    out=fmt(it); assert "@xyperota" in out; print(it["kind"],"OK\n",out,"\n---")
# safety: internal validation + bad source rejected
assert validate({"kind":"ota_build","device":"x","build":"y","region":"z","url":"https://evil.example/x"},D)
assert validate({"kind":"certification","model":"1","url":"https://github.com/x"},D)
print("ALL TESTS PASS")

# 2026-12-29: no source credit/link, own-site buttons, 429 + per-target dedupe
import re
for it in items:
    out=fmt(it); btn=json.dumps(buttons(it,D))
    assert "Source:" not in out, out
    for bad in ("hyperosupdates.com","memeosupdates.com","xmfirmwareupdater.com","ximitimes.com"):
        assert bad not in out and bad not in btn, (bad,out,btn)
    assert "xyperota.app" in btn, btn
sys.path.insert(0, os.path.join(os.path.dirname(__file__),"..","src"))
from automation import parse_retry_after, target_seen
assert parse_retry_after('{"ok":false,"error_code":429,"parameters":{"retry_after":26}}')==26
assert parse_retry_after("garbage")==30
seen={"k1","k2@tracker"}
assert target_seen(seen,"k1","download")            # legacy = all targets (no dup spam)
assert not target_seen(seen,"k1","download",("download",))  # replay opt-in
assert target_seen(seen,"k2","tracker") and not target_seen(seen,"k2","download")  # 429 target retries
print("429/DEDUPE/OWN-SITE TESTS PASS")
