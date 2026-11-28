# 在线音源接入梳理与优化建议（网易云 / B 站）

> 代码基线：`bebdafd`（v1.2.0）。行号均为当前 HEAD 实测，改动后请以符号名搜索。
> 范围：网易云、B 站两条在线音源的**请求链路、缓存、纠错与数据映射**；WebDAV / 本地 / LISTEN.moe 仅在需要说明边界时提及。

---

## 0. 一句话结论

当前实现是**「双通道 + 双实现」**：网易云同时存在**官方直连**（`MusicApi`，负责搜索/歌词/评论）与**第三方代理**（`GdApi` → `music-api.gdstudio.xyz`，负责音频流与部分兜底），B 站则是**自有接口 + 借用网易云歌词**。能用、且已经做了不少工程化处理（weapi 加密、选流、直链缓存、分片缓存、缓冲看门狗），但存在三类结构性问题：

1. **同一件事有两套实现、三种拼装 `Song` 的代码**，字段含义漂移（`cover` / `picId` 语义不一致），已经造成 1 个可见缺陷（B 站歌曲在系统媒体通知/锁屏没有封面）。
2. **关键路径没有预取**：每次起播都要先做一次代理解析（失败还会重试），首播延迟被放大；而 URL 缓存 TTL 对 B 站明显过长（12h > 实际 2h 过期）。
3. **错误语义被压平成 `null` / `emptyList`**，UI 无法区分"失败"与"没有结果"，于是出现"网易空页就停止加载 B 站"这类隐性截断。

下面按链路拆解，再给分优先级的问题清单与三期改造方案。

---

## 1. 全景：分层与链路

### 1.1 分层

| 层 | 对象 | 职责 | 备注 |
|---|---|---|---|
| UI | `HyperSearchScreen` / `ArtistScreen` / `DetailScreens` / `ExploreScreen` | 触发搜索、分页、收藏、播放 | 直接调 `GdApi`，不感知通道差异 |
| 聚合层 | `GdApi`（`GdApi.kt`） | 对外唯一门面：搜索/专辑/艺术家/歌词/封面/评论/分享 | 内部决定走直连还是代理 |
| 源实现 | `MusicApi`（网易云直连）、`BiliApi`（B 站） | 端点调用 + JSON 解析 → `Song` | `MusicApi` 同时被 `GdApi`、`BiliApi`、`ListenMoe`、`PlaylistImporter` 复用 |
| 排序 | `SearchRank` | 名称归一化打分、双源合并去重、衍生版本降权 | 纯函数 |
| 传输 | `HttpClient`（`HttpURLConnection`） | GET/POST/bytes/download/finalUrl | 另有 `okhttp 3.14.9` 仅供 WebDAV |
| 缓存 | `MediaCache`（SimpleCache 1GB）、`CoverLoader`（内存 24MB + 磁盘 128MB）、`ArtworkProvider`（磁盘 120MB）、`StreamUrlCache`（内存 20min + prefs 12h）、各对象私有 Map | 降低重复请求 | 见 §4.2 缓存矩阵 |

### 1.2 播放链路（当前实际路径）

```mermaid
flowchart LR
    A[PlaybackController.playSongs] --> B[Song.toMediaItem]
    B -->|uri = api.php?types=url&source&id&br| C[ExoPlayer ProgressiveMediaSource]
    C --> D[MediaCache.LocalAwareDataSource]
    D --> E[CacheDataSource<br/>key = 代理 URI]
    E --> F[GdStreamDataSource.open]
    F -->|命中 StreamUrlCache| G[真实直链 URL]
    F -->|未命中| H[GdApi.nativeResolveUrl<br/>8s x 2 次]
    H --> G
    G --> I{source == bilibili?}
    I -->|是| J[带 Referer/Cookie 的 HttpDataSource]
    I -->|否| K[通用 HttpDataSource]
```

要点：媒体项里存的**不是真实直链**，而是代理查询 URL（`GdApi.streamEndpoint`）；真实地址在 `GdStreamDataSource.open()` 时解析，且失败会"作废缓存 → 再解析一次"（`MediaCache.kt:138-175`）。好处是缓存键稳定、URL 过期可自愈；代价是**每次冷启播都要一次解析往返**。

