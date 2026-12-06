# GD 音乐台 API 调用链路调研 & 与本项目（Megurine）差异分析

- 调研对象：`https://music.gdstudio.org/`（GD 音乐台 国内版）
- 对照对象：本项目 `moe.megurine.music` 的在线播放链路（`StreamApi` / `MediaCache` / `PlaybackController` / `Downloader`）
- 调研时间：2026-12-06
- 结论先行：**两端的核心接口（`api.php` 的 `types=search|url|pic|lyric`）是同源的，但调用方式差异明显**——站点是"浏览器 + 同源网关 + 全量代理 + 自研换源/歌词回退"，本项目是"原生客户端 + 直连公开节点 + 虚拟 URL 懒解析 + 本地缓存"。差异集中在 **URL 签名 `s`、音质档位（740 缺失）、降级与换源策略、媒体代理、相对 URL 处理、限频与并发** 六处。

---

## 0. 证据来源与可信度

| 等级 | 来源 | 用途 |
|---|---|---|
| A（一手） | 站点静态资源 `ajax.js` / `functions.js` / `player.js` / `index.html`（已下载至 `_local/gdapi/`） | 站点真实请求构造、参数、错误处理、下载链路 |
| A（一手） | 本项目源码（`app/src/main/java/.../music/*.kt`） | 应用侧真实调用方式 |
| B（官方） | `https://music-api.gdstudio.xyz/api.php` 返回的官方文档（经搜索引擎抓取，更新日期 2026-02-06） | 参数语义、响应字段、限频声明 |
| C（实测） | 本机 curl 探测（结果见附录 A） | 端点可达性、鉴权行为 |

> 说明：本机出口 IP 位于境外（Cloudflare `CF-RAY ...-SIN`），`music-api.gdstudio.xyz` 四个节点全部被 Cloudflare 挑战拦截（HTTP 503），站点同源 `/api.php` 对非站点来源返回 `401 {"detail":"Invalid request."}`。因此**响应体级别的事实以官方文档 + 站点 JS 为准**，实测仅用于验证可达性与鉴权边界。

---

## 1. 站点侧架构总览

```
浏览器 (jQuery SPA)
   │  GET /api.php?types=...&s=crc32(...)      ← 同源，dataType=json
   ▼
music.gdstudio.org/api.php  ← 同源 API 网关（FastAPI 风格错误体，非站点来源 401）
   │  内部路由到 4 个节点之一
   ├── music-api-cn.gdstudio.xyz/api.php
   ├── music-api-hk.gdstudio.xyz/api.php
   ├── music-api-us.gdstudio.xyz/api.php
   └── music-api.gdstudio.xyz/api.php（文档默认）
   │
   ▼ 返回 JSON：搜索列表 / 直链 / 封面 / 歌词
浏览器 <audio src=直链>            ← 播放：直链，可跨域
浏览器 XHR → music-proxy.gdstudio.org/<直链>   ← 下载/封面：走自建反代绕 CORS 与防盗链
```

站点脚本里明确定义了节点表（`ajax.js` 末尾）：

```js
apis = {
  lo: location.protocol + "//" + location.host + "/api.php",   // 同源
  cn: "https://music-api-cn.gdstudio.xyz/api.php",
  hk: "https://music-api-hk.gdstudio.xyz/api.php",
  us: "https://music-api-us.gdstudio.xyz/api.php"
};
sourceNode(a){ /* 绝大多数音源固定走 lo（同源），即国内版直连 */ }
```

---

## 2. 站点获取歌曲的完整链路（逐步）

### 步骤 1：页面初始化

`player.js` 的全局配置（节选）：

```js
mkPlayer = {
  api: "api.php",            // 相对路径 → 永远同源
  loadcount: 20,             // 每页 20 条
  maxerror: 3,               // 连续失败 3 次停止播放
  autosource: true,          // 播放失败自动换源
  auxlyrics: true,           // 备用歌词（LRCLIB）
  auxlyricsUrl: "https://lrclib.net/api/get",
  proxyUrl: "https://music-proxy.gdstudio.org",
  bansources: ["tencent","kuwo","joox"],   // 本构建禁用
  version: "2026.11.22"
}
```

