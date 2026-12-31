# TV Next 构建与验证

手机和平板共用 `mobile`，电视盒子使用 `leanback`。两个版本仅打包 [frontend/](../../frontend/) 下的 React Native TV 前端。主界面在 Android 上直接渲染，详情页选线、选集后启动原生播放器。更新提示也使用 Android 控件。网页解析等功能仍可能需要系统 WebView。

沿用原包名、签名和数据库，覆盖安装会共享本地数据。请使用单独的空模拟器调试。

## 代码入口

| 路径 | 职责 |
| --- | --- |
| [tv-core](../../core/tv-core/) | 独立生成 Android 核心库及配套运行时包。见 [SDK 构建和二进制接入](../../core/tv-core/README.md)。 |
| [VodSubscriptions](../../core/tv-core/src/main/java/com/fongmi/android/tv/api/config/VodSubscriptions.java) | 校验、提交、激活与移除。移除后仅在配置行中保留 ID 和地址指纹，重新添加同一完整地址并通过校验后可找回对应历史和收藏。 |
| [NativeAppService](../../core/tv-core/src/main/java/com/fongmi/android/tv/webui/service/NativeAppService.java) | 负责手机、平板和电视的业务请求与身份校验。与 Room、播放器、站源加载器和业务服务一同打入核心。宿主处理系统服务和页面导航。 |
| [NextRenderer](../../app/src/main/java/com/fongmi/android/tv/webui/NextRenderer.java) 和 [client.ts](../../frontend/src/client.ts) | 打包内置的 TypeScript 入口，转发请求和事件。海报用令牌，选集用原生标识。 |
| [播放策略](../automatic-playback.md) | 单次请求去重、错误分类、内核限制及测试。 |

