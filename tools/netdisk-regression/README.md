# 夸克与 UC 渐进扫描、缓存和播放离线回归

在项目根目录运行：

```sh
bash tools/test-quark-playback-cache.sh
```

使用 JDK 17 或更新版本。脚本仅使用已解析的本机 Gradle JAR 缓存，不访问网络、不启动 Gradle、不读取真实账号数据。依赖位置不同可显式设置 `JSON_JAR`、`OKHTTP_JAR`、`OKIO_JAR`、`JSOUP_JAR`。所有 fixture 数据和编译产物位于自动清理的临时目录。

实际编译执行生产 `QuarkDrive`、`QuarkPlaybackCache`、`WoggSpider`，替换 Android 时钟/URI、授权与存储边界、媒体代理、结果 DTO 以及网络传输。网络 fixture 没有 socket 实现，所有请求必须匹配明确的测试路由；Request/Response/HttpUrl 使用缓存的 OkHttp 3.12 JVM API 对象，线上 OkHttp 5 的兼容性仍由 Android 正常编译验证。

覆盖的行为：

- 第一页 100 项先发布，之后才请求并追加第二页，完整扫描仅持久化一次。
- 缓存更新保留已有 ID 的顺序，刷新原位置元信息，并在末尾追加新文件。
- 后续页面失败、线程取消（包括最后一页回调时取消）、存储写入失败不覆盖上次完整缓存。
- 已有媒体代理会话在后台刷新、失败和取消期间不会被停止或重新创建。
- 第二个独立 JVM 从同一临时快照直接恢复选集 ID 并准备播放，不重新扫描或转存。
- WoGG 在第二页被阻塞时已经返回首批选集，保持 `isScanning=true`；后台完成通过 observer 发布完整结果和终态，随后注销扫描。

证据边界：授权 fixture 使用人工账号和临时普通 JSON 文件，验证的是缓存调用边界及跨 JVM 恢复，不验证 Android Keystore 加密。媒体代理 fixture 不执行媒体下载或播放。这些用例不能代替真实账号请求、Android 持久化、WebView、转存或视频播放验收。

UC 回归另外覆盖：

- 使用 UC 的 `pc-api.uc.cn`、`pr=UCBrowser`、客户端 User-Agent 与 Referer。
- UC 分享提取码、分页先发布、扫描失败保留完整快照。
- 首次只转存选中视频、后续复用已转存 ID；下载通过 `/file/download`，刷新 `__puus` 后将同一会话用于播放。
- 只授权 UC 时仍能打开 WoGG 详情；混合分享中夸克未授权不阻止 UC 选集发布。

UC 协议核对来源（2026-11-02）：官方分享页 `https://drive.uc.cn/s/` 加载的 `@ali/uc-pegasus-source-project-uc-clouddrive-shareh5/1.15.7/pages/index/index.c0e207.js` 确认分享 token/detail/save/task 字段；[OpenList quark_uc 实现](https://github.com/OpenListTeam/OpenList/tree/main/drivers/quark_uc) 确认 API 主机、客户端 UA、下载请求与响应结构。离线回归使用人工响应，不证明真实账号权益、线上转存、下载 CDN 或 Android 播放成功。
