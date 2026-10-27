# 手机与平板 React UI 迁移 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
>
> 初次交付仅编写文档；2026-10-26 用户要求继续任务，现已开始 M0 实施。提交、安装和发布仍按实际授权处理；当前证据和未完成项见 [实施进展](react-ui-migration-progress.md)。

**Goal:** 在现有 Android 宿主内完成手机和平板的 React 页面替换，保持现有资源与播放能力；完成并验收后再实施电视/盒子。

**Architecture:** 原生持有业务任务、缓存、存储和播放状态；React 持有页面路由、弹层和视图状态。通过受来源限制的消息桥接调用白名单服务，用共享业务与组件支撑手机/平板布局。电视第一阶段继续使用原有 `leanback`。

**Tech Stack:** React、TypeScript、Vite、MUI、现有 Java/Android、AndroidX WebKit；Motion 按验证需要引入，不预装多套 UI 或动效框架。

**Spec:** [架构与验收规范](react-ui-migration-design.md)。实施前通读本计划与规范；具体视觉风格和版本锁定属于任务 1 的交付，不能假定已获用户确认。

## Global Constraints

- 第一阶段只实现手机与 Android 平板；电视/盒子在第一阶段完成验收后单独实施。
- 保留 Android 宿主，不迁移到 Tauri，不新增 Capacitor 宿主。
- 版本基线 `6.0.1 / 601`，`minSdk=24`、`targetSdk=36`、`compileSdk=37`；不顺带改动版本、SDK、包名、签名或资源池。
- 保留已有未提交修改；按文件审查，不 reset、clean、全仓 stage 或混入其他改动。
- UI 变更不改写资源、解析、线路评分、存储和后台更新契约；按需要抽离页面协调逻辑。
- 不读写签名密钥内容，不引入远程网页作为受信任的 App UI，不向网页开放任意原生方法。
- 不把浏览器/fixture/模拟器/Debug 证据写成正式包、真实资源或目标设备证据。

## Review Focus

1. 搜索快照与监听注册之间出现结果：不得漏事件；旧会话不得回写新关键词。
2. 旋转、分屏、后台与 WebView 重建：不得重复启动搜索或播放器，不得丢失路由和返回锚点。
3. 带请求头或特殊参数的封面：必须实际显示，并证明可视优先与取消规则。
4. 已安装用户数据与 R8：数据库、旧缓存、DTO 字段与桥接入口必须在正式包中仍可用。
5. 原生全屏、系统返回、键盘、外部 Intent：事件只消费一次，方向和播放器状态一致。

## 执行方式和构建约定

文件列表是拟定交付路径，已创建情况以实施进展为准；任务完成前不能勾选。每项任务交付后检查差异并记录验证证据，提交只在后续授权范围内进行，不默认推送远端。

前端任务 1 建立并固定这些 scripts，后续步骤沿用：`dev`、`build`、`typecheck`、`test`、`test:e2e`。使用 npm 与单一 `package-lock.json`；`build` 执行 TypeScript 检查与 Vite 发布构建；`test` 执行可重复的行为单测；`test:e2e` 执行 Chromium 前端集成测试。浏览器测试不冒充原生桥接或播放验证。

原生优先复用 `tools/*-probe/probe.init.gradle` 的 instrumentation 注入方式，为新验证建立 `tools/web-ui-probe/`。临时 fixture 和设备数据不进入生产配置。Gradle 脚本继续以 `bash ./gradlew` 调用，不修改执行权限。

## Task 1：环境规则、视觉原型与原生播放器嵌入验证（M0）

