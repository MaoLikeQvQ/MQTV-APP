<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="MQTV" width="88" /></p>
<h1 align="center">MQTV</h1>
<p align="center">适用于 Android 手机、平板和电视的开源播放器，支持直播、点播和本地播放</p>

<p align="center">
  <a href="https://github.com/MaoLikeQvQ/MQTV">Web 版</a>（<a href="https://github.com/MaoLikeQvQ/MQTV#快速部署">快速部署</a>） ·
  <a href="https://github.com/MaoLikeQvQ/MQTV-Desktop">PC 桌面版</a>（<a href="https://github.com/MaoLikeQvQ/MQTV-Desktop/releases/latest">Windows / macOS 下载</a>） ·
  <strong>Android 版</strong>
</p>

<p align="center">
  <a href="#下载安装">下载安装</a> ·
  <a href="#项目亮点">项目亮点</a> ·
  <a href="#应用截图">应用截图</a> ·
  <a href="DEVELOPMENT.md">开发文档</a> ·
  <a href="https://github.com/MaoLikeQvQ/MQTV-APP/issues">问题反馈</a>
</p>

## 下载安装

适用于 Android 7.0 及以上的 ARM 设备。每个安装包均包含 32 位和 64 位组件。

| 设备 | 国内加速（第三方） | GitHub 直连 |
| --- | --- | --- |
| 手机 | [下载手机版](https://gh-proxy.com/https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-Phone-7.0.0.apk) | [MQTV-Phone-7.0.0.apk](https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-Phone-7.0.0.apk) |
| 平板 | [下载平板版](https://gh-proxy.com/https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-Tablet-7.0.0.apk) | [MQTV-Tablet-7.0.0.apk](https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-Tablet-7.0.0.apk) |
| 电视、盒子、投影仪 | [下载电视版](https://gh-proxy.com/https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-TV-7.0.0.apk) | [MQTV-TV-7.0.0.apk](https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/MQTV-TV-7.0.0.apk) |

手机和平板共用同一个自适应安装包，任选其一即可。

[全部发行版](https://github.com/MaoLikeQvQ/MQTV-APP/releases) · [SHA-256 校验值](https://github.com/MaoLikeQvQ/MQTV-APP/releases/download/v7.0.0/SHA256SUMS.txt)

## 项目亮点

- **同名影片聚合**　多个站点搜到的同名影片共用一张海报，在详情页就能切换来源和播放线路。
- **边看边选集**　手机可在详情页直接播放，平板横屏时视频与剧集并排显示。电视上关闭选集面板后，遥控器焦点回到播放器。
- **解码失败自动重试**　点播遇到解码错误时，播放器会尝试其他可用的解码方式或播放内核，尽量从原进度继续播放。
- **网盘按集转存**　播放夸克或 UC 网盘分享的剧集时，只转存选中的视频，再次播放时优先复用已转存的文件。

## 快速开始

- **使用订阅**　首次打开应用，在首页选择「添加订阅」，粘贴完整的 TVBox 或兼容的 tvadmin 订阅地址，选择「保存并使用」。
- **播放本地文件**　在系统文件管理器中选择音视频文件，用 MQTV 打开即可，无需订阅。

## 应用截图

以下为三端首页，点击图片可查看高清原图。

<table>
  <tr><th width="15%">手机</th><th width="40%">平板</th><th width="45%">电视与盒子</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-home.png"><img src="docs/screenshots/phone-home.png" width="100%" alt="手机 · 首页" /></a></td>
    <td><a href="docs/screenshots/tablet-home.png"><img src="docs/screenshots/tablet-home.png" width="100%" alt="平板 · 首页" /></a></td>
    <td><a href="docs/screenshots/tv-home.png"><img src="docs/screenshots/tv-home.png" width="100%" alt="电视与盒子 · 首页" /></a></td>
  </tr>
</table>

<details>
<summary>展开查看《租借女友》从搜索到播放的三端截图</summary>

<table>
  <tr><th width="15%">手机</th><th width="40%">平板</th><th width="45%">电视与盒子</th></tr>
  <tr><th colspan="3">搜索联想</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-search.png"><img src="docs/screenshots/phone-search.png" width="100%" alt="手机 · 搜索联想" /></a></td>
    <td><a href="docs/screenshots/tablet-search.png"><img src="docs/screenshots/tablet-search.png" width="100%" alt="平板 · 搜索联想" /></a></td>
    <td><a href="docs/screenshots/tv-search.png"><img src="docs/screenshots/tv-search.png" width="100%" alt="电视与盒子 · 搜索联想" /></a></td>
  </tr>
  <tr><th colspan="3">搜索结果</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-results.png"><img src="docs/screenshots/phone-results.png" width="100%" alt="手机 · 搜索结果" /></a></td>
    <td><a href="docs/screenshots/tablet-results.png"><img src="docs/screenshots/tablet-results.png" width="100%" alt="平板 · 搜索结果" /></a></td>
    <td><a href="docs/screenshots/tv-results.png"><img src="docs/screenshots/tv-results.png" width="100%" alt="电视与盒子 · 搜索结果" /></a></td>
  </tr>
  <tr><th colspan="3">影片详情</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-detail.png"><img src="docs/screenshots/phone-detail.png" width="100%" alt="手机 · 影片详情" /></a></td>
    <td><a href="docs/screenshots/tablet-detail.png"><img src="docs/screenshots/tablet-detail.png" width="100%" alt="平板 · 影片详情" /></a></td>
    <td><a href="docs/screenshots/tv-detail.png"><img src="docs/screenshots/tv-detail.png" width="100%" alt="电视与盒子 · 影片详情" /></a></td>
  </tr>
</table>

<table>
  <tr><th width="33%">手机横屏播放</th><th width="34%">平板全屏播放</th><th width="33%">电视全屏播放</th></tr>
  <tr>
    <td><a href="docs/screenshots/phone-playback.png"><img src="docs/screenshots/phone-playback.png" width="100%" alt="手机 · 全屏播放" /></a></td>
    <td><a href="docs/screenshots/tablet-playback.png"><img src="docs/screenshots/tablet-playback.png" width="100%" alt="平板 · 全屏播放" /></a></td>
    <td><a href="docs/screenshots/tv-playback.png"><img src="docs/screenshots/tv-playback.png" width="100%" alt="电视与盒子 · 全屏播放" /></a></td>
  </tr>
</table>

</details>

## 免责声明

- MQTV 仅提供播放工具，不内置影视资源，不提供订阅地址，也不托管第三方内容。截图仅用于展示应用界面。
- 请仅使用已获授权的内容，并遵守所在地法律法规及相关服务条款。第三方内容的可用性和准确性由对应服务提供方决定。
- 订阅中的外部插件默认启用，请只添加可信来源。提交问题或分享截图前，请隐藏订阅链接、授权码和账号凭据。

## 致谢与许可

MQTV 基于 [FongMi/TV](https://github.com/FongMi/TV) 的 [fongmi 分支](https://github.com/FongMi/TV/commit/0af3b31a1783b8fa4f0ce12e52ac9fad78ddfb1e) 二次开发。感谢原作者及 CatVodTVJarLoader、[CatVodSpider](https://github.com/FongMi/CatVodSpider) 和 [media](https://github.com/chengshengru/media) 的贡献者。

本项目采用 [GPLv3](LICENSE.md)，第三方组件遵循各自的许可证。
