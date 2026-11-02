# React 原生业务接口

本接口为三端共用，业务存储继续使用原 Room / Prefers，禁止生产入口回退示例数据。

`NativeAppService(Activity, BiConsumer<String, JSONObject>)`；后台执行 `execute(action, params)`；宿主负责请求编号、来源检查、UI 线程操作及 environment 注入；`close()` 取消本宿主订阅。

- `bootstrap {}` → `{version, versionCode, channels:[{id,name}],config:{id,name,configured},settings}`。不返回原始资源配置或凭据。
- `home.load {channel,page?:1,refresh?:false}` → `{items,channels,page,pageCount,message}`。channel 为 `recommend/anime/movie/variety` 或 bootstrap 返回的完整频道ID，调用现有 MobileHomeFeed。
- `search.start {keyword,refresh?:false}` → 搜索快照；`search.snapshot {sessionId}` → 同一快照；`search.cancel {sessionId}`。事件 `search.changed` 同快照：`{sessionId,keyword,revision,items,completed,progress:{finished,total,failed,discovering}}`；旧ID不可操作新会话，结果有稳定身份，不按名称合并不同源。
- `detail.load {siteKey,vodId,cid?}` → `{video,sources:[{id,name,episodes:[{id,name}]}],favorite}`。source id 是原 flag，episode id 是原 episode URL，原生仍持有解析与播放。
- `history.list {}` / `favorites.list {}` → `{items}`；`history.delete {key,cid}` / `favorites.set {siteKey,vodId,cid?,selected}` → 列表或 `{selected}`。删除使用显式实体身份和配置ID，不清空全部数据库。
- `settings.get {}` → settings；`settings.set {key,value}` → settings。白名单 `incognito/adblock/autoUpdate:boolean`、`displayMode:auto|phone|tablet|tv`、`engine/render:0|1`、`scale:0..4`、`speed:0.1..5`、`background:0..2`、`buffer:1..10`。显示模式是新UI偏好，其余复用现有键。
- `resources.status {}` / `resources.update {}` → `{running,lastUpdated,lastResult,intervalDays,autoEnabled}`；更新失败返回错误，现有资源快照仍保留。
- Video：`{id,siteKey,vodId,title,pic,remark,subtitle,content?,positionMs?,durationMs?,key?,cid?}`；ID由来源+影片ID组合，原始SiteApi结果、请求头、API URL不直接序列化给网页。
- pic 为 `https://appassets.androidplatform.net/native-image/<token>`。宿主通过 `service.image(token)` 得到 native-only `ImageRequest(url,headers)`，仅请求已登记图片，不接受 JS 指定任意URL。支持原有 ImgUtil 的带头图片格式。

`playback.open`、更新下载安装和系统动作由宿主在UI线程适配，不能返回假成功。未知 action / 参数错误显式失败。

## 平台功能补充

- bootstrap 初始化资源失败仍返回 `{ready:false,error:安全文案,config,settings,...}`，允许进入设置配置与资源更新。首页请求继续真实失败，不返回示例。
- `config.set {url}`：提交新 HTTP(S) 配置，真实加载成功才完成；失败尝试恢复此前配置。bootstrap 不回传原配置URL，避免泄露URL中的凭据。
- `sites.select {siteKey}`：选择当前配置内原生站点。注意自动四频道仍使用既有 MobileHomeFeed 资源池规则；不要把此项描述为更改自动首页来源。
- `live.groups {}` → `{name,items:[{id,name,locked,count}]}`；`live.channels {groupId}` → `{groupId,items:[{id,name,number,lineCount}]}`；`live.unlock {groupId,password}` 原生验证后返回同channels；`live.configure {url}` 加载HTTP(S)直播配置后返回groups。保护分组不可绕过。
- 宿主 `service.liveChannel(token)` 返回 native-only Channel，可调用 `LiveApi.getUrl(channel)` 获取原生解析结果送播放器。网页不可指定任意直播地址作为token。
- `backup.list {}` / `backup.create {}` → `{items:[{id,name,size,modifiedAt}]}`；`backup.restore {id,confirmed:true}` → `{restored:true}`。恢复仅使用原生已枚举备份，操作沿用BackupManager，不把备份内容传入JS。
- 弹幕settings白名单补充：`danmakuLoad/danmakuShow/danmakuAuto/danmakuTextBold:boolean`；`danmakuTextScale:0.5..3`；`danmakuTransparency:0..0.9`。
- 文件选择、权限、投屏设备发现/控制、系统安装由宿主或播放器适配，不在NativeAppService伪造成功。
- 更多真实设置：`danmakuDurationMs:3000..15000`、`danmakuFixedDurationMs:2000..10000`、`danmakuTimeOffsetMs:-300000..300000`、`danmakuMaxOnScreen:10..500`、`danmakuScrollAreaRatio:0.1..1`、`danmakuMaxScrollLines:0..20`、`danmakuMaxTopLines/danmakuMaxBottomLines:0..10`、`danmakuLineSpacing:1..2`、`danmakuScrollGapRatio:0..5`、`danmakuShowScroll/danmakuShowTop/danmakuShowBottom:boolean`。
- 预加载设置：`preloadEnabled/preloadNextEpisode:boolean`、`preloadThreads:1..10`、`preloadSizeMb:128..4096`、`preloadTimeSeconds:20..120`，复用PreloadSetting。
- 解码设置：`audioPassThrough/audioPrefer/videoPrefer/preferAAC/tunnel:boolean`，复用DecodeSetting。

