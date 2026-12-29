# 寻音（Megurine）开发约定

本文件是面向所有 AI 协作者的开发约定，与本项目的构建基线、设计规范和历史踩坑保持一致。在本仓库内进行任何代码、资源、构建或发布改动前，先完整阅读本文件。

## 1. 核心开发约定

以下规则优先级高于一切默认习惯，无明确授权不得违反：

1. **严格遵循 Miuix 规范与既有参数。** 不自造近似参数；改动 UI 或行为前，先找项目内已跑通的实现或样板，整段沿用后再收敛差异。不参考未在本项目验证过的外部实现。
2. **最小改动，只改点名处。** 连带改动必须同轮说明理由。调研精准后立即实施，不做无关重构、不顺手“优化”。
3. **只构建 Release。** 一律 `:app:assembleRelease`，不产出 debug 包。版本号由用户指定；未指定则沿用当前 `gradle.properties` / `build.gradle.kts` 基线，可用 `-P` 覆盖。用户已授权：每轮代码改动完成后无需再问，直接打包当前基线版本并交付。
4. **编译零错误零警告。** 项目开启 `allWarningsAsErrors`，打包前只编译一次；触发的警告必须修正源码，不得通过关闭检查绕过。
5. **推送规则。** `main` 推送到 GitHub `origin`（`https://github.com/misaka10902/Megurine.git`），最多尝试三次，失败即停并告知当前提交哈希与领先提交数。`release/`、`signing/`、`local.properties`、`.workbuddy/`、`_local/`、`build/`、`docs/` 不入库；`git add` 只写明确路径，禁止 `git add -A`。
6. **`xiaomi` 分支仅本地存在。** `Megurine-xiaomi` 工作树的 `xiaomi` 分支只做本地提交与打包，**绝不推送远端**。`main` 的推送惯例不适用于该分支。
7. **所有提交说明使用英文。** subject 与 body 均不得含中文，保留 `fix:`、`feat:`、`perf:`、`chore:` 等前缀。
8. **不改文案。** 无授权不得新增、删除或改写任何中文用户可见文案；删除功能、设置项或开关前必须先询问用户，引用计数为零不构成删除依据。
9. **不擅改动画。** 淡入淡出、位移缩放与 placement、`Animatable` 初值、`graphicsLayer` alpha、时长与缓动均不得随手调整；遇到观感问题先找绘制层与数据源的根因。
10. **源码不留注释。** Kotlin、Java、`build.gradle.kts` 中不写注释；空行不堆叠。不留下被注释掉的代码。`runCatching {}` 丢弃返回值时写作 `val _ = runCatching {}`。
11. **无调试设备，禁止 `adb`。** 依靠源码、构建与样板做静态推演；不尝试 `adb`、截图或设备抓取。确实需要运行时证据时先征得用户明确同意与配合。
12. **不引入体积冗余。** 用户对 APK 体积敏感；新增拦截层、包装函数、依赖或资源前先证明必要性，能用原生实现就不用自定义封装。

## 2. 目录与职责

应用为单模块 Android 工程，命名空间与包名为 `moe.megurine.music`。

### 一级包

| 包 | 职责 |
| --- | --- |
| `music` | 应用级入口与全局协调，如 `HyperApp`、曲库聚合 |
| `music/api` | 在线平台 API、元数据与封面解析、歌曲匹配、电台（LISTEN.moe）网关与流请求 |
| `music/lyrics` | 歌词解析、格式适配、Lyrico 运行时与插件接入、行级与逐字处理 |
| `music/playback` | 播放服务、播放器控制器、DSP 链、音效与前台通知 |
| `music/plugin` | MusicFree 音源插件存储、JS 运行时与宿主接口 |
| `music/store` | 本地库、收藏、历史、隐藏项、封面覆盖、设置与布局局部值等持久化状态 |
| `music/superisland` | 超级岛通知、分享与 XMSF 桥接 |
| `ui` | Compose 入口与共享界面层。`ui/screens` 页面；`ui/components` 共享视觉控件；`ui/player` 播放页与播放器各层；`ui/effects` 与 `ui/glass` 玻璃/模糊效果；`ui/theme` 主题；`ui/activities` Activity 与主容器；`ui/actions` 应用动作；`ui/basic` 基础组件；`ui/utils` 跨页工具；`ui/search` 搜索 |
| `widget` | 桌面小部件 Provider、配置入口与配色 |

### 归属与依赖规则

- 新增代码先按职责归入已有功能包，不为单个页面新建顶层包；辅助函数跟随使用它的功能，不集中堆进通用 `utils`。
- 页面专用组件跟页面放同文件或邻近位置；被多个页面共用后再上移到 `ui/components`。
- `ui/components` 只放视觉控件与展示参数，不持有页面状态，不反向依赖 `ui/screens`。
- 在线接口统一收敛在 `music/StreamApi.kt`；音源归属使用 `mf@platform@pluginId` 格式，`AUTO_SOURCE` 与 `streamPlugins` 约定保持兼容。
- 跨页面共享的状态/效果由专门持有者管理，不把业务规则写进 Composable。
- `private` 优先，模块内部才用 `internal`；公开声明只服务于跨模块或协议入口。

