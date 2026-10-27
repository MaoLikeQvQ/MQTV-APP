# 晴雨影视 React 页面迁移方案

日期：2026-10-26

状态：M0 手机/平板交互原型已开始实现，尚未接入真实资源或替换生产入口；真机与视觉评审待完成。当前证据见 [实施进展](react-ui-migration-progress.md)。

实施计划：[手机与平板迁移计划](react-ui-migration-plan.md)

## 1. 目标与阶段

在现有 Android 工程内，用 React 页面替换现有 UI，改善视觉一致性和交互体验；继续使用现有资源解析、搜索、原生播放器、缓存、数据库和后台更新能力。

实施顺序已经确定：

1. 第一阶段：手机与 Android 平板，包括竖屏、横屏、分屏和页面恢复。
2. 第一阶段完成真实设备验收后，第二阶段实现 Android 电视及盒子的页面与遥控器交互。

第一阶段不改写电视页面，不向电视入口切换新 Web UI。现有 `leanback` 构建与页面继续使用。第二阶段单独制定实施计划，不能用手机横屏截图代替电视验收。

本方案采用 React + TypeScript + Vite + MUI。保留 Android 宿主，不迁移到 Tauri，不新增 Capacitor 宿主。Motion 仅在原型证明需要复杂手势或可打断动画时引入；基础切换优先使用 CSS 或 MUI 现有能力。不同时混用多套 UI 组件库。

## 2. 当前代码事实与替换边界

以下是当前工作区的源码情况，不代表新架构已经具备相同运行能力：

| 当前入口 | 现有职责 | 迁移方式 |
| --- | --- | --- |
| `app/src/mobile/java/com/fongmi/android/tv/ui/activity/HomeActivity.java` | 导航、初始化配置、更新入口、外部 Intent | 保留初始化与系统入口，把页面导航适配到新宿主 |
| `app/src/mobile/java/com/fongmi/android/tv/ui/fragment/VodFragment.java`、`TypeFragment.java` | 首页分类、页面加载与列表 | 页面替换，使用原生首页服务 |
| `app/src/main/java/com/fongmi/android/tv/api/config/MobileHomeFeed.java`、`model/PageCache.java` | 自动选择首页来源、列表缓存 | 保留语义与缓存格式，通过适配层复用 |
| `app/src/mobile/java/com/fongmi/android/tv/ui/fragment/CollectFragment.java`、`search/` | 搜索调度、分组、进度、缓存和线路优先级 | 从 Fragment 拆出会话协调，保持现有搜索执行器 |
| `app/src/mobile/java/com/fongmi/android/tv/ui/activity/VideoActivity.java` | 原生播放宿主、详情、来源和选集交互 | 先保持原入口，再拆视图职责并接入 React 详情 |
| `app/src/main/java/com/fongmi/android/tv/playback/vod/`、`player/` | 播放控制、内核、解析与恢复 | 保留，适配新的原生播放宿主 |
| `app/src/main/java/com/fongmi/android/tv/api/SiteApi.java`、`api/loader/` | CMS、JAR/DEX、JS、Python 资源执行 | 继续原生执行，不在浏览器中重写 |
| `app/src/main/java/com/fongmi/android/tv/db/` | 历史、收藏、配置等 Room 数据 | 保留原数据库、迁移规则和存储标识 |
| `app/src/mobile/java/com/fongmi/android/tv/Updater.java`、`update/` | 后台下载、校验、安装协调 | 原生拥有任务；前端显示状态和发出用户操作 |
| `app/src/leanback/` | 电视 UI 与遥控器入口 | 第一阶段保持现有实现 |

目前并非所有业务已经独立：搜索会话、来源预取和部分播放操作仍包含在页面类内。按迁移任务逐项抽离，不把整个 Activity 当成可直接复用的独立 SDK。

当前基线为版本 `6.0.1 / 601`，`minSdk=24`、`targetSdk=36`、`compileSdk=37`。UI 迁移不附带版本升级、签名变更、包名变更或 SDK 升级。工作区已有未提交的首页、搜索和卡片修改；实施前必须保存并审查其基线，不覆盖、回退或混入无关提交。

`tools/mobile-theme.md` 是旧 UI 的历史设计与验证记录。其中部分圆角、分类和布局描述已落后于当前需求；新页面以本方案及后续经过确认的视觉稿为准，不能直接把旧文档中的历史验证结论当作新 UI 验证。

