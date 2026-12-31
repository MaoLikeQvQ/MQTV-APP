# MQTV 开发指南

[返回项目首页](README.md) · [构建与验证](tools/tv-next/README.md) · [原生接口](tools/react-native-contract.md) · [核心 SDK](core/tv-core/README.md)

手机和平板共用 `mobile` 构建，电视和盒子使用 `leanback`。三端共用 React Native 界面，Android 宿主负责原生播放和系统服务。以下命令均在仓库根目录执行。

## 准备环境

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

## 可选服务

点播订阅在应用内配置，无需在构建时指定资源服务器。默认通过 GitHub Releases 检查更新。网盘授权码服务默认关闭，个人扫码登录不依赖授权码服务。可在 Gradle 命令后追加以下参数。

| Gradle 参数示例 | 作用 |
| --- | --- |
| `-PappUpdateUrl=https://updates.example/api/update` | 改用自建更新接口，传入空值 `-PappUpdateUrl=` 可停用在线更新。 |
| `-PauthBaseUrl=https://auth.example` | 在基础地址后分别追加 `/api/authorizations/quark` 和 `/api/authorizations/uc`。 |
| `-PquarkAuthUrl=https://auth.example/api/authorizations/quark` | 单独指定夸克授权接口，优先于基础地址。 |
| `-PucAuthUrl=https://auth.example/api/authorizations/uc` | 单独指定 UC 授权接口，优先于基础地址。 |

以上地址仅为示例。正式包的更新与授权码服务只接受 HTTPS，Debug 包额外允许对 `localhost`、`127.0.0.1` 和 `10.0.2.2` 使用 HTTP。服务地址会写入 APK，请勿在地址中放入密钥。

## 打包与校验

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

两项任务一起运行时，`Release/apk/` 下会生成 `MQTV-Phone-<版本号>.apk`、`MQTV-Tablet-<版本号>.apk` 和 `MQTV-TV-<版本号>.apk`。`mobile` 任务导出前两个文件，`leanback` 任务导出电视版。单架构包仍可在 `app/build/outputs/apk/<mobile 或 leanback>/release/` 中找到。

用 Android SDK 的 `apksigner verify --print-certs <APK路径>` 核对签名证书的 SHA-256 指纹。使用旧 Android Debug 证书的 601 测试包无法直接覆盖升级到当前签名版本。

```text
1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6
```

运行 `python3 -B tools/react-native/verify-release.py` 校验三个正式包的版本、签名、双 ARM 架构、对齐和前端资源。业务回归见[应用接入验证](tools/react-native/README.md)。设备安装、遥控器操作和实际解码效果仍需在目标设备上验证。

## 发布到 GitHub Releases

以 `7.0.0`（Android `versionCode` 为 `700`）为例，使用 `v7.0.0` 或 `7.0.0` 作为标签，将以下三个正式 APK 上传到同一条 Release 后再发布。应用内更新弹窗使用中文，只展示 Release 正文中含中文的行。写发布说明时可参考 [7.0.0 版本说明](docs/release-notes/7.0.0.md)。

- `MQTV-Phone-7.0.0.apk`
- `MQTV-Tablet-7.0.0.apk`
- `MQTV-TV-7.0.0.apk`

应用读取最新正式版，跳过草稿和预发布版。标签中的次版本号和修订号各占一位，例如 `v7.0.1` 对应 `701`。安装包版本号须与标签匹配，且 GitHub 资产信息中须有 SHA-256 摘要。已安装相同或更高版本的用户不会收到提醒。

### 可选的 APK 增量更新

首个支持增量的版本仍需完整安装。之后发布新版时，将旧版已发布的原始签名 APK 和新版签名 APK 分开放在两个目录中，每个目录各放一个 Phone、Tablet、TV 包。不要重新构建旧包，文件名中的版本号必须与包内版本对应。下面以 7.0.1 升至 7.0.2 为例，在项目根目录运行。

```bash
bash tools/test-apk-delta.sh Release/7.0.1 Release/7.0.2
python3 tools/apk-delta.py Release/7.0.1 Release/7.0.2 Release/deltas
```

测试会临时生成差分，用客户端 Java 代码还原并逐字节比较三个目标 APK，也会检查错误基包、错误摘要和目标长度。生成脚本只保留小于完整包的差分。将本次生成的文件（如 `MQTV-TV-7.0.2-from-701.mqd`）和三个完整 APK 一起上传到新版 GitHub Release。支持多个旧版时，分别以各旧版目录为输入生成直达新版的差分。

客户端按设备和已安装版本号选择差分，下载后校验差分和基包的 SHA-256，再从旧包复制未变化的 ZIP 数据并写入新版内容。设备需要同时容纳差分和完整新版 APK。合成结果与完整下载使用相同的校验和系统安装流程。差分缺失或元数据无效时直接下载完整包，差分下载、合成或校验失败时自动尝试一次完整下载。自建更新接口仍使用完整包。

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

Gradle 模块名与目录名对应，例如 `core/tv-core/` 对应 `:tv-core`。
