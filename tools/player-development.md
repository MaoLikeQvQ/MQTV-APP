# 手机播放器开发记录

本地应用仓库：`FongMi/TV`，`fongmi` 分支，初始提交
`0af3b31a1783b8fa4f0ce12e52ac9fad78ddfb1e`。

## 当前依赖边界

上游 README 明确说明 `lib-*.aar` 不随 Git 提交。应用需要定制 Media3、MPV、
FFmpeg 和 Libass 接口，直接替换成 Maven 的标准 Media3 无法保持现有功能。
原始手机 Debug 构建已复现 Media3 类缺失导致的编译失败。

官方 `FongMi/media` 的 `release-1.11.0-fongmi` 分支提交
`3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d` 与当前应用的字幕 API 不完全匹配。
用于构建调查的候选是 `chengshengru/media` 的固定提交
`1324f5974357af3a149c8cd75faa6386c1690a08`。这是第三方实现，不能当成官方配套库。

候选源码存在已发现的字幕问题，因此当前准备脚本仅供实验验证：

- `SecondaryTextTrackSelector.Factory` 只返回原始 selector，未实现第二文本 renderer
  的轨道映射。TV 将 `SecondaryTextOutput` 接到第二个 renderer，Libass 的 sample
  observer 也挂在该输出；默认映射可能使这条链路无法收到样本。
- `LibassFontFile` 读取 OpenType name record 的 string offset 时使用四字节读取，
  该字段应为两字节，可能造成外部字体识别失败。
- MPV、FFmpeg、MPEG-H、Libass 中有预编译原生库；源码归档和文件哈希能固定输入，
  不能证明这些原生库均能从该仓库完整重建。

完整归档包含 Libass JNI 的 C++ 源码、依赖锁定和重建脚本。
来源记录声明 ARM64 字幕库经参考二进制的 JNI 符号改写而来、ARM32 库从源构建；
本次没有独立重建它们，也未将这些声明当成可复现构建结论。

基础播放、双字幕、ASS 特效、软解和用户实际资源需要分开验收。
接口能编译、AAR 包含 `.so`、APK 能安装都不能替代真实播放验证。

`PlaybackActivity` 已将未提供的 `DanmakuPlayerViewController` 调用改接到候选库
`PlayerView` 内置的实际弹幕控制器，保留数据源、设置、发送、播放同步和生命周期释放。
此适配与候选库绑定；换回官方配套 AAR 时应重新核对对应接口。
本地 AAR 不携带 Maven 传递依赖，应用已显式补充播放器 effect/HLS 所需的
`concurrent-futures:1.2.0` 与 `kotlinx-coroutines-guava:1.9.0`。

## 构建实验依赖

需要 Python 3.12+、JDK 21。应用使用 Gradle 9.7.1，候选播放器源码使用 Gradle
9.1.0，分别使用各自版本，不修改全局 Java/Gradle 设置。
Android SDK 需有 API 36（播放器）、API 37（应用）、NDK 29.0.14206865、
CMake 3.21+。配置所有 Media3 模块时，AGP 也可能安装默认 NDK 28.2.13676358。

在仓库根目录运行：

```bash
export JAVA_HOME="/path/to/jdk-21"
python3 tools/prepare-player.py \
  --sdk "/path/to/Android/sdk" \
  --gradle "/path/to/gradle-9.1.0/bin/gradle"
```

也可通过 `--archive /path/to/source.tar.gz` 复用已下载的固定源码归档。
脚本验证归档 SHA256，将源码放到忽略的 `.player-build/`，逐模块构建 22 个 AAR，
验证必要的双 ARM ABI 原生库，再复制到 `vendor/player/`。
不会执行上游仅适用于 Windows 的 `assembleLibs` / `move.bat`。
`vendor/player/player-build-manifest.json` 记录来源、提交、每个 AAR 的哈希和原生库清单。

需要代理时，通过命令参数显式传入，不修改全局 Git/Gradle 配置：

```bash
python3 tools/prepare-player.py \
  --sdk "/path/to/Android/sdk" \
  --gradle "/path/to/gradle-9.1.0/bin/gradle" \
  --gradle-arg=-Dhttp.proxyHost=127.0.0.1 \
  --gradle-arg=-Dhttp.proxyPort=7890 \
  --gradle-arg=-Dhttps.proxyHost=127.0.0.1 \
  --gradle-arg=-Dhttps.proxyPort=7890
```

## 应用构建与验收

当前上游构建脚本在配置阶段读取 release 签名字段，即使任务是 Debug。
本地忽略的 `local.properties` 已设置 SDK 路径，并使用无对应密钥文件的占位签名值
满足配置阶段要求。Debug 仍使用 Android 的 Debug 签名。Release 必须提供自己的真实
签名配置，占位值不能用于发布。

```bash
./gradlew :app:assembleMobileDebug --console=plain
```

运行验收顺序：本地 MP4 → HLS → 带请求头媒体 → 切集/拖动/恢复进度 →
MPV/FFmpeg 切换 → 字幕/双字幕 → 实际配置的搜索、详情、选集与播放。
ARM 真机上的原生库加载、解码、音画输出仍需单独验证。
尚未验证任何影视仓配置在本应用中的完全兼容性。
后续针对用户配置的 drpy 宿主兼容实现与验证方式，见 [drpy-compatibility.md](drpy-compatibility.md)。

## 本次实际验证结果

- 准备脚本完整执行成功：22 个 AAR，包含 FFmpeg JNI 的 ARM64/ARM32 编译；
  必需原生库、AAR CRC 和来源归档 SHA256 检查通过。
- 错误哈希的源码归档会在构建和安装依赖前被拒绝。
- `:app:assembleMobileDebug` 成功，生成 ARM64 与 ARM32 两个 Debug APK。
  ARM64 APK 签名验证通过，签名为 Android Debug。
- ARM64 / API 36 临时模拟器安装、启动成功；ExoPlayer 的 MP4 样例显示画面。
- HLS CMAF 样例显示测试画面，状态由缓冲转为播放，进度从 847ms 增长到 2890ms。
  测试素材来自固定 Media3 源码的 `libraries/test_data`，没有接入用户配置。
- MPV 的 `libmpv.so`、`libplayer.so` 成功加载，日志到达 MediaCodec 启动和
  `Starting playback`。支持 HTTP Range 的独立测试 URL 仍停留在缓冲画面，随后
  `/media` 状态查询超时；日志同时出现 EGL 错误。不能据此判定是模拟器图形环境
  还是播放器实现问题，MPV 播放尚未通过验收。
- 未验证真机、ARM32 运行、实际资源配置、强制 FFmpeg 软解、可听音频、ASS 和双字幕。

本次临时模拟器以只读模式运行，结束后已关闭；测试 HTTP 服务和 adb 转发已清理。
默认播放引擎仍为 ExoPlayer。当前依赖继续标记为实验版本。

## Android / ARM64 compatibility acceptance

See [android-compatibility.md](android-compatibility.md) for API 37.2 / ARM64 / 16 KB runtime results, native audit commands and unresolved vendor-library blockers. The current APK is not fully accepted for native 16 KB compatibility.
