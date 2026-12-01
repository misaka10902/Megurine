# Miuix Glass BottomSheet 顶栏下方分段 Tab 调研

## 结论摘要

Miuix Demo 的 `Featured / Shortcuts` 并没有使用特殊的「悬浮 Tab 组件」：它们是通过 `GlassBottomSheet(headerBottomContent = ...)` 放进 **Header 内部**、位于标题行之后的普通内容，再配合 `progressiveBlur = true` 让整个 Header 以覆盖层方式叠在正文之上。Tab 本体是 `GlassSegmentedTabRow`，其玻璃材质的强弱由当前页的滚动状态驱动（`surfaceAlpha`），因此静止时呈低调的轨道底色、滚动后浮起为玻璃；文字和指示块始终可见。

若移植到本项目的「播放队列」弹层，**最关键的约束**是：Tab 必须放在 `headerBottomContent`，`progressiveBlur` 必须为 `true`，`scrollOffset` 必须跟随当前激活页，且 `innerPadding.calculateTopPadding()` 会自动包含新增的 Tab 高度——现有手动偏移与列表高度公式需要复核，不能简单叠加。

---

## 1. 调研对象与版本

| 项目 | 路径 / 值 |
| --- | --- |
| Demo 源码 | `C:\Users\misaka10902\Downloads\miuix-main\miuix-main\example\shared\src\commonMain\kotlin\component\GlassBottomSheetDemo.kt` |
| 源码快照版本 | `build-logic/src/main/kotlin/BuildConfig.kt` 中 `LIBRARY_VERSION = "0.9.5"`（非 Git 仓库，无法读取提交号） |
| 本项目依赖 | `gradle/libs.versions.toml` 中 `miuix = "0.9.5-rc02"` |
| API 可用性 | 已核对本地 Gradle 缓存中的 `miuix-glass.aar`：`GlassSegmentedTabRow`、`GlassBottomSheet` 及相关 Defaults 类均存在，无需新增依赖 |

> 版本差异提示：Demo 来自 0.9.5 主线源码，项目使用 0.9.5-rc02。二者 API 名称与参数结构一致，但上线前仍应以实际编译为准。

---

## 2. Demo 的具体实现

### 2.1 状态组织（`GlassBottomSheetDemo.kt:61-75`）

```kotlin
val pagerState = rememberPagerState(pageCount = { 2 })
var selectedTab by remember { mutableIntStateOf(0) }
LaunchedEffect(pagerState) {
    snapshotFlow { pagerState.targetPage }.collect { selectedTab = it }
}
val featuredScrollState = rememberScrollState()
val shortcutsScrollState = rememberScrollState()
val scrollStates = listOf(featuredScrollState, shortcutsScrollState)
val isScrolled by derivedStateOf { scrollStates[pagerState.currentPage].value > 0 }
```

要点：

- Tab 选中态取自 `pagerState.targetPage`，而不是 `currentPage`。这样手指拖动过程中指示器提前跟随目标页，避免来回抖动。
- 每个页面各自持有 `ScrollState`，`isScrolled` 只读取**当前页**的滚动值。
- `tabTitles = listOf("Featured", "Shortcuts")`。

### 2.2 Tab 的挂载位置（`GlassBottomSheetDemo.kt:76-131`）

```kotlin
GlassBottomSheet(
    show = show,
    insideMargin = DpSize(0.dp, 0.dp),
    progressiveBlur = true,
    scrollOffset = { scrollStates[pagerState.currentPage].value.toFloat() },
    title = "Glass BottomSheet",
    backdrop = backdrop,
    headerBottomContent = {
        if (backdrop != null) {
            val tabSurfaceAlpha = if (isScrolled) 1f else 0f
            GlassSegmentedTabRow(
                tabs = tabTitles,
                selectedIndex = selectedTab,
                onSelect = { index ->
                    selectedTab = index
                    coroutineScope.launch { pagerState.animateScrollToPage(index) }
                },
                backdrop = backdrop,
                surfaceAlpha = tabSurfaceAlpha,
                trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            )
        }
    },
) { innerPadding -> /* HorizontalPager */ }
```

