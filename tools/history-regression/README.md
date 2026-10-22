# Nullable history / favorites regression

Build and run on the existing emulator without inserting or deleting database rows:

```sh
./gradlew -I tools/history-regression/probe.init.gradle \
  :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest --console=plain
adb -s emulator-5554 install -r app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/mobile/debug/app-mobile-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w \
  com.fongmi.android.tv.test/com.fongmi.android.tv.probe.HistoryRegressionProbe
```

Require `result=PASS`. Covers null names/posters in History and Keep, null history
flags, changes in both directions, timestamps, and actual AsyncListDiffer background
comparison through BaseItemCallback. Uses only in-memory records; does not clear data.

2026-10-22: PASS on Android 17 / SDK 37 ARM64 emulator. Mobile debug build passed;
existing recent-history and favorites pages were also checked separately using UI.
This is regression evidence for the list crash, not complete Android platform or
native playback compatibility acceptance. See tools/android-compatibility.md.
