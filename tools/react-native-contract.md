# React Native 与 Android 原生业务接口

本接口为三端共用，业务存储继续使用原 Room / Prefers，禁止生产入口回退示例数据。

前端通过 [client.ts](../frontend/src/client.ts) 调用 `QingyuApp.postMessage`。Android 的 [NativeAppActivity](../app/src/main/java/com/fongmi/android/tv/webui/NativeAppActivity.java) 校验请求、调度 UI 线程操作、提供设备信息并管理会话。[NativeAppService](../core/tv-core/src/main/java/com/fongmi/android/tv/webui/service/NativeAppService.java) 在后台执行 `execute(action, params)`，宿主结束时调用 `close()`。请求结果和业务事件分别通过 `native-app-response`、`native-app-event` 返回，系统返回键触发 `native-app-back`。

- `bootstrap {}` → `{version, versionCode, channels:[{id,name}],config:{id,name,configured},settings}`。不返回原始资源配置或凭据。
- `home.load {channel,page?:1,refresh?:false}` → `{items,sections?,channels,page,pageCount,message,homeSiteKey,expiresAt,stale?}`。推荐频道 `recommend` 的 `items` 用于大图和精选推荐，`sections` 是按电影、剧集、动漫分组的 `{title,items}` 数组。分类频道 `category:<id>` 保留站点分页。首页推荐复用 30 分钟，分类页复用 6 小时。`expiresAt` 是毫秒时间戳，手动刷新优先请求网络。首页请求失败后可显示同一订阅及站点 24 小时内的缓存，标记 `stale:true`，保留原缓存时间。没有可用缓存时自动重试一次。隐身模式与网盘站点不读写首页磁盘缓存。
- `search.start {keyword,refresh?:false}` → 搜索快照；`search.snapshot {sessionId}` → 同一快照；`search.cancel {sessionId}`。事件 `search.changed` 同快照：`{sessionId,keyword,revision,items,completed,progress:{finished,total,failed,discovering}}`；旧 ID 不能操作新会话。6 小时内有可展示的缓存时直接返回，手动重新搜索会绕过缓存。同名结果合并为一张卡片，保留各站点的独立身份。完整片名先于前缀和其他包含匹配，同级优先展示来源更多的影片。
- `detail.load {siteKey,vodId,cid?}` → `{video,sources:[{id,name,episodes:[{id,name}]}],favorite,progress?}`。线路 ID 沿用 flag，剧集 ID 由原生层生成，播放地址留在原生层。
- `detail.state {siteKey,vodId,cid?}` → `{favorite,progress?}`。返回详情或收到 `history.changed` 时只查本机收藏和历史。进度包含剧集 ID、播放位置和总时长，必要时按同线路内唯一的集名匹配。没有有效历史时省略进度。
- `history.list {}` / `favorites.list {}` → `{items}`；`history.delete {key,cid}` / `favorites.set {siteKey,vodId,cid?,selected}` → 列表或 `{selected}`。删除使用显式实体身份和配置ID，不清空全部数据库。
- `settings.get {}` 和 `settings.set {key,value}` 返回 settings。可修改 `incognito/adblock/autoUpdate/autoNext:boolean`、`displayMode:auto|phone|tablet|tv`、`scale:0..4`、`speed:0.1..5`、`background:0..2` 以及下文的弹幕选项。
- `resources.status {}` / `resources.update {}` → `{running,lastUpdated,lastResult,intervalDays,autoEnabled}`；更新失败返回错误，现有资源快照仍保留。
- Video 对象为 `{id,siteKey,vodId,title,pic,remark,subtitle,typeName?,year?,area?,director?,actor?,content?,positionMs?,durationMs?,watchedAt?,key?,cid?}`。ID 由来源和影片 ID 组合，原始 SiteApi 结果、请求头和 API 地址留在宿主。
- pic 为 `https://appassets.androidplatform.net/native-image/<token>`。`QingyuPoster` 原生组件通过 `service.image(token)` 得到 `ImageRequest(url,headers)`，仅请求已登记图片，不接受 JS 指定任意URL。支持原有 ImgUtil 的带头图片格式。

`playback.open`、更新下载安装和系统动作由宿主在UI线程适配，不能返回假成功。未知 action / 参数错误显式失败。

## 平台功能补充

