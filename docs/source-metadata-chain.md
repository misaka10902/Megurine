# Megurine 音源 / 元数据链路全梳理与问题分析

> **状态：已被 vc44 重写取代。**
> 2026-12-07 起，`music/StreamApi.kt` 已整体重写为单文件、五段式结构（CoverUrls / SongMatch /
> NeteaseApi / SourceApi / StreamApi），旧链路（GD、JOOX、B站、网易云搜歌、ncm 封面反查、
> SearchRank、全音源轮询兜底）已全部删除。本文保留作为**重写前的问题清单与历史记录**，
> 描述的是旧实现，不要再按本文的链路去读代码。

- 对象：`moe.megurine.music`（当前分支，2.0.0-Teto / vc43 之后的工作区代码）
- 范围：在线音源接入、搜索、元数据（歌名 / 歌手 / 专辑 / 封面 / 时长）、取流、换源、歌词、评论、下载、本地与云端
- 依据：仅本项目源码（`app/src/main/java/moe/megurine/music/**`），不引用外部应用
- 时间：2026-12-07

---

## 0. 结论先行

1. 现在这套架构是**两层分离**：
   - **元数据层 = 网易云官方接口**（`StreamApi` 内 weapi / api 双通道），负责歌手、专辑、歌单、榜单、推荐、网易歌曲自身的标题/歌手/专辑/封面，以及最后的歌词兜底。
   - **取流层 = MusicFree 插件**（隐藏 WebView 跑 JS，`MusicFreeRuntime`），负责搜索、`getMediaSource`、`getLyric`、`getMusicComments`。
   GD 音乐台那条链路已经整体删除，`https://musicfree.local/api.php?types=...` 只是**虚拟 URI 约定**，不对应真实服务器。

2. 两层的连接点是一个字符串：`Song.source`。
   - `netease`：纯网易云歌曲（元数据 + 取流都走网易）。
   - `mf@<platform>@<pluginId>`：某个插件直接搜到的歌曲，取流只认这个插件。
   - `mfauto`（`AUTO_SOURCE`）：**只有网易云元数据、没有音源归属**的歌曲（歌手/专辑/在线歌单页），播放时按音源顺序逐家"搜同名 + 取链"。

3. 元数据与音源是**解耦但不对称**的：`mfauto` 的标题/歌手/专辑来自网易云，实际发声来自另一家；直接插件歌曲的专辑/歌手来自插件，质量参差。这决定了后面所有匹配问题都只能"拿标题+歌手去猜"。

4. 主要问题集中在四处（详见第 7 节）：
   - **换源面板会重建播放队列**（一首歌替换整个队列，切源后失去自动兜底）；
   - **智能选源匹配成本过高**（每首最坏 3N 次搜索 + 4N 次取链，还被 prefetch 放大一倍）；
   - **元数据持久化丢字段**（`albumId` 不落盘，收藏/歌单再点专辑只能靠名字重搜）；
   - **缓存可疑标记永不清除**（一旦尺寸变化，该曲永久绕过磁盘缓存，是流量偏大的隐性放大器）。

---

## 1. 分层与职责

```
┌──────────────────────────────────────────────────────────────┐
│ UI 层                                                        │
│  HyperSearchScreen / ArtistScreen / AlbumScreen /            │
│  OnlinePlaylistScreen / ExploreScreen / TrendScreen /        │
│  HyperPlayerPage(SourceSwitchSheet) / TrackMoreSheet /       │
│  SearchSourceFab(搜索源下拉) / SourceSettingsScreen          │
└───────────────┬──────────────────────────────────────────────┘
                │ 只调 object 单例，不直接发网络请求
┌───────────────▼──────────────────────────────────────────────┐
│ 业务层                                                       │
│  StreamApi（元数据 + 匹配 + 取链调度 + 各类缓存）             │
│  PlaybackController（MediaItem / 队列 / 错误重试 / 切源）     │
│  MusicLibrary（设置、历史、收藏、歌单、会话）                 │
│  MusicFreePluginStore（音源清单、启用、排序、白名单）         │
└───────┬───────────────────────────────┬──────────────────────┘
        │ 网易云 weapi/api             │ 插件调用
┌───────▼──────────────┐      ┌─────────▼──────────────────────┐
│ HttpClient (OkHttp)  │      │ MusicFreeRuntime               │
│  普通 client /        │      │  单例隐藏 WebView + JS shim    │
│  imageClient(16/主机) │      │  axios/qs/fetch/require/env    │
└───────┬──────────────┘      │  所有 HTTP 回调宿主 OkHttp     │
        │                     └─────────┬──────────────────────┘
┌───────▼─────────────┐                │ 插件 JS → CDN / 音源 API
│ music.163.com       │                ▼
│ (元数据/歌词/评论兜底)│        各音源（QQ/网易/酷狗/酷我/咪咕/汽水/…）
└─────────────────────┘
```

| 能力 | 唯一入口 | 底层 |
|---|---|---|
| 搜索歌曲 | `StreamApi.searchSongs` | 选中的单个插件 |
| 搜索歌手/专辑/歌单 | `StreamApi.searchArtists/Albums/Playlists` | 网易云 `api/search/get`（失败退 `api/search/pc`） |
| 歌手页 | `artistInfo / artistSongs / artistAlbums / artistIntro` | 网易云 |
| 专辑页 | `songDetail → resolveAlbumId → albumInfo` | 网易云 |
| 在线歌单页 | `playlistTracks` | 网易云 `api/v6/playlist/detail` |
| 榜单/推荐歌单 | `rankingBoards / chartBoards` | 网易云 weapi + `TrendStore` 磁盘兜底 |
| 取流 | `streamEndpoint → MediaCache → resolveStreamUrl / resolveAutoStreamUrl` | 插件 `getMediaSource` |
| 歌词 | `fullLyric` | 插件 `getLyric` → 网易云 → 跨源匹配 |
| 评论 | `comments` | 插件 `getMusicComments` |
| 封面 | `coverUrl / picUrl → CoverLoader / ArtworkProvider` | 音源自带 artwork 或网易云封面 |
| 下载 | `Downloader.download` | `resolveStream` + 写标签 |

