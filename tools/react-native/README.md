# React Native 宿主与业务回归

手机、平板与电视均由 `NativeAppActivity` 加载 APK 内的 React Native 前端。点播、直播、投屏控件和更新提示由 Android 提供。先按[构建说明](../../DEVELOPMENT.md#准备环境)准备工具链、播放器 AAR 和签名，以下命令从仓库根目录执行。

## 本地检查

```sh
npm --prefix frontend ci
npm --prefix frontend run typecheck
python3 -B tools/react-native/test_manifest_policy.py
bash tools/test-native-app-service.sh
bash tools/test-native-search-service.sh
bash tools/test-native-backup-service.sh
bash tools/test-mobile-search.sh
bash tools/test-search-session.sh
bash tools/test-auto-playback.sh
bash tools/test-source-policy.sh
```

## Android 探针

[NativeAppProbe](instrumentation/NativeAppProbe.java) 仅注入 AndroidTest。在专用空模拟器设置 `ANDROID_SERIAL`，确认设备身份。示例使用 ARM64 手机包。电视使用 `Leanback` 构建任务及 `leanback` 路径和文件名，ARM32 则改用 `armeabi-v7a`。两端主应用和测试应用分别使用相同包名，请按端成对安装。

```sh
bash ./gradlew --max-workers=1 -I tools/react-native/probe.init.gradle :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest
adb install -r -g app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk
adb install -r app/build/outputs/apk/androidTest/mobile/debug/app-mobile-debug-androidTest.apk
adb shell am instrument -w com.fongmi.android.tv.test/com.fongmi.android.tv.probe.NativeAppProbe
```

默认启动首页，检查可见内容、四边安全区域和非电视设备的状态栏。旧命令的 `-e safeAreaOnly true` 也走该路径。检查输出中的 `result=PASS` 和 `INSTRUMENTATION_CODE: -1`。

- 已导入本地测试订阅时，在 `-w` 后加 `-e expectedText 控件对接测试` 检查测试影片可见。订阅准备、下载及播放恢复使用另一套 [SubscriptionProbe](../tv-next/README.md#隔离设备回归)。切换探针时按对应说明重新构建并安装测试 APK。
- `-e quarkOnly true` 运行[夸克业务检查](instrumentation/NativeQuarkChecks.java)，覆盖 HTML 解析、分享地址、Cookie 合并、隔离授权存储和本地代理。可选 `quarkLive`、`quarkDetail` 和 `quarkPlay` 会访问真实资源或账号，播放检查还会触发转存。仅在已授权的测试环境使用。代理收到字节不能证明成功解码。

## 正式包校验

按[打包说明](../../DEVELOPMENT.md#打包与校验)同时构建两端正式包后，先核对[校验脚本](verify-release.py)中的 Android SDK Build Tools 版本、发布版本和签名指纹，再执行 `python3 -B tools/react-native/verify-release.py`。脚本检查 Phone、Tablet、TV 三个 APK 的签名、版本、双 ARM 架构、启动入口、对齐、React Native 代码包及旧网页资源残留。真机播放、投屏、遥控器和升级安装需另行验收。

## 历史记录

2026-10-29 调试器截获第三方 JAR 的 `com.github.catvod.spider.Init$3.run` 调用 `android.os.Process.killProcess`，造成搜索/播放期间整个主进程退出。对应文件 SHA-256 为 `5fd276c06ca4152f3136374b82fc0a2161d7659981841846d2fbb5326d3fef47`，MD5 为 `c1978e5cec469f66f07efd37d39ec26a`。`JarLoader` 仅在执行前拦截此内容版本；不根据站名、网盘类型或 URL 屏蔽其他插件版本。该版本需由资源提供方更新为兼容版本，普通来源应继续可播放。