**Files:**
- Create: `web-ui/package.json`、`package-lock.json`、`tsconfig.json`、`vite.config.ts`、`index.html`。
- Create: `web-ui/src/environment/layout.ts`、`layout.test.ts`、`web-ui/src/theme/theme.ts`。
- Create: `web-ui/src/app/PreviewApp.tsx`、`web-ui/tests/preview.spec.ts`。
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/environment/DeviceEnvironment.java`。
- Create: `tools/web-ui-probe/WebUiProbe.java`、`probe.init.gradle`、`README.md`。
- Reference: `VideoActivity.java`、`playback/vod/VodPlaybackHost.java`、`tools/rotation-probe/`，先不替换生产入口。

**Interfaces:**
- Produces: 规范中的 `EnvironmentSnapshot`；`resolveLayout(environment): 'phone' | 'tablet-compact' | 'tablet-wide' | 'legacy-tv'`。
- Produces: 原生视频区域与本地 React 内容并排/上下布局的实际嵌入验证。当前独立 probe 仍是初稿 16:9 几何；按最新旧版还原要求，后续设备验收前须对齐竖屏 220dp、横屏或宽度至少 720 双栏的布局。

- [x] 写布局规则测试：横屏手机仍返回 phone；tablet 内容宽 599 返回 compact；839 返回 compact；840×480 返回 wide；840×479 返回 compact；tv 返回 legacy-tv。
- [x] 验证这些测试在规则实现前失败，随后实现集中规则并让测试通过；窄分屏不能受物理平板标签强制分栏。
- [x] 实现首页、搜索、详情及最近、收藏、我的、设置预览；按用户最新要求还原 mobile 6.0.1 的结构、原生图标、小圆角、控件尺寸与横竖屏布局，覆盖手机和平板。
- [ ] 在独立 probe 中验证原生播放器和 WebView 层级、旋转、全屏、暂停、拖动、返回及视图重新附着；不把静态封面模拟当作视频验证。
- [ ] 在目标手机和平板核实 WebView 与 React/MUI/WebKit 能力后锁定稳定依赖版本，记录最低已验证环境；不为此升级 Android SDK。
- [ ] 执行 `npm --prefix web-ui run test`、`typecheck`、`build`、`test:e2e`；按 probe README 执行原生验证并记录设备证据。完成视觉评审后再扩大替换。

## Task 2：可信本地页面、消息协议与生命周期（M1 前置）

**Files:**
- Create: `web-ui/src/bridge/{types.ts,client.ts,client.test.ts}`。
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/bridge/{WebUiBridge.java,BridgeRequest.java,BridgeResponse.java,BridgeEvent.java}`。
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/{WebUiFragment.java,WebUiViewModel.java}`。
- Modify: `app/build.gradle`、`gradle/libs.versions.toml`、`.gitignore`（仅接入所需依赖和构建资源）。
- Extend: `tools/web-ui-probe/`，按需增加 `app/proguard-rules.pro` 的最小 DTO 保留规则。

**Interfaces:**
- Consumes: Task 1 的环境快照与布局规则。
- Produces: `request<T>(action, payload): Promise<T>`、`subscribe(topic, handler): () => void`，以及规范定义的协议版本、requestId、sessionId、sequence。
- Produces: 原生受信页面宿主；`environment.get`、`environment.changed` 和结构化错误。

- [ ] 先写协议测试，覆盖重复响应、未知操作、非法参数、错误版本、过期事件；保证解绑后的回调不再送达。
- [ ] 先写 probe，断言 App 本地来源能调用，非 App 来源、外部页面与嗅探 WebView 无法调用白名单能力。
- [ ] 实现独立 WebView 宿主、来源受限消息通道和本地资源加载。缺少必要能力时显示原生错误/恢复入口，不白屏。
- [ ] 接入可重复构建：前端发布资源自动进入 `mobile` assets；干净源码构建可再现，不依赖手动复制旧 dist；不影响 `website/` 或 `leanback`。
- [ ] 实现旋转/重建后的环境重新绑定和导航状态恢复；订阅不持有失效 Activity，原生任务不因视图重建重复创建。
- [ ] 执行前端测试和 probe；构建 mobileDebug、mobileRelease、leanbackDebug。正式包检查 DTO、错误消息与桥接可用性。

## Task 3：首页与搜索替换，继续进入原生详情（M1）

**Files:**
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/service/{HomeUiService.java,SearchUiSession.java,PosterResourceHandler.java}`。
- Create: `web-ui/src/features/home/{HomePage.tsx,homeState.ts,homeState.test.ts}`。
- Create: `web-ui/src/features/search/{SearchPage.tsx,searchState.ts,searchState.test.ts,posterQueue.ts,posterQueue.test.ts}`。
- Create: `web-ui/src/components/{PosterCard.tsx,SearchProgress.tsx}`、`web-ui/src/layouts/{phone,tablet}/` 的实际页面容器。
- Modify: `HomeActivity.java`、`CollectFragment.java`（仅抽离会话与入口），复用 `MobileHomeFeed`、`PageCache`、`search/`、`ImgUtil`。
- Extend: `web-ui/tests/`、`tools/web-ui-probe/`。