---

## 2. 标识体系（最容易踩坑的部分）

`Song`（`MusicModels.kt:3`）里与音源相关的字段：

| 字段 | 语义 | 谁写 |
|---|---|---|
| `id` | 音源内 ID。`netease` 是网易 songId；`mf@` 是插件条目 id；`mfauto` **借用网易 songId** | 解析函数 |
| `source` | `netease` / `mf@platform@pluginId` / `mfauto` / `webdav` / `listenmoe` / 本地留空 | 解析函数 |
| `picId` | 网易：网易 picId；插件歌曲：`ncm:<hex(歌名\1歌手\1专辑)>` 的**合成键**（`StreamApi.kt:323`） | `songFromMusicItem` |
| `lyricId` | 网易：songId；插件：条目 id | 同上 |
| `cover` | 完整封面 URL（插件条目 artwork / 网易 picUrl），为空才回落到 `picId` | 同上 |
| `albumId` | 网易专辑 id；插件条目 `albumId`（**跨平台，不能当网易 id 用**） | 同上 |
| `artistIds` | 网易歌手 id；插件是 `id/name/mid` 混合 | 同上 |

三个派生判定：

- `isMusicFree` = `source.startsWith("mf@")`；`isAutoSource` = `source == "mfauto"`；`isRadio` = `source == "listenmoe"`。
- `platformKey`（`MusicModels.kt:33`）：`mf@` → 从 source 中段取；`mfauto` → 查 `StreamApi.actualPlatform(id, name)`（**内存运行态**）；其它 → 空。
- `isNonPrimarySource`：在线且平台不在「QQ/网易/酷狗/酷我/咪咕」白名单内 → 播放页"切换音源"按钮置灰。

`MusicFreeRuntime.sourceOf/parseSource`（`MusicFreeRuntime.kt:150`）负责 `mf@` 串的拼装与拆解；`AUTO_SOURCE = "mfauto"` 特意不以 `mf@` 开头，避免被当成插件串解析。

> 关键设计后果：`mfauto` 的 `platformKey` **完全依赖内存运行态**（`actualPlatforms` / `streamPlugins`），进程重启后为空 → 平台标签显示「在线」、专辑/歌手入口判定变化、切源按钮置灰，直到再次取链成功。

---

## 3. 启动与配置链路

```
HyperApp.onCreate (HyperApp.kt:14)
  ├─ MusicLibrary.init      读取 settings / history / favorites / playlists（分批 IO 反序列化）
  ├─ MusicFreePluginStore.load  ← 必须在这里，否则搜索 FAB 首屏不显示
  ├─ LocalLibrary.init      读 local_library.json 缓存
  ├─ HiddenLibrary.init / TrendStore.init / AudioFocusMonitor.init / FairMemoryGuard.init
```

音源清单（`MusicFreePluginStore`）：

- 磁盘：`filesDir/mf_plugins/index.json` + `<id>.js`；`id = "mf_" + hex(srcUrl.hashCode())`。
- 字段：`name/version/author/srcUrl/enabled/addedAt/updatedAt/searchTypes/order`。
- `enabledPlugins()`：按 `order` 升序（设置页长按拖拽写入，`reorder` 全量重编号）。
- `primaryPlugins()`：`enabledPlugins().filter { MusicFreePlatforms.isPrimary(it.name) }.sortedBy { 网易优先 }`。
  **注意：平台身份靠插件显示名推断**（`MusicFreePlatforms.normalize`，`MusicFreePlugin.kt:276`），不是插件的 `platform` 字段。

运行时（`MusicFreeRuntime`）：

- 一个隐藏 WebView，`loadDataWithBaseURL("https://musicfree.local/")`，注入 `crypto-js.js`。
- 每次 `eval` 拼 `(function(){ ... })()`，通过 `@JavascriptInterface MusicFreeHost.resolve` 回传 JSON 字符串；单次超时 25s。
- `bootstrapJs` 提供 `axios`（含 `head`）、`qs.stringify`、`fetch`、`require('env'|'crypto-js')`；`HEAD` 2xx 空 body 视为成功（网易 `outer/url` 依赖）。
- 插件网络请求一律 `MusicFreeHost.httpRequest` → 宿主 OkHttp（绕 WebView CORS）。
- `prepare()`：若 `loadedIds` 未覆盖全部启用插件 → `reloadAll()` 重跑所有插件源码。

---

## 4. 链路 A：搜索

```
用户输入 keyword
 └─ HyperSearchScreen.runThreeWaySearch (HyperSearchScreen.kt:157)
     ├─ async searchSongs(kw,30,1)  ────────────────┐
     ├─ async searchArtists(kw,30)  ── 网易 type=100 │ 四路并发
     ├─ async searchAlbums(kw,30)   ── 网易 type=10  │
     └─ async searchPlaylists(kw,30)── 网易 type=1000┘
```

`searchSongs`（`StreamApi.kt:388`）：

```
ensureLoaded() → selectedSearchPlugin()
   ├─ MusicLibrary.settings.searchPluginId（用户在搜索源下拉选的）
   └─ 失效/未设置 → enabledPlugins().first()
MusicFreeRuntime.call(plugin, "search", kw, page, "music")
 → data[] 逐条 songFromMusicItem(item, plugin)
     ├─ id/title/artist/album/duration 解析（duration 支持 "mm:ss"）
     ├─ artistsOf：artists[] 优先，否则 artist 字符串按 /、, 拆分
     ├─ QQ：cleanArtist 去括号内容（"周杰伦(Jay Chou)" → "周杰伦"）
     ├─ cover = 条目 artwork/cover/pic/... （仅 http(s) 才采用）
     ├─ picId = "ncm:" + hex(歌名\1歌手\1专辑)
     ├─ rememberPluginItem：插件原始条目入 pluginItems；id+歌名入 songPlugins
     └─ Song(source = "mf@<platform>@<pluginId>")
distinctBy(source@id) → take(count)
（可选）fillNeteaseCovers：仅当存在"无封面插件歌曲"时，用一次网易搜索补封面
```

