# Megurine 加载性能调研：为什么同一套 API 比 otter music 慢

调研对象：

- 本项目：`app/src/main/java/moe/megurine/music/`（Kotlin + Compose + media3）
- 参照：`C:\Users\misaka10902\Downloads\otter-music-main\otter-music-main`（React + Capacitor + 浏览器 fetch）
- 两边默认 API 完全一致：`https://music-api.gdstudio.xyz/api.php`

结论先说：**慢的根因不在音频缓存（media3 SimpleCache 与 otter 的 stream cache 等价，这块不是瓶颈），而在网络层的三件事——连接不复用、URL/列表缓存只在内存、专辑入口多绕 2~3 次串行请求。** 附带还有重试策略和"每请求随机 Cookie"两个放大项。

---

## 一、对比总表

| 维度 | otter music | Megurine（现状） | 影响 |
|---|---|---|---|
| HTTP 传输 | 浏览器 `fetch`，HTTP/2，连接池复用、DNS/会话复用 | `HttpURLConnection`，**每次请求结束 `disconnect()`** | 每个请求都可能重新 TCP+TLS 握手，100~500ms 起步 |
| 播放地址缓存 | zustand `persist` + IndexedDB 落盘，TTL 15min，**重启仍在** | `ConcurrentHashMap` 纯内存，TTL 20~90min，**进程死即失效** | 冷启动/隔天再点歌，每次都要重新 resolve |
| 专辑/歌单详情缓存 | 组件级 + IDB + Service Worker | 内存 `HashMap`，仅 32 条专辑 / 8 个歌单，超了整表 clear | 二次进入仍走网络 |
| 重试策略 | 每个 API 域名 **1 次**尝试，失败立刻换下一个，无 sleep | `repeat(2)` + **`Thread.sleep(300)`**，再换下一个 endpoint | 最坏情况多 600ms 且多两次冷连接 |
| 请求身份 | 固定 cookie（`cookieOf(source)` 随参数带上，稳定） | 每次请求**随机生成** `_ntes_nuid` / 随机 `X-Real-IP` | 服务端无法复用会话，风控可能额外校验 |
| 专辑页取数 | 列表项自带 album id，直接 `getAlbumDetail(id)`，1 次请求 | 无 id 时 `songDetail` → `resolveAlbumId(搜索)` → `albumInfo`，**3 次串行** | 专辑页首屏最差情况 3 个 RTT 叠加 |
| 图片 | 磁盘 `.cache` + SW 缓存，URL 直连 | 内存 LRU 24MB + 磁盘 LRU（有），但下载走同一个 `HttpClient`（冷连接），且失败会 `delay 0.7s/1.4s` 重试 3 次 | 封面"一张一张慢慢冒出来" |
| 音频数据缓存 | stream cache（可配容量）+ 离线歌单 | media3 `SimpleCache` + LRU 淘汰 | 持平，不是瓶颈 |
| 预取 | 预取下一首 URL + 必要时预取媒体 | `prefetchNext()` 只预取**下一首 URL**，不预取媒体字节 | 切歌仍要等首包 |

---

## 二、逐条根因（含代码证据）

### 1）致命项：每个请求都 `disconnect()`，等于全程没有连接复用

`music/HttpClient.kt`：

```kotlin
} finally {
    conn?.disconnect()
}
```

`disconnect()` 会把底层 socket 从 keep-alive 池里摘掉。结果是**所有非 WebDAV 请求（搜索、专辑、歌单、榜单、歌词、封面、播放地址）都是"一次请求 = 一次 TCP + TLS 握手"**。

在 4G/弱网下 TLS 握手 200~600ms；一屏榜单 12 张封面 + 1 个列表接口 + 若干详情，串起来就是几秒的体感差。otter 在浏览器里同一个连接发几十个请求，只有第一个付握手成本。

> 这是"同一套 API 却明显更慢"最直接的解释，也是改动成本最低的一项。

### 2）播放地址缓存不落盘：冷启动必慢

`music/StreamApi.kt`：

```kotlin
private val urlCache = ConcurrentHashMap<String, UrlEntry>()
```

- TTL 设计没问题（netease 45min），但**只在内存**。用户杀掉应用、系统回收进程、隔几小时再打开 → 缓存全空 → 每首歌都要先 `types=url` 解析一次才能起播。
- otter 的 `src/store/url-cache-store.ts` 用 `persist(..., idbStorage)` 落 IndexedDB，并注明"签名直链时效不一，仅作会话内加速"，重启后仍命中。
- 表现：**首播等 1~2 秒白屏/转圈**，切歌偶尔也慢（`prefetchNext` 只对"下一首"生效，跳歌就没了）。

### 3）专辑页多绕两跳（3 次串行请求才出内容）

`ui/screens/DetailScreens.kt` 专辑页 `LaunchedEffect`：

```kotlin
if (id.isBlank() && songId.isNotBlank()) { id = songDetail(songId)?.albumId }
if (id.isBlank()) { id = resolveAlbumId(albumName, artistName) }   // 内部是官方搜索，最多 2 个关键词串行
val info = albumInfo(id)                                          // 再 1 次，还有 weapi 兜底
```

- `resolveAlbumId` 内部：`for (kw in queries) { officialSearchRaw(...) }`，最多两次完整搜索请求（每次还带上一节说的冷连接）。
- 只有当路由里带了 `albumId` 才走 1 次请求的"快路径"；从歌曲"更多"菜单、搜索结果、播放页歌手/专辑文案进入时，`albumId` 经常是空的。
- otter 的列表数据天然携带 album id，点开就是 `getAlbumDetail(id)` 一次到位。

### 4）详情缓存是"内存 + 很小 + 整表清空"

