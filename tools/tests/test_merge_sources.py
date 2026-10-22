"""Run: python3 tools/tests/test_merge_sources.py"""
import copy
import runpy
from pathlib import Path

m = runpy.run_path(str(Path(__file__).resolve().parents[1] / "merge-sources.py"))
merge, resolve = m["merge"], m["resolve"]


def entry(name, sites, **config):
    return {"name": name, "url": "https://example.org/config/main.json",
            "baseUrl": "https://example.org/config/main.json",
            "config": {"sites": sites, **config}}


site = {"key": "same", "name": "影片", "type": 3, "api": "csp_Demo", "ext": "./rule.json"}
a = entry("A", [dict(site, searchable=0, hide=1)], spider="./a.jar;md5;" + "a" * 32)
b = entry("B", [dict(site, key="alias", name="同源别名")],
          spider="https://mirror.org/a.jar;md5;" + "A" * 32)
merged, report = merge([a, b])
assert report["duplicatesRemoved"] == 1
assert len(report["origins"][merged["sites"][0]["key"]]) == 2
assert merged["sites"][0]["searchable"] == 1 and merged["sites"][0]["hide"] == 0
assert merged["sites"][0]["ext"] == "https://example.org/config/rule.json"
assert merged["sites"][0]["jar"].startswith("https://example.org/config/a.jar")
assert a["config"]["sites"][0]["ext"] == "./rule.json", "Must not mutate inputs"

c = copy.deepcopy(b)
c["config"]["spider"] = "https://mirror.org/other.jar"
d = copy.deepcopy(b)
d["config"]["sites"][0]["ext"] = "./different.json"
e = copy.deepcopy(b)
e["config"]["sites"][0]["categories"] = ["动漫"]
merged, report = merge([a, b, c, d, e])
assert len(merged["sites"]) == 4, "Different plugins/rules/category restrictions must survive"
assert len({s["key"] for s in merged["sites"]}) == 4
assert resolve('{"url":"../rules/a.json"}', a["baseUrl"]) == '{"url":"https://example.org/rules/a.json"}'

p = {"name": "解析", "type": 0, "url": "https://one.org/?url="}
q = dict(p, url="https://two.org/?url=")
merged, report = merge([entry("A", [], parses=[p]), entry("B", [], parses=[p, q])])
assert len(merged["parses"]) == 2
assert len({x["name"] for x in merged["parses"]}) == 2

cms = {"key": "builtin_old", "name": "已验证", "api": "https://cms.org/api.php/provide/vod", "type": 1}
verified = entry("verified", [cms])
verified["verified"] = True
merged, report = merge([verified, entry("copy", [dict(cms, key="different")])])
assert len(merged["sites"]) == 1 and merged["sites"][0]["key"] == "builtin_old"
assert merge([verified, b]) == merge([verified, b]), "Output must be reproducible"
print("Source merge regression checks passed")