### 1.3 搜索链路（一次输入 5 个并发请求）

`HyperSearchScreen.kt:122-160` `runThreeWaySearch`：

| 并发任务 | 调用 | 实际来源 |
|---|---|---|
| 歌曲 | `GdApi.search` → `MusicApi.search`，空则 `nativeSearch` | 网易云直连（兜底代理） |
| 歌曲（B 站） | `GdApi.searchBilibili` → `BiliApi.search` | B 站 |
| 艺术家 | `GdApi.searchArtists` | 网易云 |
| 专辑 | `GdApi.searchAlbums` | 网易云 |
| 歌单 | `MusicApi.searchPlaylists` | 网易云 |

最后 `SearchRank.merge(网易, B 站, 关键词)` 用「归一化标题 + 首位艺术家」去重并对 B 站施加偏置（`SearchRank.kt:28-49`）。

### 1.4 歌词 / 封面 / 评论链路

| 能力 | 入口 | 实际请求 |
|---|---|---|
| 歌词（网易） | `GdApi.fullLyric` | 直连 `/weapi/song/lyric`，失败 → 代理 `types=lyric`；内存缓存 64 条（`GdApi.kt:131-156`） |
| 歌词（B 站） | `GdApi.fullLyric` → `BiliApi.lyric` | 用视频标题反查网易云（最多 4 条 query × 8 条结果），命中后取网易云歌词（`BiliApi.kt:166-221`） |
| 封面（UI） | `GdApi.coverUrl` / `sizedCover` → `CoverLoader` | 有 `cover` 直接下；否则代理 `types=pic` 解析后下载 |
| 封面（系统媒体通知） | `ArtworkProvider.artworkUri` | ContentProvider，自己再下一份，独立目录 |
| 评论 | `GdApi.comments` | 仅网易云 `/weapi/comment/...`；B 站歌曲不提供入口（`TrackMoreSheet.kt:361-371`） |

---

## 2. 网易云：三条通道与端点

### 2.1 端点清单

| 能力 | 端点 | 方法 | 加密/鉴权 | 位置 |
|---|---|---|---|---|
| 歌曲搜索 | `/api/search/pc`（`type=1`） | POST 明文表单 | 无需 weapi，仅伪装头 + 游客 Cookie | `MusicApi.kt:82-91` |
| 歌手搜索 | `/api/search/pc`（`type=100`） | 同上 | 同上 | `MusicApi.kt:93-101` |
| 专辑搜索 | `/api/search/pc`（`type=10`） | 同上 | 同上 | `MusicApi.kt:123-131` |
| 歌单搜索 | `/api/search/pc`（`type=1000`） | 同上 | 同上 | `MusicApi.kt:425-456` |
| 歌手详情/热歌 | `/api/artist/{id}` | GET | 游客 Cookie | `MusicApi.kt:350-362` |
| 歌手头像 | `/api/search/get/web`（`type=100`） | GET | 游客 Cookie | `MusicApi.kt:672-720` |
| 歌单详情/曲目 | `/api/v6/playlist/detail` | GET | 游客 Cookie | `MusicApi.kt:472-497` |
| 专辑详情 | `/weapi/v1/album/{id}` | POST weapi | AES-CBC + RSA | `MusicApi.kt:298-336` |
| 歌词 | `/weapi/song/lyric` | POST weapi | 同上 | `MusicApi.kt:550-576` |
| 评论 | `/weapi/comment/resource/comments/get` | POST weapi | 同上 | `MusicApi.kt:578-625` |
| 音频流 | 代理 `?types=url&source=netease&id&br` | GET | 无 | `GdApi.kt:74-75`、`MediaCache.kt` |
| 图片 | 代理 `?types=pic&source&id&size` | GET | 无 | `GdApi.kt:158-164` |

### 2.2 weapi 加密实现（完整、可复用）

`MusicApi.kt:22-65`：`AES-CBC/PKCS5` 双次加密（先固定 nonce，再随机 16 位密钥）+ `RSA`（`modPow`，无填充）加密密钥 → `params=...&encSecKey=...`。这是网易云网页端的标准算法，实现正确（`rsaEncrypt` 里 `secKey.reversed()` 与 256 位补零都对）。