```kotlin
if (albumInfoCache.size > 32) albumInfoCache.clear()
if (playlistTracksCache.size >= 8) playlistTracksCache.clear()
```

- 清空策略是 `clear()` 而不是 LRU 淘汰，热门条目会被冷门条目挤掉整表。
- 无磁盘层：**应用重启后所有专辑/歌单都要重新拉**。
- 榜单页、歌单页同理（`trendCache` 也只有内存）。

### 5）重试策略把等待时间翻倍

`gdGet`：

```kotlin
for (endpoint in orderedEndpoints()) {
    repeat(2) { attempt ->
        val body = HttpClient.text(...)
        if (body != null) { ...; return body }
        if (attempt == 0) Thread.sleep(300)   // 阻塞线程，还占着 Dispatchers.IO
    }
    markEndpointFailure(endpoint)
}
```

- 失败路径：`2 个 endpoint × 2 次 + 300ms sleep` = 最多 4 次冷连接 + 600ms 纯等待。
- otter `requestMusicApiJSON`：每个 base 只试 1 次，异常立刻换下一个 base，无 sleep，且全程 `AbortSignal` 可控超时。
- `Thread.sleep` 还会占住 IO 线程，高并发时把 `Dispatchers.IO` 的 64 线程池拖满。

### 6）每请求随机 Cookie / 随机 IP，主动放弃服务端会话

```kotlin
private fun visitorCookie(): String {
    val nuid = (0 until 32).map { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")
    return "os=pc; appver=2.9.7; ...; _ntes_nuid=$nuid; ..."
}
...
"X-Real-IP" to fakeIp(), "X-Forwarded-For" to fakeIp(),
```

- 每次都是"新访客"，服务端/CDN 侧无法命中任何会话级缓存，部分接口还会触发额外校验分支。
- otter 是稳定 cookie（`cookieOf(source)`），一次登录态长期复用。

### 7）封面：重试与去重

`music/CoverImage.kt` + `NetCover`：

- 好的一面：内存 LRU 24MB + 磁盘 LRU + 原子写 + 解码尺寸限制，这些都不比 otter 差。
- 差的一面：
  - 下载走同一个 `HttpClient`（见第 1 条），N 张封面 = N 次握手；
  - 失败重试 `repeat(3) { delay(700 * attempt) }`，同一张冷图最坏要 2.1s 才放弃（视觉上是"图一直在转圈"）；
  - 没有 in-flight 去重：同一 URL 被多个卡片/多个页面并发请求时会重复下载同一张图。

### 8）预取只到 URL，不到字节

```kotlin
private fun prefetchNext() { ... scope.launch { StreamApi.prefetch(song, currentBr) } }
suspend fun prefetch(song: Song?, br: Int) { ... resolveStreamUrl(...) }   // 只解析地址
```

otter 的 stream-cache + 离线歌单会真正把音频前几 MB 落盘。所以"下一首"在我们的实现里仍然要等首包。

---

## 三、建议的改法（按性价比排序，供你决策）

### P0（改动小、收益最大，建议先做）

1. **把 `HttpClient` 换成全局单例 `OkHttpClient`**
   - 项目里已经依赖 `okhttp:3.14.9`（WebDAV 在用），直接复用：共享 `ConnectionPool`、`Dispatcher`、HTTP/2、gzip、连接复用。
   - 保留现有 `HttpClient.text/post/bytes/downloadTo/finalUrl` 的函数签名，只替换实现，调用方零改动。
   - 预期：连续请求从"每次 1 个 RTT 握手"降到"1 次握手 + 后续 ~0"，列表页/封面墙体感提升最明显。

2. **去掉 `Thread.sleep(300)` 与 `repeat(2)`**
   - 改为每个 endpoint 1 次，失败立即换下一个；超时用 `withTimeout` 或 OkHttp 的 `callTimeout`。
   - 预期：失败路径最坏等待从 ~600ms+N 次握手降到 1 次超时。

3. **URL 缓存落盘**（对应 otter 的 `url-cache-store`）
   - 用一个小的 JSON/DataStore 存 `source@id@br -> url + at`，启动时载入，TTL 逻辑不变。
   - 预期：冷启动第一首歌不再等解析，切歌也更快。

### P1（中等改动，收益明确）

4. **专辑页快路径**：所有能拿到 `albumId`、`songId` 的入口都传过去；`resolveAlbumId` 作为最后兜底，且把搜索与 `albumInfo` 并行/缓存命中优先。
5. **详情缓存换 LRU + 落盘**：`LinkedHashMap` 带容量淘汰（不要 `clear()`），并把最近 N 个专辑/歌单序列化到 `cacheDir`。
6. **固定 visitor cookie**（或按 source 持久化一份），去掉随机 `X-Real-IP`。
7. **封面 in-flight 去重 + 缩短失败重试**（3 次/2.1s → 2 次/0.6s），失败不落盘这一点保持现状。

### P2（可选）

8. **媒体字节预取**：在 `prefetchNext` 里对 `CacheDataSource` 做一次 1~2MB 的 range 预热，而不是只解析 URL。
9. **统一走一个 `AppHttp` 层做请求合并**（相同 URL 并发只发一次），列表快速切换时收益明显。

---

## 四、结论

- **缓存机制有关系，但不是主因**：media3 `SimpleCache` + 封面磁盘缓存已经够用；真正缺的是"URL 与列表的持久化缓存"。
- **主因是网络层实现**：`HttpURLConnection` + 每次 `disconnect()` 让每个请求都从握手开始；相比之下 otter 的浏览器 fetch 天然连接复用、且有 IDB 持久化缓存与更克制的重试。
- 如果只允许改一处：**把 `HttpClient` 换成复用连接的 OkHttp 单例**（P0-1），这一项就能解释并消掉大部分"同一套 API 却更慢"的体感差。