## 3. 架构与责任

```text
React 页面
  ├─ 首页 / 搜索 / 详情 / 最近 / 收藏 / 我的与设置
  ├─ MUI 主题、共享卡片、选集、来源和面板
  └─ 手机布局 / 平板布局
                 ↕ 请求、响应、事件
Android Web UI 适配层
  ├─ 环境识别、宿主导航、生命周期
  ├─ DTO 映射、会话订阅、错误转换
  └─ 原生视频区域与全屏协调
                 ↕
现有业务与平台能力
  ├─ 资源引擎、首页选择、搜索与详情预取
  ├─ Media3 / MPV、字幕、弹幕、续播
  └─ Room、缓存、线路评分、后台下载与安装
```

### 3.1 数据与状态的所有权

| 状态 | 唯一权威所有者 | 前端职责 |
| --- | --- | --- |
| 资源配置、首页来源选择、线路评分 | 原生现有模块 | 读取和展示，不另行计算选择规则 |
| 网络任务、搜索结果缓存、详情缓存 | 原生业务会话 | 订阅结果和进度，发出刷新或取消 |
| 播放会话、进度、原生全屏 | 原生播放器与宿主 | 展示快照、发出明确操作 |
| 历史、收藏、设置、更新下载 | 原生存储与任务 | 读取、提交操作、显示最新状态 |
| 当前路由、弹层、卡片滚动锚点 | 前端页面状态 | 按稳定身份恢复；销毁前保存必要导航状态 |

前端可保留当前页面快照，但不能成为第二套持久化业务缓存。页面卸载、旋转或 WebView 重建不应重复启动仍有效的原生任务。进程被杀后允许原生任务按现有策略恢复或重建，不能声称网络请求跨进程存活。

首页四个分类在进入首页时由一个原生协调入口启动或恢复，不能等用户切到对应 Tab 才开始请求。相同配置、分类和分页的并发读取应合并，避免旧 UI 和新 UI 同时请求同一页面。

### 3.2 建议目录

```text
web-ui/
  src/
    app/                       # 路由、应用入口、MUI ThemeProvider
    bridge/                    # 协议类型、请求与事件客户端
    environment/               # 原生环境信息与布局规则
    features/
      home/ search/ detail/ history/ favorites/ settings/
                               # 各业务页面、视图模型及测试
    layouts/phone/             # 手机导航与页面容器
    layouts/tablet/            # 平板导航、宽屏分栏
    components/                # 真正共享的卡片、按钮、面板
    theme/                     # 颜色、间距、字体、圆角、动效规则
app/src/mobile/java/com/fongmi/android/tv/webui/
  bridge/ environment/ service/ playback/
app/src/mobile/assets/webui/    # 实施时生成的前端发布资源
```

第一阶段的 Android 适配层放在 `mobile` 源集，避免 `main` 反向依赖仅存在于 `mobile` 的搜索类。确需两种 flavor 共用的纯模型可后续逐项提升，不在第一阶段整体移动搜索、评分或更新模块。新 TV 页面目录在第二阶段实际需要时再创建。

构建生成资源与前端源码分开；生成目录的 Git 管理规则在接入构建时明确。现有 `website/` 继续作为项目文档网站，不混入 App 前端构建。

## 4. 环境识别和布局选择

这里识别的是运行环境，不是 Linux/Android 内核名称。原生提供系统事实，前端按统一规则选择布局，不能在各页面散落设备判断。

### 4.1 环境模型

以下是拟定的协议字段，不是当前已有 API：

```ts
type DeviceProfile = 'phone' | 'tablet' | 'tv'
type DisplayOverride = 'auto' | 'phone' | 'tablet' | 'tv'
type InputKind = 'touch' | 'pointer' | 'keyboard' | 'dpad'

interface EnvironmentSnapshot {
  revision: number
  deviceProfile: DeviceProfile
  displayOverride: DisplayOverride
  windowWidthDp: number
  windowHeightDp: number
  contentWidthCssPx: number
  contentHeightCssPx: number
  orientation: 'portrait' | 'landscape'
  insetsCssPx: { top: number; right: number; bottom: number; left: number }
  inputs: InputKind[]
  activeInput: InputKind | null
  fontScale: number
  reducedMotion: boolean
}
```