分页（`loadMoreSongs`）：`searchSongs(kw,30,page+1)`，按 `id` 去重后追加。

要点与风险：

- 搜索**只走一个音源**，没有聚合；`MusicSettings.SEARCH_SOURCES`（聚合/网易/JOOX）与 `MusicLibrary.setSearchSource` 已成**死配置**（无 UI 入口、`searchSongs` 不读）。
- `SearchRank`（117 行，含 `rank` / `merge` / 派生版本降权）**零调用点**，搜索结果就是插件原始顺序。
- `searchSongs` 里 `count` 只做 `take`，不传给插件（插件按自己默认页大小返回）。
- 插件失败即空列表，没有"再来一次/换源"兜底。

---

## 5. 链路 B：元数据页

### 5.1 歌手页

```
ArtistScreen (ArtistScreen.kt:184)
 ├─ artistInfo(id, name)
 │    ├─ resolveArtistId(name)? —— 网易 type=100 搜索，按 "完全同名 > 包含 > 被包含" 加权 + musicSize
 │    ├─ GET /api/v1/artist/{id} → 失败 weapi /weapi/v1/artist/{id}
 │    └─ 失败 → artistFallback：再搜一次网易歌手，只留 id/name/avatar
 ├─ artistSongs(id, offset, limit=100) → /api/v1/artist/songs (order=hot) / weapi 兜底
 ├─ artistAlbums(id, offset, 30)       → /api/artist/albums/{id} / weapi
 └─ artistIntro(id)                    → /api/artist/introduction / weapi
每首歌 asAuto() → source = mfauto
```

### 5.2 专辑页（"点击即进页 + 页内 loading"）

```
TrackMoreSheet 点专辑 → MainActivity.openMatchedAlbum (MainActivity.kt:861)
   └─ pushRoute(MusicRoute.Album(name, artist, albumId, songId))   ← 不做任何网络
AlbumScreen LaunchedEffect (DetailScreens.kt:1651)
 ├─ 1) 有 albumId → albumInfo(id)
 ├─ 2) 否则有 songId → songDetail(songId) 取网易专辑 id → albumInfo
 ├─ 3) 否则 resolveAlbumId(name, artist)
 │       ├─ 先 resolveArtistId(artist) → 在歌手专辑列表里比名（最多 3 页 × 50，阈值 0.5/0.68 早停）
 │       └─ 否则 网易 type=10 搜 "歌手 专辑" + "专辑"，按 名称×0.6 + 歌手×0.4 打分
 └─ 4) 全落空 → searchNetease("专辑 歌手", 50) 按专辑名精确过滤
songs.map { asAuto(it) }；loading 期间整页 alpha=0，加载完 blink 淡入
```

### 5.3 在线歌单页

`playlistTracks(id)` → `api/v6/playlist/detail?id=&n=1000` → `parseSongArray` → `asAuto`；8 条内存缓存。
`playlistFirstCover(id)` → 同上 `n=1` 取第一首封面（12 个缓存）。

### 5.4 榜单 / 推荐歌单

`rankingBoards()` → weapi `/weapi/toplist/detail`；`chartBoards(offset)` → weapi `/weapi/playlist/list?cat=官方`。
两者都写 `TrendStore` 磁盘，接口失败用磁盘兜底（`StreamApi.kt:1078-1122`）。

### 5.5 猜你想听

`ExploreScreen.kt:191-218`：本地池取 12 首 → 取前 3 个不同歌手各 `searchEnabledSources(artist, 8)` + 1 个流派关键词 `searchEnabledSources(kw, 10)`；`searchEnabledSources` 按启用顺序**逐个音源试到有结果为止**，合并后过滤榜单排除项与本地重复。

> 注意：这里每轮刷新最多 4 次 `searchEnabledSources`，每次内部最多 N 次插件搜索（N=已启用音源数）。

---

## 6. 链路 C：播放取流

### 6.1 MediaItem 构造（虚拟 URI）

`PlaybackController.toMediaItem`（`PlaybackController.kt:1018`）：

```
云 → WebDavApi.streamUrl（离线缓存优先）
本地 → localUri
在线 → StreamApi.streamEndpoint(id, br, source, title, artist, album)
        = https://musicfree.local/api.php?types=url&source=&id=&br=
          [&title=&artist=&album=]   ← 仅 mfauto 带
```

`br` 在**构造时写死**进 URI（见问题 I-03）。

### 6.2 打开数据源

```
MediaCache.dataSourceFactory
 └─ LocalAwareDataSource
      ├─ file/content/listen.moe/云(边听边存)/suspect → 直连 upstream（不缓存）
      └─ 其它 → CacheDataSource(磁盘 SimpleCache, FLAG_IGNORE_CACHE_ON_ERROR) → upstream
 upstream = DefaultDataSource(GdStreamDataSource(http, webdavHttp))
```

`GdStreamDataSource.open`（`MediaCache.kt:232`）：

```
云 URL → webdav + Authorization
非 types=url → 直接开
types=url:
  ├─ 取 id/br/source(/title/artist/album)
  ├─ resolveBlocking：先查 30min URL 缓存 → 否则 runBlocking 调
  │    ├─ source == mfauto → resolveAutoStreamUrl
  │    └─ 其它 → resolveStreamUrl(force=true)
  ├─ openResolved(real)：
  │    ├─ Content-Type 含 text/html / application/json → 抛 IOException("非音频响应")
  │    ├─ Content-Length / Content-Range 求 total
  │    │    ├─ 与 resolvedSizeCache 不一致 → 删虚拟键 + markSuspect + 失效 URL + 抛错
  │    │    └─ 与 CacheDataSource 索引长度不一致 → 清 metadata + markSuspect
  │    └─ 记录 bytesRemainingCheck
  └─ 首次 open 异常 → 失效 URL → 再解析一次 → openResolved（只重试一次）
read()：
  └─ 提前 EOF → 失效 URL + 抛 IOException("上游提前断流，还差 N 字节")
```

