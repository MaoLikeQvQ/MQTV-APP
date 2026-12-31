# Android / ARM64 compatibility

## TV Next build checks

For the current branch see [TV Next](tv-next/README.md). The ARM64 builds filter the ARM32-only Forcetech asset. Both ARM64 debug APKs passed the static library checks with RELRO warnings. The earlier 16 KB device results below apply to the older builds only.

## Earlier acceptance status

The mobile app uses compileSdk / targetSdk 37 and builds separate ARM64 and ARM32 APKs.
ARM64 is `arm64-v8a`; naming an APK "64-bit" is not itself compatibility evidence.

A disposable emulator used the locally installed Android 17 / API 37.2 Google Play
ARM64 16 KB system image, revision 6 (`CP41.260831.007`). Runtime probes confirmed
`Process.is64Bit() == true` and `sysconf(_SC_PAGESIZE) == 16384`.
The user's active emulator and installed app were not modified.

| Surface | Measured result |
| --- | --- |
| Home / search / direct playback entry / episode selection / alternate playback / fullscreen / rotation / hidden settings | PASS with compatibility enabled and with it explicitly disabled |
| QuickJS initialization and `21 * 2` | PASS with compatibility disabled |
| MPV / FFmpeg / ASS native library loading | PASS with compatibility disabled; not playback or subtitle rendering acceptance |
| Python startup, `ssl`, `sqlite3` | PASS up to these imports with compatibility disabled |
| Python `lxml.etree`, XML/XPath, XSLT, PyQuery and XZ XML input | Fixed ARM64 XML/XSLT wheels; see the dated repair evidence below |
| Thunder SDK | Removed from current APK by product decision; earlier failure below is historical |
| APK ZIP alignment | PASS: `zipalign -c -P 16 -v 4` |
| Full native 16 KB structural audit | FAIL; includes Python `.imy` archives and unclassified native assets |

The full audit includes Python `.imy` ZIPs, not only APK `lib/`. RELRO end
misalignment is now reported as a layout warning, not a universal loader rejection:
Bionic may round the protected range and several such libraries pass strict runtime
loading. LOAD alignment errors and wrong ELF class remain hard failures. A passing
LOAD audit is still insufficient: the current Thunder library passes that structural
check but fails on the API 37 16 KB image at runtime. Do not infer its precise cause
from a RELRO remainder alone.
Forcetech's P2P native libraries are ARM32-only; `assets/libmitv.so` is ELF32 and
does not supply ARM64 support.

This app is **not accepted as fully compatible** with current Android / 16 KB devices.
Production manifest `android:pageSizeCompat="enabled"` remains in place. It can aid
legacy libraries but is not a fix or an acceptance criterion. Merely raising SDK,
changing APK names, running zipalign, or hiding a compatibility warning cannot fix ELF layout.

## Thunder support removal

The user explicitly dropped Thunder support after the repair tests below.
The unused Thunder module and `thunder-release.aar` have been removed from the
checkout. The app and SDK still exclude that AAR when using an external player
directory. The unused ZLive module and its JNA dependency have also been removed.
Both manifests omit thunder/magnet/ed2k schemes, clipboard sniffing excludes them,
and playback of remaining legacy thunder/magnet/ed2k/torrent URLs reports an
unsupported-protocol error. No user history or cached files are deleted.

The current ARM64 audit has 137 candidates, 1 hard failure (Forcetech ELF32
asset), and 101 RELRO warnings. All four mobile/leanback ARM64/ARM32 APKs were
checked for absence of Thunder native libraries and SDK class descriptors.

Thunder is no longer a compatibility blocker for the shipping APK. Forcetech's
ARM32-only implementation and remaining native feature coverage still prevent a
blanket full-compatibility claim. Earlier Thunder runtime results below describe
the pre-removal APK and are retained as historical evidence.

## 2026-10-22 repair evidence

ARM64 Python XML/XSLT is repaired using local build-100 wheels under
`core/chaquo/wheels`. `tools/prepare-python-16k.py` pins source archives and original
wheel templates by SHA256, rebuilds with NDK 29 and 16 KB max/common page sizes,
and regenerates wheel RECORD hashes. Static PIC liblzma preserves XZ input;
Python 3.10 and the original libxml2 2.9.8 / libxslt 1.1.32 ABI versions remain.
ARM32 keeps upstream wheels. This is an alignment repair, not a security upgrade.

A new disposable API 37 ARM64 emulator confirmed a 16384-byte page size. The debug
manifest explicitly disabled page-size compatibility; the test APK's packaged
XML libraries were byte-compared with the rebuilt wheels. Results:

