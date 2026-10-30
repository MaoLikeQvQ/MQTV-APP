# 三端 React 正式接入 Implementation Plan

> 执行方式：executing-plans，配合独立接口、前端和播放器子任务；用户已于 2026-10-28 授权按已审查方案执行。不会自动提交或发布。

**Goal:** 手机、平板、电视正式入口使用现有 React 视觉，真实业务经受来源限制的共享原生桥接执行。
**Architecture:** APK 本地 React 资源 + NativeAppActivity；NativeAppService 复用资源/搜索/Room/设置；原生播放器保留视频层，React 负责控制和页面。
**Tech Stack:** 已安装 React/TypeScript/MUI/Vite、Android Java、AndroidX WebKit、现有播放器与数据库。
**Spec:** 本次聊天确认的五步接入方案；旧 tools/react-ui-migration-design.md 的数据所有权和安全规则继续适用，旧第一阶段排除 TV 的约束由用户新要求取代。

## Global Constraints
- 保留 dirty 工作区、包名、602/6.0.2、固定签名、SDK 与数据库契约；不提交或发布。
- 不改现有三套视觉为另一套页面，不在生产使用 fixture 或假成功。
- 业务由原生持有，React 不重写解析、评分、数据库或后台下载。
- 系统安装/权限窗口和原生视频渲染保留；应用页面/控件由 React 承载。
- 不删除旧实现或 flavor，直到替代功能验证完成。

## Review Focus
- 旧响应串入新搜索，页面重建重复任务。
- 旧历史/收藏跨 cid 身份与续播。
- 不可信来源、iframe、图片请求不能调用桥接或泄漏头部。
- 返回、方向键、播放器生命周期一次消费，不因旋转重复播放。
- Release 资源/R8/旧 WebView，明确区分构建、模拟器、真机证据。

## Tasks
- [x] 1. NativeAppService：bootstrap/home/search/detail/history/favorites/settings/resources。先为实体校验/请求路由/持久化边界写失败测试，再实现，执行相关 JVM 回归。
- [x] 2. TypeScript 桥接：版本、requestId、响应/错误、超时、清理与流事件测试；三端既有页面接真实服务，预览入口隔离。
- [x] 3. NativeAppActivity：本地受控来源、主框架消息桥、图片代理、环境/外部 Intent/返回和状态恢复；增加宿主边界测试。
- [x] 4. 两 flavor 原生播放宿主接 React 控制，选集/线路/设置/遥控和返回保持真实语义。
- [x] 5. 默认构建注入 Web UI；正式入口由 React 接管；旧入口兼容转发，不自动移除 legacy 文件。
- [x] 6. 执行前端类型/行为检查、现有资源/搜索/播放回归、两flavor Debug/Release 编译、最终 APK签名与资源检查；可用模拟器执行真实桥接链路，缺失目标设备证据保持未验收。

## Ledger
- Ruling: 本轮保留两 flavor 但统一 React 入口，避免在功能迁移同时删除电视专用系统功能；后续按验证结果收敛统一 APK。
- Ruling: 不执行技能模板中的自动提交，因为用户未授权 Git 提交且工作区含既有修改。

## Final evidence (2026-10-28)

- `npm --prefix web-ui run build`: passed; `npm --prefix web-ui test`: 38 tests passed.
- `python3 tools/react-native/verify-release.py`: four signed APKs, exact React assets, ABI/ELF, zipalign, launcher, internal LiveActivity and no probe activity passed.
- Android isolated emulator `emulator-5556`: production bridge probe passed for config, detail, Room favorites, M3U live groups/channels, navigation; mobile playback probe passed actual fixture decode, pause/resume, embedded detail, full screen and native back restore; leanback probe passed React bridge and TV playback.
- `Release/apk` contains only the four current 晴雨影视 6.0.2 artifacts and `SHA256SUMS.txt`; no Git commit or push was performed.
- Real user resource availability, physical 32-bit TV box compatibility, live remote feeds, DLNA hardware and update installation remain device/deployment evidence outside this checkout.