- bootstrap 初始化资源失败仍返回 `{ready:false,error:安全文案,config,settings,...}`，允许进入设置配置与资源更新。首页请求继续真实失败，不返回示例。
- `subscription.list {}` 返回 `{items,config}`。列表只提供订阅 ID、名称、激活状态、站点数和刷新结果，不回传完整地址。
- 电视端添加订阅时自动发起扫码，编辑时按需发起。`subscription.qr.create {}` 返回 `{id,qr}`。临时页面仅在电视的私有 IPv4 地址监听，手机通过 HTTP 提交一次。扫码会话不设定时过期或轮换。退出扫码时调用 `subscription.qr.cancel {id}`，电视应用暂停时也会关闭接收。
- `subscription.qr.poll {id}` 返回 `{state:"waiting"|"expired"}` 或一次性的 `{state:"received",url,name,host}`。只显示来源主机和名称，完整地址用于用户确认后的订阅验证。手机页面没有读取、验证或保存电视订阅的权限。
- 前端添加、编辑、启用和刷新订阅时先发 `subscription.verify {token,action,...}`。验证结果仅暂存在原生端，返回 `{verified:true}`。用户取消或离开时用 `subscription.cancel {token}` 中止验证，保留表单输入。只有仍在等待该次验证的页面才能用 `subscription.commit {token}` 提交一次，返回 `{items,config,channels}`。已取消、已消费或配置有变化的令牌不能提交。
- `subscription.add {url,name?}` 接受带参数的完整 HTTP(S) 地址。`subscription.edit {id,url?,name?}` 省略地址时沿用当前记录。`config.set {url}` 兼容旧调用，返回当前 config。
- `subscription.activate`、`subscription.refresh`、`subscription.remove` 传入 `{id}`。外部插件默认启用，`config.pluginTrust.state` 为 `allowed` 或 `denied`。使用 `subscription.trust {id,digest,allow}` 切换当前订阅的插件开关，提交时校验清单摘要，刷新后保留手动停用选择。成功的 subscription 写操作返回 `{items,config,channels}`。
- `sites.select {siteKey}` 在当前订阅内选择原生站点并返回 config。首页和聚合搜索只使用已激活订阅的资源。
- `live.groups {}` → `{name,items:[{id,name,locked,count}]}`；`live.channels {groupId}` → `{groupId,items:[{id,name,number,lineCount}]}`；`live.unlock {groupId,password}` 原生验证后返回同channels；`live.configure {url}` 加载HTTP(S)直播配置后返回groups。保护分组不可绕过。
- 宿主 `service.liveChannel(token)` 返回 native-only Channel，可调用 `LiveApi.getUrl(channel)` 获取原生解析结果送播放器。前端只能传入已登记的频道令牌。
- `backup.list {}` / `backup.create {}` → `{items:[{id,name,size,modifiedAt}]}`；`backup.restore {id,confirmed:true}` → `{restored:true}`。恢复仅使用原生已枚举备份，操作沿用BackupManager，不把备份内容传入JS。
- 弹幕settings白名单补充：`danmakuLoad/danmakuShow/danmakuAuto/danmakuTextBold:boolean`；`danmakuTextScale:0.5..3`；`danmakuTransparency:0..0.9`。
- 文件选择、权限、投屏设备发现/控制、系统安装由宿主或播放器适配，不在NativeAppService伪造成功。
- 更多真实设置：`danmakuDurationMs:3000..15000`、`danmakuFixedDurationMs:2000..10000`、`danmakuTimeOffsetMs:-300000..300000`、`danmakuMaxOnScreen:10..500`、`danmakuScrollAreaRatio:0.1..1`、`danmakuMaxScrollLines:0..20`、`danmakuMaxTopLines/danmakuMaxBottomLines:0..10`、`danmakuLineSpacing:1..2`、`danmakuScrollGapRatio:0..5`、`danmakuShowScroll/danmakuShowTop/danmakuShowBottom:boolean`。
- 预加载、并发、解码和播放内核交给 Java 核心管理。旧手动参数不再作为设置项暴露，提交不支持的键会报错。

- 所有影片DTO携带当前cid；打开详情/播放/收藏时传回cid，若配置已变化显式拒绝，避免同站点/影片ID误落到另一配置。历史/收藏列表沿用当前配置范围，不自动切换全局配置。
- native-only `service.originalPicture(proxyUrl)` 可还原登记的原始pic供原生播放器使用；`service.importLive(Uri)` 仅接收系统文件选择器已物化的file URI，不作为JS可调用action。

## 界面主题与本地文件

- [mqtv_themes.xml](../app/src/main/res/values/mqtv_themes.xml) 定义可用配色。新增主题时继承 `MqMint`，设置唯一的 `mqId` 和显示名称 `mqLabel`，按需覆盖颜色，再将样式加入 `mq_themes`。第一项为初始和失效时的默认主题。颜色使用不透明的 RGB，遮罩透明度由界面统一处理。
- 宿主创建 React 界面时传入 `{themeId,palettes}`。前端用 `useDesign().c`，原生控件用 `?attr/mqAccent` 等属性。切换时调用 `theme.set {id}`，宿主只保存已注册的主题，返回 `{id}` 后界面更新。选择按设备保留，独立于影片订阅。
- `platform.open {target:"files"}` 打开系统文件选择器。`local.list {}` 返回本次活动中最近选择的最多 20 个文件的 `{items:[{id,name}]}`。`local.play {id}` 只接受这些临时 ID。无痕模式隐藏列表并停止记录。

## 原生播放与更新