## 3. 命名与词汇

- 包名全小写；Kotlin 文件 PascalCase；类、接口、对象、枚举、Composable 组件 PascalCase；函数、属性 lowerCamelCase；常量与资源 lower_snake_case。
- 页面用 `<Feature>Screen`，播放器分层按实际职责命名；音频源相关实现沿用 `MusicFree`、`Lyrico` 等既有术语，不另造同义词。
- 同一名词固定拼法：`Ui`、`Id`、`Url` 等拼写随项目既有用法保持一致。
- 事件回调统一 `onTap`、`onLongPress`、`onBack` 等以 `on` 开头命名；布尔状态用 `is`、`has`、`can` 前缀。
- 避免 `Helper`、`Util`、`Manager`、`Impl` 等无信息后缀；只有能说明实际角色时才保留。

## 4. 架构与设计约束

### 页面与导航
- 首页为四 tab `HorizontalPager`，每页各自独立 `pageGlassBackdrop`。
- 二级页统一使用 `DetailPage`：`body` 顶部留白 `topBarHeight + 12dp`，`list` 的 item0 为 header 槽。
- 批次加载或状态切换使用原地 alpha 淡出（`ContentFadeState`），禁止 `AnimatedContent + SizeTransform`。
- 弹层玻璃背景始终作为全屏层：`activePageLayer` 恒为 `navDisplayBackdrop`，新页面不登记页面层。
- 播放条位置不动：`padding(bottom = BottomBarAreaHeight + 8dp)` 配合 `miniPlayerShift`；二级页底部留白使用 `secondaryBottomInset()`。
- 主题只使用 `isSystemInDarkTheme()`；玻璃 backdrop 不得包含自身绘制内容，否则会闪烁或黑屏。

### 播放与背景
- 播放页背景风格由设置项决定；`CoverBlurLayer` 在切歌期间必须保留旧模糊图，待新图计算完成后再交叉淡入，避免先黑后跳变。
- `DynamicFlowBackground` 空封面路径不走 400ms 过渡；有封面时保持压缩位图与 30fps 帧驱动方案。
- 模糊位图在后台线程生成并缓存，禁止在主线程做模糊或解码重活。
- 播放设置项、布局参数与效果实现沿用项目既有入口，不重复造开关。

### DSP 与播放服务
- DSP 链顺序固定：Karaoke → Equalizer → AdvancedEffects → Sonic；浮点输出与 DSP 互斥，由 `PlaybackService.floatOutputFor()` 决定，状态翻转需 `rebuildPlayer()`。
- 「音量平衡」已整体删除，不要重新引入，也不要引入 TagLib。
- 发布混淆下必须保留 Shizuku UserService 依赖以及 `music.playback.PrivilegedServiceImpl` 的 proguard keep；改动包名或类名时必须同步规则，否则超级岛因 XMSF 未阻断而认证失败（scope -300）不显示。
- `res/drawable/media3_icon_circular_play.xml` 永久保留，它是按名称生效的库资源覆盖。

### 歌词
- `dropEmptyLyricLines` 默认开启。
- 逐字歌词只使用单层 `WordRaster` + 浮点 `translate`。
- 原文与音译词表长度不保证相等，互索引前必须比较长度。
- 原文对齐音译方案已整体删除，不要再提出或恢复。

### 插件与音源
- `MusicFreeRuntime.fetchScript` 遇到返回 HTML 的下载门槛页时，解析 `id="dl"` 链接并二次请求；仅当二次结果为脚本时才采用。
- 音源 JS 引擎的 `require` 白名单与 ESM 解包逻辑（`module.exports.default`）保持现状；`reloadAll` 逐插件 isolate 并 400KB 分批。
- 歌曲匹配使用 `SongMatch`（阈值 ≥0.80，必须经过 `HanFold`）。
- 专辑优化 `albumOptimize` 走 weapi「专辑名 + 首要歌手」，仅 `mf@` 源生效；无歌手命中返回 null，不做兜底。
- 咪咕相关端点与占位数据（`albumId=2` 需跳过、汽水 `id=19` 为 `track_id`、分享链格式）沿用既有实现，不随意替换接口。
- 不支持洛雪（LX Music）音源，不引入液态玻璃 UI。

## 5. 代码风格

- 遵循官方 Kotlin 代码风格（`gradle.properties` 中 `kotlin.code.style=official`）：UTF-8、四空格缩进、末尾无多余空行。不保留未使用 import 与新增通配 import；同名冲突时使用明确别名。
- 优先 `val` 与不可变数据；状态只在明确的持有者内修改。
- 可复用 Composable 接收 `modifier: Modifier = Modifier` 并应用于根布局；必填状态参数在前，可选样式在后，尾随 lambda 放最后。
- 副作用放入合适的 effect；手势取消与正常完成分开处理。
- 用户可见文案必须走字符串资源，不硬编码；同一功能各入口保持同一名称。
- 不新增注释；确需说明不变量或兼容理由时，先与用户确认。
- 格式化限于本次改动范围，不做全文件重排。

