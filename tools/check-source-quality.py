#!/usr/bin/env python3
"""Bounded, read-only source sampling. Does not execute third-party JS/Python."""
import concurrent.futures
import hashlib
import json
import re
import subprocess
import tempfile
import time
import unicodedata
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import datetime
from pathlib import Path
from urllib.parse import parse_qsl, quote, urlencode, urljoin, urlsplit, urlunsplit
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "tools/source-audit"
KEYWORDS = ("海贼王", "庆余年")
NEGATIVE = "资源检测无匹配词a91f83c27"


def normalize(url):
    p = urlsplit(url)
    host = (p.hostname or "").encode("idna").decode()
    if p.port:
        host += ":" + str(p.port)
    return urlunsplit((p.scheme, host, quote(p.path, safe="/%:@!$&'()*+,;=-._~"),
                       quote(p.query, safe="=&%:/?+@!$'()*;,-._~"), ""))


def fetch(url, headers=None, media=False):
    if not url.startswith(("http://", "https://")):
        return {"http": 0, "error": "unsupported_transport"}, b"", url
    start = time.monotonic()
    with tempfile.TemporaryDirectory(prefix="tv-quality-") as tmp:
        path = Path(tmp) / "response"
        args = ["curl", "--silent", "--show-error", "--location", "--max-redirs", "3",
                "--proto", "=http,https", "--proto-redir", "=http,https",
                "--connect-timeout", "4", "--max-time", "10", "--compressed",
                "--max-filesize", "1048576" if media else "2097152",
                "--user-agent", "okhttp/4.12.0", "--output", str(path),
                "--write-out", "%{http_code}\n%{url_effective}\n%{time_starttransfer}"]
        if media:
            args += ["--range", "0-65535"]
        for key, value in (headers or {}).items():
            args += ["--header", f"{key}: {value}"]
        args.append(normalize(url))
        try:
            p = subprocess.run(args, capture_output=True, timeout=12)
            fields = p.stdout.decode(errors="replace").splitlines()
            status = int(fields[0]) if fields and fields[0].isdigit() else 0
            final = fields[1] if len(fields) > 1 else url
            body = path.read_bytes() if path.exists() else b""
            info = {"http": status, "curlCode": p.returncode, "bytes": len(body),
                    "elapsedMs": round((time.monotonic() - start) * 1000),
                    "ttfbMs": round(float(fields[2]) * 1000) if len(fields) > 2 else None}
            # Raw errors may contain signed URLs; persist only curl's numeric reason.
            if p.returncode:
                info["error"] = f"curl_exit_{p.returncode}"
            return info, body, final
        except (subprocess.TimeoutExpired, ValueError) as e:
            return {"http": 0, "error": type(e).__name__,
                    "elapsedMs": round((time.monotonic() - start) * 1000)}, b"", url


def parse_list(body, source_type):
    if source_type == 0:
        root = ET.fromstring(body)
        videos = []
        for video in root.findall(".//video"):
            item = {"vod_id": video.findtext("id"), "vod_name": video.findtext("name"),
                    "vod_pic": video.findtext("pic"), "vod_remarks": video.findtext("note")}
            lines = video.findall(".//dl/dd")
            item["vod_play_url"] = "$$$".join(x.text or "" for x in lines)
            item["vod_play_from"] = "$$$".join(x.get("flag", "") for x in lines)
            videos.append(item)
        return videos
    data = json.loads(body.decode("utf-8-sig"))
    if not isinstance(data, dict) or not isinstance(data.get("list"), list):
        raise ValueError("not_cms_list")
    return [x for x in data["list"] if isinstance(x, dict)]


def title(value):
    return re.sub(r"\s+", "", unicodedata.normalize("NFKC", str(value))).casefold()


