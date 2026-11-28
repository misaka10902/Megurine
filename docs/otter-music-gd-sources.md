# otter-music 音源接入链路研究

> 研究对象：`DJChanahCJD/otter-music` 2.7.10（commit `a5a5ea0`）
> 研究范围：**网易云（GD Studio 源，`source=netease`）** 与 **JOOX（GD Studio 源，`source=joox`）**
> 不研究对象：网易云官方源（`source=_netease`，走自建 `/music-api/netease` 适配器）
> 下载位置：`_local/otter-music`（已 gitignore，仅本地对照用）

---

## 一、结论速览

| 维度 | 网易云（GD 源 `netease`） | JOOX（GD 源 `joox`） |
| --- | --- | --- |
| 实现类 | `NeteaseProvider extends BaseMusicProvider` | `JooxProvider extends BaseMusicProvider`（**空类，5 行**） |
| 搜索 | 官方 `music.163.com/api/search/pc`（自家伪装） | GD `types=search&source=joox` |
| 歌手/专辑/评论/详情 | 官方 weapi | **无**（能力检测后 UI 直接隐藏入口） |
| 封面 | 搜索结果里直接带 CDN URL；兜底官方详情 | GD `types=pic` |
| 歌词 | 官方 `/weapi/song/lyric` | GD `types=lyric` |
| **音频流** | **GD `types=url&source=netease`** | GD `types=url&source=joox` |
| 本质 | **混血**：元数据走官方直连、音频走第三方代理 | **纯代理**：四个动作全部走 GD |
| 单点风险 | 音频仍完全依赖 GD → 代理挂了照样不能播 | 搜索/播放/封面/歌词全押在 GD 一家 |

一句话：**网易云 GD 源只是把「音频」外包给 GD，其余全部自建；JOOX 没有官方接口可直连，因此整条链路都是 GD 的透传封装。**

---

## 二、整体分层

```
UI（MusicSearchView / Player / NeteaseDetail …）
  └─ musicApi（统一门面，带缓存）
       └─ MusicProviderFactory.getProvider(source)   ← 按 source 字符串路由
            ├─ NeteaseProvider ─┬─ lib/netease/netease-api.ts（官方 weapi，直连 163）
            │                   └─ BaseMusicProvider.getUrl（GD 代理）
            ├─ JooxProvider ──── BaseMusicProvider（全走 GD）
            └─ …
                 └─ requestMusicApiJSON()（多端点 + 冷却 + 10s 超时）
                      └─ https://music-api.gdstudio.xyz/api.php?types=…&source=…
                         或 https://otter-music.pages.dev/music-api?…（自建 Hono 透传 + KV 缓存）
```

关键文件与行数：

| 文件 | 作用 |
| --- | --- |
| `src/lib/music-provider/interface.ts` | `IMusicProvider` 契约：`search/getUrl/getPic/getLyric` + 可选扩展能力 |
| `src/lib/music-provider/base-provider.ts` | **所有 GD 音源的基类**，四个方法各一次 HTTP 调用（44 行） |
| `src/lib/music-provider/factory.ts` | `source` → Provider 实例（单例 Map 缓存） |
| `src/lib/music-provider/utils.ts` | 拼 URL、加 `source`/`cookie`、超时、多端点轮询、`normalizeTrack` |
| `src/lib/api/config.ts` | 端点列表、失败冷却、自定义 API 地址 |
| `src/lib/music-api.ts` | 门面 + 缓存（URL 15 分钟 / 封面·歌词 7 天） |
| `src/lib/audio-resolver.ts` | 播放前解析真实 URL（本地下载 → 内存缓存 → 离线库 → 远端） |
| `src/lib/music-provider/providers/netease-provider.ts` | 网易云「混血」实现（103 行） |
| `src/lib/music-provider/providers/joox-provider.ts` | **只有一行 `source = 'joox'`** |

`JooxProvider` 全文（`providers/joox-provider.ts:1-5`）：

```ts
export class JooxProvider extends BaseMusicProvider {
  source = 'joox' as const;
}
```

也就是说 **JOOX 的全部接入逻辑 = `BaseMusicProvider` 那 24 行**，没有任何特化。

---

## 三、GD Studio API 的调用约定

### 3.1 请求形态

`utils.ts:41-59` 拼装，永远是 GET + query：

```
{apiBase}?types={search|url|pic|lyric}&source={netease|joox}&…&source={source}[&cookie=…]
```