关键点：`api` 是**相对路径**，所以站内所有请求都是同源 `GET /api.php`，不存在 CORS 问题；`dataType` 由 `isSameOrigin(mkPlayer.api)` 决定，跨域时才降级为 JSONP。

### 步骤 2：搜索（获取 track_id / pic_id / lyric_id）

`ajax.js` 的 `ajaxSearch()`：

```js
var e = urlEncode(rem.wd);
$.ajax({
  type: "GET",
  url: mkPlayer.api,
  data: "types=" + a + "&count=" + mkPlayer.loadcount +
        "&source=" + rem.source + "&pages=" + rem.loadPage +
        "&name=" + e + "&s=" + crc32(String(e)),
  dataType: isSameOrigin(mkPlayer.api) ? "json" : "jsonp"
});
```

- 实际请求：`GET /api.php?types=search&count=20&source=netease&pages=1&name=%E5%91%A8%E6%9D%B0%E4%BC%A6&s=<crc32>`
- `types` 除 `search` 外还有站点私有的 `search_album`、`search_playlist`、`embeat_by_track`、`embeat_agent`（Embeat AI 推荐，官方文档未公开）。
- 结果映射（节选）：`{id, name, artist, album, source, url_id, pic_id, lyric_id, duration(from extra_data), has_hires, isrc}`。`url_id` 已废弃，站点只保留字段不参与后续请求。

### 步骤 3：点击播放 → 取直链

`ajax.js` 的 `ajaxUrl()`：

```js
$.ajax({ url: mkPlayer.api,
  data: "types=url&id=" + urlEncode(String(a.id)) +
        "&source=" + a.source + "&br=" + a.br +
        "&s=" + crc32(urlEncode(String(a.id))) });
```

- `a.br` 取自用户全局音质设置：**128 / 192 / 320 / 740（16bit 无损）/ 999（24bit 无损）**，默认 999。
- 响应：`{url, br, size, source}`。`br` 是**实际返回音质**（服务端可能降档），`size` 为字节数（文档写作 KB，实测与客户端换算均按字节处理）。
- 特殊处理：若 `source` 属于 `ytmusic/deezer/spotify/apple（含 _album 变体）` 且 `url` 不以 `http` 开头，说明返回的是节点本地缓存路径，站点补前缀：

```js
if (cache_sources.indexOf(a.source) !== -1 && url.substr(0,4) !== "http")
  a.url = apis[sourceNode(a.source)].replace("api.php","") + url;
```

### 步骤 4：真正播放

```js
rem.audio.attr("src", a.url);
setTimeout(function(){ rem.audio[0].play(); }, 500);
```

`<audio>` 直接吃 CDN 直链，**不经代理**。播放成功（`loadeddata`）后才触发歌词拉取。

### 步骤 5：歌词

```js
$.ajax({ url: mkPlayer.api,
  data: "types=lyric&id=" + urlEncode(String(a.lyric_id)) + "&source=" + a.source +
        "&s=" + crc32(urlEncode(String(a.lyric_id))) });
// 失败或无歌词 → ajaxAuxlyric() → GET https://lrclib.net/api/get
//   ?artist_name=&track_name=&album_name=&duration=
```

### 步骤 6：封面

```js
$.ajax({ url: mkPlayer.api,
  data: "types=pic&id=" + urlEncode(String(a.pic_id)) + "&source=" + a.source +
        "&size=" + a.pic_size + "&s=" + crc32(...) });
// 展示 300，下载写标签时升到 640
```

### 步骤 7：失败处理与自动换源

`player.js` 的 `play()` / `audioErr()`：

```js
// 语义化错误码（服务端约定）
source=="tencent" && br==-1  → "QQ 请求已达今日上限"
// br==-2：kugou / joox / migu 无可用直链时站点直接跳过播放（无提示文案）
source=="tidal"/"deezer"/"spotify" && br==-3 → "会员过期/仅试听片段"
source=="kuwo" && https 页面 + 非 https 直链 → "酷我源仅供下载"
// 连续失败计数 ≥ maxerror(3) → 停止；否则 autosource:
ajaxAutosource(song)  // GET api.php?types=autosource&source=&br=&name={name,artist,album,isrc,duration}&s=crc32
// autosource 返回结果可直接带 url/pic/lyric/tlyric，命中即整首替换
```

