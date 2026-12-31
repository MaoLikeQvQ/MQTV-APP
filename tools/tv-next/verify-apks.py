"""Check the TV Next debug splits without touching a device or the release export."""
from hashlib import sha256
from pathlib import Path
from os import environ
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ABI = ("arm64-v8a", "armeabi-v7a")
REQUIRED = {
    "libappmodules.so", "libreactnative.so", "libhermesvm.so", "libjsi.so", "libfbjni.so",
    "libc++_shared.so", "libmpv.so", "libplayer.so",
}


def check_core(apk, path, device):
    for asset in ("assets/js/lib/spider.js", "assets/cacert.pem"):
        if asset not in apk.namelist():
            raise ValueError(f"{path.name}: missing {asset}")
    # Check debug DEX descriptors and ensure the retired launcher is absent from the manifest.
    manifest = apk.read("AndroidManifest.xml")
    if b"HomeActivity" in manifest or "HomeActivity".encode("utf-16le") in manifest:
        raise ValueError(f"{path.name}: retired HomeActivity in manifest")
    required = {"webui/NativeAppActivity", "db/AppDatabase_Impl", "player/PlayerManager",
                "api/loader/JarLoader", "api/loader/JsLoader", "api/loader/PyLoader"}
    retired = {"webui/NativePlayerControls", "ui/dialog/ReactUpdateDialog", "webui/NativePagePolicy",
               "ui/activity/HomeActivity", "ui/activity/HistoryActivity", "ui/activity/KeepActivity",
               "ui/activity/PushActivity", "ui/fragment/HistoryFragment", "ui/fragment/KeepFragment",
               "ui/fragment/VodFragment", "ui/fragment/MyFragment", "ui/dialog/PreloadDialog",
               "webui/ReactLiveControls", "setting/PreloadSetting", "quality/ResourceQualityReporter"}
    for section in ("", "Danmaku", "Decode", "Player", "Preload"):
        retired.add(f"ui/activity/Setting{section}Activity")
        retired.add(f"ui/fragment/Setting{section}Fragment")
    if device == "leanback":
        retired.add("ui/activity/SearchActivity")
    else:
        required.add("ui/activity/SearchActivity")
    dex_files = [n for n in apk.namelist() if n.startswith("classes") and n.endswith(".dex")]
    found = set()
    for name in dex_files:
        dex = apk.read(name)
        for cls in required | retired:
            if f"Lcom/fongmi/android/tv/{cls};".encode() in dex:
                found.add(cls)
    if found != required:
        raise ValueError(f"{path.name}: missing {required - found}, retired {retired & found}")


def check_split(path, device, abi, player, bundles):
    with ZipFile(path) as apk:
        check_core(apk, path, device)
        files = set(apk.namelist())
        # A stale sw600dp layout can shadow the new shared layout and crash ViewBinding on tablets.
        if device == "mobile":
            layouts = {name for name in files if name.endswith("/activity_video.xml")}
            if layouts != {"res/layout/activity_video.xml"}:
                raise ValueError(f"{path.name}: unexpected video layouts {layouts}, rerun :app:mergeMobileDebugResources --rerun")
        if any(name.startswith("assets/webui/") for name in files):
            raise ValueError(f"{path.name}: retired WebView assets found")
        obsolete = {"libxl_stat.so", "libxl_thunder_sdk.so", "libcore.so", "libjnidispatch.so"}
        if any(f"lib/{abi}/{name}" in files for name in obsolete):
            raise ValueError(f"{path.name}: obsolete Thunder or ZLive libraries")
        native = {name.split("/")[1] for name in files if name.startswith("lib/") and name.endswith(".so")}
        if native != {abi}:
            raise ValueError(f"{path.name}: unexpected native ABIs {native}")
        missing = {f"lib/{abi}/{lib}" for lib in REQUIRED} - files
        if missing:
            raise ValueError(f"{path.name}: missing {sorted(missing)}")
        runtime = apk.read(f"lib/{abi}/libc++_shared.so")
        # RN's bundled runtime lacks exports required by the current MPV build.
        if runtime != player.read(f"jni/{abi}/libc++_shared.so"):
            raise ValueError(f"{path.name}: shared C++ runtime changed, recheck MPV imports")
        if ("assets/libmitv.so" in files) != (abi == "armeabi-v7a"):
            raise ValueError(f"{path.name}: unexpected ARM32 Forcetech asset")
        for arch in ABI:
            for item in ("stdlib", "requirements"):
                if (f"assets/chaquopy/{item}-{arch}.imy" in files) != (arch == abi):
                    raise ValueError(f"{path.name}: incorrect Python assets for {arch}")
        bundle = apk.read("assets/index.android.bundle")
        if not bundle:
            raise ValueError(f"{path.name}: empty React Native bundle")
        bundles.add(sha256(bundle).digest())
    print(f"{path.name}: OK ({path.stat().st_size / 2**20:.1f} MiB)")


def main():
    bundles = set()
    libs = Path(environ.get("TV_PLAYER_LIBS", ROOT / "vendor/player"))
    with ZipFile(libs / "lib-mpvplayer-release.aar") as player:
        for device in ("mobile", "leanback"):
            directory = ROOT / "app/build/outputs/apk" / device / "debug"
            for abi in ABI:
                check_split(directory / f"app-{device}-{abi}-debug.apk", device, abi, player, bundles)
    if len(bundles) != 1:
        raise ValueError("The four splits were built with different application bundles")


if __name__ == "__main__":
    main()