### 6.3 取链（插件）

`resolveStreamUrl`（直接音源，`StreamApi.kt:1787`）：

```
cachedStreamUrl(id, br, source) 命中即返回（TTL 30min）
plugin = pluginById(parseSource(source).second)
item = pluginItems[pluginId\1id]（内存条目） ?? 裸 {id, platform}
mediaFromPlugin(plugin, item, br):
  quality 档位 = qualityOf(br)：<=128 low / <=192 standard / <=320 high / else super
  候选顺序 = 当前档向下回退，再向上补（最多 4 次 getMediaSource）
  → url 必须 http(s)，排除 .html / /404，size 取 size|fileSize
urlCache[source@id@br] = url（30min）
```

`resolveAutoStreamUrl`（智能选源，`StreamApi.kt:1560`）：

```
key = id@br
order = autoStates[key].order（默认 = enabledPlugins 全部；被 preferFirstAutoSource 改成五家）
for i in state.index until order.size:
    plugin = order[i]
    item = findPluginSong(plugin, title, artist, album)   ← 最多 3 次 search
    media = mediaFromPlugin(plugin, item, br)             ← 最多 4 次 getMediaSource
    成功 → state.index = i
         rememberPluginItem / songPlugins / actualPlatforms / streamPlugins 全部写入
         urlCache[source=mfauto@id@br] = url
失败 → null（MediaCache 回退直接开虚拟 URI，必然失败 → 播放错误）
```

`findPluginSong`（`StreamApi.kt:1638`）：查询串集合 `[歌手 歌名] → [歌名] → [歌手 专辑 歌名]`，逐条 search，标题相似度 + 歌手包含 +0.25，>0.95 提前 break，最终阈值 0.55。

### 6.4 失败与换源

| 触发 | 位置 | 行为 |
|---|---|---|
| `onPlayerError` + `mfauto` | `PlaybackController.kt:152` | 延迟 600ms → `switchAutoSourceOrNext`：`advanceAutoSource` 成功则 seek 回原位重 prepare；失败则跳下一首 |
| `onPlayerError` + 直接音源 | `:163` | 延迟 1s → 清缓存键 + 标记可疑 + seek + prepare，最多 3 次（`ERROR_RETRY_LIMIT`），之后**静默停止**（只留 `state.error`） |
| 缓冲超时（`bufferWaitSeconds`） | `:379` | `mfauto` → 同上切源；已播过的直接音源 → 清缓存 + seek；未播过的 → 跳下一首（Toast「加载失败，已切换到下一首」） |
| `advanceAutoSource` 到末尾 | `StreamApi.kt:1598` | 移除状态 + 失效 URL + 返回 false → 跳下一首 |

`prefetchNext()`（`:542`）：`STATE_READY` 时对 `nextMediaItemIndex` 的歌曲调 `StreamApi.prefetch`，`mfauto` 会**提前把整套匹配+取链跑一遍**。

---

## 7. 链路 D：手动换源 / 电台转在线

### 7.1 播放页「切换音源」

```
按钮显示条件（HyperPlayerPage.kt:2049）：
   在线歌曲 && !isNonPrimarySource（白名单五家才可点，其余置灰）
点击 → showSourceSwitch
SourceSwitchSheet(plugins = MusicFreePluginStore.primaryPlugins())
   currentPluginId = StreamApi.streamPluginId(song)
      ├─ 直接插件歌曲 → parseSource(source).second
      └─ mfauto → streamPlugins[id\1歌名]（本次实际命中）
选中项：primary 主题色 + 右侧 Ok(SymbolWeights.Max, ItemTickSize, 末位 ItemIconGap)
onPick：
   StreamApi.matchInPlugin(plugin.id, target.name, target.artistText)
     → searchInPlugin(plugin, "歌名 歌手") 一次 → matchSongs(阈值 0.55)
   命中 → PlaybackController.playSongs(listOf(matched), 0, 当前进度)
   未命中 → Toast「未找到同名歌曲」
```

### 7.2 电台 → 在线

```
HyperPlayerPage.onFetchOnline (:371)
 └─ ListenMoeController.findSourceMatch() (ListenMoe.kt:275)
      → StreamApi.matchInEnabledSources(title, artist)
          逐音源 searchInPlugin("title artist") + matchSongs(0.55)，首个命中即返回
          封面用音源条目自带 artwork（useSourceCover 默认 true）
      → 命中：playSongs(listOf(match), 0, ListenMoeController.positionMs())
      → 未命中：Toast「未找到同名歌曲」
```

电台换源的关键修复点（历史）：`matchInEnabledSources` 逐音源兜底，避免第一个音源搜到但匹配不上就整体失败；封面不再留空交给网易同名兜底。

---

## 8. 链路 E：歌词

```
HyperPlayerPage.LaunchedEffect(currentSongId) (:285)
 ├─ StreamApi.cachedLyric(song)（内存 64 首）→ 命中直接 buildLyrics
 ├─ 本地 → LocalLyrics.read；云端 → CloudTags.lyric（Range 512KB 读标签内嵌词）
 └─ 在线 → StreamApi.fullLyric (StreamApi.kt:1132)
      1) 磁盘缓存 cacheDir/lyric_cache/<md5(source@lyricId)>（LRU：800 首 / 32MB）
      2) 插件歌曲 → pluginLyric：getLyric({id,title,artist,album,artwork,duration})
      3) 网易 → weapi /weapi/song/lyric（lv/tv/rv = -1，带翻译与罗马音）
      4) crossSourceLyric：其它启用音源逐个 findPluginSong 再 getLyric
      成功 → 写内存 + 写磁盘
buildLyrics(lyric, translation, roman, dropEmptyLines)
 ├─ TTML（<tt / <?xml）：按 div/body 分段，逐字 span 计算起止，offset/tickRate 支持
 └─ LRC：行首连续 [] 视为行时间；行内 <> / [] 视为逐字时间
      → LyricLine.words: List<LyricWord>
渲染：HyperLyricsView 用 withFrameMillis 连续时钟 + 浮点字符裁剪
```

