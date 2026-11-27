# Megurine × NexioSchedule 源码同源调研

> 调研时间：2026-11-28
> 对比对象
> - A：`NexioSchedule-1.5.0-0910`（课程表，包名 `com.haooz.chedule`，AGPL-3.0）
> - B：`Megurine`（音乐播放器，包名 `moe.megurine.music`，Apache-2.0）
>
> 说明：两边的目录结构、包名、文件名都改过，因此本文**不以文件名对应为依据**，全部按代码内容比对。

---

## 0. 结论速览

| 指标 | 结果 |
|---|---|
| 源码规模（A / B） | 265 文件 80,919 行 / 106 文件 28,788 行 |
| 有效代码行（去空行、注释、import） | 61,664 / 23,306 |
| **B 的长行（≥50 字符，去重 3,505 条）在 A 中出现的比例** | **131 条，3.7%** |
| 骨架级文件相似度 > 0.35 | 4 个文件 |
| 函数体完全一致（变量名归一化后） | 4 处（`rememberAppSettingDark`、`applyThemeAwareSystemBars` ×2 重载、`applyNavigationBarIsDark`，全在 `ThemeUtils.kt`） |
| 完全相同的资源文件（图片/XML，按 MD5） | 0 组 |
| 5 行滑窗代码指纹共享率 > 10% 的文件 | 6 个文件 |

**一句话结论：**

B 的业务代码已经基本重写，与 A 不存在大段复制关系（逐行重合仅 3.7%，且多为 `SharedPreferences` 监听、`WindowInsets` 取 padding 这类样板）。当前真正"还是同一份代码"的只有 **5 个文件（含 3 个 shader 补丁）+ 1 套工程配置 + 1 处主题命名**；其余是**继承了 A 的技术选型与页面范式**（Miuix 组件体系、单 Activity 玻璃 UI、底部弹层与折叠顶栏的写法），属于"同一套地基上另盖了一栋楼"，而不是"在旧楼上改房间"。

---

## 1. 比对方法

为了绕开"文件改名"，做了四层独立比对，每层都用不同粒度：

| 层次 | 做法 | 能发现什么 |
|---|---|---|
| ① 文本行 | 去注释/空行/import 后逐行比对，`SequenceMatcher` 求最长公共块 | 直接复制、小改 |
| ② 骨架行 | 在 ① 基础上把小写开头的标识符统一替换为占位符（保留关键字与大驼峰类型名），再比对 | **改了变量名、重排了局部代码**的复制 |
| ③ 函数体哈希 | 按花括号配平切出每个 `fun/class`，对 ② 处理后的函数体取 MD5 | 跨文件的"同一函数" |
| ④ 5 行滑窗指纹 | 每 5 行归一化后取哈希建索引，统计 B 的窗口在 A 中的命中率 | 文件整体改写、但**保留了局部片段**的情况 |

另外单独比了：Gradle 构建脚本、`AndroidManifest.xml`、`res/` 资源（MD5）、Miuix API 使用画像（符号出现频次）。

局限：语义等价但结构完全重写的代码（例如同一个业务逻辑换成另一种写法）无法被上述方法识别，这部分只能靠人工判断，本文单独归为「B 级：同范式」。

---

## 2. 仍然一致的代码（S 级）

### 2.1 逐字级

