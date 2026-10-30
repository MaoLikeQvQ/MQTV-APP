# 本地夸克授权调试

后台 `tvadmin` 的扫码登录使用夸克 HTTPS 二维码/票据接口交换 Cookie。客户端领取接口为 `POST /api/authorizations/quark`，无需 Token，JSON 请求体 `{"excludeAccountIds":[]}`。管理账号、扫码、删除和停用仍沿用管理会话。

手机端允许网盘来源、网盘播放线路与分享链接，保留 Bilibili、红果和百度 CMS 接口 apibdzy 的原有排除。后台的来源启用/搜索开关仍生效。

构建参数：

```sh
bash ./gradlew \
  -PresourceFeedUrl=http://127.0.0.1:3101/api/resources \
  -PquarkAuthUrl=http://127.0.0.1:3101/api/authorizations/quark \
  :app:assembleMobileDebug
adb reverse tcp:3101 tcp:3101
```

构建前必须设置 `APP_UPDATE_URL` 和 `RESOURCE_FEED_URL`（或对应的 `-PappUpdateUrl`、`-PresourceFeedUrl`）；环境变量优先，探针使用 `-P` 时需先清除同名环境变量。`QUARK_AUTH_URL`（或 `-PquarkAuthUrl`）可显式指定；未指定时沿用资源地址的协议、主机和端口，派生 `/api/authorizations/quark`。仅当资源后台配置为 HTTP，且授权地址与其主机、端口一致并使用上述路径时，允许远程 HTTP；授权码和返回凭据在传输途中没有 TLS 保护。其他远程后台仍需 HTTPS，Debug 额外允许回环地址和模拟器宿主 10.0.2.2。已有本机扫码授权优先复用，无需 APP_AUTH_TOKEN。

请求首次访问 `https://pan.quark.cn` 或 `https://drive-pc.quark.cn` 时领取授权；同一后台复用一个加密缓存，并发合并。Cookie/accountId 使用 Android Keystore AES-GCM 保存到 noBackupFilesDir，不进入网页 UI 或日志。受管请求使用独立的系统 TLS 校验客户端，不沿用旧插件网络层的宽松证书策略，也不跟随重定向。HTTP401 清除当前账号并在本进程后续请求时排除该账号，最多20个；不自动重放转存/写请求。超时、限流和普通播放失败不换号。新启动恢复已有有效缓存，失效排除重新开始一个尝试轮次。

独立 instrumentation 测试包（applicationId 后缀 .netdiskprobe，不覆盖原 App）：

```sh
bash ./gradlew -I tools/netdisk-auth-probe/probe.init.gradle \
  -PresourceFeedUrl=http://127.0.0.1:3101/api/resources \
  -PquarkAuthUrl=http://127.0.0.1:3101/api/authorizations/quark \
  :app:assembleMobileDebug :app:assembleMobileDebugAndroidTest
```

安装对应 APK 后：

```sh
adb reverse tcp:3101 tcp:3101
adb shell am instrument -w -e authorizationCode "<测试环境授权码>" \
  com.fongmi.android.tv.netdiskprobe.test/com.fongmi.android.tv.probe.NetdiskAuthProbe
```

`-e plugin true` 额外检查当前资源配置中的 WoGGGuard 搜索与详情。随后仅使用无效的测试 Cookie 尝试播放授权路径，避免用真实会话转存。外部插件可能长时间阻塞，此时用 `adb shell am force-stop com.fongmi.android.tv.netdiskprobe` 结束测试。

2026-10-28 实测：本地匿名领取200；模拟器访问受保护 drive config 成功；account info身份非空；同进程缓存复用、加密文件检查成功。WoGGGuard 初始化、搜索（6条）、详情成功，返回夸父原/夸父智线路。无效会话的播放路径探测未完成，被手动结束；未使用真实会话转存，未验证播放器出画面。Guard内部若自行检查 Cloud-drive 文件或不用宿主网络客户端，仍需另行适配；不可把上述结果当作完整播放通过。

授权码仅在运行时通过 instrumentation 参数传入，不得写入源码或提交记录。仅对隔离的测试后台使用测试授权码。