| types | 参数 | 返回 |
| --- | --- | --- |
| `search` | `name`、`count`、`pages`（**从 1 开始**） | `RawApiTrack[]`（JSON 数组，不是对象） |
| `url` | `id`（= `url_id`）、`br`（128/192/320/999） | `{ url, br?, size? }` |
| `pic` | `id`（= `pic_id`）、`size` | `{ url }` |
| `lyric` | `id`（= `lyric_id`） | `{ lyric, tlyric? }` |

歌曲数组单条字段：`id / name / artist[] / album / pic_id / url_id / lyric_id / source`。
归一化在 `utils.ts:13-27`，只做三件事：`id` 转字符串、`artist` 保证是数组、`pic_id/url_id/lyric_id` 强制 https（`forceHttps` 只处理 `http://` → `https://`，**不处理 `//` 协议相对地址**）。

> 对比我们自己：`GdApi.parseSongsJson()` 同样只读这 8 个字段，且**额外**处理了 `//` 前缀（`GdApi.kt:162`）。这一点我们比 otter 稳。

### 3.2 多端点与冷却（这是最值得抄的一段）

`api/config.ts`：

- 默认端点池（`77-80`）：`["https://music-api.gdstudio.xyz/api.php", "{getApiUrl()}/music-api"]`
  即 **官方 GD 地址优先，自建 Cloudflare Pages 透传兜底**。
- 端点顺序（`103-112`）：不在冷却期的排前面，冷却中的垫底——**不是剔除，是降权**，保证全挂时仍会尝试。
- 失败冷却 5 分钟（`114-118`），成功即清除（`120-126`），状态存 localStorage。
- 轮询逻辑（`utils.ts:81-106`）：按顺序逐个 `try`，任一成功就 `markSuccess` 返回；全失败抛最后一个错误。

自建 `/music-api`（`functions/routes/music.ts:20-60`）是纯透传：把 query 原样转发到 GD，再套 Cloudflare KV 缓存；`source=_netease` 时才切到官方适配器。

### 3.3 超时与重试

| 层 | 值 | 位置 |
| --- | --- | --- |
| 单次 HTTP | 10 000 ms（AbortController） | `utils.ts:11, 61-79` |
| 搜索重试 | 2 次，间隔 800 ms | `base-provider.ts:12-16` |
| URL 重试 | 2 次，间隔 800 ms（仅在线时） | `audio-resolver.ts:21-33` |
| 网易官方接口 | 12 000 ms | `netease-api.ts:56` |

**只有搜索和 URL 有重试；pic / lyric 一次就放弃。** 这是合理的取舍（封面歌词失败了 UI 能兜），但 `pic` 失败后 `cachedFetch` 会把 `null` 之外的空结果也写盘吗？——不会，`cache.ts:121-128` 里 `fresh !== null` 才写盘，失败不会污染 7 天缓存。

---

## 四、网易云（GD 源）链路

### 4.1 搜索：走官方，不走 GD

`providers/netease-provider.ts:24-43`：

```ts
const res = await neteaseSearch(query, 1, page, count);   // type=1 单曲
const items = (res.data.result.songs || []).map(s => ({
  ...convertSongToMusicTrack(s, false),                   // 不带 privilege
  source: this.source,                                    // 改写为 "netease"
}));
return { items, hasMore: res.data.result.hasMore ?? (songCount > page*count) };
```

`netease-api.ts:445-482` 的实际请求：

- `POST https://music.163.com/api/search/pc`，`application/x-www-form-urlencoded`
- body：`s=<关键词>&type=1&offset=(page-1)*limit&limit=count`
- 伪装头（`netease-api.ts:89-113`）：`Cookie: os=pc; appver=2.9.7; mode=31; <游客或登录态>`，`User-Agent` 用 PC UA，**未登录时随机国内 IP 写 `X-Real-IP` / `X-Forwarded-For`**（`buildCookie` + `getIpForRequest`，`72-79`）。
- 原生端用 `CapacitorHttp`（`crossFetch:150-172`），因为 WebView 拿不到 `Set-Cookie`；Web 端用 fetch。

**注意：这一路没有 try/catch，也没有回退到 GD 的 `types=search`。** 官方接口被墙/被限流时，网易云 GD 源的搜索直接抛错，UI 只弹「搜索失败」，而 GD 明明有能力兜（`source=netease&types=search` 是可用的）。**这是 otter 的一个明显缺陷**——也是它 `source=netease` 命名容易误导的地方：叫「GD 源」，搜索其实一点 GD 都没用。

### 4.2 元数据：全部官方

`convertSongToMusicTrack`（`netease-api.ts:951-992`）把官方歌曲对象映射成统一 `MusicTrack`：