要点：

- Tab 位于 `headerBottomContent`，不是 `content`。所以它属于 Header 的一部分，滚动时固定在标题下方。
- `backdrop != null` 才渲染 Tab：这是 Demo 对「高级材质关闭 / 运行时着色器不可用」的降级处理。
- `surfaceAlpha = if (isScrolled) 1f else 0f`：静止时只显示 `trackColor` 轨道和文字/指示块，滚动后玻璃材质才浮现。
- `trackColor` 被显式覆盖为 `onSurface.copy(alpha = 0.06f)`，比组件默认的静止轨道色更贴合暗/亮两种主题。
- 点击 Tab 时先更新本地选中态，再 `animateScrollToPage(index)`；不依赖滑动反向同步。

### 2.3 页面内容（`GlassBottomSheetDemo.kt:132-188`）

`content` 是一个 `HorizontalPager`，每个 page 内部用 `Column + verticalScroll(scrollStates[page])`，并依次应用：

```kotlin
.padding(innerPadding)
.padding(horizontal = 12.dp)
.navigationBarsPadding()
.padding(bottom = 16.dp)
```

`innerPadding` 来自 `GlassBottomSheet`，在 `progressiveBlur = true` 时等于 Header 的测量高度；这是正文不钻到标题/Tab 底下的关键。

---

## 3. 为什么看起来是「叠加在顶栏标题下面」

### 3.1 Header 的组装顺序

`BottomSheetContentLayout.kt:985-1006`（覆盖模式）与 `1116-1159`（普通模式）中，Header 的固定顺序为：

1. `DragHandleArea`：24dp 拖拽把手区；
2. `TitleAndActionsRow`：标题行，`padding(top = 6.dp, bottom = 12.dp)`，开始/结束按钮与居中标题同层；
3. `headerBottomContent()`：也就是 Demo 的分段 Tab；
4. 之后才是正文内容。

普通模式下这四段是线性堆叠（`BottomSheetStandardColumn`）；覆盖模式下 Header 与 Body 分开测量、再叠放。

### 3.2 覆盖层的测量与放置

`BottomSheetContentLayout.kt:1049-1089`（`BottomSheetOverlayColumn` → `BottomSheetOverlayLayout`）使用 `SubcomposeLayout`：

- 先测量 Header，得到 `measuredHeaderHeight`；
- 把该高度写进 `contentPadding` 的 `top`，正文通过 `innerPadding` 获得顶部留白；
- 布局时依次放置：背景 → Body（y=0）→ Header 背景带 → Header（y=0）。

也就是说，**Header 与正文在同一坐标原点重叠**，正文靠 `top padding` 避开；Header 中包含标题和 Tab，因此视觉上就是「Tab 叠在标题行的正下方，正文从 Tab 下方开始」。

### 3.3 滚动时的材质联动

`GlassBottomSheet.kt:284-341` 定义 `headerBackground`：

- 带高 = `headerHeightPx + ProgressiveBlurOverhang`；
- 透明度 = `scrollOffset / rampDistancePx`，由外部传入的滚动像素驱动；
- 材质可用时用 `progressiveTextureBlur` + 渐变 scrim，不可用时退化为纯色渐变。

同时，`GlassBottomSheet.kt:187-195` 用 `scrollOffset() > 1f` 得到 `isContentScrolled`，并通过 `GlassHeaderContext` 下发给 Header 内的按钮和 `headerBottomContent`。`GlassTabRow.kt:841-853` 中 Tab 优先从 `LocalGlassHeaderContext` 取 backdrop，再按 `surfaceAlpha` 做 `animateFloatAsState` 渐变；**指示块和文字不受 `surfaceAlpha` 影响，始终可见**。

### 3.4 组件尺寸基线