### 2.3 风控伪装

`MusicApi.kt:32-41, 67-80`：每次请求随机 `X-Real-IP` / `X-Forwarded-For`，随机 `_ntes_nuid` / `_ntes_nnid3` 的游客 Cookie，固定桌面 UA 与 `Referer: https://music.163.com/`。

**这里有两处可改进**：随机 IP 头对 CDN 无实际意义，反而可能被判定为异常来源；每请求换一次 `_ntes_nuid`（设备指纹）会让风控把同一台设备当成不同客户端，长期看更易触发验证码。建议改成**持久化一份设备指纹**（首次生成后落盘复用），取消 IP 伪装。

### 2.4 事实：音频**不**走直连

虽然 `MusicApi` 具备完整的 weapi 能力，但**播放与下载都固定走第三方代理**：`PlaybackController.kt:778`、`Downloader.kt:22`。也就是说代理一旦故障，即使网易云直连可用，播放也会整体失效（搜索还能用）。这是当前最大的单点。

---

## 3. B 站：端点、选流与歌词借用

### 3.1 端点清单

| 能力 | 端点 | 关键参数 | 位置 |
|---|---|---|---|
| 视频搜索 | `/x/web-interface/search/type` | `search_type=video&page&page_size`，`__refresh__=true&platform=pc` | `BiliApi.kt:80-120` |
| 取 cid | `/x/web-interface/view` | `bvid` | `BiliApi.kt:125-130` |
| 取音频流 | `/x/player/playurl` | `fnval=16&fnver=0&fourk=1`，遍历 `dash.audio` 取 `bandwidth` 最大 | `BiliApi.kt:131-156` |
| 歌词 | 复用网易云搜索 + `/weapi/song/lyric` | 标题清洗后最多 4 条 query | `BiliApi.kt:166-221` |

请求头固定：`UA=桌面 Chrome`、`Referer=https://www.bilibili.com/`、`Cookie=buvid3=0`（`BiliApi.kt:15-26`）。

### 3.2 选流逻辑

优先 `dash.audio` 里 `bandwidth` 最大的 `baseUrl`，没有 dash 才退回 `durl[0].url`。**只取 `baseUrl`，忽略 `backupUrl[]`**；且**不感知用户音质设置**——`toMediaItem` 对 B 站写死 `br=999`（`PlaybackController.kt:778`），`resolveAudioUrl` 也不接收期望音质。

未登录态下 dash 通常只返回 64K/132K 两档，实际上限受限；这一点代码没有提示，用户看到的"无损"预期会落空。

### 3.3 标题清洗与歌词借用

`titleQueries`（`BiliApi.kt:207-221`）：先抽 `《》` 内书名号内容，再按 `-｜|_/` 切段、去 `^数字.` 序号、去括号内容，最后过一遍 30 词的 NOISE 表（"高品质/无损/原曲/纯音乐/MV"…），取前 4 条 query。命中判定用 `MusicApi.similarity`，阈值 0.6，精确同名额外 +0.3。

**局限**：只用标题，不带 UP 主/原曲歌手做二次校验（视频作者是 UP 主，不等于歌手，所以当前不加是对的，但可以要求"标题里已出现歌手名"时加权）；命中/未命中缓存只在内存（`lyricCache` 64 条 + `lyricMiss`），重启即失效，同一首歌每次冷启都要重新打 1–4 次网易云搜索。

### 3.4 已规避的能力（不是缺陷）

B 站歌曲在 `TrackMoreSheet` 只提供「查看原视频 / 分享」（`TrackMoreSheet.kt:361-363`），没有下载、评论、专辑、艺术家、音质入口。因此 `Downloader` 无 Referer、`GdApi.comments` 对 BV 号无效这两个问题**当前不可达**，但一旦开放入口就会暴露。

---

## 4. 横切能力

### 4.1 传输层：`HttpClient`（`HttpClient.kt`）