- 所有影片DTO携带当前cid；打开详情/播放/收藏时传回cid，若配置已变化显式拒绝，避免同站点/影片ID误落到另一配置。历史/收藏列表沿用当前配置范围，不自动切换全局配置。
- native-only `service.originalPicture(proxyUrl)` 可还原登记的原始pic供原生播放器使用；`service.importLive(Uri)` 仅接收系统文件选择器已物化的file URI，不作为JS可调用action。

## 原生直播与投屏播放宿主

- `playback.live.open {channelId}` 由宿主使用 `service.liveChannel` 的原生频道实体启动 `LiveActivity`，不把直播 URL 当点播 PUSH。原生 extra 为 `reactPlayback=true`、`empty=false`、`reactLiveConfigId`、`reactLiveGroupIndex`、`reactLiveChannelIndex`；索引由已授权原生实体推导，网页不能自行指定。
- LiveActivity 仍使用 `LivePlaybackController`，提供真实线路解析、错误换线、频道/分组切换、EPG回看与收藏。React 播放器 `live=true` 时 `episodes` 表示当前分组频道、`sources` 表示当前频道线路；`liveGroups` 仅包含原生已授权分组。所有目录选择须携带当前 `revision`，旧目录指令被拒绝。
- 电视 DLNA 接收 `CastActivity` 保留 Renderer owner/PlaybackService 和远端指令，控件由同一 React 播放页展示，状态标记 `externalPlayback=true`。
- 播放页桥仅接受本地精确 origin 的主框架消息，生产 React 界面加载失败会显示明确错误并退出当前播放页，不静默回到旧原生控件。

## 手机和平板内嵌详情

- 手机 flavor 的 VideoActivity 读取宿主显式 extra `reactEmbeddedDetail=true`、`reactDeviceProfile=phone|tablet`，且当前不是 PUSH 外部视频时，采用整页 `nativeDetail=1` React 详情。原生 VideoActivity 继续持有解析、线路、续播、收藏和 PlaybackService。
- `NativePlayerState.detail` 为 `{remark,content,favorite,deviceProfile}`。详情和播放控件使用各自独立、固定本地页面的 NativePlayer 桥，订阅同一原生状态。
- 详情通过 `viewport {x,y,width,height,viewportWidth,viewportHeight}` 报告 CSS 播放区域；原生根据实际宿主尺寸转换、裁剪原生视频容器，网页不创建或解析媒体源。非法/非有限/异常尺寸被拒绝。
- `favorite` 操作原有收藏；`detailBack` 返回；`detailPanel {open}` 与通用 `panel {open}` 共同管理弹窗层级和返回。详情弹窗展示期间原生视频暂隐，避免原生视频层遮挡 React 弹窗。
- 全屏使用同一个 VideoActivity/PlayerView；退出全屏回到已保留的 React 详情及播放区域，不重启解析或重置进度。PUSH 外部视频和 TV 显示模式继续全屏。

- 备份恢复在CONFIG_LOCK内排斥普通业务请求；取消旧搜索，成功完成原生恢复回调后清理VodConfig/LiveConfig运行态并从恢复的DB重新init，同时清直播token、图片token、SearchSources内存上下文和首页内存选源。45秒等待超时/宿主中断不代表原生任务取消，进行中门禁持续到原生最终回调；后续bootstrap按恢复配置重新加载。

- 既有播放器设置补齐：`libass/mpvGpuNext/mpvVulkan:boolean`、`userAgent:string`（允许空以恢复默认，最多2048字符，不接受控制字符）；只读`mpvVulkanSupported:boolean`。不支持Vulkan的设备显式拒绝启用。
- `settings.mpv.get {}` / `settings.mpv.set {content}` → `{content,managedOptions:string[]}`。复用固定的MpvConfigFile文件读写，网页不能指定路径；内容允许空和换行，最多16000字符以保持在桥消息大小限制内。managedOptions提示界面设置优先覆盖的既有选项。


## 网盘授权

手机 flavor 的授权管理支持 `provider: "quark" | "uc"`；省略时保持原夸克行为。两类账号分别加密保存，网页只接触状态和二维码，不接触 Cookie。

- `authorization.get {provider?}` → `{cached, local, name}`。`cached` 表示本地已有凭据，不代表实时验证有效性。
- `authorization.refresh {provider?}` → 同上；原生层使用已加密保存的内测码主动重新领取对应后台授权，本提供商无码时可复用另一提供商已保存的码。个人扫码账号保持不变；领取失败保留原账号，两类网盘分别刷新。成功领取后使该提供商选集缓存失效并通知搜索上下文更新；网页不会收到或回传保存的内测码。
- `authorization.code {provider?,code}` → 同上；仅成功领取对应后台账号后替换该网盘授权。
- `authorization.qr.create {provider?}` → `{id,qr}`；创建前取消本页面旧扫码，`qr` 为本地 PNG data URL。
- `authorization.qr.poll {provider?,id}` → `{state:"waiting"|"verified"|"expired"}`；会话必须属于指定网盘，确认且验证账号后才保存。
- `authorization.qr.cancel {provider?,id}` → `{cancelled:true}`；关闭二维码或页面会取消未完成的请求，保留原账号。

内测码领取使用同一资源后台的 `/api/authorizations/quark` 或 `/api/authorizations/uc`，请求 `{authorizationCode,excludeAccountIds}`，响应 `{provider,accountId,credential:{cookie},...}`。UC 扫码使用 UC 浏览器确认。