| Megurine | Nexio 对应 | 骨架相似 | 实际关系 |
|---|---|---|---|
| `ui/utils/ThemeUtils.kt`（81 行） | `ui/utils/ThemeUtils.kt`（121 行） | **0.71** | 同一份代码裁掉约 1/3。`rememberAppSettingDark`、`applyThemeAwareSystemBars`（两个重载）、`applyNavigationBarIsDark` 共 4 处函数体归一化后**完全一致**。差异只有：删掉了壁纸强制深色、`rememberScheduleThemeMode`（课表专属）、以及 `ThemeMode` 依赖。 |
| `top/yukonga/miuix/kmp/shader/RuntimeShader.kt`（31） | `com/kyant/backdrop/RuntimeShader.kt`（87） | 0.80 | 接口部分整段搬过来，包名由 `com.kyant.backdrop` 改为 `top.yukonga.miuix.kmp.shader`，去掉了 Android 实现。 |
| `top/yukonga/miuix/kmp/shader/RuntimeShader.android.kt`（79） | 同上 | 0.55 | Android 实现部分搬过来（`AndroidRuntimeShader`、uniform 设置）。 |
| `top/yukonga/miuix/kmp/shader/RenderEffect.kt`（1） | `com/kyant/backdrop/effects/RenderEffect.kt` | — | 同名占位。 |
| `top/yukonga/miuix/kmp/basic/NativeTextField.kt`（163） | `top/yukonga/miuix/kmp/basic/NativeTextField.kt`（115） | 0.57 | 从 A 的 fork 版继续改：换行结构、`inputType` 与 `typeface` 的设置顺序被调整（修密码框提示字重问题就是在这里改的）。 |
| `ui/basic/OverlayDropdownMenu.kt`（229） | `ui/basic/OverlayDropdownMenu.kt`（226） | 0.37 | **同名、同签名、同参数表**（`entry/entries/title/summary/insideMargin/maxHeight/renderInRootScaffold/collapseOnSelection/onExpandedChange`），只有一个参数改了名（`liquidGlassBackdrop` → `hyperBackdrop`）；内部弹层组件从 `OverlayDropdownPopup` 换成了 `GlassDropdownPopup`。 |

### 2.2 配置与清单层（这一层几乎没动）

| 项目 | 状态 |
|---|---|
| `AndroidManifest.xml` 的 `android:theme` | 仍为 **`@style/Theme.课程表`**（`values/`、`values-night/` 各一处定义，`Theme.课程表.Oobe` 也在） |
| `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />` | 逐字相同 |
| `MainActivity` 的 `configChanges` | 17 个字段的字符串**完全一致** |
| `launchMode="singleTop"`、`alwaysRetainTaskState`、`windowSoftInputMode="adjustResize"` | 一致 |
| `miui.window.CVW_ENABLED` / `CVW_MODE=1` 两条 property | 一致 |
| `res/xml/backup_rules.xml`、`data_extraction_rules.xml`、`file_paths.xml`、`network_security_config.xml` | 文件名一致（内容按新包名调整） |
| `app/build.gradle.kts` 的 `packaging.resources.excludes` 前 7 条 | 逐字相同（`/META-INF/{AL2.0,LGPL2.1}`、`DEPENDENCIES`、`LICENSE`…） |
| `compileSdk=37`、`targetSdk=37`、`abiFilters=["arm64-v8a"]`、`isMinifyEnabled`、`isShrinkResources`、`proguardFiles` 组合 | 一致 |
| `composeCompiler { stabilityConfigurationFiles.set(listOf(...compose-stability.conf)) }` | 一致（连文件名都没改） |
| 依赖分组注释风格（`// ===== AndroidX / Compose 基础 =====`） | 一致 |

差异处：B 升到 `minSdk=33`、Java/Kotlin 21（A 是 17）、`buildConfig=false`（A 为 true 且启用 `aidl`）、新增固定签名配置、更严的 `allWarningsAsErrors`。

---

## 3. 结构同源、实现已重写（A 级）

这些文件在 A 里都有明确的"前身"，职责、参数风格、页面骨架对得上，但骨架相似度都在 0.02–0.15，**代码是重写的**。