`GlassSegmentedTabRowDefaults`（`GlassTabRow.kt:711-771`）：轨道高 40dp、内边距 3dp、Tab 间距 8dp、Tab 水平内边距 16dp，轨道与指示块均为胶囊形。

---

## 4. 移植到「播放队列」弹层的注意事项

### 4.1 现有弹层结构

`app/src/main/java/moe/megurine/music/ui/components/PlaybackQueueSheet.kt`：

- 使用 `HyperSheet` 包装 `GlassBottomSheet`，`insideMargin = DpSize(0, 0)`、`immersive = true`、`progressiveBlur = true`；
- `scrollOffset` 已经按电台 / 本地队列返回当前列表的滚动像素，首个可见项 index > 0 时返回 `Float.MAX_VALUE`；
- `headerBottomContent` 当前被副标题占用，并用 `.offset(y = (-17).dp)` 做视觉微调；
- 正文用 `LazyColumn`，高度为 `listMaxHeight + listTopPadding`，其中 `listTopPadding = innerPadding.calculateTopPadding()`；
- `endAction` 的「定位当前歌曲 / 清空队列」只在非电台模式显示。

### 4.2 必须遵守的约束

1. **Tab 放进 `headerBottomContent`，不要放进 `content`。**
   放正文里会随列表滚走，且不会进入 Header 的测量高度，失去「固定在标题下方」和自动顶部留白。

2. **`progressiveBlur` 必须保持 `true`。**
   若为 `false`，`BottomSheetOverlayLayout` 走 `overlayHeader = false` 分支，正文收到的 `innerPadding` 是 `PaddingValues(0.dp)`（`BottomSheetContentLayout.kt:925`），Header 与正文线性堆叠、也没有渐进模糊带。Tab 仍会显示，但不再是 Demo 的叠加效果。

3. **`scrollOffset` 必须跟随当前激活页。**
   现有实现只区分电台 / 本地。加 Tab 后需要为每个页保留独立滚动状态（或一个 `LazyListState` + 一个电台 `LazyListState`），并按选中页返回对应值。`Float.MAX_VALUE` 的哨兵值要保留，表示「已滚过首项」时让 Header 材质完全展开。

4. **backdrop 与高级材质开关要一致。**
   `GlassSegmentedTabRow` 的 `backdrop` 参数是非空类型；Demo 在 `backdrop == null` 时直接不渲染。本项目 `HyperSheet` 在 `LocalAdvancedMaterialEnabled` 为 false 时会把 `backdrop = null` 传给 `GlassBottomSheet`，因此播放队列里也应用同样的开关（读取 `LocalAdvancedMaterialEnabled.current` 或判断传入的 `backdrop`），否则降级路径下会出现玻璃采样缺失或视觉不一致。

5. **Header 高度会自动变化，禁止手工再加一份。**
   Tab 的 40dp 轨道 + 12dp 底部 padding 会被计入 `measuredHeaderHeight`，并自动体现在 `innerPadding.calculateTopPadding()`。现有副标题的 `offset(y = (-17).dp)` 是针对「只有标题」的补偿，与 Tab 共存时极易出现重叠或空隙，应重新核对。正文的 `listMaxHeight + listTopPadding` 也会随 Header 变高而增加总高度，短屏 / 横屏下要检查是否超过 `windowHeight - topInset` 被截断。

6. **分页与滚动的职责边界。**
   `HorizontalPager` 放在 `content` 层，每页内部自己 `verticalScroll` / `LazyColumn`；不要把整页再包一层 `verticalScroll`，否则与弹层的 nestedScroll 拖拽、列表自身的滚动会互相抢占。Tab 点击用 `animateScrollToPage`，选中态用 `targetPage` 派生。

7. **电台页与本地页的操作栏需要区分。**
   现有 `endAction` 的清空/定位按钮只针对本地队列，且电台页有「切换至内置音源」行操作。若两个 Tab 承载不同数据源，标题右侧按钮与 Tab 选中态必须联动，避免出现「Tab 是电台、按钮却操作本地队列」的状态错位。