def request_list(site, **params):
    p = urlsplit(site["api"])
    q = dict(parse_qsl(p.query, keep_blank_values=True))
    q.update(ac="videolist" if site["type"] == 0 else "detail", **params)
    if site.get("ext"):
        q["extend"] = (json.dumps(site["ext"], ensure_ascii=False, separators=(",", ":"))
                       if not isinstance(site["ext"], str) else site["ext"])
    info, body, _ = fetch(urlunsplit((p.scheme, p.netloc, p.path, urlencode(q), "")), site.get("header"))
    try:
        if info.get("curlCode") != 0 or info["http"] not in (200, 206):
            return info, []
        items = parse_list(body, site["type"])
        info["validList"] = True
        info["resultCount"] = len(items)
        return info, items
    except (ValueError, ET.ParseError):
        info["error"] = "invalid_cms_response"
        return info, []


def media_probe(url, headers=None):
    steps = []
    for _ in range(3):
        info, body, final = fetch(url, headers, media=True)
        steps.append(info)
        if info["http"] not in (200, 206) or info.get("curlCode") != 0:
            return {"status": "request_failed", "steps": steps}
        if body.lstrip().startswith(b"#EXTM3U"):
            lines = body.decode(errors="replace").splitlines()
            urls = [x.strip() for x in lines if x.strip() and not x.startswith("#")]
            if not urls:
                return {"status": "empty_manifest", "steps": steps}
            url = urljoin(final, urls[0])
            continue
        # Require recognizable media bytes rather than accepting any HTTP 200 payload.
        ts = len(body) > 376 and body[0] == 0x47 and body[188] == 0x47 and body[376] == 0x47
        mp4 = b"ftyp" in body[:32] or b"styp" in body[:32] or b"moof" in body[:32]
        if ts or mp4 or body.startswith((b"FLV", b"\x1aE\xdf\xa3")):
            return {"status": "media_bytes_verified", "steps": steps}
        if b"<html" in body[:512].lower() or b"<!doctype" in body[:512].lower():
            return {"status": "html_instead_of_media", "steps": steps}
        return {"status": "unrecognized_or_encrypted_bytes", "steps": steps}
    return {"status": "manifest_only", "steps": steps}


def candidate_media(item):
    groups = str(item.get("vod_play_url") or "").split("$$$")
    flags = str(item.get("vod_play_from") or "").split("$$$")
    choices = []
    for i, group in enumerate(groups):
        for episode in group.split("#")[:1]:
            url = episode.split("$", 1)[-1]
            if url.startswith(("http://", "https://")):
                choices.append((0 if ".m3u8" in url.lower() else 1, flags[i] if i < len(flags) else "", url))
    return sorted(choices, key=lambda x: x[0])


def check_cms(site):
    row = {"key": site["key"], "name": site["name"], "type": "CMS", "searches": [], "samples": []}
    matches = []
    for keyword in KEYWORDS:
        info, items = request_list(site, wd=keyword, pg="1")
        valid = [v for v in items if v.get("vod_id") is not None and keyword in title(v.get("vod_name", ""))]
        row["searches"].append({"keyword": keyword, **info, "matches": len(valid)})
        if valid:
            matches.append((keyword, valid[0]))
    info, items = request_list(site, wd=NEGATIVE, pg="1")
    row["negativeControl"] = {**info, "returnedUnrelatedResults": bool(items)}
    if matches:
        keyword = matches[0][0]
        info, items = request_list(site, wd=keyword, pg="1")
        row["repeatSearch"] = {**info, "matches": sum(keyword in title(v.get("vod_name", "")) for v in items)}
    for keyword, hit in matches:
        info, items = request_list(site, ids=str(hit["vod_id"]))
        exact = [v for v in items if str(v.get("vod_id")) == str(hit["vod_id"])]
        sample = {"keyword": keyword, "detail": info, "idMatched": bool(exact)}
        if exact:
            video = exact[0]
            sample.update(title=video.get("vod_name"), posterPresent=bool(video.get("vod_pic")),
                          remarksPresent=bool(video.get("vod_remarks")),
                          episodeEntries=str(video.get("vod_play_url") or "").count("$"))
            options = candidate_media(video)
            if options:
                _, flag, url = options[0]
                sample["media"] = {"flag": flag, **media_probe(url, site.get("header"))}
        row["samples"].append(sample)
    positive = len(matches)
    media_ok = sum(s.get("media", {}).get("status") == "media_bytes_verified" for s in row["samples"])
    honest = row["negativeControl"].get("validList") and not items_unrelated(row)
    repeat = row.get("repeatSearch", {}).get("matches", 0) > 0
    if honest and repeat and positive == 2 and media_ok == 2:
        row["tier"] = "strong_sample_candidate"
    elif honest and repeat and media_ok:
        row["tier"] = "partial_sample_candidate"
    elif items_unrelated(row):
        row["tier"] = "search_ignores_keyword"
    elif positive:
        row["tier"] = "search_only_or_media_unconfirmed"
    elif any(s.get("validList") for s in row["searches"]):
        row["tier"] = "no_matching_sample"
    else:
        row["tier"] = "unreachable_or_invalid"
    return row


