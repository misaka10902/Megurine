<div align="center">

<img src="assets/icon.png" alt="寻音图标" width="96">  

# [寻音](https://github.com/misaka10902/HyperMusic)

<picture>
  <source srcset="assets/Hyperify-Project-Logo-White.webp" media="(prefers-color-scheme: dark)">
  <img src="assets/Hyperify-Project-Logo.webp" alt="Hyperify Project" width="150">
</picture>

![Android](https://img.shields.io/badge/Android-13%2B-3DDC84?labelColor=555&logo=android) ![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-blue) ![Miuix](https://img.shields.io/badge/Miuix-0.9.5--rc02-blue?labelColor=555) ![Media3](https://img.shields.io/badge/Media3-1.11.0-4F6BED?style=flat) ![OkHttp](https://img.shields.io/badge/OkHttp-3.14.9-brightgreen?labelColor=555)

如果您有幸看到了本项目，**希望您可以点一下⭐Star**，这是开发者更新的最大动力！

</div>

---

## 项目简介

寻音是一款基于 Jetpack Compose、Compose Miuix 和 AndroidX Media3 构建的 Android 多源在线音乐播放器，以 OkHttp3 作为网络连接框架，支持在线音源、WebDAV 云端歌曲和本地歌曲的播放，界面设计和交互全面契合小米澎湃OS，为小米用户带来更一致的听歌体验。

**不知道这是不是您想象中的“小米音乐”呢？**

## ⚠⚠声明⚠⚠

- 为保证本项目的存续，**本项目谢绝任何形式的公开宣传**，开发者也不会在公共社交平台做任何宣传。请不要在微博、酷安、小红书等公众平台引流、推荐本项目（允许在QQ、微信、电报等IM平台小范围传播），如开发者在境内平台发现有传播本项目者，将立即停止更新并删除本仓库。
- 本项目严禁任何商业用途，如您在闲鱼等平台发现有商家兜售本项目，请立即向平台举报；付费使用该项目之副本产生的版权风险由使用者自行承担。
- 本项目唯一发布渠道为 GitHub，目前无任何社交账号、群组等联系方式，请谨防上当受骗！
- 本项目不存储任何音频资源，接口均来自互联网公开资料，仅供技术交流，请下载后24小时内删除。

## 软件界面预览

### 主要页面

<table>  
  <tr>  
    <td><img src="./assets/1.png" width="200" alt="01"></td>  
    <td><img src="./assets/2.png" width="200" alt="02"></td>  
    <td><img src="./assets/3.png" width="200" alt="03"></td>  
    <td><img src="./assets/4.png" width="200" alt="04"></td>  
  </tr>  
  <tr>  
    <td><img src="./assets/5.png" width="200" alt="05"></td>  
    <td><img src="./assets/6.png" width="200" alt="06"></td>  
    <td><img src="./assets/7.png" width="200" alt="07"></td>  
    <td><img src="./assets/8.png" width="200" alt="08"></td>  
  </tr>  
  <tr>  
    <td><img src="./assets/9.png" width="200" alt="09"></td>  
    <td><img src="./assets/10.png" width="200" alt="10"></td>  
    <td><img src="./assets/11.png" width="200" alt="11"></td>  
    <td><img src="./assets/12.png" width="200" alt="12"></td>  
  </tr>  
  <tr>  
    <td><img src="./assets/13.png" width="200" alt="13"></td>  
    <td><img src="./assets/14.png" width="200" alt="14"></td>  
    <td><img src="./assets/15.png" width="200" alt="15"></td>  
    <td><img src="./assets/16.png" width="200" alt="16"></td>  
  </tr>  
</table>

### 播放页与歌词

<table>  
  <tr>  
    <td><img src="./assets/17.png" width="200" alt="01"></td>  
    <td><img src="./assets/18.png" width="200" alt="02"></td>  
    <td><img src="./assets/19.png" width="200" alt="03"></td>  
    <td><img src="./assets/20.png" width="200" alt="04"></td>  
  </tr>  
  <tr>  
    <td><img src="./assets/21.png" width="200" alt="05"></td>  
    <td><img src="./assets/22.png" width="200" alt="06"></td>  
    <td><img src="./assets/23.png" width="200" alt="07"></td>  
    <td><img src="./assets/24.png" width="200" alt="08"></td>  
  </tr>  
</table>

<table>  
  <tr>  
    <td><img src="./assets/25.jpg" width="400" alt="09"></td>  
    <td><img src="./assets/26.jpg" width="400" alt="10"></td>  
  </tr>  
</table>

### 大屏界面

<table>  
  <tr>  
    <td><img src="./assets/27.png" width="400" alt="01"></td>  
    <td><img src="./assets/28.png" width="400" alt="02"></td> 
  </tr> 
  <tr>  
    <td><img src="./assets/29.png" width="400" alt="03"></td>  
    <td><img src="./assets/30.png" width="400" alt="04"></td>  
  </tr>   
</table>

## 特性

### 基础功能
- 基于 Compose Miuix，严格遵循 Miuix 规范打造整体界面与控件，实现和小米澎湃OS几乎一致的视觉和操控体验
- 极致轻巧，在占用极小的基础上实现较为齐全的功能
- 基于 GD Studio API，实现歌曲在线播放与下载功能，支持网易云、JOOX、B站三款音源
- 接入网易云官方API，实现精确搜索和高质量专辑图片的获取，并支持在下载时写入元数据
- 首页推荐算法，可根据历史播放推荐歌曲
- 显示网易云评论区
- 自动去除获取歌词中的空行
- 云端歌曲播放功能，支持连接 WebDAV 服务器播放云端储存的歌曲
- 处处可见、称心如意、简单而不失优雅的细节动效
- 多样化的自定义功能，支持更换4款主题色，支持对播放界面进行个性化定制
- 深度适配多款屏幕布局的播放界面
- 支持历史记录查询、本地歌曲播放、在线歌单导入、歌曲收藏等功能

### 电台模式
- 接入 [LISTEN.moe](https://listen.moe/)，实时在线收听ACG/JPOP/KPOP等日韩流行歌曲
- 可获取网易云同名歌曲，切换到在线音源播放

### 特色功能
- 接入小米超级岛拖拽分享API，拖拽即可分享在线歌曲
- 流光进度条，和小米澎湃OS几乎一致的进度条视觉效果*
- 沉浸模式，长按播放键隐藏控件，视觉更沉浸
- 深度适配横屏布局及平板等大屏设备

*流光进度条在浅色流光背景下不可用。

**部分设置项在特定场景下不生效，是基于 UI/UX 的考量，在此致歉。

### 外部应用接入
- 支持跳转到 [Melox](https://github.com/Inefy-03/Melox)、[Halycon](https://github.com/Kifranei/Halcyon/)、[椒盐音乐](https://saltplayer.com/)播放本地歌曲
- 支持跳转到 [Lyrico](https://github.com/Replica0110/Lyrico)、音乐标签、[椒盐音频分析](https://github.com/Moriafly/SaltAudioAnalyzerSource)、[音签 MusicTagger](https://github.com/Kastorice/MusicTagger)修改本地歌曲的元数据
- 支持跳转到 [Flowmix](https://docs.flowmix.ykload.com/) 调节均衡器

**如果您想让开发者在应用内接入您的音乐类应用，欢迎提 issue 或 PR**

## TODO

- **音乐锁屏功能**<br>待小米官方推送该功能后适配。

## NOT TODO

- **Monet 取色、Monochrome 图标、预测返回**等原生特性，以及**液态玻璃效果**<br>由于加入以上这些效果会破坏应用UI/UX体验上与小米澎湃OS的一致性、在一定程度上影响较低端手机的性能，故决定不做，在此表示抱歉。本仓库亦**不接受**相关 request，如有需求，请自行 fork 该仓库。
- **账号登录功能**<br>开发者无此方面需求，并且由于本项目几乎所有代码均由AI撰写，本人无法完全保证隐私保护的可靠性，因此决定不做账号登录功能。
- **适配 LX Music 音源**<br>接入 LX Music 音源会引来大量冗余，并且，[洛雪音乐](https://github.com/lyswhut/lx-music-mobile)开发者有言道：“为了提高使用门槛，本软件内的默认设置、UI 操作不以新手友好为目标”。如果本项目适配 LX Music 音源功能，就是在和开发者的意志背道而驰，因此不考虑接入 LX Music 自定义音源。

## 运行要求

- 基于 `miuix-glass` 的运行要求以及安卓生态现状，本应用支持 Android 13（API 33）或更高版本的设备运行，在此向较低版本设备用户致歉
- 首次运行需授予通知和“音乐和音频”读取权限
- 本应用不保证在非小米澎湃OS设备上的运行效果，但理论上在其他安卓系统上的体验也较为完善（曾进行定向测试，效果较好）
- 当前 APK 仅提供 `arm64-v8a`

## 与澎湃OS的深度融合

本项目可通过修改部分文件的手段“替代”小米音乐，替换成功后，你将获得一些基于白名单的特性适配：

- 支持流转到平板、电脑等设备，在电脑端可使用大屏布局（这也是开发者在电脑上调试该项目所依靠的原理）
- 小米超级岛支持下拉展开小窗/上滑小窗恢复岛形态
- 超级小爱输入法适配圆角界面
- 后台优化策略
- Xiaomi Pro 系列（17之后）在背屏可控制歌曲播放
- Xiaomi Flip 设备可在外屏使用本应用

但同时，由于一些限制与不完善之处，应用的刷新率将被锁定（可通过修改系统设置恢复），小爱播放音乐、视频工具箱 - 听歌识曲等功能也无法实现，正在探索中。

由于安全问题，本项目不公开修改方法，**感兴趣的可以询问大模型**。

## 自行构建

```bash
# Release
./gradlew :app:assembleRelease

# Debug
./gradlew :app:assembleDebug
```

产物路径：

```
app/build/outputs/apk/release/app-release.apk
```

## 下载与安装

[GitHub Releases](https://github.com/misaka10902/HyperMusic/releases)

## 致谢

- [GD Studio](https://music.gdstudio.org/) - 音源服务提供（欢迎前往B站关注 [GD Studio](https://space.bilibili.com/13715770)）
- [LISTEN.moe](https://listen.moe/) - 电台模式服务提供
- [Melox](https://github.com/Inefy-03/Melox) - UX细节方案提供
- [Halycon](https://github.com/Kifranei/Halcyon/) - 流光进度条适配方案提供
- [Otter Music](https://github.com/DJChanahCJD/otter-music) - 提供API接入思路
- [Nexio Scheduler](https://github.com/HaoZai000/NexioSchedule) - 项目构建早期参考

本项目由 WorkBuddy 协助开发，代码多有错漏之处，敬请见谅。

## 关于 Hyperify Project
Hyperify Project 致力于为小米澎湃OS内不符合设计规范的部分第一方系统应用开发“替代品”，依托 Miuix 构建并适配与小米澎湃OS设计一致的界面与交互，让小米澎湃OS的界面更加统一；同时，积极适配小米澎湃OS开放的系统能力，让小米用户获得更便捷的体验。

有关 Hyperify Project 的更多信息，请静待后续更新。

作为 Hyperify Project 的首个项目，本项目将投入更多精力维护，欢迎通过 [Issues](https://github.com/misaka10902/HyperMusic/issues) 反馈问题或提交 [Pull Request](https://github.com/misaka10902/HyperMusic/pulls)。
