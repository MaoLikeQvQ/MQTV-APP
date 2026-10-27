# Web UI / native player integration probes

This is an **opt-in Debug integration package**. Normal builds do not include the probe Activity or Web assets and retain the existing native controls. With the assets present, the real mobile `VideoActivity` mounts transparent React controls over the existing player; source resolution, playback service, decoding and history remain native. The separate M0 host still exists for fixed-viewport and reattachment checks.

The real controller serves only bundled assets from a fixed HTTPS origin, blocks external navigation and network access in the WebView, and validates commands in the native host. It falls back to the original controller when the local page cannot start. This is a player integration, not a migration of the native homepage to React.

## Build

From the repository root (Node >= 22.12 available to Gradle):

```sh
npm --prefix web-ui ci
bash ./gradlew -I tools/web-ui-probe/probe.init.gradle :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest --console=plain
```

`mergeMobileDebugAssets` builds the preview and copies fresh `dist` into generated assets. No manual copy or production Gradle change is required.

The copy task is registered through AGP's `addGeneratedSourceDirectory`, so its
output and build dependency are both inputs to the variant asset merge. Before
installing, verify the APK itself contains the page and the matching JS/CSS:

```sh
unzip -l app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk | rg 'assets/webui/'
```

The expected entries include `assets/webui/index.html`, its referenced files under
`assets/webui/assets/`, and the local posters. A successful web build or a populated
`app/build/generated/webUiProbeAssets/` alone is not proof that assets entered the APK.

## Run on an isolated device/emulator

The Debug app uses the existing application ID. **Do not install over a user's Release app**: the signatures differ and uninstalling would lose app data. Use an isolated device/emulator or an explicitly approved test build workflow.

Select the APK matching the target ABI from `app/build/outputs/apk/mobile/debug/`, then install it and the test APK under `app/build/outputs/apk/androidTest/mobile/debug/`.

### Real VideoActivity controls

Start the loopback-only CMS fixture with a playable MP4 at least 15 seconds long:

```sh
python3 tools/web-ui-probe/fixture_server.py --video /absolute/path/to/fixture.mp4
adb -s SERIAL reverse tcp:18763 tcp:18763
adb -s SERIAL shell am instrument -w \
  -e nativeControls true -e fixtureConfig http://127.0.0.1:18763/config \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.WebUiProbe
```

This checks the actual playback service/decoder and React bridge: pause/play,
touch seeking, speed, selected route, episodes, previous/next, stale command
rejection, fullscreen/system bars, drawer back, exit rotation and native settings.
The test requires a real **1440×3200, 560 dpi** display; landscape must measure
3200×1440. Use an AVD whose physical display has those dimensions and confirm
`adb shell wm size` / `wm density`. A scaled screenshot is not display evidence.
Dismiss Android's first immersive-mode teaching prompt in the isolated AVD before
running automated input. Screenshots are saved under external files `native-controls/`.
The fixture runner restores the previously selected subscription when it finishes;
an older probe's selected loopback fixture is restored to the already cached real
resource pool. Run it only on the isolated test device described above.

### Returning-user startup

Initialize the native homepage against the resource pool once, then run:

```sh
adb -s SERIAL shell am instrument -w -e homeStartup true \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.WebUiProbe
```

This requires valid persisted resources, checks that the initialization overlay
stays hidden, and samples the same pager/list for eight seconds after cached
videos render. It fails if the list clears or the pager is rebuilt. It tests the
actual Android UI; offline JVM tests separately cover first-use and retry states.

An optional external stream smoke test uses the first persisted recommendation:

```sh
adb -s SERIAL shell am instrument -w -e nativeControls true -e remotePlayback true \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.WebUiProbe
```

This checks one real detail/stream/decode/pause chain, not availability of the
whole pool. Always check `result=PASS`, not just the shell exit code.

### Original M0 host

Use a local playable MP4 at least 15 seconds long, preferably a portrait 3:4 video to verify that it cannot grow the 16:9 host. Copy it to Debug private storage (replace `SERIAL` and the local fixture path):

```sh
adb -s SERIAL shell run-as com.fongmi.android.tv mkdir -p files
adb -s SERIAL exec-in run-as com.fongmi.android.tv sh -c 'cat > files/webui-probe.mp4' < /absolute/path/to/fixture.mp4
adb -s SERIAL shell am instrument -w \
  -e mediaUri file:///data/user/0/com.fongmi.android.tv/files/webui-probe.mp4 \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.WebUiProbe
```

Missing media, missing React content, playback failure, invisible seekbar or input failures must return `result=FAIL`. Verify `result=PASS` in the instrumentation output, not just the shell exit code.

The probe checks actual native decoding, fixed viewport, landscape/portrait, pause button, seeking with touch input, controller recall, fullscreen/back and reuse of the same player/WebView. The environment record includes explicit CSS test measurements; it is not yet an end-to-end native-to-React environment event channel.

The opt-in Activity is also useful for manual split-screen, background/resume and surface-loss checks. Record the device model, API level, WebView version, ABI, video fixture and observed controls separately for each real phone/tablet. Instrumentation orientation requests may be ignored on some large-screen Android versions; record that limitation and perform the physical orientation check manually.

## Evidence (2026-10-26)

- User confirmed no physical devices are currently available.
- Runtime evidence is collected from a dedicated Android 16/API 36 ARM64 AVD,
  1440×3200 at 560 dpi, with WebView 133.0.6943.137. This does not establish a
  minimum WebView version or physical phone/tablet compatibility.
- The browser preview uses local curated content, not the user's resource pool. Browser progress is explicitly a visual fixture and makes no claim about real search or latency.
- Compilation and browser test results are recorded in [migration progress](../react-ui-migration-progress.md).
- Device logs and screenshots are under `output/emulator-2026-10-26/`; the final
  report distinguishes local fixture checks, external playback and startup checks.