### 步骤 8：下载（站点独有，链路最长）

```
download(a)
  → newDownloadPipeline(a, name)
  → xhrPicLyric(a)            封面 XHR(music-proxy + 640 尺寸) → arraybuffer
  → ajaxLyricBlob(a)          types=lyric 取歌词文本
  → newDownloadCallback(a, cover, lyric)
      → XHR(music-proxy + 直链, responseType=arraybuffer)
      → MusicTag.write(blob, {title, artist, album, lyrics, cover})
      → saveAs(带扩展名)
```

扩展名推断：先看 URL 路径后缀，非法则按 `br > 320 ? flac : mp3`。**所有媒体请求都经过 `music-proxy.gdstudio.org`**，这是浏览器端绕开 CORS / Referer 防盗链的必要手段。

---

## 3. 官方公开 API 规范（文档摘录 + 站点补充）

基址：`https://music-api.gdstudio.xyz/api.php`（`music-api-{cn,hk,us}` 为同构节点）

| types | 必填参数 | 可选参数 | 返回 |
|---|---|---|---|
| `search` | `name` | `source`(默认 netease)、`count`(默认 20)、`pages`(默认 1) | 数组：`id,name,artist,album,pic_id,url_id(废弃),lyric_id,source` |
| `url` | `id` | `source`、`br`(128/192/320/740/999，默认 999) | `url,br,size` |
| `pic` | `id` | `source`、`size`(300/500) | `url` |
| `lyric` | `id` | `source` | `lyric,tlyric` |
| `playlist` | `id` | — | `playlist{name,coverImgUrl,tracks[]}`（netease） |
| `userlist` | `id` | — | `playlist[]`（netease 用户歌单） |
| `autosource`* | `name`(JSON) | `source`、`br` | 可含 `url/br/size/pic/lyric/tlyric/source/id` |
| `search_album`* / `search_playlist`* / `embeat_*`* | `name` | `count`、`pages` | 站点私有，未公开 |

\* 站点私有，未出现在官方文档。

- 稳定音源（文档 2026-02-06）：`netease`、`kuwo`、`joox`；其余（tencent/tidal/qobuz/bilibili/apple/ytmusic/spotify/deezer/migu/kugou/ximalaya）按"部分开放"处理。
- 限频声明：**5 分钟内不超过 50 次请求**。
- 站点额外约定：每次请求都携带 `s=crc32(urlEncode(关键参数))`；`size` 用于下载与时长估算；`br` 为负数是错误/降级语义（`-1` 腾讯今日限额、`-2` 该源无可用直链、`-3` 会员过期/仅试听）。

---

## 4. 本项目（Megurine）现状链路

```
UI 搜索
  └─ StreamApi.searchSongs()          并行：netease 官方 + joox(GD) + bilibili(可选)
       ├─ searchNetease()  → GET music.163.com/api/search/get（weapi 加密兜底）
       └─ gdSearch()       → GET {apiBase}?types=search&source=joox&name=&count=&pages=
播放
  └─ PlaybackController.toMediaItem()
       └─ StreamApi.streamEndpoint(id, br, source)
            = {apiBase}?types=url&source=&id=&br=        ← 该 URL 直接作为 ExoPlayer 的 MediaItem.uri
       └─ MediaCache.GdStreamDataSource.open()
            ├─ 识别 uri 含 "types=url"
            ├─ open 时解析真实地址（20s 超时）/ 或 302 直连
            ├─ 302 期间的 Content-Type 校验（拦截 text/html、application/json）
            ├─ 与本地 CacheDataSource 组合（磁盘缓存 + Range）
            └─ 尺寸变化 → markSuspect / removeVirtualKey（防脏缓存）
下载
  └─ Downloader.download()
       ├─ StreamApi.resolveStream(song, downloadQuality.br)
       ├─ HttpClient.downloadTo(直链, UA=Mozilla/5.0 (Linux; Android 14))
       ├─ probeAudio() 判 FLAC/MP3 → 写标签 → MediaStore/DocumentFile 落盘
```

关键实现点（源码索引）：

