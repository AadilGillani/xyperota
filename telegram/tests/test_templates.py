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