| Megurine | Nexio 前身 | 骨架相似 | 保留了什么 / 换掉了什么 |
|---|---|---|---|
| `ui/screens/SettingsScreen.kt` | `ui/screens/SettingsScreen.kt`（1199 行） | 0.03 | 保留：`LazyColumn` + `SmallTitle` 分组、`SettingsSection(title){...}` 写法、**`SmallTitle` 统一 `offset(x = (-15).dp)`**（A 里 6 处同样写法）。换掉：业务项 |
| `ui/screens/PlayerSettingsScreen.kt` | `ui/activities/PreferenceSettingsScreen.kt` | 0.15 | 保留：偏好项分组 + `SwitchPreference` / `SliderPreference` 排布。换掉：内容 |
| `ui/screens/DataSettingsScreen.kt` | `ui/activities/WebDavSettingsScreen.kt` + `BackupAndMigrationScreen.kt` + `LocalBackupScreen.kt` | — | 保留：WebDAV 配置卡片 + 备份/恢复入口的分层。换掉：实现与交互（新增三按钮态、备份选择弹层） |
| `music/WebDavApi.kt` | `data/WebDavManager.kt`（314 行） | 0.04 | 保留：手写 `PROPFIND`（`Depth: 0/1`）+ `MKCOL` + Basic Auth 的同一套协议打法。换掉：连接复用、并发、备份命名与校验 |
| `ui/screens/AboutScreens.kt` | `ui/activities/AboutActivity.kt`（966 行） | 0.05 | 保留：关于页结构，**并且仍保留 "Nexio Scheduler" 致谢条目与链接**。换掉：其余条目 |
| `ui/components/ConfirmDialog.kt` | `ui/components/UpdateDialog.kt` | 0.08 | 保留：确认弹窗的标题/正文/双按钮骨架 |
| `ui/components/GlassMenuPopup.kt` | `ui/basic/LiquidGlassDropdownMenu.kt`（371 行） | 0.03 | 保留：锚点定位 + 玻璃菜单项 + 选中态。换掉：`com.kyant` backdrop → Miuix Glass |
| `ui/components/HyperBottomBar.kt` | `ui/components/ScheduleBottomBar.kt` | 0.09 | 保留：底部悬浮玻璃胶囊栏 + 导航项 |
| `ui/components/GlassHeaderScrim.kt` | `ui/basic/ProgressiveBlurTopBar.kt` | 0.04 | 保留：顶栏"随滚动渐显模糊遮罩"的做法 |
| `ui/screens/DetailScreens.kt`（`DetailPage`） | `ui/basic/CollapsibleTopAppBar.kt`（602 行） | 0.02 | 保留：大标题→小标题的折叠顶栏 + 内容顶部占位 + `MiuixScrollBehavior` 驱动。换掉：折叠顶栏由自研 `CollapsibleTopAppBar` 换成官方 `GlassTopAppBar` |
| `ui/components/TrackMoreSheet.kt` | `ui/screens/AddEditCourseBottomSheet.kt`（993 行） | 0.02 | 保留：底部弹层三段式（标题栏 + 卡片 + 列表）与统一圆角/内边距参数 |
| `ui/screens/LibraryScreen.kt` | `ui/components/LiquidBottomTabs.kt` | 0.04 | 保留：`HorizontalPager` + 顶部 `TabRow` 双页切换结构 |
| `ui/theme/Theme.kt` | `ui/theme/Theme.kt` | 0.12 | 保留：`MiuixTheme(colors = ...)` 注入点。换掉：A 用 `ThemeController`/Monet 动态取色，B 直接 `isSystemInDarkTheme()` 选两套 `Colors` |

### 3.1 "退 fork"：内嵌库的取舍