歌词与音源**解耦**：`mfauto` 歌曲的 `lyricId` 是网易 songId，所以智能选源播放仍取网易歌词；直接插件歌曲优先插件歌词。

---

## 9. 链路 F：封面

```
展示侧：CoverLoader.load(url, maxSize)
 ├─ 内存 LRU 24MB + pinnedCache
 ├─ 磁盘 cacheDir/cover_cache/<md5(canonical(url))>（384 个 / 128MB）
 ├─ canonical：types=pic URL → "pic://source/id@size"
 └─ 下载前若仍是 types=pic 虚拟 URL → resolveApiPic → StreamApi.nativePic(picId,size,source)
        nativePic 仅对 "ncm:" 合成键有效：解出（歌名, 歌手, 专辑）→ 网易搜索
        （标题相似 ≥0.6、取首个）→ 得到真实封面并写 nativePicBase
系统媒体通知：ArtworkProvider（content:// authority）
 ├─ 独立目录 cacheDir/hyper_artwork（400 个 / 120MB）
 └─ materialize：直连下载或 nativePic 解析；失败写 failed 集合（本次进程内永久跳过）
```

`StreamApi.coverUrl(song)`：`cover` 非空 → `sizedCover(cover, size)`（追加 `param=WyH`，已有 param 不重复）；否则 `picUrl(picId, size, NETEASE)`。

---

## 10. 链路 G：评论 / 分享 / 下载 / 本地与云端

**评论**（`StreamApi.comments`）：
首屏尝试顺序 = `commentPlugins[songKey]` → `songPlugins[songKey]` → 直接音源 → **全部启用音源**；每条都要 `commentItemFor`（缓存条目或按歌名搜索）+ `getMusicComments`；成功后记 `commentPlugins`，翻页只走这一个。

**分享 / 超级岛**（`warmShareUrl`，`StreamApi.kt:1433`）：
`netease`/`joox` 直接拼链接；其它先 `findNeteaseMatch`（"歌手 歌名" → "歌名"，标题 ≥0.85）生成网易链接。同曲并发用 `Mutex` 去重，失败进 `shareUrlMisses`（10 分钟 TTL）。播放前 `MainActivity.playList` 与 `PlaybackController.playSongs` 都会预热一次（Mutex 保证只解析一次）。

**下载**（`Downloader.download`）：
`resolveStream(song, downloadQuality.br)`（直接音源失败会自动退 `resolveAutoStreamUrl`）→ 下载到临时文件（失败 force 重取一次）→ `probeAudio` 判 FLAC/其它 → `gatherDownloadMeta`（取封面字节 + 内嵌歌词，歌词走 `fullLyric`）→ 写 ID3/Vorbis → MediaStore 或 SAF 目录。

**本地**：`LocalLibrary.scan`（MediaStore 全卷单游标 + SAF 补扫 + `local_library.json` 缓存），标签读 `LocalTagReader`，歌词读 `LocalLyrics`。
**云端**：`WebDavApi`（PROPFIND/GET/HEAD + Basic Auth），元数据靠 Range 取头部 512KB 解析（`CloudTags`），封面/歌词缓存到 `filesDir/cloud_tag`。

---

## 11. 请求放大矩阵（流量视角）

以「专辑页点一首歌播放 30 秒」为例：

| 阶段 | 最小 | 典型 | 最坏（5 家启用） |
|---|---|---|---|
| `warmShareUrl`（mfauto 需找网易同曲） | 1 次网易搜索 | 1–2 | 2 |
| 当前曲取链：`findPluginSong` | 1 次插件搜索 | 1–2 | 3 × 5 = 15 |
| 当前曲取链：`getMediaSource` | 1 次 | 1 | 4 × 5 = 20 |
| `prefetchNext`（对下一首重复上两行） | 0 | 1–3 | 3 + 4 |
| 歌词（网易） | 1 | 1 | 1 + 跨源 3N |
| 封面（列表 300 + 播放页 1200 + 通知 1200） | 1 | 2 | 3 |

结论：**单曲最坏可产生 30–40 次 HTTP（其中十余次是整页搜索 JSON）**。这是"流量消耗偏大"的主因，且大部分是浪费：

1. `findPluginSong` 的 3 个 query 是**串行试探**，命中通常在第 1 条，但代码只有在 `bestScore >= 0.95` 时才 break，其它情况会把 3 条全打一遍；
2. 每个音源都会重新搜一遍同名曲，**没有跨音源的结果复用**，也没有失败负缓存；
3. `prefetchNext` 把"下一首"的整套匹配提前跑掉，等于翻倍；
4. `mediaFromPlugin` 的 4 档阶梯在插件忽略 quality 时不能避免（首个成功即返回，这点还好），但插件返回空时会实打实打 4 次；
5. 卷标 `read()` 提前断流、尺寸变化都会触发"失效 URL + 重新解析"，再叠加一轮。

---

## 12. 问题清单

> 严重度：P0 = 功能正确性/体验明显异常；P1 = 性能、流量、稳定性；P2 = 一致性与可维护性。
> 位置为函数名 + 当前行号，行号可能随改动漂移。

### P0

**I-01 换源面板会重建播放队列**（`HyperPlayerPage.kt:620`、`PlaybackController.playSongs:555`）
`SourceSwitchSheet.onPick` 命中后调 `playSongs(listOf(matched), 0, positionMs)`，`playSongs` 会把 `queue` 整个替换成这一首歌。
后果：① 专辑/歌单队列丢失，播完这首就结束；② 播放模式、上/下一首、随机序列全部失效；③ `addHistory` 再记一条、与上一首重复；④ `matched.source` 是具体 `mf@...`，**切源后不再有自动兜底**（错误只会重试同一音源 3 次）。
建议：只替换当前项 —— `p.replaceMediaItem(idx, matched.toMediaItem(currentBr))` + `queue = queue.toMutableList().also{it[idx]=matched}` + seek 到原进度，保持 `queue` 与模式不变；若希望保留兜底，可改成"把该插件提到 AUTO 顺序首位"再重解析，而不是换成 direct source。

