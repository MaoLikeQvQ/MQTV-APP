#!/usr/bin/env python3
"""Build the pinned, experimental Media3 fork and install its AARs locally.

Requires Python 3.12+, JDK 21, Gradle 9.1.0 and the Android SDK/NDK listed
in tools/player-development.md. This does not prove playback compatibility.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import urllib.request
import zipfile


ROOT = Path(__file__).resolve().parents[1]
COMMIT = "1324f5974357af3a149c8cd75faa6386c1690a08"
URL = f"https://codeload.github.com/chengshengru/media/tar.gz/{COMMIT}"
ARCHIVE_SHA256 = "ed12b5b185d06eca4bff20b9e7ac942eb93fdcb8877afcf424e0a8fd9d209451"
MODULES = (
    "common container database datasource datasource-okhttp datasource-rtmp "
    "decoder decoder-ffmpeg decoder-mpegh effect exoplayer exoplayer-dash "
    "exoplayer-hls exoplayer-libass exoplayer-rtsp exoplayer-smoothstreaming "
    "extractor mpvplayer session ui ui-danmaku ui-libass"
).split()


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, help="Reuse the pinned source tar.gz")
    parser.add_argument("--gradle", help="Gradle 9.1.0 executable; default: source wrapper")
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"))
    parser.add_argument("--gradle-arg", action="append", default=[], help="Extra Gradle argument, e.g. --gradle-arg=-Dhttps.proxyHost=127.0.0.1")
    args = parser.parse_args()
    if not args.sdk or not (args.sdk / "platform-tools").is_dir():
        parser.error("Set --sdk or ANDROID_HOME to the Android SDK directory")

    cache = ROOT / ".player-build"
    cache.mkdir(exist_ok=True)
    archive = args.archive or cache / f"media-{COMMIT}.tar.gz"
    if not archive.exists():
        print(f"Downloading {URL}", flush=True)
        partial = archive.with_suffix(".part")
        with urllib.request.urlopen(URL, timeout=60) as response, partial.open("wb") as output:
            shutil.copyfileobj(response, output)
        partial.replace(archive)
    if sha256(archive) != ARCHIVE_SHA256:
        raise SystemExit("Source archive checksum mismatch; refusing to build")

    source = cache / f"media-{COMMIT}"
    marker = source / ".tv-source-archive-sha256"
    if not marker.exists():
        if source.exists():
            raise SystemExit(f"Unverified source directory already exists: {source}")
        with tarfile.open(archive) as bundle:
            bundle.extractall(cache, filter="data")
        marker.write_text(ARCHIVE_SHA256 + "\n")
    if marker.read_text().strip() != ARCHIVE_SHA256:
        raise SystemExit("Source marker does not match the pinned archive")
    (source / "local.properties").write_text(f"sdk.dir={args.sdk.resolve().as_posix()}\n")
    gradle = args.gradle or str(source / ("gradlew.bat" if os.name == "nt" else "gradlew"))
    tasks = [f":lib-{module}:assembleRelease" for module in MODULES]
    subprocess.run([gradle, "--console=plain", "--max-workers=4", *args.gradle_arg, *tasks], cwd=source, check=True)

    # Validate the complete set before replacing any existing AAR.
    artifacts = []
    for module in MODULES:
        name = f"lib-{module}-release.aar"
        matches = list((source / "libraries").glob(f"*/buildout/outputs/aar/{name}"))
        if len(matches) != 1:
            raise SystemExit(f"Expected one output for {name}, found {len(matches)}")
        with zipfile.ZipFile(matches[0]) as aar:
            if aar.testzip() or "classes.jar" not in aar.namelist():
                raise SystemExit(f"Invalid AAR: {name}")
            native = sorted(entry for entry in aar.namelist() if entry.endswith(".so"))
            required = {
                "decoder-ffmpeg": ["libffmpegJNI.so", "libavcodec.so"],
                "decoder-mpegh": ["libmpeghJNI.so"],
                "mpvplayer": ["libmpv.so", "libplayer.so", "libc++_shared.so"],
                "exoplayer-libass": ["libexo_ass.so"],
            }.get(module, [])
            for abi in ("arm64-v8a", "armeabi-v7a"):
                for library in required:
                    if f"jni/{abi}/{library}" not in native:
                        raise SystemExit(f"{name} is missing {abi}/{library}")
        artifacts.append((matches[0], {"file": name, "sha256": sha256(matches[0]), "native_libraries": native}))
    libs = ROOT / "vendor/player"
    for artifact, metadata in artifacts:
        shutil.copy2(artifact, libs / metadata["file"])
    manifest = {
        "status": "experimental; see tools/player-development.md for known subtitle limitations",
        "repository": "https://github.com/chengshengru/media",
        "commit": COMMIT,
        "archive_url": URL,
        "archive_sha256": ARCHIVE_SHA256,
        "artifacts": [metadata for _, metadata in artifacts],
    }
    (libs / "player-build-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
    print(f"Installed {len(artifacts)} player AARs into {libs}", flush=True)


if __name__ == "__main__":
    main()