8. **文案铁律。**
   项目约定：未经用户授权，不允许新增、删除或改写应用内任何中文文案。Tab 标签、副标题、空状态提示都属于应用内文案。需要新标签时必须先拿到明确授权；本轮只做调研，不改任何文案。

9. **构建约束不变。**
   不新增依赖；保持严格 Kotlin 编译（0 警告 0 错误）、dex 不压缩、`media3_icon_circular_play.xml` 不删除。改动后按项目铁律使用 `-PappVersionCode/-PappVersionName` 构建并核对 badging。

---

## 5. 建议的最小落地骨架（供实现阶段参考）

```kotlin
// PlaybackQueueSheet 内，仅示意结构；文案需用户授权后才能确定
var selectedTab by remember { mutableIntStateOf(0) }
val localListState = rememberLazyListState()
val radioListState = rememberLazyListState()
val pagerState = rememberPagerState(pageCount = { 2 })
val scope = rememberCoroutineScope()

LaunchedEffect(pagerState) {
    snapshotFlow { pagerState.targetPage }.collect { selectedTab = it }
}
val activeOffset = {
    when (selectedTab) {
        0 -> localScrollOffset(localListState)
        else -> radioScrollOffset(radioListState)
    }
}

HyperSheet(
    /* 其余参数保持现状 */
    progressiveBlur = true,
    scrollOffset = activeOffset,
    headerBottomContent = {
        if (advancedMaterial && backdrop != null) {
            GlassSegmentedTabRow(
                tabs = tabTitles,
                selectedIndex = selectedTab,
                onSelect = { index ->
                    selectedTab = index
                    scope.launch { pagerState.animateScrollToPage(index) }
                },
                backdrop = backdrop,
                surfaceAlpha = if (isScrolled) 1f else 0f,
                trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            )
        }
    },
) { innerPadding ->
    HorizontalPager(state = pagerState) { page ->
        // 每页各自的 LazyColumn，内容顶部使用 innerPadding.calculateTopPadding()
    }
}
```

> 注意：上述骨架中的 `tabTitles`、`isScrolled`、`localScrollOffset` 等为占位名；实际落地时必须先确认文案授权与两个列表的滚动状态语义。

---

## 6. 验收清单

- 竖屏 / 横屏 / 平板三种形态下，Tab 均固定在标题下方，不随列表滚动。
- 静止时 Tab 只显示轨道与文字；列表滚动后玻璃材质渐显；停止滚动返回顶部后材质收回。
- 点击 Tab 与横向滑动均能切换页面，指示器跟随 `targetPage`，无来回抖动。
- 长列表滚到中部后，正文首行不会被标题/Tab 遮挡；`innerPadding` 未重复计算。
- 关闭高级材质或设备不支持运行时着色器时，界面正常降级，无空白 Tab、无异常采样。
- 小屏 / 横屏下弹层总高度不超过可用高度，列表仍可完整滚动到底。
- 严格编译通过，release 产物版本参数与校验和按项目铁律核对。

---

## 7. 参考文件索引

| 用途 | 路径 |
| --- | --- |
| Demo 主体 | `Downloads/miuix-main/miuix-main/example/shared/src/commonMain/kotlin/component/GlassBottomSheetDemo.kt` |
| GlassBottomSheet 材质 / headerContext | `miuix-glass/.../glass/GlassBottomSheet.kt` |
| Header 测量与覆盖布局 | `miuix-ui/.../layout/BottomSheetContentLayout.kt` |
| GlassSegmentedTabRow | `miuix-glass/.../glass/GlassTabRow.kt` |
| 本项目弹层包装 | `app/src/main/java/moe/megurine/music/ui/components/TrackMoreSheet.kt`（`HyperSheet`） |
| 本项目播放队列 | `app/src/main/java/moe/megurine/music/ui/components/PlaybackQueueSheet.kt` |