| 字段 | 来源 | 备注 |
| --- | --- | --- |
| `id` / `url_id` / `lyric_id` | `song.id` | 三者相同，都是网易数字 ID |
| `pic_id` | `album.picUrl` | **是全 URL**（`p1.music.126.net/...`），不是 ID |
| `artist` / `artist_ids` | `ar[].name` / `ar[].id` | |
| `album` / `album_id` | `al.name` / `al.id` | |
| `privilege` | 不写（`includePrivilege=false`） | 所以 GD 源的灰歌**不带试听/付费角标** |

- 歌词：`getLyric`（`provider:56-68`）→ `netease-api.ts:551-571`，`POST /weapi/song/lyric`（`lv=-1&tv=-1`），`cachedFetch` 7 天。
- 封面：`provider:45-54` → 官方 `getSongDetail` → `al.picUrl + "?param=800y800"`。
  **但这一路基本不会触发**：`music-api.ts:161` 有短路 `if (idOrUrl.startsWith("http")) return idOrUrl`，而搜索结果 `pic_id` 已经是 http 全 URL → 直接当封面用，省一次请求。`provider.getPic` 只对「从别处导入、pic_id 不是 URL」的曲目生效。
- 评论/歌手/专辑详情：`getComments/getArtistDetail/getAlbumDetail` → 官方 weapi（`provider:70-86`），这也是 UI 里「歌手/专辑/评论」入口对网易云可见的原因。

### 4.3 音频：这里才真正走 GD

`NeteaseProvider` **没有重写 `getUrl`**，所以落到 `base-provider.ts:22-25`：

```
GET https://music-api.gdstudio.xyz/api.php?types=url&source=netease&id=<url_id>&br=<quality>
→ { url: "https://m701.music.126.net/…/xxx.mp3" }
```

即：**同一个「网易云」音源下，搜索/歌词/封面直连 163，音频却要绕道第三方代理**。代理侧拿到真实直链后由客户端直接播放（不再二次代理，除非网络层失败触发 proxy fallback）。

### 4.4 网易云 GD 源链路小结

```
搜索  → 163 /api/search/pc（官方，伪装 Cookie+IP）
歌词  → 163 /weapi/song/lyric（官方）
封面  → pic_id 已是 163 CDN URL（短路）；异常时 163 song/detail
评论/歌手/专辑 → 163 weapi（官方）
音频  → GD ?types=url&source=netease&br=（第三方）
```

---

## 五、JOOX（GD 源）链路

### 5.1 四个动作，四次 GET，全部走 GD

`BaseMusicProvider`（`base-provider.ts:8-44`）：

```ts
search  → {types:'search', name, count, pages} + source=joox   // 结果 normalizeTrack
getUrl  → {types:'url',  id: track.url_id, br}                 // 默认 192
getPic  → {types:'pic',  id: track.pic_id, size}                // 默认 800
getLyric→ {types:'lyric',id: track.lyric_id}                   // {lyric, tlyric}
searchArtist/searchAlbum → 直接复用 search（因为没有歌手/专辑接口）
```

### 5.2 能力边界（由能力检测驱动 UI）

`interface.ts` 把扩展能力全设为可选；UI 用 `provider.xxx` 是否存在来决定入口显不显示：

- `MusicTrackMobileMenu.tsx:144,190`：`(provider.getArtistDetail || provider.getAlbumDetail)` 才显示「查看歌手/专辑」。
- JOOX 只实现了 `searchArtist/searchAlbum`（还是搜索复用），**没有 `getArtistDetail / getAlbumDetail / getComments / getSongDetail`** → 菜单里这些入口直接不渲染，不会出现「点了报错」。

这是一种很干净的降级方式：**用「方法是否存在」当能力开关**，比维护一张 `source → capabilities` 表更省事，也不会漏配。

### 5.3 分页语义

`base-provider.ts:19`：`hasMore: items.length === count`。

- GD 的 `pages` 从 1 开始，越界返回 `[]` → `hasMore=false`，行为正确。
- 但如果**最后一页正好满 count**，会多请求一次空页才停。可接受，不是 bug。
- 对比我们自己：`MusicApi.loadMoreSongs` 用「网易是否还有下一页」当全局 `noMore`，会**连带截断 B 站分页**（`docs/api-integration-review.md` P1 第 3 条）。otter 用「本次返回条数」判断，天然没有跨源耦合问题。

### 5.4 播放链路（网易/JOOX 共用）

`audio-resolver.ts:43-105` 的优先级：