**I-02 直接音源失败无跨源兜底**（`PlaybackController.onPlayerError:140`）
非 `mfauto` 只做同 URI 重试（3 次），失败静默停止；`mediaFromPlugin` 返回 null 时也没有第二音源。
建议：direct 音源同样提供"切下一音源"路径（按 `matchInEnabledSources` 找同曲，或把歌曲临时转成 `mfauto` 并按当前插件序号起步），并给用户可见的「加载失败」提示与手动切源入口。

**I-03 切音质只对当前曲生效**（`PlaybackController.reloadCurrent:837`）
`br` 在 `toMediaItem` 时写进 URI，队列其它 `MediaItem` 仍是旧 `br`；`reloadCurrent` 只 `replaceMediaItem(idx)`。
后果：切到无损后，当前曲生效，**下一首又回到旧音质**；直到重新 `playSongs`。
建议：切音质后按 `currentBr` 重建整个队列（保留 index/position），或把 `br` 从 URI 挪到运行态（DataSpec 里读当前设置）。

**I-04 元数据持久化丢 `albumId`**（`MusicLibrary.kt:966 / 983`）
`Song.toJson` 不含 `albumId`（`fileSizeBytes`/`addedAtMs` 也不落盘）。
后果：收藏/歌单/历史里的歌曲点「专辑」时，`fallbackId` 为空 → `AlbumScreen` 走 `resolveAlbumId(name, artist)`，多出 1–4 次网易请求，且同名专辑有错配风险（I-10）。
建议：补 `put("albumId", albumId)` 与反序列化；旧数据兼容（缺失即空）。

**I-05 歌曲缓存条目会被整体清空**（`StreamApi.kt:250-259`）
`pluginItems` / `songPlugins` 超过 2000 条时 `clear()` 全部，而非淘汰最旧。
后果：清空后 `resolveStreamUrl` 只能用 `{id, platform}` 调 `getMediaSource`，部分插件必须带 title/artist/albumId 才返回地址 → 播放失败；评论也失去"同源条目"。
建议：换 LRU（`LinkedHashMap(accessOrder=true)` 或自己维护环形淘汰），或至少在 `clear` 前保留最近 200 条。

### P1

**I-06 匹配算法两套并存且都不校验歌手门槛**（`matchSongs:493` vs `findPluginSong:1638`）
`matchSongs` 按 `标题×2 + 歌手` 排序，但最终只校验**标题** ≥0.55；`findPluginSong` 用"标题 + 歌手包含 0.25"、阈值 0.55。同曲不同版本（Live/翻唱/伴奏）靠 `normalizeName` 去噪，但同名不同歌手（如《童话》多个原唱）会被接受。
后果：取链、切源、电台转在线、跨源歌词四处结果可能不一致；错配时听到别人的歌，歌词也可能对不上。
建议：抽一个 `SongMatcher`：`title`(0.85 起) + `artist`(任一方包含) + `duration`(±8s，有则加分/硬卡) 三项打分，阈值统一；`album` 仅作加分。`findPluginSong` 的 3 个 query 改为"首个 ≥0.9 立即返回"，并对 `(id, title, artist)` 结果做 10 分钟内存缓存。

**I-07 智能选源成本过高且无上限**（`resolveAutoStreamUrl:1560` + `prefetchNext:542`）
每首最坏 `3N` 次搜索 + `4N` 次取链（N=启用音源数），且下一首被 prefetch 再跑一遍；失败没有负缓存，同一首每次重播都重跑。
建议：① 轮询上限（例如每首最多试 3 个音源，用户可在设置里调）；② 失败组合 `(id@br@pluginId) → miss(10min)`；③ prefetch 只做"第一个音源"预取，不做全量；④ `findPluginSong` 命中即停。
补充：所有匹配路径用的 `searchInPlugin` 都写死 `page = 1`（`StreamApi.kt:422`），不支持"第 1 页没匹配上再翻一页"，冷门曲只能靠换音源而不是翻页，这也是命中率偏低的原因之一。

**I-08 缓存"可疑"标记永不清除**（`MediaCache.markSuspect:178`，`clearSuspect` **无任何调用点**）
一旦某 URI 被标记（上游文件长度变化、缓存元数据不一致、播放错误清缓存），`LocalAwareDataSource` 会**永久直连**，不再写磁盘缓存；每次播放、每次拖动进度都完整走网络，且该标记持久化在 SharedPreferences。
后果：少量"换链频繁"的歌成为流量黑洞，缓存目录也用不上。
建议：① 尺寸校验通过（`stored == total`）时 `clearSuspect`；② 整曲读完未触发断流也清除；③ 或给标记加 24h TTL。

**I-09 URL 缓存 TTL 与插件签名寿命不匹配**（`MEM_TTL_DEFAULT_MS = 30min`）
插件返回的多是带时效签名链（常见 10–20 分钟），30 分钟内命中缓存仍可能已过期；过期后只能靠 `read()` 提前断流抛错兜底，会白读一段数据、多一次解析。
建议：优先读插件返回的 `expire`/`ttl` 字段（MusicFree 部分插件带），否则默认 10 分钟；播放开始前做一次轻量 HEAD/首字节校验（可选）。

**I-10 专辑/歌曲匹配只按名称，易错配**（`resolveAlbumId:696`、`AlbumScreen` 兜底 `:1683`）
`resolveAlbumId` 有"先歌手后专辑"的优先路径（较好），但兜底路径 `artist.isBlank()` 时只要求名称 ≥0.98、以及 `AlbumScreen` 最后一段 `searchNetease(kw,50)` 后**只按专辑名精确过滤**，同名专辑（不同歌手/不同语种版本）会整页错。
建议：兜底路径强制带歌手（`resolveArtistId` 失败时用歌曲 `artistIds`）；`AlbumScreen` 的猜歌结果再用 `artistText` 过滤一道，并在标题下标注"匹配到的专辑"以便用户识别。