**Interfaces:**
- Consumes: Task 2 消息桥接。
- Produces: `home.load`、`search.start/snapshot/attach/detach/cancel`，`search.results`、`search.progress` 事件。
- Produces: `playback.open` 初期调用现有 `VideoActivity`；所有影片携带 siteKey、vodId 和入口身份。
- Produces: 受控本地封面资源地址；原生解析现有图片请求头格式，页面不接收敏感请求头。

- [ ] 写首页测试：一次挂载启动/恢复四类；Tab 切换不重复请求；刷新失败保留旧数据，冷启动使用现有缓存。
- [ ] 写搜索会话测试：在快照边界同时返回结果也不丢失；新词旧会话不串数据；旋转重新绑定不重复调用搜索执行器。
- [ ] 写列表测试：同片新增来源不卸载封面，追加影片不重置滚动；进入原生详情并返回恢复原关键词和卡片位置。
- [ ] 写图片调度测试：可视批次结束前不请求后台图片；滚动优先新可视项；取消后台请求不跳过未完成位置；带头图片由原生处理；失败不出现文字封面。
- [ ] 实现服务、UI 与任务切换；复用现有来源筛选、分组与评分，不增加另一套搜索网络请求。
- [ ] 用请求记录与首屏截图/录像验证图片顺序、无整表闪烁、实际进度条结束后隐藏；先 fixture 后真实资源。
- [ ] 执行 `bash tools/test-mobile-search.sh`、`bash tools/test-search-session.sh`、前端检查及构建。使用最终 Release 执行 `bash tools/test-home-selection-cache.sh SERIAL APK_PATH`，并在手机/平板验证真实入口和返回。

## Task 4：最近、收藏、我的、设置和更新状态（M2）

**Files:**
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/service/{LibraryUiService.java,SettingsUiService.java,UpdateUiService.java}`。
- Create: `web-ui/src/features/history/`、`favorites/`、`settings/` 的页面和行为测试。
- Modify: `HomeActivity.java`、相关导航适配；复用现有 `db/`、`Updater.java`、`update/` 与原生设置 Activity/Fragment。
- Extend: `tools/web-ui-probe/`、历史和更新 probe 的必要适配。

**Interfaces:**
- Produces: `history.list`、`favorites.list/set`、`settings.get/set/openNative`、`update.get/check/download/install` 及更新事件。
- Consumes: 现有数据库、设置键、Updater 状态，不迁移到 localStorage 或另建数据库。

- [ ] 写保留数据测试：旧历史/收藏可见；同源 ID 与跨站点 ID 不混淆；收藏显式设置可重复调用；取消删除无数据变更。
- [ ] 写更新状态测试：关闭前端弹窗不取消下载；页面重建重读同一任务；完成显示安装入口，暂不安装按原流程处理。
- [ ] 实现页面与白名单服务；复杂播放器设置、文件选择和系统权限复用原生入口，正确返回前端原路由。
- [ ] 按 `tools/history-regression/README.md`、`tools/app-update-probe/README.md` 运行对应检查，清楚区分 fixture 和系统安装证据。
- [ ] 对保留数据的覆盖安装验证旧记录和续播，检查更新圆环/百分比、后端下载持续性与正式包数据保留。

## Task 5：React 详情与原生播放器宿主（M3）

**Files:**
- Create: `web-ui/src/features/detail/{DetailPage.tsx,detailState.ts,detailState.test.ts,SourcePanel.tsx,EpisodePanel.tsx}`。
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/playback/{HybridVideoActivity.java,HybridPlaybackHost.java}`。
- Create: `app/src/mobile/java/com/fongmi/android/tv/webui/service/DetailUiService.java`。
- Modify: `VideoActivity.java`，将需复用的来源发现/预取协调按实际依赖拆出；复用 `playback/vod/`、`PlayerManager`、原生控制层。
- Modify: `app/src/mobile/AndroidManifest.xml`（实际新宿主声明与现有 Intent 路由）；扩展旋转及 Web UI probe。