```
1. 原生端已下载文件（download-store 有 uri）
2. 内存/持久化 URL 缓存（url-cache-store，key = source:id:quality，TTL 15min）
3. 离线库快照（offline-store，带 trackSource 校验，防跨源同 ID 命中）
4. 远端：musicApi.getUrl → provider.getUrl → GD types=url（2 次重试，800ms）
```

解析出的 URL 随手写回 `url-cache-store`。**同一份 URL 其实有两条缓存**：`music-api.getUrl` 里的 `cachedFetch`（15 分钟，Cache API 磁盘）和 `url-cache-store`（15 分钟，IndexedDB）——功能重复，只是 key 维度不同（前者含 `br`，后者含 `quality`）。属于历史遗留冗余。

播放失败时（`useAudioTrackLoader.ts:230-300`）：

```
播放失败
 ├─ 本地文件失效？→ 删下载记录 → 转在线播放
 ├─ 网络层错误 && enableProxyFallback？→ 换成 {apiBase}/proxy?url=<原直链> 重试一次
 ├─ 删离线快照 + 删 URL 缓存
 ├─ enableAutoMatch？→ 换源搜索（见 §7）
 └─ 仍失败 → recordFail(source) → 跳下一首
```

### 5.5 音质

全局四档：`128 / 192 / 320 / 999`（`lib/utils/quality.ts:1-6`），**默认 192**（`ui-slice.ts:86`），对所有音源一视同仁地透传给 GD 的 `br`。

- **没有「按音源能力映射」**：JOOX 若拿不到 999（无损），GD 会返回 `url: null` → `EMPTY_URL` → 重试 2 次 → 换源/跳曲。**没有降档重试**。
- 单一码率音源（local/bilibili/podcast/higequ/jamendo）在切音质时被 `skipQualityReload` 列表显式跳过（`useAudioTrackLoader.ts:138-145`），避免无意义重载。

---

## 六、缓存矩阵

| 数据 | 缓存位置 | TTL | 位置 |
| --- | --- | --- | --- |
| 搜索 | 无（仅 abort + 去重） | — | `MusicSearchView.tsx:232-300` |
| 音频 URL | Cache API 磁盘 + IndexedDB store | 15 min | `music-api.ts:18`、`url-cache-store.ts:29-30` |
| 封面 | Cache API | 7 天 | `music-api.ts:16, 156-180` |
| 歌词 | Cache API | 7 天 | `music-api.ts:184-200` |
| 网易详情 | Cache API | 7 天 | `netease-api.ts:573-586` |
| 播放列表/榜单 | Cache API | 1 天 | `netease-api.ts:49-50` |
| 端点健康 | localStorage | 5 min 冷却 | `api/config.ts:28` |
| 音源健康分 | IndexedDB | 滑动窗口 20 条 | `store/source-quality-store.ts:53-62` |

15 分钟 URL TTL 是个经过权衡的值：GD 返回的直链通常 1–2 小时有效，15 分钟足够「切歌/回切不重复请求」，又能保证「放一会儿再回来」时不会拿到死链。

---

## 七、换源（自动匹配）链路

`audio-match.ts:79-234`，播放失败时的兜底：

1. 候选源 = 已启用源 − 当前源 − 本次已试过（`ctx.tried`），可按 `getAutoMatchPredicate/Query/Count/Ranker` 让各源自定义（例如 B 站改关键词、加大 count）。
2. 查询词固定 `${name} ${artist[0]}`。
3. 单源内打分（`22-56`）：歌手集合完全一致 +100、有一个交集 +40、歌名归一化相同 +100、简繁转换后相同 +50、原始位次 `20-i`。
4. 谓词先卡 `isNameMatch + isArtistMatch`，再排序取第一。
5. 成功后**清掉目标源的 URL 缓存**（避免复用试听片段），再回写队列/歌单/收藏。

---

## 八、与 Megurine 的对照

| 维度 | otter-music | Megurine（当前） | 判断 |
| --- | --- | --- | --- |
| 端点 | 双端点池 + 5 min 冷却降权，可自定义 | 单一 `settings.apiBase`，**无 UI 入口** | **otter 明显更好，可抄** |
| 音频 URL TTL | 15 min，过期即重解析 | 统一 12 h（B 站直链约 2 h 就失效） | otter 思路对；我们应按源分档 |
| 搜索回退 | 网易官方失败**不**回退 GD | 官方空/失败 → `nativeSearch` 兜底 | **我们更好** |
| `cookie` 透传 | 代码读 `cookie:<source>`，**全仓无写入点** | 无 | otter 是死代码，别抄 |
| 预取 | 播到剩 10 s 预解析下一首 + 预热 SW 缓存 | 无 | **可抄（收益最大）** |
| 能力门控 | 方法存在性检测 | 硬编码 `isBili` 判断 | otter 更可扩展 |
| 音质 | 单档透传，无降档 | 单档透传 | 都缺降档重试 |
| 换源打分 | 艺人 100 / 交集 40 / 名 100 / 简繁 50 / 位次 20-i | `SearchRank` 相似度阈值 | 可互参：把「简繁+位次」补进 `SearchRank` |
| 封面缓存 | Cache API 7 天 | 磁盘 + `CloudTags` | 各自取舍 |
| 协议相对 URL | **未处理 `//`** | 已处理（`GdApi.kt:162`） | **我们更好** |

