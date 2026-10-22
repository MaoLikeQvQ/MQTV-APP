#!/usr/bin/env python3
"""Check all declared JAR artifacts, then sample one searchable site per build.

Requires a disposable emulator with the app and SourceProbe test APK installed.
Third-party code is executed only inside that emulator, never on the host JVM.
"""
import concurrent.futures as cf
import argparse
import hashlib
import http.server
import json
import os
import re
import runpy
import shutil
import subprocess
import tempfile
import threading
import time
import zipfile
from collections import Counter
from datetime import datetime
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parents[1]
AUDIT = ROOT / "tools/source-audit"
ADB = str(Path.home() / "Library/Android/sdk/platform-tools/adb")
SERIAL = os.environ.get("TV_PROBE_SERIAL", "emulator-5580")
MERGER = runpy.run_path(str(ROOT / "tools/merge-sources.py"))
QUALITY = runpy.run_path(str(ROOT / "tools/check-source-quality.py"))


def adb(*args, **kwargs):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, text=True, **kwargs)


def jar_id(jar):
    parts = jar.split(";md5;")
    return ("md5:" + parts[1].strip().lower() if len(parts) == 2
            and re.fullmatch(r"[a-fA-F0-9]{32}", parts[1].strip()) else jar)


def movie_candidate(site):
    return site.get("searchable", 1) == 1 and not any(
        word in site["name"] for word in ("配置", "推送", "本地", "儿歌", "养生", "弹幕", "戏曲", "音乐", "听书")) \
        and not any(word in site["api"].lower() for word in ("config", "pushagent", "localfile", "mydrive"))


def sample_order(site):
    name = site["name"]
    utility = any(word in name for word in ("推荐", "直播", "豆瓣", "Nostr", "短剧", "少儿", "儿童", "哔哩", "合集"))
    indirect = any(word in name for word in ("4K", "4k", "磁力", "网盘", "云盘", "四盘", "P2P"))
    general = any(word in name for word in ("影视", "电影", "热播", "APP", "秒播"))
    return utility, indirect, not general, site.get("hide", 0) == 1