现状：`HttpURLConnection` 五个原语（`text/post/bytes/downloadTo/finalUrl`），每请求新建连接、异常一律吞掉返回 `null`、无重试、无退避、无取消感知、未显式设 `Accept-Encoding`、不读错误体。

缺口清单：

- 无统一重试/退避 → `GdApi.getWithRetry` 自己实现（`GdApi.kt:283-295`），且用 `Thread.sleep` 阻塞 IO 线程。
- 无调用取消 → 用户快速换关键词时，旧请求仍会把 IO 线程占满（`runThreeWaySearch` 只丢弃结果，不取消连接）。
- 无法复用连接池/HTTP2 → 首页 5 并发 + 封面并发时握手开销显著。
- 异常信息丢失 → 所有失败都是 `null`，无法区分 403/412/超时/DNS。

### 4.2 缓存矩阵

| 缓存 | 位置 | 容量/上限 | 失效 | 问题 |
|---|---|---|---|---|
| 流媒体分片 | `cacheDir/hyper_media_cache`（SimpleCache） | 1 GB LRU | 清理缓存 / LRU | 只有总量控制，无"按歌单保留"策略 |
| 直链 | 内存 Map + SharedPreferences 同名 key | 无上限（键随播放增长） | 内存 20 min / 磁盘 12 h | **prefs 永不清理过期键**，长期膨胀；B 站 URL 实际 2 h 过期，12 h TTL 必然踩空 |
| 歌词（网易） | `GdApi.lyricCache` | 64 条，满了整体 clear | 清理缓存 | 粗暴清空而非 LRU |
| 歌词（B 站） | `BiliApi.lyricCache/lyricMiss` | 64 / 无限 | 关开关 / 清理缓存 | miss 不落盘，重启全部重查 |
| 封面（UI） | `CoverLoader` 内存 24 MB + `cover_cache` 128 MB/384 文件 | LRU + 按时间删 | 清理缓存 | 与下一行重复下载同一张图 |
| 封面（媒体通知） | `ArtworkProvider` → `hyper_artwork` 120 MB/400 文件 | 按 lastModified 删 | 清理缓存 | 独立实现 + 独立下载 |
| 歌单首图 | `MusicApi.playlistFirstCoverCache` | 无上限 | 清理缓存 | 无淘汰 |
| 歌手头像 | `MusicApi.artistAvatarCache` | 无上限 | 清理缓存 | 无淘汰 |

### 4.3 超时与重试矩阵

| 调用 | 超时 | 重试 | 最坏耗时 |
|---|---|---|---|
| 搜索（网易直连 / B 站） | 12 s | B 站非 JSON 时 `sleep 1200` 重试 1 次 | ~37 s |
| 代理解析直链 | 8 s（播放）/ 20 s（下载） | 2 次 / 3 次，间隔 300 ms×n | ~24 s / ~61 s |
| 歌词 | 15 s（直连）/ 20 s（代理） | 代理走 `getWithRetry` 3 次 | ~60 s |
| 封面 | 10–15 s | 无 | 15 s |

对比「缓冲等待时间」默认 30 s（`MusicSettings.DEFAULT_BUFFER_WAIT_SECONDS`）：**代理解析的最坏耗时已经超过看门狗阈值**，会出现"正在解析 → 直接判定加载失败跳下一首"的连锁反应。

---

## 5. 问题清单

> P0 = 影响可用性/正确性；P1 = 体验与性能；P2 = 可维护性/安全。编号用于后续提交引用。

### P0