**I-11 封面解析器只支持合成键**（`picUrl:1354` + `nativePic:1484`）
`coverUrl` 在 `cover` 为空时会生成 `https://musicfree.local/api.php?types=pic&...`（虚拟 URL）。`CoverLoader` 会先用 `nativePic` 解析，而 `nativePic` 的 `decodeCoverKey` **只认 `ncm:` 前缀**。若 `picId` 是网易真实 picId（数值/`109951...`），`nativePic` 返回 null，随后 `download()` 直接去请求 `musicfree.local`（不存在）→ 必然失败，并被 `failed`/磁盘负缓存记住。
当前因为"网易条目都自带 cover"而未暴露，但 `playlistFirstCover`、`ArtistScreen` 的 `picUrl` 兜底路径仍可能踩到。另外 `CoverLoader` 这条路径没有负缓存（每次进页面都会重新尝试并失败），`ArtworkProvider` 则会把失败写进 `failed` 集合（本次进程内永久跳过）——两处行为不一致。
建议：`picUrl` 对非 `ncm:` 键直接返回空，或对网易 picId 拼真实图片域名（`https://p{N}.music.126.net/...` 不可靠，更稳妥是用 `songDetail`/`albumInfo` 拿 `picUrl`）。

**I-12 平台身份靠插件显示名推断**（`MusicFreePluginStore.primaryPlugins:90`、`MusicFreePlatforms.normalize:276`）
`primaryPlugins` / `isPrimary` / `label` 全部基于 `plugin.name`（来自仓库 index 的 `name` 或安装时的 displayName）。仓库改名（「网易云音乐 Pro」「QQ音乐(增强)」）或用户自定义命名会改变白名单判定 → 直接影响"能否切源""是否置灰"。
建议：安装时把 `probeMeta` 得到的 `platform` 落库（`MusicFreePlugin` 加 `platform` 字段），判定优先用它，显示名只用于 UI。

**I-13 切色/平台归属依赖内存运行态且无上限**（`actualPlatforms:1535`、`streamPlugins:1538`）
`actualPlatforms` 是 `mutableStateMapOf`，在 `Dispatchers.IO` 的 `resolveAutoStreamUrl` 里写入，键是 `id\1歌名`，**无上限、无淘汰**；`streamPlugins` 是 `ConcurrentHashMap` 同样无上限。
后果：长时间使用累积；`patchSongMetadata` 改名后键失配 → 平台标签/切源对号丢失；后台线程写 Compose 快照状态属于不推荐用法。
建议：统一改成 `ConcurrentHashMap` + 对外用 `StateFlow<Map>` 的只读快照；键去掉歌名（用 `id@br` 或 `id`），并加 512 条上限。

**I-14 歌词请求字段不全**（`pluginLyric:1148`）
`pluginLyric` 手工拼 `{id,title,artist,album,artwork,duration}`，**没有复用** `pluginItems` 里的原始条目，也没带 `platform`。部分插件 `getLyric` 依赖 `lyricId`/`albumId`/`acId` 等字段 → 直接失败，然后落网易/跨源匹配，多打 1–3N 次请求。
建议：优先 `pluginItemFor(song, plugin.id, platform)`（已有该函数），缺失字段再补。

