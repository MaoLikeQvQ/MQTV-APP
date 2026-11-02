# 影視TV

適用於 Android TV 與手機的影音應用程式，整合媒體瀏覽與播放體驗，並支援外部配置與 [CatVod](https://github.com/CatVodTVOfficial/CatVodTVJarLoader) Spider 介面擴充。

**App 本身不內建或提供任何內容來源。** 外部內容需自行配置，也可開啟本地媒體檔案或推送媒體網址。

[使用與開發指南](https://fongmi.github.io/TV/) · [討論群組](https://t.me/fongmi_official)

## 開始使用

1. 安裝適合裝置的 APK：`leanback` 為電視版，`mobile` 為手機版；依 Android 系統支援的 ABI 選擇 `arm64-v8a` 或 `armeabi-v7a`。最低需求為 Android 7.0（API 24）。
2. 在設定中加入自己的配置，格式與欄位見[配置範例](https://fongmi.github.io/TV/config/#examples)。
3. 也可從系統檔案管理員開啟媒體檔案，或透過推送入口播放媒體網址。

## 主要功能

- **播放**：Media3／ExoPlayer、mpv、硬解與 FFmpeg 軟解；字幕、彈幕、音軌、倍速與片頭／片尾跳過。
- **瀏覽與管理**：分類篩選、搜尋、播放記錄、收藏與無痕模式。
- **播放清單**：M3U／TXT／JSON 格式、清單分組與 XMLTV 節目資訊。
- **操作**：電視遙控器、手機手勢、畫中畫與背景音訊。
- **互通**：DLNA 投放／接收、Android Auto、本地 HTTP 控制與裝置同步。

實際能力依配置、媒體、播放引擎與裝置而異；本地 HTTP API 僅供可信任區域網路使用，不要直接轉發到公網。

## 開發文件

| 文件 | 內容 |
| --- | --- |
| [App 功能](https://fongmi.github.io/TV/features/) | 操作與功能介紹 |
| [配置字典](https://fongmi.github.io/TV/config/) | 配置欄位、網路設定與 JSON 範例 |
| [擴充介接](https://fongmi.github.io/TV/spider/) | Java／Python／JavaScript 範例、方法與回傳格式 |
| [本地 API](https://fongmi.github.io/TV/local/) | 播放控制、推送、檔案與同步端點 |
| [網站維護](website/README.md) | 靜態網站建置與 GitHub Pages 發布 |

`app/src/main/` 為共用邏輯，`app/src/leanback/`、`app/src/mobile/` 為各自的 UI。模組清單見 [settings.gradle](settings.gradle)，SDK 與依賴版本見 [libs.versions.toml](gradle/libs.versions.toml)。

## Windows 建置

先準備以下環境與檔案：

- **JDK 21、Android SDK、Python 3.10**。SDK 平台版本依 `compileSdk` 設定；Python 可用 `py -3.10 --version` 確認，找不到時在 [chaquo/build.gradle](chaquo/build.gradle) 的 Python 區塊設定 `buildPython`。
- **配套 AAR**：放入 `app/libs/`。`lib-*.aar` 未納入 Git，單純 clone 不包含完整播放器依賴。
- **固定簽章檔與 `local.properties`**：晴雨影视的正式包和测试包均须使用 6.0.2（602）的原始签名密钥。在儲存庫根目錄建立下列設定，填写该密钥对应的本地路径和凭据，不得重新生成或替换密钥。

```properties
sdk.dir=C:/Android/Sdk
storeFile=C:/keys/yingshi-tv.jks
keyAlias=your-key-alias
storePassword=your-keystore-password
```

金鑰密碼與 keystore 密碼共用 `storePassword`；不要提交簽章檔或真實密碼。

### 后台地址环境变量

构建前只需设置 `BACKEND_BASE_URL`，值为后台的协议、域名和可选端口，不包含接口路径。真实值只在本机构建环境中设置，不写入源码。

代码保留接口路径，并自动拼接：

| 用途 | 构建时生成的地址 |
| --- | --- |
| 版本更新 | `${BACKEND_BASE_URL}/api/update` |
| 聚合资源 | `${BACKEND_BASE_URL}/api/resources` |
| 夸克授权 | 默认使用资源后台的 `/api/authorizations/quark` |
| UC 授权 | 默认使用资源后台的 `/api/authorizations/uc` |

macOS / Linux 示例（将示例地址替换为自己的后台）：

```sh
export BACKEND_BASE_URL="https://backend.example.com"
bash ./gradlew :app:assembleMobileRelease
```

PowerShell 示例：

```powershell
$env:BACKEND_BASE_URL = "https://backend.example.com"
.\gradlew.bat :app:assembleMobileRelease
```

基础地址末尾的 `/` 会自动移除。未设置基础地址时构建会报错；隔离测试仍可用原有 `-PappUpdateUrl` 和 `-PresourceFeedUrl` 同时提供测试接口，也可用 `-PquarkAuthUrl` 或 `-PucAuthUrl` 分别覆盖夸克、UC 授权接口。显式 `-P` 参数优先于基础地址拼接结果。

推荐使用 HTTPS；远程 HTTP 授权仅允许资源地址同主机、同端口的 `/api/authorizations/quark` 或 `/api/authorizations/uc`，其传输不受 TLS 保护。环境变量仅在构建时读取，生成的地址仍会写入 APK；不要提交包含真实值的脚本或配置文件。

手机版“我的 → 授权管理”分别显示夸克和 UC 状态，可选择网盘验证内测码，或扫描对应二维码登录个人账号。UC 使用 UC 浏览器扫码；两类凭据在原生层独立加密保存，失败或取消不会替换原授权。内置玩偶详情识别两类分享，UC 选集通过原生 UC 模块按需转存选中的视频，并获取原画下载地址供播放器使用。后台需同步更新 tvadmin，在授权管理中扫码添加并启用 UC 账号，才能通过内测码领取 UC 授权。 验证内测码后可点击“刷新授权”，主动使用原生层保存的授权码重新领取夸克和 UC 后台授权；例如最初只有夸克账号，后台后来新增 UC 账号后，无需再次输入内测码即可刷新获取。两类网盘分别显示结果，失败保留旧授权，个人扫码账号不被后台账号覆盖。

### 固定签名规则（602 起）

- 手机、平板、TV 盒子的所有 ABI、`release` 正式包和 `debug` 测试包，统一使用同一个 `signingConfigs.release`，不得使用默认 Android Debug 证书。
- 固定证书：`CN=Qingyu Video, OU=Android Release, O=Qingyu`。
- 固定证书 SHA-256：`1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6`。
- `:app:verifyAppSigningCertificate` 在 `preBuild` 前置流程中校验密钥证书。指纹不符会终止构建，不允许通过换签名解决构建问题。
- 原始 keystore 和凭据应安全备份，不得提交仓库或分享。新机器必须恢复同一份密钥，不能只创建相同名称或 alias 的新密钥。
- 历史 Android Debug 签名的 601 测试包仍无法直接升级到统一签名包；这项配置不会改变已安装旧包的证书。覆盖安装还需满足 Android 的版本号规则。
- 测试包同样拥有正式签名，必须仅分发给测试人员，不能作为正式版本发布。

构建完成后可用 Android SDK 的 `apksigner verify --print-certs <APK路径>` 检查实际 APK，确认 SHA-256 与上述值完全一致。检查证书指纹，不要使用 APK 文件的 SHA-256 代替证书指纹。

在儲存庫根目錄以 PowerShell 執行：

```powershell
# 電視版
.\gradlew.bat :app:assembleLeanbackRelease

# 手機版
.\gradlew.bat :app:assembleMobileRelease
```

APK 按 ABI 分包，命名为 `晴雨影视-版本号-架构.apk`（例如 `晴雨影视-6.0.2-arm64-v8a.apk`）。手机/平板输出至 `Release/apk/mobile/`，电视输出至 `Release/apk/leanback/`，避免同名覆盖。每次正式版 assemble 会统一清理 `Release/apk/`（含子目录）内的旧 APK，保留其他文件；同一次命令同时打包手机和电视时只清理一次，保留本次两端的安装包。簽章不同的 APK 不能直接覆蓋既有安裝。網站位於 `website/`，可獨立建置，不需編譯 Android App。

手機、平板與電視的正式入口現在共用打包在 APK 內的 React 應用，透過受來源限制的 Android 原生橋接讀取資源、搜尋、歷史、收藏和設定。手機/平板詳情在 React 測量的區域內嵌原生影片，電視沿用 React TV 詳情與全螢幕控件。解析、解碼、播放服務、資料庫、背景下載和系統權限/安裝仍由 Android 處理。

一般 Debug/Release 構建均自動建置並注入 `web-ui`，需 Node.js 22.12+、已安裝前端依賴，以及系統 WebView 109+。舊的 `tools/web-ui-release.init.gradle` 保留相容入口，無需另外啟用。

```bash
npm --prefix web-ui ci
bash ./gradlew :app:assembleMobileRelease :app:assembleLeanbackRelease --console=plain
```

兩種 flavor 暫時保留各自的 Android 播放/電視系統整合，但不再用舊原生首頁作正式入口。兩者均帶有 React 更新提示；下載、校驗與安裝仍走原生更新器。WebView 不符合要求時顯示明確恢復提示，不靜默切回舊首頁。測試入口、證據邊界與橋接協定見 `tools/react-native/README.md` 和 `tools/react-native-contract.md`。

## Star History

[![Star History Chart](https://api.star-history.com/svg?repos=FongMi/TV&type=Date)](https://www.star-history.com/#FongMi/TV&Date)