| # | 位置 | 现象 | 根因 | 建议 |
|---|---|---|---|---|
| A1 | `ArtworkProvider.kt:29-43, 93-134` | B 站歌曲在系统媒体通知/锁屏**没有封面**（代码路径推断，真机可复核） | `Song.cover` 对 B 站为空，`picId` 是 `//i2.hdslb.com/...` 形式的 URL；`artworkUri` 只认 `http` 前缀，于是把整条 URL 当"图片 id"发给代理 `types=pic`，必然失败 | 在 `artworkUri` 入口统一归一化：`//` 补 https，`http(s)` 直接走 `direct` 通道；并对 B 站图片追加 `@480w_480h_1c.webp` |
| A2 | `MediaCache.kt:273-274` | B 站歌曲偶发"点播放无反应/立刻失败重试" | 直链缓存 TTL 统一 12 h，而 B 站直链约 2 h 过期；首次失败后才作废重解析，用户已经感知 | 按源分 TTL：B 站 ≤ 90 min 或解析 `deadline` 参数；网易保持 12 h |
| A3 | `HyperSearchScreen.kt:162-178` | 搜索结果滚动到中途突然"没有更多"，但 B 站仍有结果 | `noMore` 只看网易：`if (nextNet.isEmpty()) noMore = true`；B 站分页被一起掐断 | 分源记录耗尽状态，任一侧还有数据就继续翻页 |
| A4 | `GdApi.kt:47-53` | 代理宕机时全应用无法播放，搜索却正常 | 播放固定走代理，无直连兜底；`apiBase` 也没有 UI 可改（只能靠备份导入） | 见 §6.2：多镜像 + 探活切换；可选补一条 weapi 直连取流兜底 |

### P1

| # | 位置 | 现象 | 根因 | 建议 |
|---|---|---|---|---|
| B1 | `PlaybackController.kt:768-804` + `MediaCache.kt:138-175` | 起播慢 0.5–2 s，弱网更明显 | 每次冷启播现解析直链（还有重试） | 当前曲开始播放后**预解析下一首**（后台协程，结果进 `StreamUrlCache`），切歌时直接命中 |
| B2 | `HyperSearchScreen.kt:122-160` | 输入一次打 5 个请求；切 tab 也白等 | 艺术家/专辑/歌单与歌曲同时拉取 | 首屏只拉歌曲；切到对应 tab 再拉（或改 `cloudsearch` 聚合）；关键词结果做 5 min LRU |
| B3 | `BiliApi.kt:91-95` | B 站搜索偶发空结果（-412 风控） | 固定 `buvid3=0`，未取真实指纹；仅对"非 JSON"重试一次，-412 的 JSON 直接被当空 | 先 `GET /x/frontend/finger/spi` 取 buvid3/buvid4 并复用；`code == -412` 时刷新指纹重试 |
| B4 | `BiliApi.kt:139-153` | 直链失效时没有备选 | 只读 `baseUrl`，忽略 `backupUrl[]` | 取 `backupUrl[0]` 作为 `StreamUrlCache` 的降级项 |
| B5 | `GdApi.kt:239-262` | 下载/解析最坏 60 s+，与 30 s 看门狗冲突 | 超时 × 重试次数过大 | 播放路径总预算 ≤ 12 s；下载路径可放宽但要可取消 |
| B6 | `CoverLoader` + `ArtworkProvider` | 同一封面下载两次、占两份磁盘 | 两套独立实现 | 合并为一份磁盘缓存（`ArtworkProvider` 读取 `CoverLoader` 的目录），B 站图片加尺寸后缀 |
| B7 | `MusicApi.kt:350-414` | 艺术家页只到热歌列表（通常 50 首）就"没有更多" | `artistHotSongs` 只返回 `hotSongs`，`drop(offset)` 超出即空 | 换 `weapi/v1/artist/songs`（带 offset/limit）或直连 `api/v1/artist/songs` |

### P2

| # | 位置 | 现象 | 根因 | 建议 |
|---|---|---|---|---|
| C1 | `MusicApi.kt` / `GdApi.kt` / `BiliApi.kt` | 同一份 `Song` 拼装逻辑重复 4 处（`parseSearch`/`albumDetail`/`parseTrackObject`/`parseSongsJson`），字段优先级各不相同 | 没有单一映射函数 | 抽 `SongMapper`（或 `NeteaseSongParser`），统一 `picId/cover/durationMs/artistIds` 优先级 |
| C2 | `MusicApi.kt:32-41` | 每请求随机设备指纹、伪造 IP 头 | 早期"过风控"写法 | 持久化 `_ntes_nuid`，去掉 `X-Real-IP`/`X-Forwarded-For` |
| C3 | `GdApi.kt:131-156`、`BiliApi.kt:42-48` | 缓存满即整体 `clear()`；两个无上限 Map | 省事写法 | 统一 LRU（`LruCache`/`LinkedHashMap` 带容量），miss 落盘 |
| C4 | `network_security_config.xml` | 全站允许明文、信任用户证书 | 为了兼容代理 http 直链 | 收窄到代理相关域名；其余强制 https |
| C5 | `MusicLibrary.KEY_API` | `apiBase` 是"死配置"（无 UI、无校验） | 历史遗留 | 要么接入音源设置，要么删掉 |
| C6 | `HttpClient` 全量 | 异常全吞、无错误码透传 | `runCatching` 兜底风格 | 改为 `Result<T>`/密封类错误，UI 才能提示"网络异常"（文案需授权） |