def download(job, folder):
    token, group = job
    filename = hashlib.sha256(token.encode()).hexdigest()[:20] + ".jar"
    path = folder / filename
    attempts = []
    for jar in dict.fromkeys(s["jar"] for s in group):
        url = jar.split(";md5;")[0]
        args = ["curl", "--silent", "--show-error", "--location", "--max-redirs", "3",
                "--proto", "=http,https", "--proto-redir", "=http,https", "--connect-timeout", "5",
                "--max-time", "20", "--max-filesize", "25165824", "--output", str(path),
                "--user-agent", "okhttp/4.12.0", "--write-out", "%{http_code}", QUALITY["normalize"](url)]
        try:
            path.unlink(missing_ok=True)
            start = time.monotonic()
            p = subprocess.run(args, capture_output=True, text=True, timeout=23)
            item = {"host": urlsplit(url).hostname, "http": p.stdout, "curlCode": p.returncode,
                    "elapsedMs": round((time.monotonic() - start) * 1000)}
            attempts.append(item)
            if p.returncode or p.stdout != "200" or not path.exists():
                continue
            content = path.read_bytes()
            md5 = hashlib.md5(content).hexdigest()
            item.update(bytes=len(content), sha256=hashlib.sha256(content).hexdigest())
            if token.startswith("md5:") and md5 != token[4:]:
                item["error"] = "declared_md5_mismatch"
                continue
            if not zipfile.is_zipfile(path):
                item["error"] = "not_zip_jar"
                continue
            with zipfile.ZipFile(path) as archive:
                dex = [n for n in archive.namelist() if re.fullmatch(r"classes\d*\.dex", n)]
                if not dex:
                    item["error"] = "no_android_dex"
                    continue
                if any(not archive.read(n)[:8].startswith(b"dex\n") for n in dex):
                    item["error"] = "invalid_dex_header"
                    continue
            return {"plugin": token, "sites": len(group), "status": "dex_artifact_verified",
                    "filename": filename, "actualMd5": md5, "attempts": attempts}
        except Exception as e:
            attempts.append({"error": type(e).__name__})
    path.unlink(missing_ok=True)
    return {"plugin": token, "sites": len(group), "status": "artifact_unavailable_or_invalid", "attempts": attempts}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reuse-artifacts", type=Path, help="Reuse an earlier artifact report without refetching")
    parser.add_argument("--artifact-cache", type=Path, help="Directory containing the verified JAR files")
    args = parser.parse_args()
    if bool(args.reuse_artifacts) != bool(args.artifact_cache):
        parser.error("--reuse-artifacts and --artifact-cache must be used together")
    sites = [s for s in json.loads((ROOT / "app/src/mobile/assets/sources/merged.json").read_text())["sites"]
             if s.get("type") == 3 and s["api"].startswith("csp_") and ".js" not in s["api"] and ".py" not in s["api"]]
    origins = json.loads((AUDIT / "merged-report.json").read_text())["origins"]
    snapshots = [json.loads(p.read_text()) for p in sorted((AUDIT / "configs").glob("*.json"))]
    contexts = {x["url"]: MERGER["resolve"](x["config"], x["baseUrl"]) for x in snapshots}
    groups = {}
    for site in sites:
        groups.setdefault(jar_id(site["jar"]), []).append(site)
    report = {"startedAt": datetime.now(ZoneInfo("Asia/Shanghai")).isoformat(), "siteCount": len(sites),
              "pluginGroups": len(groups), "artifacts": [], "runtimeSamples": [],
              "boundaries": ["One searchable site sampled per available declared plugin build, not every JAR site.",
                             "Original per-config globals retained; no merged global-context test.",
                             "Disposable ARM64 API36 emulator; no real-device video decoding test.",
                             "Artifact failure does not establish permanent source failure."]}

    def save():
        (AUDIT / "jar-quality-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")

    with tempfile.TemporaryDirectory(prefix="tv-jar-probe-") as tmp:
        folder = Path(tmp)
        (folder / "jars").mkdir()
        if args.reuse_artifacts:
            previous = json.loads(args.reuse_artifacts.read_text())
            report["artifacts"] = previous["artifacts"]
            report["artifactResultsFrom"] = previous["startedAt"]
            for artifact in report["artifacts"]:
                if artifact["status"] != "dex_artifact_verified":
                    continue
                path = args.artifact_cache / artifact["filename"]
                if hashlib.md5(path.read_bytes()).hexdigest() != artifact["actualMd5"]:
                    raise ValueError("Artifact cache checksum mismatch")
                shutil.copyfile(path, folder / "jars" / artifact["filename"])
        else:
            with cf.ThreadPoolExecutor(max_workers=6) as pool:
                jobs = {pool.submit(download, job, folder / "jars"): job for job in groups.items()}
                for future in cf.as_completed(jobs):
                    row = future.result()
                    report["artifacts"].append(row)
                    print(f"JAR artifact {len(report['artifacts'])}/{len(groups)}: {row['status']} ({row['sites']} sites)", flush=True)
                    save()
        media_jobs = {}
        with cf.ThreadPoolExecutor(max_workers=2) as media_pool:
            class Handler(http.server.SimpleHTTPRequestHandler):
                def __init__(self, *args, **kwargs):
                    super().__init__(*args, directory=str(folder), **kwargs)

                def log_message(self, *_):
                    pass

                def do_POST(self):
                    payload = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                    self.send_response(200); self.end_headers(); self.wfile.write(b"OK")
                    player = payload["player"]
                    url = player.get("url", "")
                    if not isinstance(url, str) or not url.startswith(("http://", "https://")):
                        media_jobs[payload["key"]] = {"status": "non_http_player_url"}
                        return
                    if player.get("parse", 0) not in (0, "0", None) or player.get("jx", 0) in (1, "1"):
                        media_jobs[payload["key"]] = {"status": "external_parser_required"}
                        return
                    p = urlsplit(url)
                    if p.hostname in ("localhost", "127.0.0.1", "::1"):
                        forwarded = adb("forward", "tcp:0", "tcp:" + str(p.port or 9978), timeout=5)
                        port = forwarded.stdout.strip()
                        if not port.isdigit():
                            media_jobs[payload["key"]] = {"status": "proxy_forward_failed"}
                            return
                        forwards.add(port)
                        url = urlunsplit(("http", "127.0.0.1:" + port, p.path, p.query, p.fragment))
                    headers = player.get("header", {})
                    if isinstance(headers, str):
                        try: headers = json.loads(headers)
                        except ValueError: headers = {}
                    media_jobs[payload["key"]] = media_pool.submit(QUALITY["media_probe"], url, headers if isinstance(headers, dict) else {})

            forwards = set()
            server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            port = server.server_address[1]
            threading.Thread(target=server.serve_forever, daemon=True).start()
            adb("reverse", f"tcp:{port}", f"tcp:{port}", timeout=5)
            try:
                for artifact in report["artifacts"]:
                    if artifact["status"] != "dex_artifact_verified":
                        continue
                    group = [s for s in groups[artifact["plugin"]] if movie_candidate(s)]
                    if not group:
                        artifact["runtimeStatus"] = "no_movie_search_candidate"
                        continue
                    # Avoid recommendation/live/storage utilities as the movie-search sample.
                    group.sort(key=sample_order)
                    site = dict(group[0])
                    local_jar = f"http://127.0.0.1:{port}/jars/{artifact['filename']};md5;{artifact['actualMd5']}"
                    site["jar"] = local_jar
                    config = dict(contexts[origins[site["key"]][0]["url"]])
                    for field in ("lives", "wallpaper", "logo", "danmaku", "notice"):
                        config.pop(field, None)
                    config.update(spider=local_jar, sites=[site])
                    (folder / "config.json").write_text(json.dumps(config, ensure_ascii=False))
                    adb("shell", "am", "force-stop", "com.fongmi.android.tv", timeout=5)
                    start = time.monotonic()
                    result = {"key": site["key"], "name": site["name"], "plugin": artifact["plugin"]}
                    try:
                        p = adb("shell", "am", "instrument", "-w", "-e", "key", site["key"],
                                "-e", "config", f"http://127.0.0.1:{port}/config.json", "-e", "callback",
                                f"http://127.0.0.1:{port}/media", "com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SourceProbe", timeout=55)
                        checkpoints = re.findall(r"(?:INSTRUMENTATION_STATUS|INSTRUMENTATION_RESULT): probe=(\{.*\})", p.stdout)
                        if checkpoints:
                            result.update(json.loads(checkpoints[-1]))
                        else:
                            result.update(error="instrumentation_no_result", returncode=p.returncode)
                    except subprocess.TimeoutExpired as e:
                        text = e.stdout.decode(errors="replace") if isinstance(e.stdout, bytes) else e.stdout or ""
                        checkpoints = re.findall(r"INSTRUMENTATION_STATUS: probe=(\{.*\})", text)
                        if checkpoints: result.update(json.loads(checkpoints[-1]))
                        result["error"] = "process_deadline_55s"
                    job = media_jobs.get(site["key"])
                    if job is not None:
                        try: result["media"] = job.result(timeout=45) if isinstance(job, cf.Future) else job
                        except Exception as e: result["media"] = {"status": type(e).__name__}
                    result["totalMs"] = round((time.monotonic() - start) * 1000)
                    report["runtimeSamples"].append(result)
                    print(f"JAR runtime {len(report['runtimeSamples'])}: {site['name']} -> {result.get('stage')} {result.get('error', '')} media={result.get('media',{}).get('status')}", flush=True)
                    save()
            finally:
                adb("shell", "am", "force-stop", "com.fongmi.android.tv", timeout=5)
                adb("reverse", "--remove", f"tcp:{port}", timeout=5)
                for forwarded in forwards:
                    adb("forward", "--remove", "tcp:" + forwarded, timeout=5)
                server.shutdown()
    report["completedAt"] = datetime.now(ZoneInfo("Asia/Shanghai")).isoformat()
    report["summary"] = {"artifacts": dict(Counter(x["status"] for x in report["artifacts"])),
                         "runtimeSamples": len(report["runtimeSamples"]),
                         "initialized": sum(bool(x.get("pluginInitialized")) for x in report["runtimeSamples"]),
                         "searchMatched": sum(bool(x.get("matched")) for x in report["runtimeSamples"]),
                         "mediaBytesVerified": sum(x.get("media", {}).get("status") == "media_bytes_verified" for x in report["runtimeSamples"])}
    save()
    print(json.dumps(report["summary"], ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
