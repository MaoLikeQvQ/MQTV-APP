<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="MQTV" width="96" /></p>
<h1 align="center">MQTV</h1>

<p align="center">
  <strong>面向 Android 手机、平板和电视的开源播放器</strong><br />
  自定义订阅 · 点播与直播 · 本地播放<br />
  <a href="docs/release-notes/7.0.0.md">7.0.0 版本说明</a>
</p>

<p align="center">
  <a href="#快速开始">快速开始</a> ·
  <a href="#电视扫码添加订阅">电视扫码</a> ·
  <a href="#版本更新">版本更新</a> ·
  <a href="#界面预览">界面预览</a> ·
  <a href="#二开亮点">二开亮点</a> ·
  <a href="#开发文档">开发文档</a>
</p>

MQTV 基于 [FongMi/TV（影視TV）](https://github.com/FongMi/TV) 二次开发。手机和平板用触控浏览和选集，电视和盒子可用遥控器完成操作。你可以在应用内添加自己的订阅，也可以直接打开本地音视频文件。

## 快速开始

### 选择安装包

需要 Android 7.0（API 24）及以上。可查看 [GitHub Releases](https://github.com/MaoLikeQvQ/MQTV-APP/releases)，也可以[本地构建 APK](#构建-apk)。

| 设备 | 安装包 | 操作方式 |
| --- | --- | --- |
| Android 手机 | `MQTV-Phone` | 触控浏览，进入详情页选线路和剧集 |
| Android 平板 | `MQTV-Tablet` | 根据窗口大小自动调整布局 |
| Android TV、电视盒子、投影仪 | `MQTV-TV` | 用方向键移动焦点，按确认键打开 |

每个正式安装包都包含 ARM 32 位和 64 位组件，安装时由系统选择。Phone 和 Tablet 共用同一个自适应触控版，任选其一即可。电视请选 TV 版。

### 添加第一个订阅

1. 在首页选择 **添加订阅**。
2. 粘贴完整的 HTTP 或 HTTPS 地址，保留链接里的查询参数。支持 TVBox 单仓、多仓和兼容的 tvadmin 资源响应。
3. 选择 **保存并使用**，返回首页搜索片名，打开详情选一集试播。

首页没有内容时，先检查订阅是否已保存并启用。刷新失败时，MQTV 会保留上次成功加载的配置。想看本地文件，直接在系统文件管理器里用 MQTV 打开即可。

> MQTV 不预置订阅，也不提供或托管影视资源。请只接入可信且有权访问的内容。分享截图、日志或反馈时，请隐藏订阅参数、授权码和账号凭据。

### 电视扫码添加订阅

1. 让手机和电视连接同一局域网。首次使用时，在电视首页选择 **添加订阅**。已有订阅时，进入 **设置 → 订阅管理 → 添加订阅**。
2. 左侧会自动显示二维码，右侧可用遥控器手动输入。用手机扫码，在浏览器里粘贴完整链接，选择 **发送到电视**。
3. 在电视上核对来源域名和订阅名称，按 **保存并使用**。如果链接有误，按返回键重新扫码。

**保持扫码页在前台，二维码就不会定时更换。** 手机发送成功、退出扫码页或应用切到后台后，旧码失效。编辑已有订阅时，选择 **手机扫码输入** 即可显示二维码。

扫码页面由电视临时提供，无需安装手机应用或另行部署服务。手机与电视之间通过 HTTP 明文传输，请仅在可信局域网内使用。

### 遥控器操作

在电视的 **设置** 页按上下键切换分类，右侧内容会跟随焦点变化。按右键进入选项，按返回键依次收起展开的选项、回到左侧分类、退出设置。直播、本地播放和离线任务都在 **播放与文件** 中。

影片详情页有多个可用来源时，选择 **换源**，在侧栏中选择来源和线路，再按 **确认切换**。按返回键可以直接关闭侧栏。

## 版本更新

MQTV 默认在启动时检查 [GitHub Releases](https://github.com/MaoLikeQvQ/MQTV-APP/releases/latest) 的最新正式版。发现新版本后，可在[中文更新弹窗](docs/screenshots/tv-update-prompt.png)中选择 **更新** 或 **稍后**。选择稍后，设置入口会保留更新标记。

| 设备 | 手动检查路径 | 下载进度截图 |
| --- | --- | --- |
| 手机 | **我的 → 设置 → 版本更新** | [手机设置页](docs/screenshots/phone-update.png) |
| 平板 | **我的 → 设置 → 版本更新** | [平板分栏设置页](docs/screenshots/tablet-update.png) |
| 电视、盒子 | **设置 → 版本更新** | [电视设置页](docs/screenshots/tv-update.png) |

- 在 **版本更新** 中可以关闭自动检查，之后仍可手动检查。下载时可关闭弹窗，在设置中查看百分比和进度条。
- 手机、平板和电视默认通过第三方加速线路 `gh-proxy.com` 下载安装包。可在更新弹窗的 **下载线路** 中切换到 `ghproxy.net` 或 GitHub 直连。代理只用于下载公开 APK，版本信息和 SHA-256 校验值仍从 GitHub 获取。
- 安装前会核对文件大小、SHA-256、包名、版本和签名。校验失败时请切换线路重新下载。安装由 Android 系统确认。

## 界面预览

在手机、平板和 TV 盒子上搜索《租借女友》，从搜索结果进入第一季详情，播放第 1 集。

**首页 → 搜索联想 → 搜索结果 → 影片详情 → 全屏播放**

以下截图均由 Android 模拟器直接截取。点击任意截图可查看原图，也可以[浏览全部高清 PNG](docs/screenshots/)。

### 手机

<table>
  <tr><th width="25%">首页</th><th width="25%">搜索</th><th width="25%">结果</th><th width="25%">详情</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-home.png"><img src="docs/screenshots/phone-home.png" width="100%" alt="手机首页的精选推荐" /></a></td>
    <td><a href="docs/screenshots/phone-search.png"><img src="docs/screenshots/phone-search.png" width="100%" alt="手机输入「租借女友」后的搜索联想" /></a></td>
    <td><a href="docs/screenshots/phone-results.png"><img src="docs/screenshots/phone-results.png" width="100%" alt="手机「租借女友」搜索结果" /></a></td>
    <td><a href="docs/screenshots/phone-detail.png"><img src="docs/screenshots/phone-detail.png" width="100%" alt="手机《租借女友》第一季详情" /></a></td>
  </tr>
  <tr><th colspan="4">横屏播放</th></tr>
  <tr><td colspan="4" align="center"><a href="docs/screenshots/phone-playback.png"><img src="docs/screenshots/phone-playback.png" width="68%" alt="手机《租借女友》第一季第 1 集全屏播放" /></a></td></tr>
</table>

### 平板与 TV 盒子

<table>
  <tr><th width="50%">平板</th><th width="50%">TV 盒子</th></tr>
  <tr>
    <td><a href="docs/screenshots/tablet-home.png"><img src="docs/screenshots/tablet-home.png" width="100%" alt="平板首页的精选推荐" /></a></td>
    <td><a href="docs/screenshots/tv-home.png"><img src="docs/screenshots/tv-home.png" width="100%" alt="TV 盒子首页的精选推荐" /></a></td>
  </tr>
  <tr>
    <td><a href="docs/screenshots/tablet-search.png"><img src="docs/screenshots/tablet-search.png" width="100%" alt="平板输入「租借女友」后的搜索联想" /></a></td>
    <td><a href="docs/screenshots/tv-search.png"><img src="docs/screenshots/tv-search.png" width="100%" alt="TV 盒子输入「租借女友」后的搜索联想" /></a></td>
  </tr>
  <tr>
    <td><a href="docs/screenshots/tablet-results.png"><img src="docs/screenshots/tablet-results.png" width="100%" alt="平板「租借女友」搜索结果" /></a></td>
    <td><a href="docs/screenshots/tv-results.png"><img src="docs/screenshots/tv-results.png" width="100%" alt="TV 盒子「租借女友」搜索结果" /></a></td>
  </tr>
  <tr>
    <td><a href="docs/screenshots/tablet-detail.png"><img src="docs/screenshots/tablet-detail.png" width="100%" alt="平板《租借女友》第一季详情" /></a></td>
    <td><a href="docs/screenshots/tv-detail.png"><img src="docs/screenshots/tv-detail.png" width="100%" alt="TV 盒子《租借女友》第一季详情" /></a></td>
  </tr>
  <tr>
    <td><a href="docs/screenshots/tablet-playback.png"><img src="docs/screenshots/tablet-playback.png" width="100%" alt="平板《租借女友》第一季第 1 集全屏播放" /></a></td>
    <td><a href="docs/screenshots/tv-playback.png"><img src="docs/screenshots/tv-playback.png" width="100%" alt="TV 盒子《租借女友》第一季第 1 集全屏播放" /></a></td>
  </tr>
</table>

### TV 订阅、更新和换源

订阅截图使用测试链接。更新截图使用本地测试服务，演示从测试版本 `6.9.9` 下载 `7.0.0` 的过程。

<table>
  <tr><th width="50%">订阅管理</th><th width="50%">确认手机发来的订阅</th></tr>
  <tr>
    <td><a href="docs/screenshots/tv-subscriptions.png"><img src="docs/screenshots/tv-subscriptions.png" width="100%" alt="遥控器焦点停在添加订阅" /></a></td>
    <td><a href="docs/screenshots/tv-confirm.png"><img src="docs/screenshots/tv-confirm.png" width="100%" alt="电视显示来源域名，等待确认保存" /></a></td>
  </tr>
  <tr><th>版本更新</th><th>切换来源</th></tr>
  <tr>
    <td><a href="docs/screenshots/tv-update.png"><img src="docs/screenshots/tv-update.png" width="100%" alt="电视设置中的版本下载进度" /></a></td>
    <td><a href="docs/screenshots/tv-sources.png"><img src="docs/screenshots/tv-sources.png" width="100%" alt="影片详情右侧的来源和线路选择面板" /></a></td>
  </tr>
</table>

## 二开亮点

### 界面与使用体验

- **重新设计主要页面**。首页重排分类导航和影片卡片。搜索页集中展示搜索历史与结果。影片详情页集中呈现播放入口、线路和剧集，方便选集与换源。收藏、观看记录、订阅和设置也重新整理了入口和布局。
- **按设备设计导航与布局**。手机用底部导航和触控布局，宽屏平板使用侧栏和分栏。电视大屏使用顶部导航，并为遥控器方向键、焦点高亮和返回操作单独适配。三端界面由 React Native 实现。
- **统一应用主题**。薄荷夜色与深海蓝可在应用内切换并记住选择。React Native 页面与 Android 原生控件统一主要配色和图标，文字跟随系统字体。
- **重做订阅管理**。在应用内新增、编辑和切换自己的订阅。将 TVBox 和 tvadmin 的资源格式转换成统一的数据结构，供三端使用。刷新失败时保留上次成功加载的配置。
- **内置自动播放策略**。由应用决定缓冲、预加载和可恢复播放故障的处理方式，减少用户需要手动配置的底层选项。

### 底座重构

- **Java 核心可独立构建和接入**。订阅转换、搜索、插件接入、播放控制和数据存储集中到 `core/tv-core`。核心可单独测试并导出 Android SDK，宿主既可以联调源码，也可以直接接入 SDK 产物。[核心 SDK 文档](core/tv-core/README.md)
- **三端共用业务逻辑**。前端负责界面和交互，Android 宿主负责原生控件、系统权限与媒体服务。页面可以单独迭代，业务改动也可以在核心层统一验证。
- **补齐核心和宿主的验证入口**。仓库提供独立 SDK 检查、前端接口检查、APK 校验和 Android 集成用例，覆盖订阅切换、播放恢复等关键路径。[构建与验证](tools/tv-next/README.md)

## 开发文档

| 你想了解 | 入口 |
| --- | --- |
| 安装包构建与校验 | [构建 APK](#构建-apk) · [TV Next 构建与验证](tools/tv-next/README.md) |
| 前端与 Android 接入 | [原生接口](tools/react-native-contract.md) · [应用接入验证](tools/react-native/README.md) |
| Java 核心 | [核心 SDK](core/tv-core/README.md) |
| 设计和版本记录 | [产品与技术方案](docs/tv-next-design.md) · [版本说明](docs/release-notes/) |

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

点播订阅在应用内配置，无需在构建时指定资源服务器。默认通过 GitHub Releases 检查更新。网盘授权码服务默认关闭，个人扫码登录不依赖授权码服务。可在 Gradle 命令后追加以下参数。

| Gradle 参数示例 | 作用 |
| --- | --- |
| `-PappUpdateUrl=https://updates.example/api/update` | 改用自建更新接口，传入空值 `-PappUpdateUrl=` 可停用在线更新。 |
| `-PauthBaseUrl=https://auth.example` | 在基础地址后分别追加 `/api/authorizations/quark` 和 `/api/authorizations/uc`。 |
| `-PquarkAuthUrl=https://auth.example/api/authorizations/quark` | 单独指定夸克授权接口，优先于基础地址。 |
| `-PucAuthUrl=https://auth.example/api/authorizations/uc` | 单独指定 UC 授权接口，优先于基础地址。 |

以上地址仅为示例。正式包的更新与授权码服务只接受 HTTPS，Debug 包额外允许对 `localhost`、`127.0.0.1` 和 `10.0.2.2` 使用 HTTP。服务地址会写入 APK，请勿在地址中放入密钥。

### 发布到 GitHub Releases

当前版本为 `7.0.0`，Android `versionCode` 为 `700`。使用 `v7.0.0` 或 `7.0.0` 作为标签，将以下三个正式 APK 上传到同一条 Release 后再发布。应用内更新弹窗使用中文，只展示 Release 正文中含中文的行。写发布说明时可参考 [7.0.0 版本说明](docs/release-notes/7.0.0.md)。

- `MQTV-Phone-7.0.0.apk`
- `MQTV-Tablet-7.0.0.apk`
- `MQTV-TV-7.0.0.apk`

应用读取最新正式版，跳过草稿和预发布版。标签中的次版本号和修订号各占一位，例如 `v7.0.1` 对应 `701`。安装包版本号须与标签匹配，且 GitHub 资产信息中须有 SHA-256 摘要。已安装相同或更高版本的用户不会收到提醒。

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

两项任务一起运行时，`Release/apk/` 下会生成 `MQTV-Phone-<版本号>.apk`、`MQTV-Tablet-<版本号>.apk` 和 `MQTV-TV-<版本号>.apk`。`mobile` 任务导出前两个文件，`leanback` 任务导出电视版。单架构包仍可在 `app/build/outputs/apk/<mobile 或 leanback>/release/` 中找到。

用 Android SDK 的 `apksigner verify --print-certs <APK路径>` 核对签名证书的 SHA-256 指纹。使用旧 Android Debug 证书的 601 测试包无法直接覆盖升级到当前签名版本。

```text
1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6
```

前端类型检查、模拟器验证和 APK 检查见[构建与验证](tools/tv-next/README.md)，业务回归见[应用接入验证](tools/react-native/README.md)。设备安装、遥控器操作和实际解码效果仍需在目标设备上验证。

<details>
<summary>查看仓库目录和模块职责</summary>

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

</details>

## 原项目与致谢

感谢原作者 **[FongMi](https://github.com/FongMi)** 和 **[影視TV（FongMi/TV）](https://github.com/FongMi/TV)** 的所有贡献者。MQTV 基于原项目的 `fongmi` 分支二次开发，起点为提交 [`0af3b31a1`](https://github.com/FongMi/TV/commit/0af3b31a1783b8fa4f0ce12e52ac9fad78ddfb1e)，沿用了 Android 客户端、播放框架、直播和站点扩展等实现。

同时感谢以下项目的作者和贡献者。

- [CatVodTVOfficial/CatVodTVJarLoader](https://github.com/CatVodTVOfficial/CatVodTVJarLoader) 提供了 CatVod Spider 扩展接口。
- [FongMi/CatVodSpider](https://github.com/FongMi/CatVodSpider) 为 drpy 脚本的解析函数兼容提供了参考。
- [chengshengru/media](https://github.com/chengshengru/media) 提供了本仓库[播放器构建脚本](tools/prepare-player.py)使用的第三方源码。

配置字段和扩展接口可参考[影視TV 上游指南](https://fongmi.github.io/TV/)。本分支的界面、服务配置和构建方式可能与上游不同。

## 许可证

本项目沿用上游的 [GNU 通用公共许可证第 3 版（GPLv3）](LICENSE.md)。第三方组件遵循各自的许可证。

## Star History

<a href="https://www.star-history.com/#MaoLikeQvQ/MQTV-APP&amp;Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=MaoLikeQvQ/MQTV-APP&amp;type=Date&amp;theme=dark">
    <img src="https://api.star-history.com/svg?repos=MaoLikeQvQ/MQTV-APP&amp;type=Date" alt="MQTV-APP 的 GitHub Star 增长趋势">
  </picture>
</a>