| 库 | Nexio | Megurine |
|---|---|---|
| `top.yukonga.miuix.*`（miuix 全套） | **fork 到本地源码**：88 文件 26,156 行，并在 Gradle 里 `exclude(group = "top.yukonga.miuix.kmp", module = "miuix-ui-android")` | 走 **jar 依赖**（`miuix-ui / material / blur / squircle / preference / glass / icons / glass-icons / nav`），仅保留 **5 个覆盖文件、293 行**（`shader/RuntimeShader*`、`shader/RenderEffect`、`basic/NativeTextField`） |
| `com.kyant.backdrop`（模糊/backdrop） | fork：31 文件 2,711 行 | 不使用；改用 Miuix 官方 `blur` + `glass` 模块 |
| `com.kyant.capsule`（连续圆角 G2） | fork：16 文件 2,003 行 | 不使用；改用 `miuix-squircle` |
| 玻璃组件 | 自研 `ui/effects/liquidglass`（DampedDragAnimation / InteractiveHighlight / DragGestureInspector）+ `ui/basic/LiquidGlassDropdownMenu` | 官方 `Glass*` 系列（`GlassTopAppBar` / `GlassIconButton` / `GlassTabRow` / `GlassBottomSheet` / `GlassDialog`…），自研 `GlassContextBridge.java` + `effects/miuix/CardGlass.kt` 做 backdrop 上下文桥接 |
| 溢滚回弹 | 自研 `ui/utils/OverScroll.kt`（402 行，改自 miuix，加了 `offset` 属性） | 官方 `top.yukonga.miuix.kmp.utils.overScrollVertical` + `scrollEndHaptic` |

> 这条差异是两套 UI 手感不同的根因：A 的玻璃是"自研 SDF + backdrop 图层"，B 的玻璃是"官方 glass 模块 + 自研 backdrop 桥"。

---

## 4. 仅共享框架写法（B 级）

这一层没有文件级对应关系，但两份代码"看起来像一家人"，原因是技术栈与写法一致。Miuix 符号在源码中出现的次数（Nexio / Megurine，只统计两项目自己的 `.kt` 文件，不含库内部实现）：

| 符号 | Nexio | Megurine |
|---|---|---|
| `MiuixTheme` | 856 | 165 |
| `MiuixIcons` | 152 | 141 |
| `SwitchPreference` | 19 | 23 |
| `DropdownItem` / `DropdownEntry` | 78 / 55 | 25 / 18 |
| `MiuixScrollBehavior` | 1 | 8 |
| `NumberPickerDefaults` | 4 | 6 |
| `BasicComponent(Colors/Defaults)` | 12 / 12 | 7 / 7 |
| `TooltipBox` | 9 | 7 |

共同范式：

1. **单 Activity + Compose 内嵌页面**：`MainActivity` 里用 `when(...)` 切换页面（A 用 `Screen` 枚举 + 子 Activity 混合，B 全内嵌），没有 Navigation 图。
2. **玻璃顶栏 + 折叠**：`MiuixScrollBehavior` + `nestedScroll` + 内容顶部占位，大标题随 `heightOffset` 收起。
3. **偏好设置页**：`SmallTitle` 分组 + 卡片包 `SwitchPreference`/`SliderPreference`，`SmallTitle` 左移 15dp 对齐。
4. **底部弹层**：`cornerRadius = 32.dp`、`insideMargin`/`outsideMargin` 双参数、`defaultWindowInsetsPadding` 跟 IME。
5. **CompositionLocal 传 backdrop**：B 的 `LocalAdvancedMaterialEnabled` / `LocalActiveBackdrop` / `LocalPageBackdrop` 与 A 在 `DialogContentLayout`、`LiquidGlass*` 里传递 backdrop 的做法同类（但 A 没有这三个 Local，属于同一思路的各自实现）。
6. **构建脚本的注释风格与依赖分组**（见 2.2）。

---

## 5. 完全没有对应关系的部分（C 级）

### 5.1 Megurine 独有（A 里没有任何对应）

约 2 万行，占 B 的七成以上（其中 `music/` 包 37 文件 8,876 行为 100% 新增）：