- Python imports `ssl`, `sqlite3`, `lxml.etree`, `ujson`, `Crypto.Cipher.AES`: PASS.
- XML parsing and XPath, XSLT transformation, PyQuery CSS parsing: PASS.
- Read and parse an actual XZ-compressed XML temporary file: PASS.
- QuickJS evaluation plus MPV / FFmpeg / ASS library loading: PASS.
- Thunder: still FAIL, `program alignment (8192) cannot be smaller than system
  page size (16384)`. Both public upstream copies checked match the current
  vendor SDK. LOAD p_align checks pass; the precise extra runtime rejection
  must not be attributed to a specific ELF field without matching linker evidence.
- ZIP alignment: PASS using `zipalign -c -P 16 4`.
- Full audit: 139 native candidates, 1 hard failure (`assets/libmitv.so`, ELF32),
  102 RELRO warnings requiring feature-specific runtime coverage. All three rebuilt
  XML libraries have neither LOAD errors nor RELRO warnings.

Evidence is under `app/build/outputs/ui-validation/16k-repair-2026-10-22/`.
The native build script was exercised from downloaded source through final wheels.
Five audit unit tests pass. Normal mobile debug APKs are rebuilt after testing to
restore the production compatibility setting. The user's emulator/data were left
unchanged. Native loading and parsing probes do not establish real playback,
Thunder downloading, all Python source workflows or physical-device acceptance.

Rebuild the local wheels:

```sh
python3 tools/prepare-python-16k.py --ndk "$ANDROID_SDK_ROOT/ndk/29.0.14206865"
```

## Reproduce checks

Use the project's configured JDK 21 / Android SDK. For a normal APK:

```sh
./gradlew :app:assembleMobileDebug --console=plain
python3 tools/check-android-native.py \
  app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk \
  --output app/build/outputs/ui-validation/android-native-compat.json
python3 -m unittest discover -s tools/tests -p test_android_native.py
```

The audit deliberately exits nonzero on native structural problems. It recursively
checks ELF files inside Chaquopy `.imy` ZIPs; examining only APK `lib/` is incomplete.
Check ZIP alignment separately with the SDK's `zipalign -c -P 16 -v 4 APK`.

To test without the app's page-size compatibility mode:

```sh
./gradlew -I tools/source-probe.init.gradle -Pstrict16kProbe -PnativeOnlyProbe \
  :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest --console=plain
```

The flag adds a **debug-only test manifest overlay** that disables page-size
compatibility. Install the matching ARM64 APK and test APK only on a disposable
ARM64 / 16 KB emulator, grant notification permission, then run each engine in a
separate instrumentation invocation:

```sh
adb -s TEST_SERIAL shell am instrument -w -e nativeEngine quickjs \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.NativeRunner
```

Engine names: `quickjs`, `python`, `thunder`, `mpv`, `ffmpeg`, `ass`. An instrumentation
crash/timeout is a failure, even if the shell command exits zero. Check `nativeResult`,
`is64Bit` and `pageSize`. Omit `nativeOnlyProbe` and use SourceProbe for UI checks with the existing local fixture and `uiConfig`;
start from cleared **disposable test app data** to avoid history changing selected episodes.
Use 1080x1920 / density 420 for the existing wide-layout probe.

Do not distribute the strict test APK. Rebuild without the init script / flag to
restore the normal manifest before copying any user-facing APK.
Results are saved in `app/build/outputs/ui-validation/android37-16k/`.

## Remaining dependency work

- Thunder support is removed by product decision, including magnet/ed2k/torrent
  playback. Its AAR is excluded from both flavors, and neither vendor `.so` is packaged.
- ARM64 XML/XSLT wheels are now rebuilt locally; retain strict parsing regression
  checks when replacing them. ARM32 continues using upstream wheels for Python 3.10.
- Rebuild/replace other native dependencies flagged by the structural audit before
  declaring full compliance. Preserve MPV, FFmpeg, ASS and Python behavior while doing so.
- ARM32-only Forcetech protocols require an ARM64 implementation or an explicit product
  decision about those protocols. Packaging a 32-bit asset inside an ARM64 APK cannot solve it.
- After dependencies pass, repeat MP4/HLS, actual JS/Python/JAR source search-to-playback,
  software decode, MPV, subtitles, rotation, fullscreen and background/resume on ARM64
  hardware. Library loading and fixture UI tests do not establish those results.

References: [Android 16 KB page-size guide](https://developer.android.com/guide/practices/page-sizes),
[AOSP linker segment loading](https://github.com/aosp-mirror/platform_bionic/blob/master/linker/linker_phdr.cpp).