**I-15 跨源歌词无负缓存**（`crossSourceLyric:1178`）
无词歌曲每次播放都会遍历其它启用音源，每个音源最多 3 次搜索；失败不记录。
建议：`: 记 `lyricMisses[songKey] = now`（30 分钟），并在 UI 上允许"重试歌词"。

**I-16 评论首屏遍历全部音源**（`comments:1273`）
`order` 里最后会追加所有启用音源，歌曲若在某源无评论，就会逐个打 `getMusicComments`。
建议：首屏最多试 3 个（直接音源 → 同源条目 → 网易），失败即返回空；或加"暂无评论"的空态而不是无限探。

**I-17 缓存上限调整可能静默失效**（`MediaCache.reloadForNewLimit:52`）
播放中改缓存上限直接 `return`，用户看不到任何反馈，新上限要等到"无歌曲在播"才生效。
建议：允许立即 `release()` + 重建（先 `stop` 播放会打乱体验，至少给个 Toast 说明"下次启动生效"）。

**I-18 下载扩展名判据过窄**（`Downloader:44`、`Mp3Metadata.probeAudio`）
只判 `fLaC` 与 MP3 帧同步，其它一律按 `.mp3` + `audio/mpeg` 落盘。插件返回 m4a/aac/opus 时文件扩展名与 MIME 都不对，部分播放器/系统媒体库读取失败。
建议：按下载响应 `Content-Type` 或 URL 后缀补 `.m4a/.ogg/.opus`，并写对应 MIME。

### P2

**I-19 死配置 / 死代码**
- `MusicSettings.searchSource` + `SEARCH_SOURCES`（聚合/网易/JOOX）+ `MusicLibrary.setSearchSource`：无 UI 入口、搜索不读，属于旧"聚合搜索"残留。
- `SearchRank`（117 行）：`rank`/`merge`/`SourceGroup` 零调用。
- `StreamApi.searchJoox`：只是 `searchSongs` 的别名，`shareUrl` 里的 `source == JOOX` 分支已成死分支。
- `StreamApi.parseSongsJson`：无调用点。
建议：要么接入（用 `SearchRank.merge` 做多源聚合，正好解决 I-07 的一部分），要么删掉，避免后续误读。

**I-20 标识/命名遗留**
`SOURCE_ENDPOINT = "https://musicfree.local/api.php"`、`GdStreamDataSource`、`GdStreamDataSource.Factory(http, webdavHttp)` 都是 GD 时代命名；`MediaCache` 实际已与 GD 无关。建议改名（`VirtualStreamDataSource` / `PluginStreamDataSource`），避免下一个维护者误解。

**I-21 `preferFirstAutoSource` 只覆盖五家而不校验"是否启用"**
`preferFirstAutoSource` 用 `primaryPlugins()` 生成顺序并直接塞进 `autoStates`；`resolveAutoStreamUrl` 会用 `enabledIds` 过滤，行为正确；但若五家**一个都没装**，`primary` 为空 → 保持默认全量顺序（可接受），而「切换音源」面板此时仍是空卡片（`SourceSwitchSheet` 直接渲染空列表）。
建议：面板空态给文案（"未安装内置音源"）或直接不显示切换按钮。

**I-22 无统一并发闸**
搜索 4 路并发、封面 16/主机、取链、prefetch、`warmShareUrl`、跨源歌词/评论同时可能有请求打到同一音源。
建议：`StreamApi` 增加按 `pluginId` 的信号量（2~3）与 200ms 去抖，插件调用本身已经在主线程串行，但 HTTP 是并行的。

---

## 13. 建议的修复顺序

1. **P0 立即修**：I-01（队列被替换）、I-04（`albumId` 落盘）、I-03（切音质只影响当前曲）、I-02（direct 失败兜底）。
2. **P1 第一轮**：I-08（可疑标记清除）→ I-07（选源上限 + 失败负缓存）→ I-06（统一匹配器）→ I-09（TTL）→ I-05（LRU）。
3. **P1 第二轮**：I-12（platform 落库）→ I-10（专辑兜底带歌手）→ I-14/I-15/I-16（歌词/评论请求收敛）→ I-11（封面解析器收口）。
4. **P2 清理**：I-19 ~ I-22。

预期收益（估算）：
- I-06 + I-07 + I-09 + I-08 组合，单曲平均请求数可从 ~10 降到 ~4（-50% 以上），且"切歌后前 2 秒"的网络抖动明显减少。
- I-04 + I-10 组合，专辑页从收藏/歌单进入时少 1–4 次搜索，错配率下降。
- I-01 修复后，换源不再毁队列，是体验层最直观的一处。

---

## 14. 附带说明：几处容易误判的实现

1. **`mediaFromPlugin` 的 `seen` 去重目前基本不生效**：首个合法 URL 会立即 `return`，`seen.add(url)` 只有在 URL 为空/非法时才继续循环。不要以为它省了请求。
2. **`GdStreamDataSource` 的 `open()` 里那次 `catch` 重试会把 `markSuspect` 一并留下**：重试成功后仍处于"直连"模式（见 I-08）。
3. **`prefetch` 对 `mfauto` 是"完整解析一次"**，不是"只拉一下 URL"：它会把匹配搜索也跑完，所以在流量上等价于提前播了一首。
4. **`sizedCover` 会给非网易封面也追加 `param=WyH`**：对 QQ/酷狗封面一般无害（参数被忽略），但会让生成的 URL 与插件原始 URL 不一致，排查时容易看花。
5. **`ArtworkProvider.failed` 是本进程内永久负缓存**：一次瞬时失败（例如弱网）会让该封面在本次前台生命周期内一直显示占位图。
6. **`CloudTags` 的 `missing` 集合也是永久负缓存**：云端文件标签读取失败一次，本次进程都不再尝试（重启才恢复）。

---

## 15. 待验证项（本机无设备，未实测）

| 项 | 状态 | 说明 |
|---|---|---|
| 各插件 `getMediaSource` 对 quality 的实际映射 | 未验证 | 192 档是否真返回 192kbps，取决于插件实现；UI 文案 `AudioQuality.bitrateText` 是写死的 |
| 插件是否返回 `expire`/`ttl` 字段 | 未验证 | 决定 I-09 能否按插件自适应 |
| `getLyric` 对"只带 6 字段"的实际成功比例 | 未验证 | 决定 I-14 的优先级 |
| `getPluginItem` 清空（2000 条）后的失败率 | 未验证 | 需要长会话压测（连续浏览 > 2000 条结果） |
| 切音质后下一首是否真的回落旧档 | 逻辑已确认 | `MediaItem` 里 `br` 写死，可直接在日志里看 URI |

---

## 附：快速索引（常用函数 → 文件:行）

| 能力 | 位置 |
|---|---|
| 搜索（单源） | `StreamApi.kt:388` `searchSongs` |
| 搜索源选择 | `StreamApi.kt:414` `selectedSearchPlugin` / `ui/search/SearchSourceFab.kt:70` |
| 插件条目 → Song | `StreamApi.kt:340` `songFromMusicItem` |
| 匹配（切源/电台） | `StreamApi.kt:455` `matchInPlugin`、`:472` `matchInEnabledSources`、`:493` `matchSongs` |
| 匹配（取链） | `StreamApi.kt:1638` `findPluginSong` |
| 智能选源 | `StreamApi.kt:1560` `resolveAutoStreamUrl`、`:1598` `advanceAutoSource`、`:1623` `preferFirstAutoSource` |
| 直接取链 | `StreamApi.kt:1787` `resolveStreamUrl`、`:1759` `mediaFromPlugin` |
| 虚拟 URI | `StreamApi.kt:1698` `streamEndpoint` |
| URL 缓存 | `StreamApi.kt:1683-1741` |
| 播放错误/换源 | `PlaybackController.kt:140/379/421` |
| MediaItem | `PlaybackController.kt:1018` |
| 数据源与缓存校验 | `MediaCache.kt:232` `GdStreamDataSource.open`、`:378` `LocalAwareDataSource` |
| 歌词 | `StreamApi.kt:1132`、`music/Lyrics.kt:158` `buildLyrics` |
| 封面 | `StreamApi.kt:1363/1484`、`music/CoverImage.kt:62`、`music/ArtworkProvider.kt:93` |
| 音源清单/白名单 | `MusicFreePlugin.kt:81/90/300` |
| 插件运行时 | `MusicFreeRuntime.kt:287/309/344/413` |
| 持久化字段 | `MusicLibrary.kt:966/983` |