原生窗口尺寸用于环境诊断；React 的实际内容宽高由容器测量并上报/合并，布局断点使用内容区 CSS px，不能把物理像素或 dp 不经转换直接用于 DOM。安全区由宿主和前端约定只应用一次。布局方向根据当前内容窗口确定，而不是依赖浏览器 User-Agent。

### 4.2 识别优先级

1. 有用户保存的显示模式时优先使用；第一阶段只开放自动、手机、平板。
2. 自动模式下，原生综合电视 UI 模式与 `android.hardware.type.television`、`android.software.leanback` 等系统特征识别 TV。
3. 非 TV 使用系统屏幕配置作为手机/平板基础分类；最小宽度 600dp 可作为初始平板启发式，不视为精确硬件证明。
4. 最终单栏/分栏由当前可用内容宽高决定。手机横屏不直接改成平板，平板窄分屏允许退回紧凑布局。
5. 输入方式独立变化：连接鼠标或键盘不自动改变设备模式。不能只凭检测到方向键就认定设备是盒子。

第一阶段识别为 TV 时继续进入现有电视路径，不展示尚未实现的新 TV 页面。若移动包安装在非标准盒子上且系统特征缺失，不承诺自动识别准确；第二阶段补充人工电视模式，不按品牌、型号或 User-Agent 硬编码设备名单。

### 4.3 旧版布局还原规则

后续用户要求先用 UI 框架优化首页：当前首页采用 MUI 的局部视觉与交互优化，规则见[首页优化设计](react-ui-home-design.md)。用户随后要求优化我的与设置，两页采用[设置优化设计](react-ui-preferences-design.md)的局部 MUI 列表、分组与说明弹层。最近、收藏、搜索和详情继续使用下述旧版基线；设备身份、主导航及原生业务边界保留。

2026-10-26 用户明确要求“先完全按照旧版的样式实现”。初版以 mobile 6.0.1 的实际源码为准；最新详情预览根据平板竖屏与横屏截图修正播放器几何（原生未同步），覆盖初稿的 840/480 展示断点、固定 16:9 和统一 48px 控件设计。`layout.ts` 的环境身份标签暂时保留；页面展示统一由 `legacyPresentation.ts` 映射，标签不再直接决定导航或详情分栏。

| 条件 | 对应旧版布局 |
| --- | --- |
| 竖屏主页面 | 底栏高 72，首页搜索框 36、分类 28 |
| 横屏主页面及搜索结果 | 左导航宽 80，手机仍保持 phone 身份 |
| 默认海报网格 | 手机竖屏 3 列、横屏 5 列；平板当前窗口最小边至少 600 时各增加 1 列；海报 3:4 |
| 搜索结果 | 竖屏 3 列、封面 2:3；横屏两列横向卡片，宽度至少 1000 时三列 |
| 详情横屏（按截图反馈修正预览） | 左播放器、右独立滚动面板；左右区域按 3:2 分配且顶部对齐；播放器 16:9，适配左侧可用宽高，外边距和间隔 16 |
| 详情竖屏（按截图反馈修正预览） | 上下布局；平板播放器 16:9，手机播放器固定高 220，详情 padding 16 |
| 详情 | 独立页面，不展示主导航 |
| 设置 | HomeActivity 内的子页面，保留主导航及“我的”选中状态 |
| 播放器原生全屏 | 原生状态优先，旋转不重建播放会话 |

预览以 CSS px 对应旧版默认 dp，不把这当作真机像素一致证明。生产接入后用实际宿主内容区和原生事实验证安全区、字体缩放、系统栏、键盘和分屏。

## 5. 桥接协议与生命周期

### 5.1 传输和边界

前端 HTML/CSS/JS 随 APK 打包，使用独立展示 WebView 加载 App 自有本地资源。不能把现有用于网页嗅探的 `CustomWebView` 直接复用为 App 页面容器。

优先使用 AndroidX WebKit 的受来源限制消息桥接与 `WebViewAssetLoader`。仅允许 App 自有页面来源访问桥接；外部网页、嗅探页面和任意 iframe 不能获得原生接口。不通过开放本地 HTTP 服务暴露整套内部能力。WebView 能力不足或页面初始化失败时提供原生重试与旧 UI 入口，而非白屏或静默降级成功。

桥接只暴露白名单操作，原生校验类型、长度、有效站点与实体身份。禁止前端任意指定 Java 方法、文件路径、SQL、脚本或插件执行内容。接口只传 UI 所需 DTO，不直接序列化 Room 实体、Activity、插件对象、全部配置或凭据。