---

## 6. 优化路线

### 6.1 一期：低风险高收益（建议先做，改动集中、可独立回滚）

1. **修 A1**（B 站封面进媒体通知）：只改 `ArtworkProvider.artworkUri` 与 `withSize`，不动其他逻辑。
   验收：B 站歌曲播放时 `adb shell dumpsys media_session` 能看到 artwork，锁屏有图。
2. **修 A2**（分源 TTL）：`StreamUrlCache` 增加 `ttlFor(source)`；B 站优先解析 `deadline`/`gcldeadline`。
3. **修 A3**（分源翻页）：`noMore` 拆成 `netNoMore` / `biliNoMore`。
4. **做 B1**（预解析下一首）：在 `onMediaItemTransition` 里对 `index+1` 的在线歌曲后台调一次 `nativeResolveUrl` 写入缓存，复用现有缓存，不新增并发峰值（串行、可取消）。
5. **做 B5**（收敛超时预算）：播放路径 `nativeResolveUrl(8s, 2 次)` 已经够，把 `Downloader` 的超时与播放解耦。
6. **修 C3 的一半**（直链缓存 prefs 有界）：写入时按时间清理，超过 500 条丢弃最旧。

### 6.2 二期：结构调整

7. **抽 `MusicSource` 接口**，把"能力"而非"通道"作为抽象：

```kotlin
internal interface MusicSource {
    val id: String                                   // netease / bilibili
    suspend fun search(kw: String, page: Int): List<Song>
    suspend fun stream(song: Song, br: Int): StreamInfo?
    suspend fun lyric(song: Song): LyricResult?
    suspend fun cover(song: Song, size: Int): String
}
```

`GdApi` 退化为 **网易实现 + 代理传输层**，`BiliApi` 作为另一个实现；`GdApi.search` 里的"直连优先、代理兜底"收回实现内部。这一步能顺手消灭 C1（4 份 `Song` 拼装）。

8. **传输层换 OkHttp 4.x**（`okhttp 3.14.9` 已在依赖里，WebDAV 在用）：连接池、gzip、`Call.cancel()` 透传协程取消、统一重试拦截器；删掉 `Thread.sleep` 与 `runBlocking`。
9. **代理多镜像 + 探活**：`apiBase` 改为列表（默认主站 + 1 个镜像），启动/失败时 `types=url` 探测，失败切下一个；同时把入口放进「音源设置」（**需授权新增 UI 文案**）。
10. **搜索按 tab 懒加载 + 关键词 LRU**（B2）。

### 6.3 三期：能力增强

11. **B 站登录态（可选）**：允许用户自填 `SESSDATA`（本地存储、不外发），解锁 192K/无损；`playurl` 按 `AudioQuality` 映射 dash audio id（30216/30232/30280/30250/30251），而不是永远取最大；补 `backupUrl` 兜底（B4）。
12. **B 站歌词双通道**：优先视频 CC 字幕（`/x/player/v2` 的 `subtitle`），其次网易云匹配（带"标题含歌手名"加权）；命中与 miss 都落盘。
13. **封面缓存合并**（B6）：一份磁盘、两种消费方；B 站图统一 `@480w_480h_1c.webp`，网易图统一 `param=WyH`。
14. **艺术家全量分页**（B7）。
15. **隐私与安全收尾**（C2、C4）。

### 6.4 需要你拍板的三件事