def items_unrelated(row):
    return row["negativeControl"]["returnedUnrelatedResults"]


def check_script(job):
    url, kind = job
    info, body, _ = fetch(url)
    text = body.decode("utf-8-sig", errors="replace").strip()
    html = text.lower().startswith(("<!doctype", "<html"))
    markers = ("class Spider", "def ", "import ") if kind == "Python" else ("export ", "function", "var rule", "const ", "let ", "var ")
    plausible = any(marker in text for marker in markers)
    status = ("script_fetched_execution_unverified" if info.get("curlCode") == 0 and info["http"] == 200 and not html and plausible
              else "html_instead_of_script" if html else "unreachable_or_unrecognized_script")
    return {"type": kind, **info, "status": status, "sha256": hashlib.sha256(body).hexdigest() if body else None}


def main():
    sites = json.loads((ROOT / "app/src/mobile/assets/sources/merged.json").read_text())["sites"]
    cms = [s for s in sites if s.get("type") in (0, 1)]
    scripts = [(s, "Python" if ".py" in s["api"] else "JS") for s in sites
               if s.get("type") == 3 and (".py" in s["api"] or ".js" in s["api"])]
    report = {"startedAt": datetime.now(ZoneInfo("Asia/Shanghai")).isoformat(),
              "keywords": KEYWORDS, "limits": {"concurrency": 6, "requestSeconds": 10,
              "mediaRangeBytes": 65536, "mediaMaxBytes": 1048576, "mediaSamplePerTitle": 1},
              "boundaries": ["Local network snapshot; no device playback/decoding verification.",
                             "Two titles, one repeated search, one negative control; not long-term stability.",
                             "JS/Python code retrieval only; no plugin code executed.",
                             "No resolution/bitrate/completeness/ad-free claims."], "cms": [], "scripts": []}
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        jobs = {pool.submit(check_cms, s): s for s in cms}
        for future in concurrent.futures.as_completed(jobs):
            site = jobs[future]
            try:
                row = future.result()
            except Exception as e:
                row = {"key": site["key"], "name": site["name"], "tier": "probe_error", "error": type(e).__name__}
            report["cms"].append(row)
            print(f"CMS {len(report['cms'])}/{len(cms)} {row['name']}: {row['tier']}", flush=True)
            (OUT / "quality-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
        unique = list(dict.fromkeys((s["api"], kind) for s, kind in scripts))
        results = dict(zip(unique, pool.map(check_script, unique)))
    report["scripts"] = [{"key": s["key"], "name": s["name"], **results[(s["api"], kind)]} for s, kind in scripts]
    report["completedAt"] = datetime.now(ZoneInfo("Asia/Shanghai")).isoformat()
    report["summary"] = {"cms": dict(Counter(x["tier"] for x in report["cms"])),
                         "scripts": dict(Counter(x["status"] for x in report["scripts"]))}
    (OUT / "quality-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps(report["summary"], ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