### 5.2 消息形状

```ts
interface RequestMessage {
  protocolVersion: 1
  requestId: string
  action: string
  payload: unknown
}
type ResponseMessage =
  | { requestId: string; ok: true; data: unknown }
  | { requestId: string; ok: false; error: { code: string; message: string; retryable: boolean } }
interface EventMessage {
  topic: string
  sessionId: string
  sequence: number
  payload: unknown
}
```

请求必须恰好返回一次结果；请求标识、会话标识和事件序号承担不同职责。前端丢弃已结束会话、重复事件和旧环境版本；原生页面解绑后不得继续持有已销毁 Activity。

### 5.3 操作与订阅

| 操作 | 语义 |
| --- | --- |
| `environment.get` / `environment.changed` | 获取并订阅环境快照 |
| `home.load({channel,page,refresh})` | 复用首页筛选和缓存，返回页面 DTO |
| `search.start({keyword,refresh})` | 返回 sessionId，并创建或接入原生搜索会话 |
| `search.snapshot({sessionId})` | 获取已有结果与进度的同一时刻快照 |
| `search.attach({sessionId,afterSequence})` / `search.detach` | 订阅增量；超出可重放范围则返回快照 |
| `search.cancel({sessionId})` | 取消该会话任务，不影响其他合法调用者 |
| `detail.load({siteKey,vodId})` | 读取详情并接入现有多来源发现、预取与缓存 |
| `playback.open({siteKey,vodId,entry})` | 初期打开原生详情；后期进入混合详情宿主 |
| `playback.snapshot` / `playback.command` | 获取当前播放会话；操作必须包含明确 sessionId |
| `history.list` / `favorites.list` / `favorites.set` | 读写现有持久化数据；收藏显式指定目标值，避免重试翻转 |
| `settings.get` / `settings.set` / `settings.openNative` | 白名单设置项；复杂系统或播放器设置可打开原生页面 |
| `update.get` / `update.check` / `update.download` / `update.install` | 复用原生更新任务；不因 React 弹窗关闭取消下载 |

`home.load` 的 channel 仅允许 recommend、anime、movie、variety，原生映射现有分类身份。首次挂载一次性初始化四类页面；切换不重新初始化任务。接口超时、取消、资源不可用等错误返回可理解文案，不直接显示 Java 异常类名。

搜索快照与订阅必须消除竞态：原生按会话序号原子提供快照边界与事件重放，不能“先读取快照、晚注册监听”导致漏掉中间结果。输入新关键词时取消旧页面所属会话；旋转、分屏、WebView 短暂重建只重新绑定。进入详情时沿用现有停止搜索策略，并保留返回可恢复的结果。

WebView 内部导航不要触发整页重载。Android 返回优先级：原生全屏退出 → 关闭当前弹层/输入状态 → React 路由返回 → 原生已有根页面返回逻辑。键盘、系统返回、外部播放 Intent 和“返回首页”必须使用一致的路由适配。

## 6. 页面与交互验收规范

### 6.1 视觉与通用交互

- 先完整还原当前旧版页面结构、主题、图标、尺寸和选中态，以 `app/src/mobile/res/` 和 Activity 的运行时覆盖为依据。主导航为首页、最近、收藏、我的；最近与收藏使用海报网格，我的仅含原设置列表，不增加品牌标题、继续观看区或营销文案。
- MUI 主题集中控制颜色、字体、间距、圆角和选中态。海报、按钮及点击反馈均使用小圆角；初稿以 4 CSS px 为基准，避免默认组件各自放大圆角。
- 先遵循旧版各类控件的实际尺寸：首页分类 28、搜索词 32、搜索框/来源/选集 36、图标操作 48、设置行 64、底栏 72。保留键盘焦点和可访问名称；字体缩放和触控目标改进需在忠实还原后单独评审，不能用统一 48px 最小值撑大旧版控件。
- 顶部品牌、搜索框、Tab、历史和热搜控件统一高度层级与文字垂直居中；字体放大后不得截断关键按钮。
- 页面切换轻量切入或淡入，不使用放大推出；尊重系统减少动态效果设置。已显示的列表不因为进度变化重新播放入场动画。
- 原生与前端安全区不重复叠加；键盘弹起、系统栏、挖孔和横屏边缘均验收。