## 6. 合并、拆分与复用

| 情况 | 处理原则 |
| --- | --- |
| 两个入口行为一致仅名称不同 | 保留准确名称的实现，迁移全部调用后删除旧壳 |
| 同一规则在多处计算 | 回到所有者实现一份，调用方复用 |
| 相似布局或控件 | 仅在行为与样式语义一致时提取；否则共享状态契约、保留各自布局 |
| 文件过长或职责混杂 | 沿数据流拆分，页面专用代码留在页面邻近处 |
| 仅一处使用的面板或参数 | 留在使用处，不提升为全局 API |

通用控件只做参数转发、没有独立职责时不新增包装层；已有包装层若只增加体积而无必要能力，应移除。

## 7. 构建与交付

### 环境与命令

```bash
export JAVA_HOME="/c/Users/misaka10902/tools/jdk/jdk-21.0.13.1+2"
env -u CODEBUDDY_MCP_CONFIG ./gradlew :app:assembleRelease -PappVersionCode=<VC> -PappVersionName=<VN> \
  -PmiuixLocalBuild=C:/Users/misaka10902/tools/miuix-0.9.5-rc07 -Prc=07 --console=plain
```

- 使用本地已打补丁的 Miuix 副本，必须带 `-PmiuixLocalBuild` 与 `-Prc=07`；否则会卡在 nucleus 插件解析。
- SDK 位于 `tools/sdk`（platform 37.2 / build-tools 37.0.0）；签名使用 `signing/megurine-release.jks`（仅 V2 签名，别名 `hyper`）。签名口令属敏感信息，只从本机既有配置读取，不写入任何文档、提交或日志。
- 推送命令（需要 `dangerouslyDisableSandbox=true` 并显式指定代理）：

```bash
env -u HTTPS_PROXY -u HTTP_PROXY -u https_proxy -u http_proxy \
  git -c http.proxy=http://127.0.0.1:7897 -c https.proxy=http://127.0.0.1:7897 push origin main
```

### 产物与校验

1. 产物位于 `app/build/outputs/apk/release/app-release.apk`，归档为 `release/Megurine-<VN>-vc<VC>.apk`。
2. 用 `aapt2 dump badging` 核对版本号与包名；用 `unzip -v` 确认 `classes.dex` 为 **Stored**（不得压缩存储）。
3. 计算 SHA-256 并更新 `release/SHA256SUMS.txt`：先删除同名旧行，再按 `<hash> *Megurine-<VN>-vc<VC>.apk` 写入。
4. 通过 `present_files` 交付产物；`xiaomi` 分支产物命名为 `release/Megurine-Xiaomi-9.9.9.9-vc99999999.apk`，同样校验并登记哈希。
5. 改动同步顺序：`main` 提交并推送 → `xiaomi` cherry-pick（必要时按分支差异解决冲突）→ 两边分别构建与归档。`xiaomi` 不推送。

### 已知陷阱

- `MainActivity` / `HyperApp` 的启动顺序敏感，不在启动路径上增加主线程阻塞工作。
- 修改包名、应用 ID 或组件名会同时影响 Shizuku、超级岛、Manifest、proguard 与持久化键值，务必全局排查。
- 跨分支 cherry-pick 时，`AboutScreens.kt`、`CheckUpdateScreen.kt` 等存在既有差异，冲突按分支实际功能取舍，不盲目取一边。

## 8. 重构与验证

1. **先列边界。** 明确要改的代码与全部调用点，确认需要保留的入口、默认值、UI 行为与持久化兼容性。
2. **静态推演。** 无设备、无 `adb` 条件下，沿数据流核对状态来源、组合位置、`remember` 键与触发条件，尤其是 `rememberSaveable`、`LaunchedEffect` 的 key。
3. **最小实现。** 只改点名处；连带改动同轮说明理由。
4. **单次编译。** 改动完成后只编译一次，确保零错误零警告。
5. **交付闭环。** 校验产物、更新哈希、提交推送并交付；如实汇报改动文件、根因、产物大小与 SHA-256。
6. **性能问题处理方法。** 不抢先加缓存或大改架构；先判断是否由数据源高频发射、整页重组、重复绘制或主线程计算引起。确需调整时保持视觉效果不变，并说明代价。

## 9. 代码审查必查项

| 必查项 | 核对方法 |
| --- | --- |
| 规范符合 | 是否遵守本文件第 1 节全部开发约定，尤其是文案、动画、注释与构建规则 |
| 最小改动 | 是否只触及点名问题，连带改动是否有理由且未扩大体积 |
| 责任归属 | 状态由谁持有、谁修改，规则是否放在所有者处 |
| 依赖方向 | 通用控件不依赖页面状态，底层不反向依赖 UI |
| 体积影响 | 是否新增不必要的包装层、拦截层、依赖或资源 |
| 视觉一致 | 是否沿用既有 Miuix 参数、玻璃层规则、羽化与动画实现 |
| 分支与交付 | 提交说明是否英文，`main` 与 `xiaomi` 是否按各自规则同步与推送 |