- **是否新增 UI 文案**（错误提示、API 地址入口、B 站登录态说明）。按项目铁律，我不会擅自加。
- **是否允许把 B 站 `SESSDATA` 做成本地可选配置**（涉及账号条款风险，默认关闭最稳）。
- **代理镜像白名单**：只用自己的/公开镜像，还是允许用户填任意地址（后者要做 HTTPS 与域名校验）。

---

## 7. 量化验收

| 指标 | 现状基线 | 目标 | 采集方式 |
|---|---|---|---|
| 起播耗时（在线歌曲，4G） | 需实测 | −30% | 打点 `playSongs` → `STATE_READY` |
| 首次搜索 P95 | 需实测 | ≤ 1.5 s | 打点 5 路并发完成 |
| B 站直链失效率 | 需实测 | < 1% | `StreamUrlCache` 失效计数 / 播放次数 |
| 媒体通知封面覆盖率 | B 站 0% | 100% | 手动 + `dumpsys media_session` |
| 缓存目录体积 | 1 GB + 2×120 MB | 合并后 ≤ 1.1 GB | `AppCache.usageBytes` |
| 缓存 prefs 条目数 | 无上限 | ≤ 500 | 调试面板读取 |

---

## 8. 不建议做的事

- **内置账号 Cookie / VIP 凭据**：违反平台条款，且一旦泄露全量用户受影响。
- **直连网易 CDN 绕过代理做无损取流**：需要有效 `MUSIC_U`，属于未授权取流，法律与合规风险高。
- **把 `Thread.sleep` 换成 `delay` 就算"异步"**：真正的问题是解析在播放路径上同步阻塞，必须靠预取和缓存解决。
- **为 B 站歌曲强行开放"下载/评论"**：当前 `Downloader` 无 Referer、评论接口不认 BV 号，直接开入口只会得到 403 与空列表。

---

## 9. 附录

### 9.1 关键代码索引

| 关注点 | 文件:行 |
|---|---|
| weapi 加密 | `music/MusicApi.kt:22-65` |
| 网易搜索/歌手/专辑/歌单 | `music/MusicApi.kt:82,93,123,425` |
| 歌手热歌与分页 | `music/MusicApi.kt:350,399` |
| 代理门面 | `music/GdApi.kt:47,74,127,143,226,239,283` |
| B 站搜索/选流/歌词 | `music/BiliApi.kt:80,122,166,207` |
| 播放源与数据源 | `music/MediaCache.kt:54,118,138,256,271` |
| 媒体项构建（br 写死） | `music/PlaybackController.kt:768-804` |
| 搜索页三路并发与翻页 | `ui/screens/HyperSearchScreen.kt:122,162` |
| 双源排序合并 | `music/SearchRank.kt:19,28` |
| 封面（UI） | `music/CoverImage.kt:99,114` |
| 封面（媒体通知） | `music/ArtworkProvider.kt:29,80,93` |
| 歌单导入匹配 | `music/PlaylistImporter.kt:207` |
| 设置项落盘 | `music/MusicLibrary.kt:88` |

### 9.2 音质 → `br` 映射

| UI | 枚举 | 传给代理 | B 站 |
|---|---|---|---|
| 标准 128K | `STANDARD` | `br=128` | 忽略（固定 999） |
| 高品 192K | `HIGH` | `br=192` | 忽略 |
| 极高 320K | `HIGHER` | `br=320` | 忽略 |
| 无损 | `LOSSLESS` | `br=999` | 忽略 |

### 9.3 数据模型字段语义（易踩坑）

| 字段 | 网易云 | B 站 | 本地/云端 |
|---|---|---|---|
| `id` | 数字歌曲 id | `BV...` | `webdav:path` / `content:` URI |
| `cover` | 常为 `p*.music.126.net/...jpg`（可加 `param`） | **为空**，图在 `picId` | 本地文件路径 |
| `picId` | 封面 hash / 数字 id | 完整 URL（`//i2.hdslb.com/...`） | 空 |
| `source` | `netease` | `bilibili` | `webdav` / `local` / `listenmoe` |
| `lyricId` | 歌曲 id | `BV...`（实际未用于取词，取词靠标题） | 空 |
