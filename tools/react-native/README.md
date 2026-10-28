# React 正式应用接入验证

正式入口为两 flavor 共用的 `NativeAppActivity`，生产页 `nativeApp=1`。手机/平板影片详情由 mobile `VideoActivity` 的 `nativeDetail=1` 页面与同一原生视频层组成；电视详情和播放器采用 React TV / `nativePlayer=1`。旧 preview 入口只用于预览与浏览器回归。

普通 Gradle Debug/Release 自动构建并打包前端。构建需要 Node.js 22.12+、`web-ui/node_modules`、Android SDK 和 JDK 21。运行需要 Android 7/API24+ 和系统 WebView109+。

```sh
npm --prefix web-ui run build
npm --prefix web-ui test
cd web-ui
npx playwright test tests/native-app.spec.ts tests/native-detail.spec.ts tests/tv-preview.spec.ts --reporter=line
```

上面浏览器测试使用模拟桥接，不能作为 Android 解码、系统权限、直播或投屏真机证据。

在根目录执行独立边界/并发回归：

```sh
python3 tools/react-native/test_manifest_policy.py
bash tools/test-native-app-service.sh
bash tools/test-native-search-service.sh
bash tools/test-native-backup-service.sh
bash tools/test-mobile-search.sh
bash tools/test-search-session.sh
bash tools/test-search-relevance.sh
bash tools/test-auto-playback.sh
bash tools/test-source-policy.sh
javac -d /tmp/qingyu-native-tests app/src/main/java/com/fongmi/android/tv/webui/NativePagePolicy.java tools/react-native/NativePagePolicyTest.java app/src/main/java/com/fongmi/android/tv/webui/ReactVideoViewport.java tools/react-native/ReactVideoViewportTest.java
java -cp /tmp/qingyu-native-tests NativePagePolicyTest
java -cp /tmp/qingyu-native-tests ReactVideoViewportTest
```

`probe.init.gradle` 只向 AndroidTest 注入测试代码，不向应用 APK 注入测试 Activity。**仅在隔离模拟器运行**，测试会保存配置并临时更改收藏/设置，不要在用户设备或用户数据上运行。

```sh
bash ./gradlew -I tools/react-native/probe.init.gradle :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest :app:assembleLeanbackDebug :app:assembleLeanbackDebugAndroidTest --console=plain
python3 tools/web-ui-probe/fixture_server.py --video /absolute/path/to/playable.mp4 --port 18764
adb -s SERIAL reverse tcp:18764 tcp:18764
# 安装同一 flavor 的主应用和 AndroidTest APK，匹配模拟器 ABI。
adb -s SERIAL shell am instrument -w -e playback true -e fixtureConfig http://127.0.0.1:18764/config com.fongmi.android.tv.test/com.fongmi.android.tv.probe.NativeAppProbe
# leanback 测试附加 -e displayMode tv；mobile 平板覆盖附加 -e displayMode tablet。
```

检查 `INSTRUMENTATION_RESULT: result=PASS`，不要只看 shell exit code。测试会验证打包页面/主框架消息桥、设置持久化、配置、原生详情/12集、Room收藏增删、M3U分组/频道、导航；指定 `playback=true` 再验证真实视频位置推进、暂停/继续，mobile 验证内嵌→全屏→原生返回。首次 Android 沉浸式引导可能拦截返回键，先在隔离环境完成该系统提示。截图保存在目标应用 external files 的 `react-native-probe/`。

正式包验证：

```sh
bash ./gradlew :app:assembleMobileRelease :app:assembleLeanbackRelease --console=plain
python3 tools/react-native/verify-release.py
```

验证四包的签名、包名/版本/应用名、ABI/ELF位数、zipalign、正式 React 启动页、无 probe Activity、直播宿主非导出，以及每一个打包 Web 资源与当前 dist 字节一致。Release/APK 验证不代表真实电视、32位盒子、投屏接收、后台下载/升级安装、数据库备份恢复已经实机验收。
