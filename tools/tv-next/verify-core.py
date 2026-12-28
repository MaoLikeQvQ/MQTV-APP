"""Validate the exported binary boundary, including the classes Room generates."""
from io import BytesIO
from pathlib import Path
import re
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / "core/tv-core/build/outputs"
SDK = OUTPUT / "distribution/tv-core-sdk.zip"
PACKAGE = "com/fongmi/android/tv/"
REQUIRED = (
    "App", "db/AppDatabase_Impl", "db/Migrations", "db/BackupManager",
    "api/config/VodSubscriptions", "api/config/LiveConfig", "api/ResourceUpdateJob",
    "api/loader/JarLoader", "api/loader/JsLoader", "api/loader/PyLoader",
    "player/PlayerManager", "player/exo/ExoPlayerEngine", "player/mpv/MpvPlayerEngine",
    "playback/vod/VodPlaybackController", "search/SearchCoordinator",
    "webui/service/NativeAppService", "webui/service/NativeOfflineService",
)
HOST_ONLY = (b"com/fongmi/android/tv/ui/", b"com/fongmi/android/tv/databinding/",
             b"com/fongmi/android/tv/webui/NativeAppActivity", b"com/fongmi/android/tv/TvApplication",
             b"com/fongmi/android/tv/BuildConfig", b"com/fongmi/android/tv/R$")


def require(valid, message):
    if not valid:
        raise ValueError(message)


def verify_core(data):
    with ZipFile(BytesIO(data)) as library:
        require("assets/cacert.pem" in library.namelist(), "MPV certificate missing")
        require(b"com.fongmi.android.tv.api.ResourceUpdateJob" in library.read("AndroidManifest.xml"),
                "refresh job missing")
        require(b"com.github.catvod" in library.read("proguard.txt"), "missing consumer rules")
        classes = library.read("classes.jar")
    with ZipFile(BytesIO(classes)) as jar:
        names = set(jar.namelist())
        for name in REQUIRED:
            require(PACKAGE + name + ".class" in names, "missing core class " + name)
        for name in names:
            if not name.endswith(".class"):
                continue
            code = jar.read(name)
            for owner in HOST_ONLY:
                require(owner not in code, f"{name} depends on host class {owner.decode()}")
        print(f"Core contains {len(names)} entries, including Room, all loaders and both players")


def verify_sdk():
    with ZipFile(SDK) as sdk:
        names = set(sdk.namelist())
        required = {"tv-core-release.aar", "catvod-release.aar", "quickjs-release.aar",
                    "chaquo-release.aar", "lib-mpvplayer-release.aar", "lib-exoplayer-release.aar"}
        require(required <= names, f"Missing local dependencies {required - names}")
        require("thunder-release.aar" not in names, "unsupported engine included")
        modules = sdk.read("dependencies.txt").decode().splitlines()
        require(modules and all(re.fullmatch(r"[^:\s]+:[^:\s]+:[^:\s]+", m) for m in modules),
                "invalid Maven coordinates")
        verify_core(sdk.read("tv-core-release.aar"))
        require(sdk.read("tv-core-release.aar") == (OUTPUT / "aar/tv-core-release.aar").read_bytes(),
                "SDK and standalone AAR differ")
        print(f"SDK contains {sum(n.endswith('.aar') for n in names)} AARs and {len(modules)} Maven coordinates")


if __name__ == "__main__":
    verify_sdk()