### 8.1 值得移植的三件事

1. **端点池 + 冷却**：`getOrderedMusicApiUrls` 那 20 行。我们现在 `apiBase` 改一次要重装，且代理挂了没有任何退路——这是上一轮文档里标的 P0「代理即单点」。最小实现：`apiBase` 拆成 `List<String>`，失败 5 分钟内降到队尾，成功清零，状态存 prefs。
2. **首播后预解析下一首**：otter 在剩余 10 s 时触发，我们可以在「起播成功」回调里串行解析 `queue[index+1]`，写入 `StreamUrlCache`。这能把切歌延迟从「一次 GD 往返（最坏 8s×2）」降到 0。
3. **能力门控显式化**：把「B 站有没有评论/下载/歌词」这类判断从散落的 `isBili` 收成一张能力表（或 `MusicSource` 接口），以后加 JOOX/QQ 不用再改 UI。

### 8.2 不要抄的地方

- **网易 GD 源「搜索直连官方、音频走代理」的混血结构**：otter 这么写是因为它要同时支持 `_netease` 官方源；我们只有一条网易链路，混血只会让「代理挂了搜索还能用但播放不能」的故障表现更难解释。
- **`hasMore = items.length === count`**：对单源够用，但我们是多源聚合翻页，必须保持「按源独立游标」。
- **双层 URL 缓存**：key 维度还不一致，排查问题时会互相打脸。

---

## 九、JOOX 特有风险（如果我们要接）

| 风险 | 说明 | 建议 |
| --- | --- | --- |
| 无官方接口 | 只能靠 GD 透传，GD 一挂即全线不可用 | 端点池 + 明确失败文案 |
| 无详情/评论 | 歌手页、专辑页、评论面板都不可用 | 用能力表隐藏入口，别让用户点了空转 |
| 无试听/付费标识 | GD 不返回 privilege | 播放失败即换源，不指望前置判断 |
| 音质档位不明 | 999 可能返回 null | 加降档阶梯 999→320→192→128 |
| 直链时效 | JOOX 直链通常比网易更短 | URL TTL 建议 ≤10 min，且失败强制 `forceRefresh` |
| 歌名/艺人格式 | JOOX 常见「歌名 (Live)」等后缀，跨源匹配易失配 | 复用 `SearchRank` 的归一化 + 简繁转换 |

---

## 十、附：关键代码索引

| 关注点 | 文件:行 |
| --- | --- |
| Provider 契约 | `src/lib/music-provider/interface.ts:8-75` |
| GD 四件套 | `src/lib/music-provider/base-provider.ts:11-43` |
| URL 拼装 / cookie 注入 | `src/lib/music-provider/utils.ts:41-59` |
| 多端点轮询 | `src/lib/music-provider/utils.ts:81-106` |
| 端点池 / 冷却 | `src/lib/api/config.ts:77-126` |
| 网易搜索（官方） | `src/lib/netease/netease-api.ts:445-482` |
| 网易歌词（官方） | `src/lib/netease/netease-api.ts:551-571` |
| 网易字段映射 | `src/lib/netease/netease-api.ts:951-992` |
| 网易 GD Provider | `src/lib/music-provider/providers/netease-provider.ts:19-103` |
| JOOX Provider | `src/lib/music-provider/providers/joox-provider.ts:1-5` |
| 门面缓存 | `src/lib/music-api.ts:18, 126-200` |
| 播放 URL 解析 | `src/lib/audio-resolver.ts:43-105` |
| 播放容灾 | `src/hooks/useAudioTrackLoader.ts:230-300` |
| 预加载 | `src/hooks/useAudioPreloader.ts:8-9, 55-90` |
| 换源打分 | `src/lib/audio-match.ts:22-56` |
| 自建 GD 透传 | `functions/routes/music.ts:20-60` |

---

*本文只做代码事实梳理，未修改 Megurine 任何代码。*
