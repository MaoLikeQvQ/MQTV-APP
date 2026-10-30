# 晴雨影视 React UI

目前主要为 **M0 手机/平板视觉预览**，尚未替换首页等 Android 生产入口，也没有接入资源池。手机/平板更新提示已使用 React/MUI，并由原生 Android 承载；电视/盒子继续使用 `leanback` 原生更新界面。

## 开发

Node.js >= 22.12，npm。依赖采用单一 lockfile 和精确版本。

Android 构建会执行 `buildWebUiRelease`，将前端资源打入 APK。该任务优先使用 PATH 中的 Node/npm；Android Studio 未加载终端环境时，也会查找 nvm 和 macOS 常见安装目录。nvm 回退按版本从新到旧选择。需要指定版本或使用自定义安装位置时，在 `~/.gradle/gradle.properties` 中设置 `webUiNodeBin=/absolute/path/to/node/bin`（目录中须同时包含 Node 和 npm）。选定目录会加入构建进程的 PATH，供 npm 脚本使用。

```sh
npm --prefix web-ui ci
npm --prefix web-ui run dev -- --port 4176
```

打开 `http://127.0.0.1:4176/review.html`，查看 MUI 优化后的首页，以及优化后的我的、设置页；最近、收藏、搜索和详情保持旧版结构，可切换手机横竖屏、平板单/双栏和窄分屏。

直接页面入口：`/?device=phone` 或 `/?device=tablet`。`device` 是预览选择，不能用作生产设备识别。生产原生事实入口为 `DeviceEnvironment`，消息通道在 M1 实施。

## 更新提示

“我的 → 版本更新”会打开与手机/平板更新流程共用的 React/MUI 弹窗预览。Android 正式入口通过 `nativeUpdate=1` 加载同一页面；React 只接收版本、更新说明和下载进度，并发送确认/取消动作。检查更新、`DownloadManager` 下载、校验、持久化及系统安装仍由原生处理。

普通不带 Web UI 资源的手机构建仍显示原生更新弹窗。正式包通过现有资源注入脚本打入 React 页面：

```sh
bash ./gradlew -I tools/web-ui-release.init.gradle :app:assembleMobileRelease --console=plain
```

本地预览数据和下载进度是界面样例，不会执行更新；电视 `leanback` 不使用这套 React 界面。

## 检查

```sh
npm --prefix web-ui test
npm --prefix web-ui run typecheck
npm --prefix web-ui run build
npm --prefix web-ui run test:e2e
```

浏览器测试默认使用本机 Google Chrome（Playwright `channel: chrome`）。CI 先安装 Chrome，或在明确目标后调整统一配置。截图输出在 `test-results/previews/`，构建在 `dist/`，均不提交。

## 当前边界

- `src/app/PreviewApp.tsx` 是明确的预览入口；`src/preview/` 包含人工策划的数据、展示用延迟和进度，不是原生请求或统计。
- 正式首页、搜索、缓存、图片调度和播放能力仍由原 Android 代码提供。预览的图片使用本地 fixture 和浏览器 lazy loading；这不代表真实资源图片优先队列已迁移。
- `src/environment/layout.ts` 保留 phone、tablet-compact、tablet-wide、legacy-tv 环境身份；`legacyPresentation.ts` 集中映射旧版展示规则：横屏 80px 左导航，竖屏底栏；默认海报手机竖屏 3 列、横屏 5 列，平板宽裕窗口各加 1 列；详情仅横屏双栏，播放器与详情顶部对齐，左右区域按 3:2 分配，播放器以 16:9 适配左侧可用宽高；平板竖屏为上下布局、播放器 16:9，手机竖屏仍为固定 220px。平板来源和选集按容器宽度自动换列，来源基准宽 180px、选集基准宽 88px，手机维持现有列数。禁止根据浏览器 UA 或宽度猜设备类型。
- M0 Android 层级验证入口和运行方法见 [native probe](../tools/web-ui-probe/README.md)。使用 opt-in init script，不改生产入口。
- 当前浏览器语法构建目标为 Chrome 109；这是工程目标，不是已经验证的最低 Android WebView 版本。Android 7 的旧 WebView 不在本轮证据内。
- 先忠实还原当前 Android mobile 6.0.1 的样式和页面结构，以 XML、drawable、主题以及 Activity 运行时布局代码为依据；不新增品牌区、继续观看区或卡片描述。延续原生 `nightfall.xml` 的品牌与浅色：`#775C63` 主色、`#FCFCFB` 背景、`#F3F3F2` 表面、`#373534` 正文、`#6F6C6B` 次级文字、`#E8E6E4` 边线。字体使用系统中文字体，控件与海报基准圆角 4 CSS px。搜索框 36、高度 28 的首页分类、32 的搜索词按钮、72 的底栏、64 的设置行分别对应旧版默认尺寸（以 CSS px 映射 dp，未做真机逐像素对比）。
- 用户随后要求用 UI 框架优化首页，现由 `src/preview/HomePage.tsx` 使用 MUI AppBar、Toolbar、Paper、Tabs 和 Card 实现：顶部随滚动固定、搜索入口 36px、紧凑文字分类配 18×2px 短下划线，logo 22px、海报间隔 8px；首页局部 styled 样式不改变其他页面。设计见 [首页优化](../tools/react-ui-home-design.md)。
- 搜索页随后按首页风格统一：输入框 36px 高、14px 字号、白底细边框与 4px 小圆角；搜索前后顶部布局一致，历史/热搜为自然换行的描边词条，页面边距 16px。设计见[搜索优化](../tools/react-ui-search-design.md)，当前仍使用预览数据。
- 我的与设置已使用局部 MUI List/ListItemButton 优化，图标 20px、当前值右对齐。我的页采用无外框、无图标灰底的轻量列表，不显示顶部标题，三个菜单使用同一连续列表、统一对齐和分隔线，入口最小高度 60px，删除常驻更新提示。设置页与外层菜单统一使用无外框、无图标灰底的 60px 列表行，保留返回标题，按播放与显示/存储/备份与恢复分组。平板下两页内容及设置标题铺满可用内容区，左右内边距 16px；手机保留 760px 上限，说明弹层最大 480px。实现位于 `src/preview/PreferencesPages.tsx`，见[设置优化设计](../tools/react-ui-preferences-design.md)；预览操作尚未写入原生设置。
- 前端依赖版本已作为可重现的初稿锁定；待真实手机和平板 WebView 验收后确认发布基线。尚未引入 Motion 或其他 UI 框架。

设计与验收：[migration design](../tools/react-ui-migration-design.md)。进展：[migration progress](../tools/react-ui-migration-progress.md)。