资源地址只在应用内配置。没有选中的订阅就不安排资源更新。在线更新与授权码服务可独立启用，参数见[构建说明](../../DEVELOPMENT.md#可选服务)。备份只有在用户确认后导出，换机恢复所需的完整订阅地址可能包含访问凭据。请将备份当作私人文件保管。

订阅默认启用外部插件，包括刷新后新增的插件。外部插件与应用共享进程，请只添加可信订阅。可在“订阅管理 → 外部插件信任”中停用当前订阅的插件，刷新和切换订阅会保留该选择。没有内容摘要时，导入阶段无法识别相同 URL 下被替换的代码。

多仓或私有网络规则不能安全地用于网页嗅探时限制该线路，带账号密码的 SOCKS 代理不可用。需要仓级代理、域名规则、按域请求头或私有凭据时只使用 ExoPlayer。

应用启动、直播和点播的父页面都使用 `NativeAppActivity`。旧首页类及 manifest 别名已移除。点播、直播与电视投屏分别使用 `VideoActivity`、`LiveActivity` 和 `CastActivity` 的原生控件。

## 本地构建

先按[开发指南](../../DEVELOPMENT.md#准备环境)准备 Android SDK、`vendor/player/` 下的播放器 AAR 和签名。新宿主还使用 NDK `29.0.14206865` 与 CMake `3.22.1`。在仓库根目录执行以下命令。

```sh
npm --prefix frontend ci
npm --prefix frontend run typecheck
bash ./gradlew --max-workers=1 :tv-core:testDebugUnitTest :catvod:testDebugUnitTest :quickjs:testDebugUnitTest :tv-core:assembleRelease :app:assembleMobileDebug :app:assembleLeanbackDebug
python3 -B tools/tv-next/verify-apks.py
python3 -B tools/check-android-native.py app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk
python3 -B tools/check-android-native.py app/build/outputs/apk/leanback/debug/app-leanback-arm64-v8a-debug.apk
```

AAR 在 `core/tv-core/build/outputs/aar/`。调试包在 `app/build/outputs/apk/{mobile,leanback}/debug/`。四包检查核对 React Native、Hermes、MPV、C++ 运行库、Python 资产及 ABI。ARM32 专用的 Forcetech 协议在 64 位进程中会提示换线。

检查四个 APK 都包含同一份 `assets/index.android.bundle`，且没有旧网页主界面、播放控件或更新弹窗资源。APK 静态检查不能证明缺少系统 WebView 的设备可以完成所有播放流程。

## 隔离设备回归

[SubscriptionProbe](instrumentation/SubscriptionProbe.java) 会写入合成记录并验证备份事务。它只适合空白测试环境。先设定 `ANDROID_SERIAL` 指向专用 ARM64 模拟器，检查设备身份，再执行下列命令。ARM32 设备改用对应的应用包。

```sh
bash ./gradlew --max-workers=1 -I tools/tv-next/probe.init.gradle :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest
adb install -r -g app/build/outputs/apk/mobile/debug/app-mobile-arm64-v8a-debug.apk
adb install -r app/build/outputs/apk/androidTest/mobile/debug/app-mobile-debug-androidTest.apk
adb shell am instrument -w -e isolated true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
```

检查结果中的 `status=PASS` 和 `INSTRUMENTATION_CODE: -1`。仅凭 adb 命令的退出码无法判断断言是否成功。默认用例在模拟器回环地址生成订阅，验证重复参数、子仓同名站点、旧记录兼容、错误回退、跨订阅访问、无痕、备份、定时任务与移除重加。

同一用例还会检查相对海报地址、固定地址节目单去重和无文件名响应头的 STRM。测试服务器先返回一份无效脚本，再在同一地址提供有效脚本。看到 `verifiedPluginLifecycle=true` 表示 QuickJS 已成功重试、复用实例并在切换加载器后重新获取脚本，Python 也已加载本地测试插件。测试直接调用加载器，不涉及第三方订阅的插件授权流程。

`verifiedLiveTransport=true` 检查列表切换、同名频道合并及分段凭据隔离，使用本机回环地址。`verifiedLocalSubtitles=true` 检查本地视频入口挂载简体 ASS、VTT，并排除其他影片及弹幕 XML。此项只验证字幕发现和格式标记。

可选的媒体测试使用自己有权使用的 60 秒以上 MP4，准备好后在单独终端保持下列服务运行。

```sh
python3 -B tools/tv-next/fixture_server.py --video /path/to/local-test.mp4 --port 18763
```

在空模拟器上执行以下命令。第一步将回环地址转到本机。第二步验证系统下载和本地文件可用性，并保留本地测试订阅。只测试播放交互时可省去 `-e offlineFixture true`。`recoverLocal` 只向播放器监听器注入解码故障，检查各模式的实际画面宽度和播放进度。重复运行时会续播，若进度已接近片尾，先在模拟器的「最近」中移除测试片的记录，避免跨集后进度归零影响断言。

```sh
adb reverse tcp:18763 tcp:18763
adb shell am instrument -w -e isolated true -e offlineFixture true -e seedLocal true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
# 仅 mobile 包。检查窗口模式、操作栏按住停表与松手后 1.5 秒隐藏、横屏侧栏不改变视频尺寸。
# 同时检查长按 2 倍速、松开及取消恢复原速、左右分区亮度和音量，以及双指缩放时不会触发倍速。
adb shell am instrument -w -e isolated true -e gestureLocal true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
adb shell am instrument -w -e isolated true -e recoverLocal true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
adb shell am instrument -w -e isolated true -e autoNextLocal true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
adb shell am instrument -w -e isolated true -e guideLocal true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.SubscriptionProbe
adb reverse --remove tcp:18763
```

复测电视时用 `:app:assembleLeanbackDebugAndroidTest` 和 `:app:assembleLeanbackDebug` 构建，改装 `leanback/debug/app-leanback-arm64-v8a-debug.apk` 及 `androidTest/leanback/debug/app-leanback-debug-androidTest.apk`，保留同一测试订阅和端口转发，然后依次执行 `recoverLocal`、`autoNextLocal` 和 `guideLocal`。两端的测试包使用同一个测试应用 ID。

连播用例需要至少 10 秒的视频并保持默认的自动连播设置。探针跳到第 7 集最后 8 秒，等待 Exo 自然发出 `STATE_ENDED`，并确认第 8 集开始输出视频且进度到达 500 毫秒。成功时返回 `naturalAutoNext=true`。这个用例覆盖字幕时钟阻塞片尾的问题。

默认订阅用例会检查节目单日期优先级、缓存命中、取消和合并收藏的认证隔离，成功时返回 `verifiedProgressiveGuide=true`。单独的 `guideLocal` 会在隔离模拟器中配置临时直播订阅，使用同一个本地 MP4 和原生直播入口。手机和电视都应返回 `verifiedVisibleGuide=true` 和 `verifiedLiveReplay=true`，分别确认四天的节目单中当前节目已显示并选中、回看与返回直播的地址和画面进度正确。电视还应返回 `verifiedRemotePairing=true`。本地回环用例不验证外部直播商的认证服务，也不加载真实的 TVBus 引擎。

[播放探针](instrumentation/PlaybackRecoveryChecks.java) 要求每个支持的组合有有效视频宽度、播放状态和至少 1.1 秒进度增量，切换时最多允许 1 秒的进度回差。结果还应有 `networkClassified=true` 与 `terminalErrors=1`。虚拟设备 `ranchu` 和 `goldfish` 的 MPV 硬解跳过，输出 `mode_2=skipped`。模拟器的硬解模式只说明请求了平台解码路径。

探针在暂停时注入解码资源回收和解码故障。确认 `preservedPausedState=true`、`ignoredStaleError=true`、`scopedControls=true`，分别验证暂停、1.25 倍速和单集循环保持，重复的旧回调被丢弃，排队的控制命令在原请求停止后失效。

Android 系统下载器可能会等待网络通过联网验证。离线任务只支持无鉴权、无查询参数、无仓级代理的公开直连 MP4，预检拒绝重定向，下载完成后再次验证任务归属、文件头和大小。暂停与续传能力返回 false。应用内下载页面待重新设计。

本地回环、注入故障、压缩构建和 ARM64 模拟器结果各有范围。API 24、ARM32 盒子、实际缺失 WebView 的系统、16 KB 页设备、第三方插件、账号授权、真实电视音画和长时间自然故障需另行验收。