### 6.2 首页和搜索

- 首页固定推荐、动漫、电影、综艺四类，不恢复热播，不默认绑定某条动漫线路；继续按资源池和现有来源选择策略供数。
- 冷启动优先读现有有效缓存；下拉刷新不清空，成功后替换，失败保留内容并提示。
- 搜索历史、热搜、提交、结果、空态、失败和重试都有对应页面状态。
- 结果使用标准化片名分组身份，源内影片使用 `siteKey + vodId`；不能只用源内 ID 或数组下标作为 React key。
- 同名影片新增线路只更新分组内容，不卸载已显示卡片；增量结果不重置滚动位置、图片队列或已加载封面。
- 图片优先请求实际可视项；可视批次完成或失败后，按列表顺序逐张处理后续项；滚动产生新可视项时优先新可视项。普通 `loading="lazy"` 不能单独作为这一请求顺序的验收证明。
- 封面加载和失败时不使用片名、title 或 name 生成文字占位，保留固定尺寸的空白表面；卡片下方正常片名保留。
- 封面带有 Headers、Cookie、Referer 等源格式时，由原生图片适配解析，不能直接把现有带参数字符串交给 `<img>`。先复用原生图片请求和缓存，向可信本地页面提供受控资源地址，不能把敏感请求头注入 DOM。
- 卡片右上角年份、来源角标及其背景不出现。
- 搜索显示实际推进的进度条，不显示百分比文字或循环动画；源发现未结束时不宣布完成，全部结束后隐藏进度条，列表位置不跳动。
- 长列表采用窗口化/分页渲染时保留稳定身份与可视图片调度；虚拟化不能导致返回时定位丢失。

### 6.3 详情、选集和播放器

- 按 `VideoActivity.updatePlaybackLayout()`：窄竖屏非全屏播放器固定 220dp 高，3:4 片源不撑高页面；横屏或内容宽度至少 720 时播放器占左侧可用区域，右侧详情面板宽 min(340dp, 窗口宽度的 40%)。视频沿用现有比例策略。
- 手机横屏和平板宽窗口采用旧版双栏；其余窗口单栏。横竖屏和分栏切换不重新建立播放会话。
- 详情进入后主动发现、预取各可用来源，不等到点击切换才第一次取数；沿用缓存和并发限制，不对同一来源无限重试。
- 来源可滑动，也可点击 icon 打开完整选择面板；手机来源面板一排两个，选集正文和选集面板一排四个。先保持旧版平板与手机一致的来源两列、选集四列，单一主题控制按钮尺寸和间距。
- 标题与“更多”icon 两端对齐；弹层有可达的关闭入口、合理最大高度和内部滚动，不截断最后一行。
- 来源按钮不按延迟整块着色；仅延迟数字着色：≤500ms 绿色，>500ms 且 ≤1500ms 黄色，>1500ms 红色。不增加“已就绪”等状态文字；首个来源同样参与延迟测量。此处明确 500/1500 边界以消除歧义。
- 播放器核心、字幕、音轨、弹幕、续播、画中画、背景音频和播放质量记录继续沿用。全屏控件按现有需求保留 icon 风格，控制层遮罩覆盖实际视频区域；不把高频播放进度通过 React 驱动视频布局。
- 使用原生视频区域 + React 详情内容；全屏由原生接管。播放器视图重挂载、系统返回和后台恢复必须先通过小范围验证，再删除旧详情布局。

### 6.4 最近、收藏、设置与更新

- 使用原数据库与现有身份规则，旧历史、收藏和续播位置可读取；失效资源按原策略提示或补查，不静默播放其他影片。
- 现有设置仍可访问；复杂播放器、文件选择、系统权限等入口允许保留原生页面，不要求首阶段全部改写为 HTML。
- 更新仍由原生 DownloadManager 和校验/安装逻辑执行。前端弹窗关闭后下载继续；菜单显示百分比与右侧圆环，完成后恢复图标；下载完成提示安装，延后安装沿用现有启动处理，遵守系统安装授权。
- UI 替换不修改 tvadmin 接口、线路评分规则或资源池开关；网络数据、计时、评分和播放上报仍由原生负责。

## 7. 迁移里程碑与删除旧页面的条件