- 播放内核：`PlaybackController`、`PlaybackService`、`PlaybackQueueSheet`、`PcmPlaybackProcessorChain`、`FairMemoryGuard`、`AudioFocusMonitor`
- 播放界面：`HyperPlayerPage`、`PlayerStage`、`PlayerBackground`、`DynamicFlowBackground`（移植自 Melox，非 Nexio）、`HyperLyricsView`、`HyperMiniPlayer`、`HyperAlbumPalette`
- 数据源：`GdApi`、`BiliApi`、`ListenMoe`、`RadioSessionPlayer`、`MusicApi`、`SearchRank`、`MusicLibrary`、`MusicModels`
- 本地与元数据：`LocalSongs`、`LocalTagReader`、`Mp3Metadata`、`CloudTags`、`CoverImage`、`ArtworkProvider`、`LocalLyrics`、`Lyrics`
- 缓存与下载：`MediaCache`、`AppCache`、`Downloader`、`LocalAudioProvider`、`DirectoryPicker`
- 云与备份：`BackupStore`、`PlaylistCoverStore`、`SearchHistoryStore`、`WebDavApi` 的备份逻辑
- 其它：`SleepTimer` + `SleepTimerSheet` + `TimerNumberPicker`（后两者移植自 Melox）、`WallpaperManager`、`MeloxBridge`、`MetadataEditBridge`、`IslandShare`、`PlaylistImporter`

### 5.2 Nexio 独有（B 里没有任何对应）

约 50,000 行，主要是课程表业务与系统集成：

- `data/CourseRepository`（2,469 行）、`Course`、`TimeConfig`、`HolidayManager`、`Combination`、`SyncManager`
- `reminder/`（8 文件 3,100+ 行）：闹钟、岛通知、开机恢复、静音、小组件刷新
- `widget/`（5 文件 1,600+ 行）：桌面课程表小组件（标准/平板）
- `provider/TodayCoursesProvider`、`shizuku/`（Shizuku 权限服务）、`data/school/`（教务系统脚本仓库）
- `ui/screens/`：`MainScheduleScreen`、`TimeConfigEditScreen`、`CustomizeScheduleScreen`、`AddCourseDialog`、`CourseEditScreen`、`TodayScreen`、`TodayAssistant`、`WebViewScreen`
- `ui/activities/`：`SwitchScheduleActivity`、`CourseManage*`、`HolidaySettings*`、`AiImport*`、`EducationalImport*`、`WidgetIntro*`、`UpdateSettings*`
- 其它：`viewmodel/`（4 个 ViewModel）、`ui/web/`（WebView 桥 4 文件）、`ui/utils/UpdateChecker`、`ui/effects/edgelight`、`ui/effects/background`、`ui/data/ChangelogData`

---

## 6. 遗留痕迹清单（建议处理）

| 位置 | 现状 | 影响 |
|---|---|---|
| `AndroidManifest.xml` ×2、`res/values/themes.xml`、`res/values-night/themes.xml` | 主题名仍是 `Theme.课程表` / `Theme.课程表.Oobe` | 无功能影响，但反编译可见"课程表"字样，与产品不符 |
| `ui/screens/AboutScreens.kt`（261–265 行） | 仍列 "Nexio Scheduler" 致谢与 `https://haozai000.github.io/NexioSchedule/` | 若保留，合规上是好事（应保留）；若产品定位不想露出，需评估 |
| `app/build.gradle.kts` 顶部注释 | 已改成 Megurine，无残留 | — |
| `README.md` 第 99 行 | 已写"项目构建早期参考"指向 Nexio | — |

> 修改主题名属于资源改名，会牵连 Manifest 与两个 `themes.xml`（共 4 处引用），不涉及任何界面文案，不违反"不得擅自新增 string"的约定；是否执行等你确认。

---

## 7. 许可提示

- NexioSchedule 为 **AGPL-3.0**；Megurine 为 **Apache-2.0**。
- 目前真正逐字复用的只有 `ThemeUtils.kt`（3 个函数体完全一致）与 `com.kyant.backdrop` 的 `RuntimeShader` 实现（该实现本身是 Android AGSL 的薄封装）。其余为范式借鉴与同名重写。
- 若 Megurine 计划闭源分发或商用，`ThemeUtils.kt` 与 `RuntimeShader*` 这两处是唯一需要评估的 AGPL 接触点；如果只是内部构建/个人分发，实际风险很低。

