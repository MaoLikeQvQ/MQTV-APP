#!/usr/bin/env python3
"""Build the mobile source pool from checked-in public configuration snapshots.

No third-party plugin is downloaded or executed. Run with --check to detect drift.
"""
import argparse
import copy
import hashlib
import json
import re
from collections import Counter
from pathlib import Path
from urllib.parse import urljoin, urlsplit, urlunsplit

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/mobile/assets/sources"
AUDIT = ROOT / "tools/source-audit"
GLOBAL_FIELDS = ("parses", "rules", "flags", "ads", "headers", "hosts", "proxy", "doh")


def packed(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def digest(value):
    return hashlib.sha256(packed(value).encode()).hexdigest()[:24]


def resolve(value, base):
    if isinstance(value, dict):
        return {k: resolve(v, base) for k, v in value.items()}
    if isinstance(value, list):
        return [resolve(v, base) for v in value]
    if isinstance(value, str):
        # Match Decoder's relative references, including those inside JSON ext strings.
        return re.sub(r"(?<![\w/:])(?:\.\./|\./)",
                      lambda m: urljoin(base, m.group()), value)
    return value


def canonical_url(value):
    if not isinstance(value, str) or not value.startswith(("http://", "https://")):
        return value
    p = urlsplit(value)
    # Do not equate HTTP/HTTPS, query arguments or mirror domains without evidence.
    path = p.path.rstrip("/") if p.path.endswith("/provide/vod/") else p.path
    return urlunsplit((p.scheme.lower(), p.netloc.lower(), path, p.query, p.fragment))


def identity(site):
    value = copy.deepcopy(site)
    for field in ("key", "name", "style", "searchable", "quickSearch",
                  "changeable", "hide", "indexs"):
        value.pop(field, None)
    value["type"] = int(value.get("type", 0))
    value["api"] = canonical_url(value.get("api", ""))
    if value["type"] == 3:
        jar = value.get("jar", "")
        # Mirrored JARs with the same declared checksum are the same plugin build.
        parts = jar.split(";md5;")
        value["jar"] = ("md5:" + parts[1].strip().lower()
                        if len(parts) == 2 and re.fullmatch(r"[a-fA-F0-9]{32}", parts[1].strip())
                        else canonical_url(jar))
    else:
        value.pop("jar", None)
    return packed(value)


def merge(inputs):
    result = {"sites": []}
    seen, origins, global_seen, conflicts = {}, {}, {}, []
    source_count = 0
    named_globals = {}
    for entry in inputs:
        config = resolve(entry["config"], entry["baseUrl"])
        for raw in config.get("sites", []):
            source_count += 1
            site = copy.deepcopy(raw)
            if not isinstance(site.get("api"), str) or not site["api"]:
                raise ValueError(f"Missing site API in {entry['name']}: {site.get('key')}")
            site["type"] = int(site.get("type", 0))
            if site["type"] == 3:
                site["jar"] = site.get("jar") or config.get("spider", "")
            token = identity(site)
            origin = {"config": entry["name"], "url": entry["url"],
                      "key": site.get("key", ""), "name": site.get("name", "")}
            if token in seen:
                kept = seen[token]
                # A disabled copy must not mask another explicitly enabled copy.
                for flag in ("searchable", "quickSearch", "changeable"):
                    if site.get(flag, 1) == 1:
                        kept[flag] = 1
                if site.get("hide", 0) != 1:
                    kept["hide"] = 0
                origins[kept["key"]].append(origin)
                continue
            # Retain the established 13 CMS keys so saved results remain resolvable.
            site["key"] = raw["key"] if entry.get("verified") else "pool_" + digest(token)
            if not entry.get("verified"):
                site["name"] = f"{site.get('name', origin['key'])} · {entry['name']}"
            seen[token] = site
            origins[site["key"]] = [origin]
            result["sites"].append(site)
        for field in GLOBAL_FIELDS:
            for raw in config.get(field, []):
                token = packed(raw)
                tokens = global_seen.setdefault(field, set())
                if token in tokens:
                    continue
                tokens.add(token)
                item = copy.deepcopy(raw)
                name = item.get("name") if isinstance(item, dict) else None
                if field == "parses" and name:
                    # Parse.equals uses name, so preserve distinct same-name parsers.
                    item["name"] = f"{name} · {entry['name']} · {digest(raw)[:8]}"
                slot = ((item.get("host") or item.get("name")) if isinstance(item, dict)
                        else item.split("=", 1)[0] if field == "hosts" else None)
                if slot:
                    previous = named_globals.setdefault(field, {}).setdefault(slot, token)
                    if previous != token:
                        conflicts.append({"field": field, "match": slot, "config": entry["name"]})
                result.setdefault(field, []).append(item)
    keys = [site["key"] for site in result["sites"]]
    if len(keys) != len(set(keys)):
        raise ValueError("Source key collision")
    report = {"snapshotDate": "2026-10-21", "inputConfigs": len(inputs),
              "inputSites": source_count, "uniqueSites": len(keys),
              "duplicatesRemoved": source_count - len(keys),
              "types": dict(Counter(str(s["type"]) for s in result["sites"])),
              "searchableSites": sum(s.get("searchable", 1) == 1 for s in result["sites"]),
              "globalConflicts": conflicts, "origins": origins,
              "limitations": ["Snapshot merge only; added sources are not playback verified.",
                              "Global rules/headers are combined, not isolated per configuration.",
                              "Keep original configurations for plugin/global-context compatibility."]}
    return result, report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    inputs = [{"name": "已验证直连", "url": "assets://sources/vod.json",
               "baseUrl": "assets://sources/vod.json", "verified": True,
               "config": json.loads((ASSETS / "vod.json").read_text())}]
    inputs.extend(json.loads(p.read_text()) for p in sorted((AUDIT / "configs").glob("*.json")))
    result, report = merge(inputs)
    catalog = json.loads((ASSETS / "catalog.json").read_text())
    catalog["vod"] = [x for x in catalog["vod"] if x["url"] != "assets://sources/merged.json"]
    catalog["vod"].insert(0, {"name": f"去重资源池 · {report['uniqueSites']} 个源（新增源待验证）",
                              "url": "assets://sources/merged.json", "status": "merged_unverified"})
    for path, data in ((ASSETS / "merged.json", result), (AUDIT / "merged-report.json", report),
                       (ASSETS / "catalog.json", catalog)):
        text = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
        if args.check:
            if not path.exists() or path.read_text() != text:
                raise SystemExit(f"Out of date: {path}")
        else:
            path.write_text(text)
    print(f"{report['inputSites']} entries -> {report['uniqueSites']} sources; "
          f"{report['duplicatesRemoved']} duplicates removed; "
          f"{len(report['globalConflicts'])} global-context conflicts recorded")


if __name__ == "__main__":
    main()
