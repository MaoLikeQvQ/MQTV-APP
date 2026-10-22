# drpy JS 资源兼容

## 修复范围

测试入口为 `https://www.yingm.cc/dm/dm.json`，不修改远程配置、规则或站点域名。
该配置的默认 JAR 没有 `com.github.catvod.js.Function`，而其 drpy 引擎在模块加载时
直接引用 `pdfh/pdfa/pd`，原先因此出现 `pdfh is not defined`。

QuickJS 现在先尝试原有 JAR 的宿主函数，再用 `DrpyHost` 补齐缺少的
`pdfh/pdfa/pd/pdfl`，保留 JAR 已有实现。DOM 解析由 `DrpyParser` 和 Jsoup 1.22.2
完成，支持 Hiker `&&`、默认首项、负索引、`--` 排除、Text/Html/属性提取、
候选属性、style URL 和相对地址。每个 Spider 只缓存最近的文档/列表输入，
批量分集直接从节点提取，避免长剧集在 QuickJS 中重复解析整页。

源模块直接引用但没有提供 `CryptoJS` 时，使用项目现有的 `crypto-js.js`。
可选 JAR 宿主缺失与初始化失败会记录日志；失败初始化会释放 Spider 资源。

这覆盖本次实际遇到的宿主缺失，不代表所有 TVBox、影视仓私有扩展、Python
运行时或失效站点均已兼容。

## 验证命令

```sh
sh ./gradlew :quickjs:testDebugUnitTest :app:assembleMobileDebug --console=plain
```

需要项目现有 JDK 21、Android SDK 和播放器依赖准备环境，见
[player-development.md](player-development.md)。本地曾遇到 Maven/Google 的 Java TLS
握手失败，测试所需的 4 个缺失 JAR 从原始 HTTPS 仓库下载到临时目录后，通过
临时 Gradle init script 提供给测试任务；没有修改仓库的远程镜像配置。

`DrpyParserTest` 包括选择器、HTML/文本、排除后的缓存完整性、URL、空输入、
批量分集和 5 条线路各 1194 集的完整性回归。Android 运行验证单独记录在本次
输出目录的测试报告中；单元测试不能替代实际源和真机播放验收。

参考协议实现：
- https://github.com/FongMi/CatVodSpider/blob/main/app/src/main/java/com/github/catvod/js/Function.java
- https://github.com/FongMi/CatVodSpider/blob/main/app/src/main/java/com/github/catvod/js/utils/Parser.java