- `playback.open {siteKey,vodId,cid,sourceId?,episodeId?,inlineSlot?,resume?}` 由详情页或观看记录发起。从观看记录续播时传 `resume:true` 并省略线路和集数。原生层核对当前订阅、站点和历史记录后恢复进度。可用的公开详情及备选来源最多复用 24 小时，符合条件的已播直链复用 30 分钟。先尝试同集的原线路和已知来源，均失效后再自动搜索。手机和平板传入封面的 `nativeID`，宿主核验影片身份后在该位置挂载播放器，返回 `{handled:true,inline:true}`。电视保留独立全屏播放。外部文件与推送播放按各自入口处理。
- `playback.state` 按 `slot` 同步当前站点、影片、线路、剧集标识、收藏状态和可选线路。前端使用 `playback.select {slot,mode,...}` 选择线路（`route` 携带 `siteKey,vodId,flag`）、选集（`episode` 携带 `episodeId`）、切换播放（`switch`）或打开换源弹窗（`choose`）。原生层只接受当前会话中的选项。退出详情时用 `playback.close {slot}` 释放对应播放器。
- `playback.cancel {openingId}` 按原请求 ID 取消尚未启动的点播或直播，返回 `{cancelled:boolean}`。返回、离开页面、请求超时或发起下一次播放时让旧请求失效。被取消的打开请求返回 `{handled:false}`，迟到的结果不得启动播放器。
- `playback.live.open {channelId}` 由宿主通过 `service.liveChannel` 解析已授权的频道令牌。宿主写入 `reactPlayback=true`、`empty=false`、`reactLiveConfigId`、`reactLiveGroupIndex` 和 `reactLiveChannelIndex` 启动未导出的 `LiveActivity`。配置或下标失效时退出，不自动改播其他频道。
- `LivePlaybackController` 处理直播线路、错误换线、切台和 EPG 回看。原生列表仅显示公开分组和用户已解锁的分组。电视 `CastActivity` 通过 DLNA 接收远程播放指令，界面和遥控键由原生层处理。
- `update.check {}` 触发手动检查或打开当前更新任务。原生端通过 `update.state` 事件发送 `{version,checking,downloading,progress,ready}`。下载中进度为 -1 表示总量未知，100 表示正在校验，校验通过后 `ready` 为真。下载地址、文件校验和安装由 Android 处理。默认使用 [GitHub Releases](https://github.com/MaoLikeQvQ/MQTV-APP/releases/latest)，也可[配置更新服务](../DEVELOPMENT.md#可选服务)。

## 备份与恢复

- 备份恢复在CONFIG_LOCK内排斥普通业务请求；取消旧搜索，成功完成原生恢复回调后清理VodConfig/LiveConfig运行态并从恢复的DB重新init，同时清直播token、图片token、SearchSources内存上下文和首页内存选源。45秒等待超时/宿主中断不代表原生任务取消，进行中门禁持续到原生最终回调；后续bootstrap按恢复配置重新加载。

## 网盘授权

授权管理支持 `provider: "quark" | "uc"`；省略时保持原夸克行为。两类账号分别加密保存，前端只接触状态和二维码，不接触 Cookie。

- `authorization.get {provider?}` → `{cached, local, name}`。`cached` 表示本地已有凭据，不代表实时验证有效性。
- `authorization.refresh {provider?}` → 同上；原生层使用已加密保存的内测码主动重新领取对应后台授权，本提供商无码时可复用另一提供商已保存的码。个人扫码账号保持不变；领取失败保留原账号，两类网盘分别刷新。成功领取后使该提供商选集缓存失效并通知搜索上下文更新；前端不会收到或回传保存的内测码。
- `authorization.code {provider?,code}` → 同上；仅成功领取对应后台账号后替换该网盘授权。
- `authorization.qr.create {provider?}` → `{id,qr,openAvailable}`。创建前取消本页面旧扫码，`qr` 为本地 PNG data URL。`openAvailable` 表示移动端能找到可打开此链接的对应应用，扫码始终可用。
- `authorization.qr.open {provider?,id}` → `{handled}`。只在用户点击时唤起对应的夸克或 UC 浏览器，使用原生会话的 HTTPS 扫码地址。前端不能指定网址或目标应用。打开应用后仍由原会话轮询确认登录结果。
- `authorization.qr.poll {provider?,id}` → `{state:"waiting"|"verified"|"expired"}`；会话必须属于指定网盘，确认且验证账号后才保存。
- `authorization.qr.cancel {provider?,id}` → `{cancelled:true}`；关闭二维码或页面会取消未完成的请求，保留原账号。

内测码领取使用宿主单独配置的授权接口，默认路径为 `/api/authorizations/quark` 或 `/api/authorizations/uc`。订阅地址不决定凭据提交目标。请求 `{authorizationCode,excludeAccountIds}`，响应 `{provider,accountId,credential:{cookie},...}`。UC 扫码使用 UC 浏览器确认。
