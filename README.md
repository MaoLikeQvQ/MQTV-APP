# 晴雨影视（MQTV-APP）

晴雨影视是一款面向 Android 手机、平板、电视和盒子的开源播放器，基于 [FongMi/TV（影視TV）](https://github.com/FongMi/TV) 二次开发。你可以直接打开本地影音文件，也可以使用自己的订阅浏览、搜索和播放影片。

> **使用声明**　应用不预置影视订阅，不提供或托管影视资源。请只使用可信且有权访问的内容、订阅和插件。分享配置或反馈问题时，请隐藏订阅参数、授权码和账号凭据。

## 安装与使用

| 设备 | 安装包版本 | 操作方式 |
| --- | --- | --- |
| Android 手机、平板 | `mobile` | 触控选片，在详情页选择线路和剧集后进入原生播放器 |
| Android TV、电视盒子、投影仪 | `leanback` | 遥控器方向键、确认键和返回键 |

- **选择架构**　按设备的 Android 系统支持的 ABI 选择安装包。支持 64 位 ARM 应用时选 `arm64-v8a`，仅支持 32 位 ARM 应用时选 `armeabi-v7a`。
- **运行要求**　需要 Android 7.0（API 24）及以上。主界面使用 React Native，播放控件和更新提示由 Android 提供。部分需要网页解析的线路仍会使用系统 WebView。
- **播放本地文件**　在系统文件管理器中选择音视频文件，用晴雨影视打开。此操作无需订阅。

### 配置订阅

当前开发分支从用户填写的地址读取资源。支持 TVBox 单仓（`sites`）、多仓（`urls`）及兼容的 tvadmin 资源响应。请填写完整的 HTTP 或 HTTPS 地址，保留原有查询参数。刷新失败时保留上次成功加载的配置。

- 首次启动时选择「添加订阅」，输入完整地址后选择「保存并使用」。订阅管理支持切换、修改、刷新和移除。重新添加同一完整地址可恢复关联的收藏与历史。
- 启用含外置代码的站点前，请核对来源和插件。导出备份会包含订阅地址，可能带有访问凭据，请妥善保管。

### 主要功能

- **浏览与搜索**　按分类浏览，跨站点搜索，查看最近搜索、播放记录和收藏。
- **点播**　切换来源和选集，续播、调节倍速、选择字幕和音轨、显示弹幕。播放器支持 Media3 / ExoPlayer 和 mpv，遇到部分解码错误时可自动尝试其他解码方式。
- **直播与投屏**　支持 M3U、TXT、JSON 直播配置和 XMLTV 节目单。电视端可接收 DLNA 投屏。请仅在可信局域网内使用本地控制接口。
- **网盘授权**　手机版和平板版可在「我的 → 设置 → 网盘授权」分别扫码登录夸克和 UC，UC 使用 UC 浏览器扫码。启用授权码服务后也可用内测码领取或刷新授权。刷新失败会保留已有授权，刷新后台账号不会覆盖个人扫码账号。

## 项目结构

| 目录 | 用途 |
| --- | --- |
| [app](app/) | Android 宿主。负责入口、渲染、系统服务、权限和签名。手机与平板使用 `src/mobile`，电视使用 `src/leanback`。 |
| [frontend](frontend/) | 手机、平板与电视共用的 React Native TV 前端。见[构建与验证](tools/tv-next/README.md)和[原生接口](tools/react-native-contract.md)。 |
| [core/tv-core](core/tv-core/README.md) | 可独立构建的 Android 核心 SDK，负责订阅、插件加载、搜索、直播点播、播放器、缓存、Room、网盘及前端业务接口。 |
| [core/catvod](core/catvod/)、[core/chaquo](core/chaquo/)、[core/quickjs](core/quickjs/) | CatVod Spider 兼容接口及 Python、JavaScript 运行环境。 |
| [vendor/player](vendor/player/) | 默认读取本地 AAR 的目录，含 Media3、MPV 和协议适配库等依赖。 |
| [vendor/forcetech](vendor/forcetech/)、[vendor/hook](vendor/hook/)、[vendor/jianpian](vendor/jianpian/)、[vendor/tvbus](vendor/tvbus/) | 第三方库源码。应用和 SDK 默认使用 `vendor/player/` 中对应的预编译 AAR。 |
| [tools](tools/) | 开发、构建、验证和发布维护工具。 |
| [docs](docs/) | [版本说明](docs/release-notes/)和[标志素材](docs/branding/)。 |
| [website](website/) | 独立的项目网站。 |

所有构建命令均在仓库根目录执行。Gradle 模块名保持不变，例如 `core/tv-core/` 对应 `:tv-core`。

## 构建 APK

### 准备环境

1. 安装 JDK 21、Android SDK（当前 `compileSdk` 为 37）、NDK `29.0.14206865`、CMake `3.22.1`、Python 3.10、Node.js 22.12+ 和 npm。版本配置见 [Gradle 版本目录](gradle/libs.versions.toml) 和 [Chaquopy 配置](core/chaquo/build.gradle)。
2. 将配套播放器 `lib-*.aar` 放入 `vendor/player/`。这些文件未纳入 Git，克隆仓库后需要单独准备。参考[播放器依赖构建步骤](tools/player-development.md#构建实验依赖)和[构建清单](vendor/player/player-build-manifest.json)，其中记录了第三方播放器的来源和已知字幕限制。
3. 在仓库根目录创建 `local.properties`，将以下占位值替换为本机路径和原始签名凭据。

```properties
sdk.dir=/path/to/Android/sdk
storeFile=/path/to/original-keystore.jks
keyAlias=your-key-alias
storePassword=your-keystore-password
```

**签名要求**　[应用构建脚本](app/build.gradle)要求所有 Debug 和 Release 包共用 6.0.2（602）的原始签名，密钥和密钥库共用 `storePassword`。`:app:verifyAppSigningCertificate` 会在构建前校验证书。没有原始密钥时，新建同名密钥也无法通过校验。请勿提交或分享密钥、密码和 `local.properties`。

### 可选服务

点播订阅在应用内配置，无需在构建时指定资源服务器。在线更新和网盘授权码服务默认关闭，个人扫码登录不依赖授权码服务。需要启用时，可在 Gradle 命令后追加以下参数。

| Gradle 参数示例 | 作用 |
| --- | --- |
| `-PappUpdateUrl=https://updates.example/api/update` | 指定完整的版本检查接口。 |
| `-PauthBaseUrl=https://auth.example` | 在基础地址后分别追加 `/api/authorizations/quark` 和 `/api/authorizations/uc`。 |
| `-PquarkAuthUrl=https://auth.example/api/authorizations/quark` | 单独指定夸克授权接口，优先于基础地址。 |
| `-PucAuthUrl=https://auth.example/api/authorizations/uc` | 单独指定 UC 授权接口，优先于基础地址。 |

以上地址仅为示例。正式包的更新与授权码服务只接受 HTTPS，Debug 包额外允许对 `localhost`、`127.0.0.1` 和 `10.0.2.2` 使用 HTTP。服务地址会写入 APK，请勿在地址中放入密钥。

### 打包与校验

**打包前请备份需要保留的 APK。** 每次执行正式版打包任务都会清理 `Release/apk/` 及其子目录中的旧 APK。如需同时保留两端产物，请在同一条 Gradle 命令中构建两端。

安装 `frontend/` 依赖后，Gradle 会自动将 React Native 代码和资源打入 APK。运行时无需连接 Metro。只构建一端时，保留对应的 `assemble` 任务即可。

**macOS / Linux**

```sh
npm --prefix frontend ci
bash ./gradlew --max-workers=1 :app:assembleMobileRelease :app:assembleLeanbackRelease --console=plain
```

**Windows PowerShell**

```powershell
npm --prefix frontend ci
.\gradlew.bat --max-workers=1 :app:assembleMobileRelease :app:assembleLeanbackRelease --console=plain
```

手机和平板包输出到 `Release/apk/mobile/`，电视包输出到 `Release/apk/leanback/`。每端按架构分别生成 `晴雨影视-<版本号>-<ABI>.apk`。

用 Android SDK 的 `apksigner verify --print-certs <APK路径>` 核对签名证书的 SHA-256 指纹。使用旧 Android Debug 证书的 601 测试包无法直接覆盖升级到当前签名版本。

```text
1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6
```

前端类型检查、模拟器验证和 APK 检查见[构建与验证](tools/tv-next/README.md)，业务回归见[应用接入验证](tools/react-native/README.md)。设备安装、遥控器操作和实际解码效果仍需在目标设备上验证。

## 上游致谢

特别感谢 **[FongMi](https://github.com/FongMi)** 和 **[影視TV（FongMi/TV）](https://github.com/FongMi/TV)** 的所有贡献者。晴雨影视从上游 `fongmi` 分支的 [`0af3b31a1`](https://github.com/FongMi/TV/commit/0af3b31a1783b8fa4f0ce12e52ac9fad78ddfb1e) 继续开发，沿用了 Android 客户端、播放框架、直播和站点扩展等实现。

同时感谢以下项目的作者和贡献者。

- [CatVodTVOfficial/CatVodTVJarLoader](https://github.com/CatVodTVOfficial/CatVodTVJarLoader) 提供了 CatVod Spider 扩展接口。
- [FongMi/CatVodSpider](https://github.com/FongMi/CatVodSpider) 为 drpy 脚本的解析函数兼容提供了参考。
- [chengshengru/media](https://github.com/chengshengru/media) 提供了本仓库[播放器构建脚本](tools/prepare-player.py)使用的第三方源码。

配置字段和扩展接口可参考[影視TV 上游指南](https://fongmi.github.io/TV/)。晴雨影视独立维护，本分支的界面、服务配置和构建方式可能与上游不同。

## 许可证

本项目沿用上游的 [GNU 通用公共许可证第 3 版（GPLv3）](LICENSE.md)。第三方组件遵循各自的许可证。