---

## 8. 可回收资产（A 有、B 无，且对播放器可能有用）

| Nexio 资产 | 价值 | 备注 |
|---|---|---|
| `ui/effects/miuix/DialogContentLayout.kt`（414 行） | 弹层内容高度/滚动/IME 的成熟处理 | B 目前自己写 `HyperSheet` 的内容布局 |
| `ui/basic/ShortcutMenu.kt`（216 行） | 长按快捷菜单 | 与 B 的 `TrackMoreSheet` 部分重叠 |
| `ui/effects/liquidglass/DampedDragAnimation.kt` | 阻尼拖拽（弹层跟手） | B 的弹层手势较生硬 |
| `ui/effects/edgelight/`（5 文件 624 行） | 屏幕边缘光效 | 播放页可用的视觉素材 |
| `ui/utils/OverScroll.kt` | `overScrollVertical` + offset 回传 | B 已用官方版，功能等价 |
| `ui/utils/UpdateChecker.kt` | 应用内更新检查 | B 无更新通道 |

> 复用前注意 AGPL 传染性（见第 7 节）。

---

## 附录：完整文件级判定表

判定口径：
- **S** = 存在逐字/函数级一致
- **A** = 有明确前身，结构对应、代码重写
- **B** = 仅共享框架写法（Miuix/玻璃/滚动范式）
- **C** = 无对应（音乐业务新增）

| 目录 | 文件数 | 行数 | 判定 | 说明 |
|---|---|---|---|---|
| `ui/activities/MainActivity.kt` | 1 | 2,076 | A/B | Activity 骨架、`configChanges`、单 Activity 内嵌页面沿用；页面与状态机重写 |
| `ui/screens/` | 16 | 7,497 | A/B | `SettingsScreen`/`DataSettingsScreen`/`AboutScreens`/`DetailScreens`/`LibraryScreen` 有前身；`ArtistScreen`/`ExploreScreen`/`HyperSearchScreen`/`OnlinePlaylistScreen`/`BiliSourceSettingsScreen` 等为新增 |
| `ui/components/` | 18 | 3,619 | A/B | `ConfirmDialog`/`GlassMenuPopup`/`HyperBottomBar`/`GlassHeaderScrim`/`TrackMoreSheet` 有前身；`PlaybackQueueSheet`/`SleepTimerSheet`/`TimerNumberPicker` 等为新增/移植自 Melox |
| `ui/basic/` | 3 | 342 | S/A | `OverlayDropdownMenu` 为 S；`ChipBounce`/`DropdownColors` 为 A/B |
| `ui/search/` | 1 | 307 | B | 玻璃搜索浮层，与 A 的 `SearchBar` 用法同族，代码独立 |
| `ui/player/` | 12 | 4,561 | C（+B） | 全部新增；`DynamicFlowBackground` 来自 Melox |
| `ui/effects/`（glass + miuix） | 3 | 612 | B | `AuroraBackground` 与 A 的 `BgEffect*` 同属背景特效族但非同源；`CardGlass`/`AdvancedMaterial` 为自研 backdrop 上下文 |
| `ui/glass/GlassContextBridge.java` + `ui/GlassCapsule.kt` | 2 | 30 | C | 与官方 glass 模块对接的桥，A 无对应 |
| `ui/theme/` | 2 | 260 | A | 与 A 的 `theme/` 对应，重写 |
| `ui/utils/` | 5 | 293 | S/A | `ThemeUtils` 为 S；其余新增 |
| `music/` | 37 | 8,876 | C | 播放器业务，全部新增（`WebDavApi` 为 A 级协议同源） |
| `top/yukonga/`（5）+ `HyperApp.kt` | 6 | 315 | S | 对官方库的本地覆盖补丁，其中 `NativeTextField`、`shader/*` 源自 A 的 fork |