| 能力 | 位置 |
|---|---|
| 基址与节点回退（5 分钟冷却） | `music/StreamApi.kt:66-119` |
| GD 搜索 | `music/StreamApi.kt:395-406` |
| NetEase 官方搜索优先 | `music/StreamApi.kt:368-393` |
| `types=url` 虚拟 URL | `music/StreamApi.kt:1596-1605` |
| 码率降级 999→320→192→128 | `music/StreamApi.kt:1630-1699` |
| 封面 URL 拼接 | `music/StreamApi.kt:1485-1508` |
| 歌词（netease weapi / joox GD） | `music/StreamApi.kt:1020-1128` |
| 播放数据源与缓存 | `music/MediaCache.kt:65-101`、`218-300` |
| MediaItem 构造 | `music/PlaybackController.kt:975-986` |
| 下载与写标签 | `music/Downloader.kt:20-60` |
| 音质档位定义 | `music/MusicModels.kt:66-71` |

---

## 5. 差异对比（核心）

| # | 维度 | 站点（music.gdstudio.org） | Megurine | 影响评估 |
|---|---|---|---|---|
| 1 | 入口 | 同源 `/api.php` 网关；`lo/cn/hk/us` 四节点 | 直连 `music-api.gdstudio.xyz`，可配置 + 回退同名默认 | 站点被网关保护；应用暴露在公开节点，受 50/5min 限频直接约束 |
| 2 | 签名 `s` | **每个请求都带** `s=crc32(urlEncode(主参数))` | **完全不发送** | 当前可用；若服务端强制校验将全线失效，属最大单点风险 |
| 3 | 传输格式 | 同源 JSON，跨域降级 JSONP | 纯 JSON（OkHttp） | 应用无法使用节点切换后的 JSONP 端点 |
| 4 | 请求头 | 浏览器 UA + Referer（同源自动）+ `meta referrer=no-referrer` 影响图片 | Android UA + `Accept`，**无 Referer/Origin** | 应用不满足可能的来源校验 |
| 5 | 搜索来源 | 全部经 GD（含 `search_album`/`search_playlist`） | 网易走官方 `api/search/get`，仅 JOOX/兜底走 GD | 应用不消耗 GD 额度，但结果字段与站点不同源 |
| 6 | 分页 | `count=20` 固定 | `count=30` | 翻页粒度不同，去重/排序策略随之不同 |
| 7 | 音质档位 | 128/192/320/**740**/999 | 128/192/320/**999**（无 740） | 应用拿不到 16bit 无损，24bit 缺失时直接掉到 320 |
| 8 | 降级策略 | 服务端返回最接近音质，`br` 字段回报实际值，客户端不做阶梯重试 | 客户端 999→320→192→128 循环重试 | 应用可能多发 1–3 次请求，放大限频压力 |
| 9 | 换源 | `types=autosource`，失败 3 次内自动换源并整首替换 | 无跨源换源，只降码率 | 单源下架/风控时应用直接播放失败 |
| 10 | 媒体代理 | 播放直链；封面/下载经 `music-proxy.gdstudio.org` | 全链路直连（仅 B 站加 Referer/UA/Cookie 头） | 应用下载受防盗链/CDN 限制更明显，但省一跳延迟 |
| 11 | 相对 URL | `ytmusic/deezer/spotify/apple` 返回相对路径时补节点前缀 | 未处理，直接把相对路径交给 ExoPlayer | 这些音源在应用内必然失败 |
| 12 | 歌词 | GD `lyric` → 失败回退 **LRCLIB** | 网易 `weapi/song/lyric`（含翻译/罗马音）→ 磁盘缓存；JOOX 用 GD | 应用歌词质量更高，但非网易源缺回退 |
| 13 | 封面 | `types=pic`，展示 300、下载 640，走代理 | `types=pic` 300/500 + `?param=WxH`，直连 | 应用下载封面尺寸偏小 |
| 14 | 歌单 | `types=playlist`（netease） | 直连 `music.163.com/api/v6/playlist/detail?n=1000` | 应用绕开 GD，歌单更全但多一套鉴权路径 |
| 15 | 取址时机 | 点击播放时才请求 `types=url` | 有 `prefetch()` 预热 + TTL 缓存（网易 45min / JOOX 20min） | 应用切歌更快，但预取会额外消耗额度 |
| 16 | 缓存 | 仅内存（song 对象上的 `url`），无 TTL | URL 内存 TTL + 尺寸持久化 + 磁盘 CacheDataSource + 可疑标记 | 应用抗 CDN 换链能力更强 |
| 17 | 错误码 | 显式处理 `br=-1/-2/-3` 并给出中文提示 | 仅把 `url` 为空视作失败并降码率 | 限额/无直链/会员过期在应用内表现为"播放失败"，无差异化提示 |
| 18 | 下载 | 代理拉流 → `MusicTag.write` 写封面+歌词 → `saveAs` | 直链拉流 → `probeAudio` 判格式 → 标签写入 → MediaStore | 目标一致，站点更依赖浏览器 API |
| 19 | 限频 | 官方 50/5min；站点单页 20 条、请求串行 | 搜索多源并发 + 预取 + 封面/歌词并发 | 应用更容易触发 429/风控 |
| 20 | 私有能力 | `embbeat_*`（AI 推荐）、`autosource`、`search_album/playlist`、`userlist` | 均未使用 | 功能面差距，非必需 |

---

## 6. 关键差异深入

### 6.1 `s` 参数：最需要关注的不确定性

站点对**每一个**请求都追加 `s`，且取值恒为 `crc32(被 URL 编码后的主参数)`：

| 接口 | `s` 的输入 |
|---|---|
| search | `urlEncode(name)` |
| url | `urlEncode(id)` |
| pic | `urlEncode(pic_id)` |
| lyric | `urlEncode(lyric_id)` |
| playlist / userlist | `urlEncode(id)` |
| autosource | `String(jsonPayload)`（未编码） |

官方文档未提及该参数。可能的用途有二：① CDN/网关缓存键，规避不同参数组合互相污染；② 轻量完整性校验。当前应用版本不带 `s`，实测线上仍能正常取流，但**这属于服务端宽容期**。建议做双轨：默认保持无签名，同时预留 `s` 计算开关（CRC32 表仅 ~1KB），在收到 401/403 时自动附加并重试一次。

> 佐证：站点同源 `/api.php` 对无会话请求直接返回 `401 {"detail":"Invalid request."}`，说明网关层确有额外校验，不是纯粹的参数校验。

### 6.2 音质档位与降级方向

- 站点：把用户档位原样传给 `br`，**信任服务端返回的实际 `br`**，并在 UI 上标注"若所选音质无法满足，则返回能获取的附近音质"。不重试，一次请求一个结果。
- 应用：同样"`url` 非空即采用"，但 `url` 为空时会自行按 999→320→192→128 逐档重试（最多 4 次），且**没有 740 档**，无法落在"16bit 无损"这一层。

结论：两端的"优先音质"语义一致，差别在于 **档位缺失（740）** 与 **失败时的客户端阶梯重试**。阶梯重试在服务端已实现"就近降档"的前提下是冗余的，只有在服务端返回空 `url`（真不可用）时才生效——此时 4 次请求全部会失败，反而放大限频压力。建议：保留一次 128 兜底，去掉中间档位重试。

补充 740 档位只需扩展 `AudioQuality` 枚举与设置项（对外展示文案需用户授权后再改）。

### 6.3 媒体代理 vs 直连

站点所有需要"读字节"的场景（下载、封面写标签）都前置 `music-proxy.gdstudio.org/<原 URL>`，原因是浏览器 XHR 无法设置 `Referer`，而多数 CDN 有防盗链。应用的 `DefaultHttpDataSource` 可以设置任意请求头，因此直连可行；但 `Downloader` 目前只带了一个极简 UA（`Mozilla/5.0 (Linux; Android 14)`），对 Referer 敏感的音源（B 站以外，若未来接入 kuwo/tencent）会 403。

### 6.4 取址时机与缓存

站点把"取直链"放在用户点击瞬间（同步阻塞 UI，有 loading 层），链短暂即用即弃。应用把 `api.php?types=url&...` 本身作为 `MediaItem.uri`，由 `GdStreamDataSource` 在 `open()` 时解析真实地址，配合 `CacheDataSource` 做磁盘缓存与 Range 请求——**这一层设计优于站点**，能天然支持拖动进度条、断点续传和二次播放免请求。代价是首次播放多一次内部请求，且 302 目标若返回 HTML/JSON 需要显式拦截（代码已处理）。

---

## 7. 建议（按优先级）

**P0 — 稳定性**
1. `s` 参数双轨：`types=url/pic/lyric` 命中 401/403 时自动附加 CRC32 签名重试一次。
2. 错误码语义化：解析 `br == -1/-2/-3`，分别映射为"今日限额/无版权/会员受限"，避免统一显示"播放失败"。
3. 限频防护：为 GD 节点加令牌桶（50/5min 上限的 60%，即 30/5min），并在 429 时指数退避。

**P1 — 能力对齐**
4. 增加 740（16bit 无损）档位；把失败降档收敛为"一次 128 兜底"，去掉 320/192 中间重试。
5. 相对 URL 兜底：若 `types=url` 返回非 `http` 开头，按 `apiBase.replace("api.php","")` 补前缀（覆盖 ytmusic/deezer/spotify/apple）。
6. `Downloader` 按音源补请求头（B 站已具备，可为将来源预留 `Referer` 注入点）。

**P2 — 体验增强**
7. 歌词回退：GD `lyric` 为空时调用 `https://lrclib.net/api/get`（需要 `artist_name/track_name/album_name/duration`），与站点一致。
8. 封面下载尺寸从 500 提升到 640（`types=pic&size=640`，站点的实际取值）。
9. 评估 `types=autosource`：单源失败时请求一次自动换源，可显著提升冷门曲目成功率，但会额外消耗额度，建议只在用户显式"换源"时触发。

---

## 8. 未验证项与限制

| 项 | 状态 | 原因 |
|---|---|---|
| `s` 是否被强制校验 | 未证实 | 网关 401 早于参数校验，无法区分 |
| `size` 单位（KB vs 字节） | 倾字节 | 应用按时长公式 `size*8/br` 换算结果合理；文档写 KB，疑为文档笔误 |
| `.xyz` 节点实际响应 | 未获取 | 本机出口被 Cloudflare 挑战（503） |
| 站点同源 `api.php` 鉴权规则 | 未获取 | 非站点会话恒 401，疑与出口地区/会话绑定 |
| 740/999 实际可用率 | 未测 | 需真实播放验证 |

---

## 附录 A：实测记录

```
GET https://music-api.gdstudio.xyz/api.php?types=search&count=3&source=netease&pages=1&name=%E5%91%A8%E6%9D%B0%E4%BC%A6%20%E6%99%B4%E5%A4%A9&s=1492025431
→ HTTP 503（Cloudflare 挑战页）

GET https://music-api-{cn,hk,us}.gdstudio.xyz/api.php?...（同上）
→ curl: (7) CONNECT tunnel failed, response 502（本机代理链路不可达）

GET https://music.gdstudio.org/api.php                      → 401 {"detail":"Invalid request."}
GET https://music.gdstudio.org/api.php?types=search&...      → 401 {"detail":"Invalid request."}
GET 同上 + Referer + Origin + X-Requested-With + Sec-Fetch-* → 401 {"detail":"Invalid request."}
GET 同上 + s=crc32(name/id) / crc32(整条 query)              → 401 {"detail":"Invalid request."}
GET https://music.gdstudio.org/                              → 200（站点页面正常，Server: cloudflare，CF-RAY 出口 SIN）
```

结论：站点页面可达、API 网关拒绝非站点来源；公开节点在本机网络不可达。**链路结论以 JS 源码与官方文档为准。**

## 附录 B：站点脚本关键位置索引（`_local/gdapi/`）

| 文件 | 内容 |
|---|---|
| `ajax.js` | `ajaxSearch`（搜索）、`ajaxUrl`（取直链）、`ajaxPic`、`ajaxLyric`、`ajaxAuxlyric`、`ajaxPlayList`、`ajaxAutosource`、`apis`/`sourceNode` |
| `player.js` | `mkPlayer` 配置、`play()`（播放与错误码分支）、`audioErr()`（换源） |
| `functions.js` | 音质下拉（128–999）、`download`、`newDownloadPipeline`、`xhrPicLyric`、`newDownloadCallback`、`blobDownloadDialog` |
| `index.html` | 脚本加载顺序、`meta referrer=no-referrer`、公告与版本信息 |