| 里程碑 | 交付 | 进入下一步的条件 |
| --- | --- | --- |
| M0 环境与交互验证 | 手机/平板视觉原型、环境模型、原生播放器嵌入验证 | 确认可实现，不只提交静态截图 |
| M1 首页与搜索 | 新入口、真实数据、缓存、图片调度；点击进入旧原生详情 | 搜索和返回链路、横竖屏、Release 缓存验证通过 |
| M2 记录与设置 | 最近、收藏、我的、更新状态，保留必要原生设置 | 旧数据、删除确认、系统入口和后台任务验证通过 |
| M3 混合详情 | React 来源/选集/介绍 + 原生视频与全屏 | 各类真实线路、切源、续播、旋转与全屏验证通过 |
| M4 手机/平板完成 | 新页面成为 mobile 默认，删除已替代的死页面 | 全部第一阶段验收通过，无常用入口只能靠旧 UI 完成 |
| M5 第二阶段 | TV/盒子布局、方向键焦点、远距离视觉 | 另行计划并通过真实盒子/电视遥控器验收 |

迁移期间可按页面保留开发开关和旧入口；切换应由原生确定，不能同时激活两套页面的网络监听。M4 仅保留明确需要的原生功能页及故障恢复入口，不把两套完整页面长期并行作为“完成”。

## 8. 验证与证据边界

第一阶段必须覆盖：

| 类别 | 验收条件 |
| --- | --- |
| 手机 | 真实 ARM 手机竖屏、横屏、返回、键盘、字体放大、前后台 |
| 平板 | 至少一台真实 Android 平板，竖屏、横屏、宽屏分栏和窄分屏 |
| 资源链路 | 当前实际使用的 CMS 与插件线路，从搜索到详情、选集、解析和真实播放 |
| 存储 | 保留用户数据覆盖安装、历史/收藏/续播、冷启动缓存、失败回退 |
| 搜索 | 第一批结果到完成无整表闪烁；取消旧词无串结果；可视图片请求顺序有记录证明 |
| 播放 | 全屏、暂停、拖动、切源、切集、旋转、返回及既有附加能力 |
| 正式包 | R8 后桥接 DTO 和缓存类型正确、签名验证、最终 APK 与测试安装包一致 |
| 回归 | `leanback` 可构建，第一阶段未切到新 TV 页面；这不等于电视真机验收 |

平板未连接或某条线路不可用时，记录未完成项目，不能以模拟器、fixture 或编译通过替代对应真实设备/线路证据。首阶段不承诺任意旧 WebView 都支持；必须在目标设备上核实前端依赖和所需 WebKit 能力。可用能力不满足时保留明确的原生恢复路径。

性能采用同设备、同资源、同缓存条件对照旧 UI，记录首屏内容时间、搜索首批时间、可视封面完成时间、播放首帧和滚动卡顿。换 React 不作为更快、更省内存的证据；发现持续退化必须在该里程碑内解决或调整方案。

## 9. 第二阶段边界

电视/盒子复用业务协议、数据身份、主题基础和组件素材；专门实现 TV 布局与方向键空间导航、焦点可见、长按移动、列表跟随、弹层进入/退出与返回恢复。不能只放大手机横屏页面。

支持输入方式独立变化；盒子接鼠标不自动改成平板。对不正确上报系统特征的盒子提供手动 TV 模式。阶段一仅保证不破坏现有 `leanback`，不提前引入未使用的 TV 导航库或空页面框架。

## 10. 参考与解释

- [Android：加载本地 Web 内容](https://developer.android.com/develop/ui/views/layout/webapps/load-local-content)
- [Android：前端访问原生 API](https://developer.android.com/develop/ui/views/layout/webapps/native-api-access-jsbridge)
- [Android：按当前窗口而非物理设备决定布局](https://android-developers.googleblog.com/2023/06/detecting-if-device-is-foldable-tablet.html)
- [Android：TV 硬件与特征](https://developer.android.com/training/tv/get-started/hardware)
- [MUI：响应式布局](https://mui.com/material-ui/guides/responsive-ui/)
- [MUI：断点](https://mui.com/material-ui/customization/breakpoints/)
- [Motion：手势](https://motion.dev/docs/react-gestures)

上述资料支持技术能力和适配原则，不能替代本项目的桥接、播放器或目标设备验证。依赖的具体稳定版本、构建工具和 WebView 兼容范围在 M0 中以实际设备验证后锁定；不因为引用最新文档而直接升级当前 Android 工程。