**Interfaces:**
- Produces: `detail.load`、`detail.changed`、`playback.snapshot/command`、`playback.changed`。
- Consumes: 原生播放会话与 `VodPlaybackHost` 语义。命令包括 play、pause、seek、selectSource、selectEpisode、enterFullscreen、exitFullscreen；以会话身份防止过期操作。

- [ ] 写状态测试：进详情即开始有界多源预取；来源首项也有延迟；按钮不因状态变更整块变色；延迟 500/501/1500/1501ms 边界正确。
- [ ] 写返回/旋转 probe：横竖屏和分屏切换保持同一播放会话；系统返回先退出全屏，再关面板，再离开详情；外部播放 Intent 不重复建立会话。
- [ ] 基于 Task 1 已验证的嵌入方式实现旧版原生视频区域和 React 内容；窄竖屏固定 220dp 高，横屏或宽度至少 720 双栏，右侧 min(340dp, 40%窗口宽度)，不重建播放会话。
- [ ] 实现来源滑动与完整面板、正文和面板一致的选集规格、更多 icon、简介与缓存展示，不改写播放解析和重试规则。
- [ ] 验证原生控件全屏唤起、暂停、拖进度、遮罩、字幕/弹幕、音轨、画中画、后台音频及质量上报，逐项记录实际支持的资源和设备。
- [ ] 执行 `bash tools/test-auto-playback.sh`、前端检查、mobileRelease；使用真实 CMS 与插件资源完成搜索→详情→选集→播放→切源/切集→退出/续播链路。

## Task 6：手机/平板默认切换与清理（M4）

**Files:**
- Modify: mobile 导航入口、迁移开关、构建打包与本次新增模块。
- Remove: 仅在引用检索与验收后删除已替代的旧页面、布局和 adapter；保留必要原生功能页与电视源码。
- Update: 本方案、实际设备记录、前端开发/桥接说明；保留历史验证记录的时间与证据边界。

**Interfaces:**
- Produces: mobile 默认进入新 UI，环境识别不会误入未实现 TV 页面；原生 Intent、返回首页与设置入口均可到达。
- Produces: 第一阶段实际验收清单与第二阶段 TV 计划输入。

- [ ] 按规范第 8 节逐项验收，手机与真实平板分别记录；缺少真实平板证据不能宣布 M4 完成。
- [ ] 对照旧 UI 在相同设备/源/缓存条件下记录性能，不接受持续白屏、列表闪烁、播放会话重建或明显退化。
- [ ] 检索旧页面引用与共享资源依赖，只删除已经替代且无调用者的部分；不能删除电视需要的公共代码。
- [ ] 执行完整相关前端检查、现有搜索/播放/来源测试与 `git diff --check`；构建 mobileDebug、mobileRelease、leanbackDebug，核实最终签名、版本和 ABI。
- [ ] 覆盖安装最终 Release，保留数据并核实安装 APK 与构建 APK 一致；回归首页四类缓存、搜索、详情、旧记录和更新任务。
- [ ] 完成第一阶段交付说明；之后才为 TV/盒子另写包含真实遥控器、焦点路径和盒子 WebView 验证的实施计划。

## 完成标准

只有规范中第一阶段的功能、数据兼容、目标设备和正式包检查都有证据，才可把手机/平板标记为完成。未实现的 TV/盒子不属于第一阶段缺陷，但不能对外宣称新 React UI 已兼容电视。视觉稿、浏览器预览、构建成功、模拟器和真实设备是不同证据类别，分别记录。
