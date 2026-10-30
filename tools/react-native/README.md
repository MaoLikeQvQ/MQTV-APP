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

手机普通页面的系统栏留白可单独验证，无需 fixture，也不会更改订阅、收藏或设置：

```sh
adb -s SERIAL shell am instrument -w -e safeAreaOnly true com.fongmi.android.tv.test/com.fongmi.android.tv.probe.NativeAppProbe
```

此检查要求状态栏可见，并断言 WebView 的实际边界避开系统栏与摄像头安全区；仅给 WebView 设置 padding、但视口仍铺满屏幕时会失败。全屏播放及返回后的系统栏恢复仍由上述播放检查覆盖。

使用当前资源重现搜索后播放（会访问资源网络并正常写入播放历史，不更改订阅或收藏）：

```sh
adb -s SERIAL shell am instrument -w -e playbackStartupOnly true -e searchKeyword 凡人修仙传 -e sourceKey search_3b1a1b7bec466fe3e0efbbb5a569bc98 com.fongmi.android.tv.test/com.fongmi.android.tv.probe.NativeAppProbe
```

`sourceKey` 为本次问题的来源标识，其他资源池需替换为其实际搜索结果的来源。省略搜索参数时检查首页首项。检查实际播放位置、暂停/继续、全屏/退出命令，并继续观察 20 秒；不替代系统返回手势验收。

验证直接打开搜索第一项时，去掉 `-e sourceKey ...`；这会保留分组的首选来源以及完整 `searchSources`，覆盖首选插件不兼容时尝试同片名其他来源的入口。显式选择线路或集数时不会自动换来源，所有候选都不可用时仍返回错误。

2026-10-29 调试器截获第三方 JAR 的 `com.github.catvod.spider.Init$3.run` 调用 `android.os.Process.killProcess`，造成搜索/播放期间整个主进程退出。对应文件 SHA-256 为 `5fd276c06ca4152f3136374b82fc0a2161d7659981841846d2fbb5326d3fef47`，MD5 为 `c1978e5cec469f66f07efd37d39ec26a`。`JarLoader` 仅在执行前拦截此内容版本；不根据站名、网盘类型或 URL 屏蔽其他插件版本。该版本需由资源提供方更新为兼容版本，普通来源应继续可播放。

正式包验证：

```sh
bash ./gradlew :app:assembleMobileRelease :app:assembleLeanbackRelease --console=plain
python3 tools/react-native/verify-release.py
```

验证四包的签名、包名/版本/应用名、ABI/ELF位数、zipalign、正式 React 启动页、无 probe Activity、直播宿主非导出，以及每一个打包 Web 资源与当前 dist 字节一致。Release/APK 验证不代表真实电视、32位盒子、投屏接收、后台下载/升级安装、数据库备份恢复已经实机验收。

### 内置 WoGG / 夸克适配

Mobile 的 csp_Wogg、csp_WoGGGuard、csp_WoggGuard 优先使用 WoggSpider，不初始化外部 JAR。
读取 ext.siteUrl / ext.site 的 HTTPS 镜像；Guard 未提供站点时使用与 Desktop 一致的公开 WoGG 站点。
详情顺序寻找首个有可播放选集的夸克分享，其他网盘不在此次内置适配范围。
QuarkDrive 负责目录分页、转存任务和视频地址；用户播放时才转存所选文件至 MQTV 目录。
凭证、转存记录保存在 Android Keystore 加密文件；页面不会得到分享访问令牌或 Cookie。
QuarkMediaProxy 仅监听 127.0.0.1，随机资源路径，支持 Range、HLS URI/密钥改写，Cookie 仅发往夸克域名。

React 设置中的授权管理支持内测码领取和扫码更新。已有凭证优先复用，更新成功才替换，普通错误保留凭证。
明确 401 不自动重放转存写请求；下次显式请求可领取另一后台账号，本地扫码失效则需重新扫码。
BACKEND_BASE_URL 提供后台基础地址，代码保留并拼接接口路径。-PquarkAuthUrl 可显式覆盖授权接口，未指定时沿用资源地址的协议、主机和端口派生 /api/authorizations/quark；构建配置见根目录 README。
保留原有本地扫码存储标识以读取既有授权；HTTPS 后台证书必须正常，证书错误不会自动回退明文或忽略校验。显式配置 HTTP 资源后台时，仅允许同主机、同端口的授权接口使用 HTTP。

构建使用本文的 react-native probe.init.gradle。
NativeAppProbe 参数 quarkOnly=true 包含 HTML、分享边界、Cookie 合并、隔离授权持久化与本机代理协议测试。
参数 quarkAuthUiOnly=true 验证真实打包授权页面和二维码生成。
quarkOnly=true 下，增加 quarkLive=true、sourceKey=<实际搜索来源key>、searchKeyword=凡人修仙传 验证真实站点搜索。
再增加 quarkDetail=true 需要设备内有效授权，遍历真实目录；quarkPlay=true 会实际转存所选视频并检查代理响应。
代理字节不等于解码成功，完整播放应继续运行 playbackStartupOnly 并指定该来源。
