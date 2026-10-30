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

构建前设置以下环境变量，仓库不保存真实后台地址：

| 环境变量 | 用途 | 必填 |
| --- | --- | --- |
| `APP_UPDATE_URL` | 版本更新接口完整 URL | 是 |
| `RESOURCE_FEED_URL` | 聚合资源接口完整 URL | 是 |
| `QUARK_AUTH_URL` | 夸克授权接口完整 URL | 否，默认从资源地址派生 `/api/authorizations/quark`，保留协议、主机和端口 |

PowerShell 示例（将示例地址替换为自己的后台）：

```powershell
$env:APP_UPDATE_URL = "https://backend.example.com/api/update"
$env:RESOURCE_FEED_URL = "https://backend.example.com/api/resources"
.\gradlew.bat :app:assembleMobileRelease
```

macOS / Linux 示例：

```sh
export APP_UPDATE_URL="https://backend.example.com/api/update"
export RESOURCE_FEED_URL="https://backend.example.com/api/resources"
bash ./gradlew :app:assembleMobileRelease
```

缺少必填地址时构建会明确报错。仍兼容 `-PappUpdateUrl`、`-PresourceFeedUrl`、`-PquarkAuthUrl`，同名环境变量优先；运行旧探针命令时应先清除对应环境变量，避免请求到正式后台。推荐使用 HTTPS；远程 HTTP 授权仅允许资源地址同主机、同端口的 `/api/authorizations/quark`，其传输不受 TLS 保护。

环境变量仅在构建时读取，地址仍会写入 APK；不要提交包含真实值的脚本或配置文件。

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
