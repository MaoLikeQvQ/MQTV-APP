# TV Core Android SDK

手机、平板与电视宿主共用同一份核心。订阅转换、站源加载、点播与直播、搜索、自动恢复、预取缓存、Room、收藏与历史、备份与网盘业务、定时刷新、下载和前端命令分发均由库提供。React Native 界面、原生播放控件和更新提示、前台媒体服务、系统权限、局域网服务和应用签名由宿主负责。

文中的命令和产物路径均相对于仓库根目录。核心与运行环境位于 `core/`，Gradle 任务仍使用 `:tv-core`、`:catvod`、`:quickjs` 和 `:chaquo`。

JS 和 Python 运行时首次使用对应插件时才启动。同一加载器内，同一站点的并发请求共享一次初始化。初始化失败时，下次请求会重新尝试。切换订阅时，旧加载器立即停用并异步释放，新的加载器独立缓存 QuickJS 模块。插件授权仍由订阅配置和站点入口检查。

## 只构建 SDK

在仓库根目录使用 Android SDK 37、JDK 21、现有 Python 构建环境和已准备的本地播放器 AAR。默认从 `vendor/player/` 读取播放器及协议适配库的 AAR，传 `-PtvPlayerLibs=/path/to/aar-directory` 可使用独立目录。`tvCoreOnly` 让 Gradle 跳过整个 `:app` 项目，无需应用签名、页面代码或 Node 构建。

```sh
bash ./gradlew -PtvCoreOnly=true :tv-core:testDebugUnitTest :catvod:testDebugUnitTest :quickjs:testDebugUnitTest :tv-core:bundleSdk
python3 -B tools/tv-next/verify-core.py
```

| 产物 | 用途 |
| --- | --- |
| `core/tv-core/build/outputs/aar/tv-core-release.aar` | 业务代码、Room 生成类、资源、MPV 证书、任务注册和 R8 消费规则 |
| `core/tv-core/build/outputs/sdk/` | 可直接接入宿主的完整目录。含核心、CatVod、QuickJS、Chaquopy、播放器 AAR 和 Maven 依赖清单 |
| `core/tv-core/build/outputs/distribution/tv-core-sdk.zip` | 上述目录的压缩包。解压后传目录路径给宿主 |

核心 AAR 依赖其他本地 AAR 和 Maven 库。分发时使用完整目录或 ZIP，并保留 `dependencies.txt`。Maven 依赖由宿主构建时解析。第三方二进制依赖需遵守各自的许可与分发条件。

## 在本仓库验证二进制接入

默认开发构建通过 `project(':tv-core')` 联调。指定 `tvCoreSdk` 时只配置 `:app`，不包含四个 Java 业务及运行时源码项目。可用 `projects` 核实。宿主仍需按[开发指南](../../DEVELOPMENT.md#准备环境)配置签名和原生构建环境，在仓库根目录运行 `npm --prefix frontend ci` 安装前端依赖。

```sh
bash ./gradlew -PtvCoreSdk=core/tv-core/build/outputs/sdk --max-workers=1 \
  projects :app:assembleMobileDebug :app:assembleLeanbackDebug
TV_PLAYER_LIBS=core/tv-core/build/outputs/sdk python3 -B tools/tv-next/verify-apks.py
```

## 接入约定

- 以 `com.fongmi.android.tv.App` 为 Application 基类。参考宿主的 `TvApplication` 实现 `TvCore.Host` 和 `coreOptions()`。基类在 `attachBaseContext` 中安装一次配置并初始化 CatVod，子类的生命周期回调必须调用父实现。
- 宿主提供设备类型、局域网服务地址、打开视频、文件授权、消息提示和可销毁的网页解析器。更新和网盘授权端点由宿主显式传入，订阅只在运行时添加。不要将凭据写入 SDK 或日志。
- `NativeAppService` 在每个前端会话结束时调用 `close()`。播放交给 `PlayerManager` 管理，媒体会话、通知、界面与系统服务生命周期归宿主管理。
- 保持数据库名 `tv`、版本 35 及原有实体和迁移逻辑。Room 的 schema 位于 `core/tv-core/schemas/`。Java 包名保留以兼容反射、插件和已持久化的组件名。
- 最低 API 24，使用 Java 21 和 core library desugaring。按宿主现有配置打包两种 ARM ABI，保留 MPV 所需 C++ 运行库，检查 Chaquopy 资源与 ABI 一致。新宿主还需配置 AndroidX Startup、Glide、EventBus、权限及媒体服务，具体实现可参考本仓库。
- 核心随 APK 分发。独立更新的站源插件仍需可信来源，且与应用共享进程。替换 SDK 需要重新构建并签名 APK。
