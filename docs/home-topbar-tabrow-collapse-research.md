# 首页 TopBar/TabRow 跟随滑动与折叠：Miuix Demo / Melox 调研及本项目改造方向

> 调研日期：2026-11-30
> 目的：只做调研与方案设计，不改应用代码、不改应用内文案。
> 参考项目边界：`Melox-main/` 仅作源码对照与 UX 样板，不参与本项目构建、修改、交付。

---

## 0. 调研对象与结论速览

| 内容 | 来源 |
| --- | --- |
| Miuix 首页左右滑动录屏 | `Downloads/Screenrecorder-2026-11-30-13-46-55-764.mp4` |
| Melox 歌手页上滑录屏 | `Downloads/Screenrecorder-2026-11-30-13-48-10-129.mp4` |
| Miuix Demo（与录屏一致的源码） | `tools/miuix-src/miuix-main`（`example/shared/.../AppContent.kt`、`IconPage.kt`、`utils/PageUtils.kt`；库版本 0.9.5） |
| Miuix Demo（早期副本） | `Downloads/miuix-main/miuix-main`（无 Glass/Original TabRow，不能解释录屏中的分段控件） |
| Melox 歌手页 | `Melox-main/app/src/main/java/com/melox/player/ui/screen/library/LibraryDetailScreens.kt`、`ui/component/SmallTopAppBar.kt`、`third_party/miuix/glass/src/com/melox/player/ui/glass/GlassCompactTopAppBar.kt` |
| 本项目 | `app/src/main/java/moe/megurine/music/ui/activities/MainActivity.kt`、`ui/screens/{TrendScreen,ArtistScreen,DetailScreens}.kt`、`ui/utils/BottomContentFade.kt` |

> 关键版本提示：本项目依赖 `miuix 0.9.5-rc02`。已核对本地 `miuix-glass.aar` 的 class 文件，仍包含 `visualContentOffset` 与 `bottomContent` 相关实现，因此本文方案在现有依赖上可做，无需升级 Miuix。

**一句话结论**：
- Miuix Demo 之所以能让 topbar、tabrow 和内容一起左右滑动，并不是做了什么共享顶栏平移动画，而是**每个主页自己持有一个 `Scaffold + GlassTopAppBar`，整页作为 `HorizontalPager` 的 page 被平移**。底栏固定在 Pager 之外。
- 折叠时，`GlassTopAppBar` 把 tabrow 放在 `bottomContent`，顶栏布局高度随 `ScrollBehavior.heightOffset` 收缩，`bottomContent` 的 y 坐标 = `contentTop + 大标题展开高度`，因此 tabrow 自动上移；标题通过 `collapsedFraction * 3` 淡出/模糊、小标题弹簧淡入。
- 模糊递归的规避方式是**采样层与玻璃组件分层**：`layerBackdrop` 只记录在 `Scaffold` 的 content Box 上，topbar/tabrow/overlay 位于该 Box 之外；tabrow 通过 `LocalGlassTopAppBarContext` / 自定义 CompositionLocal 拿到这个 backdrop，而绝不放在同一个记录层里。
- Melox 歌手页是同一套思想的 compact 变体：把“歌手头像+信息”作为 `expandedContent` 塞进顶栏，按 `heightOffset` 裁掉高度，同时做 `alpha + BlurEffect` 淡出，tabrow 跟着 `expandedHeight` 上移，小标题在折叠到 1/3 时弹簧出现。

---

## 1. Miuix Demo 首页：顶栏/TabRow 跟随横向滑动

### 1.1 页面骨架（为什么顶栏会跟着滑）

`AppContent.kt`：

```text
AppContent
 ├─ rememberPagerState(pageCount = 5) + MainPagerState（只负责选中页/导航/返回）
 ├─ CompositionLocalProvider(LocalMainPagerState ...)
 └─ Scaffold
     └─ Box
         ├─ AppNavHost → Route.Main → Home(...)
         └─ TopLayerHost（玻璃菜单覆盖层）
```

`Home(...)` 中：

- `pagerContent = remember(pagerState) { movableContentOf<PaddingValues, Modifier> { ... AppPager(...) } }`
  - 用 `movableContentOf` 把整个 Pager 作为可移动内容，在 NavDisplay 路由切换时保留组合与滚动状态。
- 竖屏 `CompactScreenLayout`：`Scaffold(bottomBar = NavigationBar(...))`，content Box 只包住 `pagerContent`。
- `AppPager`：一个全宽 `HorizontalPager`，`pageContent` 依次是 `MainPage / IconsPage / ColorPage / TextStylePage / SettingsPage`。
- **每个 page 内部都有自己的 `Scaffold(topBar = { AdaptiveTopAppBar(...) })`。**

因此横向滑动时，`HorizontalPager` 平移的是整个 page 组合，**topbar 和 tabrow 作为 page 的一部分天然跟着内容平移**。底部 `NavigationBar` 放在 Pager 外，因此固定不动；它通过 `MainPagerState.selectedPage` 高亮当前项，点击时用 `springAnimateToPage` 驱动 Pager。

`@image#1` 录屏里 Home → Icon → Color → TextStyle 的切换，标题从 “Home” 变成 “Icon” 等，是不同 page 各自标题被平移进视区，而不是一个共享标题做 crossfade。

### 1.2 Icon 页的折叠与 TabRow 上移

`IconPage.kt` 关键结构：

```kotlin
val topAppBarScrollBehavior = MiuixScrollBehavior()
val backdrop = rememberLayerBackdrop {
    drawRect(surfaceColor)
    drawContent()
}
val lazyListState = rememberLazyListState()
val headerHeight = remember { mutableIntStateOf(0) }
val visualContentOffset: () -> Float = { ... }

Scaffold(
    topBar = {
        BlurredBar(backdrop.takeIf { blurActive }, blurActive) {
            AdaptiveTopAppBar(
                title = "Icon",
                scrollBehavior = topAppBarScrollBehavior,
                isContentScrolled = lazyListState.canScrollBackward,
                visualContentOffset = visualContentOffset,
                bottomContent = {
                    GlassSegmentedTabRow(
                        tabs = listOf("Glass", "Original"),
                        selectedIndex = if (glass) 0 else 1,
                        onSelect = { ... },
                        backdrop = backdrop,
                        surfaceAlpha = if (blurActive) 1f else 0f,
                        modifier = Modifier.padding(horizontal = 12.dp)
                            .padding(top = 6.dp, bottom = 12.dp),
                    )
                },
            )
        }
    },
) { innerPadding ->
    Box(modifier = if (blurActive) Modifier.layerBackdrop(backdrop) else Modifier) {
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.pageScrollModifiers(..., topAppBarScrollBehavior),
            contentPadding = pageContentPadding(innerPadding, padding, isWideScreen),
        ) { /* header item + icon rows */ }
    }
}
```

要点：

1. `GlassSegmentedTabRow` 在 **`AdaptiveTopAppBar.bottomContent`**，不是内容列表里；因此它属于顶栏高度的一部分。
2. `visualContentOffset` 由 `LazyListState` 手工推导：
   - `firstVisibleItemIndex == 0`：取 `-firstVisibleItemScrollOffset + overscrollOffset`；
   - `firstVisibleItemIndex == 1`：取 `-(measuredHeaderHeight + offset) + overscrollOffset`；
   - 更后面：取 `-saturatedScrollDistance`，其中 `saturatedScrollDistance = max(RampStart + RampDistance, ProgressiveBlurRampDistance) = max(32dp, 48dp) = 48dp`。
   - 这样即便列表前面有 header 卡片，顶栏模糊/折叠进度也能在第一行图标经过后饱和，不会“越滑越淡”。
3. `AdaptiveTopAppBar`（`utils/PageUtils.kt`）在玻璃样式下调用 `GlassTopAppBar`，把 `scrollBehavior / visualContentOffset / isContentScrolled / bottomContent` 原样下传，并注入 `LocalTopAppBarBackdrop`。
4. `BottomContent` 的高度会被 `GlassTopAppBarMeasurements` 测量并计入顶栏背景带高度（`topInsets + CollapsedHeight + bottomContentHeight`），所以正文的 `innerPadding.calculateTopPadding()` 自动包含 TabRow，**不能再手动加一份 TabRow 高度**。

### 1.3 标题折叠与 TabRow 上移的底层机制

`GlassTopAppBar.kt`：

- `collapseRamp(scrollBehavior, visualContentOffset)`：`(-offset - RampStart) / RampDistance` 限制到 `[0,1]`，`RampStart = 0.dp`，`RampDistance = 32.dp`。它驱动顶栏底色带、阴影、按钮材质。
- `progressiveBlur=true` 时，先创建 `progressiveBackdrop`：
  ```kotlin
  rememberLayerBackdrop {
      with(rawBackdrop) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
      drawContent()
  }
  ```
  再把它作为 `LocalGlassTopAppBarContext.buttonBackdrop` 下发给按钮和 TabRow。也就是说玻璃控件采样的是“重新记录过的背景层”，不是采样自己所在的绘制树。
- 背景带用 `progressiveTextureBlur(backdrop = rawBackdrop)`，透明度由 `visualContentOffset / ProgressiveBlurRampDistance`（48dp）驱动。

`TopAppBar.kt`（`BlurTopAppBar` 布局）：

- `scrolledOffset = scrollBehavior.state.heightOffset`（负值表示上滑）。
- `largeTitleFade = collapsedFraction * 3`，大标题 `alpha = 1 - fade`，并附加 `BlurEffect(radius * fade)`；这就是录屏里标题“虚化消失”的来源。
- 小标题 `smallTitleVisible = collapsedFraction * 3 >= 1`，用 `folmeSpring` 做 `alpha 0→1`、`translationY 20→0`。
- `barHeight` 从 `CollapsedHeight + expansion` 按 `|offset| / expansion` 线性收缩到 `CollapsedHeight`。
- `contentTop = max(barHeight + padding, smallTitleBottom + padding)`。
- **`bottomContentPlaceable.placeRelative(0, contentTop)`**：TabRow 的 y 直接由 `contentTop` 决定，标题收起 → `contentTop` 变小 → TabRow 自动上移。

### 1.4 模糊递归为什么不会在这里发生

核心是**记录层与消费者分层**：

1. `backdrop = rememberLayerBackdrop { drawRect(surfaceColor); drawContent() }`；
2. `Modifier.layerBackdrop(backdrop)` 只加在 `Scaffold` 的 **content Box** 上；
3. `topBar = { BlurredBar(...) { AdaptiveTopAppBar(...) } }` 是 `Scaffold` 的另一个 slot，位于 content Box 之外；
4. `BlurredBar` 通过 `LocalTopAppBarBackdrop` 把 backdrop 传给顶栏内的按钮/TabRow；
5. `GlassTopAppBar` 内部再 `rememberLayerBackdrop { drawBackdrop(rawBackdrop, coordinates); drawContent() }` 生成 `progressiveBackdrop` 给玻璃控件，仍然没有把控件自身写回采样源；
6. 运行时着色器不支持时，`blurActive=false`，`backdrop=null`，顶栏退化为纯色，TabRow 用 `surfaceAlpha=0` 仍可正常显示/点击。

这与本项目此前踩过的坑完全一致：`TrendScreen` 的 `GlassTabRow` 一旦塞进主页 content 的 `.layerBackdrop(backdrop)` Box，就会采样到自身绘制并递归闪退；正确做法是放到顶栏 slot，或改采样只含壁纸的 `wallpaperBackdrop`。

---

## 2. Melox 歌手页：头像信息模糊消失 + 标题折叠 + TabRow 上移

### 2.1 页面骨架

`ArtistDetailScreen`：

```kotlin
val scrollBehavior = MiuixScrollBehavior()
val backdrop = rememberBlurBackdrop(captureCoordinates = { backdropCaptureCoordinates })
val pagerState = rememberPagerState(pageCount = { 2 })

PageScaffold(
    topBar = {
        TopBarBackdrop(backdrop = backdrop) {
            SmallTopAppBar(
                title = artist.name,
                scrollBehavior = scrollBehavior,
                expandedContent = { ArtistDetailHeader(artist) },
                showTitleWhileExpanded = false,
                bottomContent = { LibraryDetailTabs(tabs, pagerState, backdrop, ...) },
            )
        }
    },
) { padding ->
    Box(Modifier.fillMaxSize()
        .then(backdrop?.let { Modifier.onGloballyPositioned { ... }.layerBackdrop(it) } ?: Modifier)) {
        HorizontalPager(state = pagerState) { page ->
            val activeScrollBehavior = scrollBehavior.takeIf { page == pagerState.currentPage }
            LazyColumn / LazyVerticalGrid(
                modifier = Modifier.nestedScroll(activeScrollBehavior.nestedScrollConnection)
                    .overScrollVertical(scrollBehavior = activeScrollBehavior),
                contentPadding = ... padding.calculateTopPadding() ...,
            )
        }
    }
}
```

要点：

- `backdrop` 由 `rememberBlurBackdrop` 记录，只贴在 content Box 上；顶栏通过 `TopBarBackdrop → LocalGlassTopBackdrop` 获取，天然避开递归。
- `scrollBehavior` 只有一个，**只接当前 pager 页**的 `nestedScroll`，避免两页同时抢滚动。
- 顶栏标题默认是歌手名；多选模式下切换为选择标题，`showTitleWhileExpanded = selectionMode` 让多选时即使头部展开也强行显示紧凑标题。

### 2.2 `GlassCompactTopAppBar` 的折叠算法

`third_party/miuix/glass/.../GlassCompactTopAppBar.kt`：

```kotlin
val collapsible = expandedContent != null
val scrollState = scrollBehavior?.state
val titleFade = { ((scrollState?.collapsedFraction ?: 0f) * 3f).coerceIn(0f, 1f) }

if (expandedContent != null) {
    Box(
        Modifier.drawWithContent { clipRect(top = -compactHeaderHeight) { drawContent() } }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val offset = scrollState?.heightOffset ?: 0f
                val height = (placeable.height + offset).toInt().coerceIn(0, placeable.height)
                layout(placeable.width, height) {
                    if (height > 0) placeable.placeRelative(0, height - placeable.height)
                }
            }
    ) {
        Box(
            Modifier.onSizeChanged { size ->
                val limit = -size.height.toFloat()
                scrollState.heightOffsetLimit = limit
                scrollState.heightOffset = limit * scrollState.collapsedFraction
            }.graphicsLayer {
                val fade = titleFade()
                alpha = 1f - fade
                val radius = titleBlurRadius.toPx() * fade
                renderEffect = if (radius > 0.1f && fade < 1f) BlurEffect(radius, radius, TileMode.Decal) else null
            }
        ) { expandedContent() }
    }
}
```

- `heightOffsetLimit = -headerHeight`，滚动时 `heightOffset` 从 `0 → -headerHeight`。
- 展开区的**布局高度** = `(headerHeight + heightOffset).coerceIn(0, headerHeight)`；内容底部锚定，因此视觉上是“从下往上被裁掉”。
- `alpha = 1 - fade`、`BlurEffect(radius * fade)` 让头像/姓名/统计在高度收缩的同时模糊淡出。`fade` 在 `collapsedFraction = 1/3` 时已到 1，所以信息区消失得比标题折叠更快。
- 小标题：
  ```kotlin
  val smallTitleVisible by derivedStateOf { !collapsible || showTitleWhileExpanded || titleFade() >= 1f }
  Animatable(alpha), Animatable(translationY)
  ```
  用 `folmeSpring(damping=1f, response=0.3f/0.15f)` 做淡入/淡出 + 20px 位移；隐藏时也带 0.5× 的模糊。
- `bottomContent.placeRelative(0, contentTop + expandedHeight)`：TabRow 随 `expandedHeight` 减小而匀速上移，最终停在紧凑标题下方。
- `DisposableEffect` / `onSizeChanged` 会维护 `heightOffsetLimit`，页面销毁时恢复旧值，避免把一个页面的折叠上限污染到别的页面。

`LibraryDetailTabs` 使用 `GlassSegmentedTabRow(selectedIndex = pagerState.targetPage)`，点击用 `springAnimateToPage`，`backdrop` 来自顶栏上下文，`surfaceAlpha = LocalGlassTopAppBarContext.current.materialProgress`，即滚动/折叠越深玻璃材质越实。

### 2.3 录屏对应现象

- 约 0.5s：`ArtistDetailHeader`（头像 72dp + 歌手名 + 4 首 / 3 张专辑）完整显示，TabRow 在其下方，紧凑标题不可见。
- 约 3s：头像与文字明显模糊、淡出，TabRow 已上移约 40px，紧凑标题尚未出现。
- 约 6s：歌手名以紧凑标题形式弹簧淡入，TabRow 继续贴近顶栏。
- 约 9s：录屏开始反向滑动，展开区再次出现，说明整个过程可逆且由同一个 `heightOffset` 驱动。

---

## 3. 本项目现状与三个改进方向

### 3.1 本项目现状

- `MainActivity` 是**共享顶栏**：`Scaffold(topBar = { GlassTopAppBar(...) })`，`content` Box 上 `.layerBackdrop(backdrop)`。顶栏是 content Box 的兄弟节点，采样安全。
- `PagerTopBarScrollSync` 把四个页面的 `ScrollBehavior.state.{heightOffset, contentOffset, overscrollOffset}` 按 pager offset 插值给共享顶栏，并同步 `heightOffsetLimit`。竖屏四个页面里，探索/设置接了 `nestedScroll`，趋势页当前没有接收 `scrollBehavior`。
- 音乐库采用 `DetailPage(glassTabBar = true)`：顶栏固定不折叠，TabRow 放 `bottomContent`；本项目这套逻辑已稳定。
- 歌手页 `ArtistScreen` 自己实现 `pagerHeaderScroll`（跨页插值的 header 滚动量）、`collapsedTitleAlpha`、`pagerHeaderAlpha`，并把 header 放在内容层之上用 `graphicsLayer(translationY/alpha)` 手动上移淡出。它已经是“健壮版”，改造时不要推翻。

### 3.2 方向一：把首页导航 TopBar 改成和内容一样左右滑动

**推荐做法（贴近官方）**：从“共享顶栏”改为“每页自带顶栏”。

1. `MainActivity` 的 `RootRoute` 只保留底部导航、播放条、覆盖层；删掉 `Scaffold.topBar` 里的共享 `GlassTopAppBar`。
2. 把顶栏拆成 `HomeTopBar(title, tab, scrollBehavior, bottomContent?)`，分别放进 `ExploreScreen / TrendScreen / PlaylistScreen / SettingsScreen` 各自顶部的 `Scaffold(topBar=...)`。
   - 标题直接写死为各页标题，不再做 `shownTitle/titleSwapAlpha` 跨页切换；多选中态的标题动画保留在对应页面内部。
3. Pager 仍用 `HorizontalPager`；用 `movableContentOf` 包住 pagerContent，避免二级路由切换时丢失状态；`PagerNavigationSpringSpec + springAnimateToPage` 保留。
4. `MainPagerState` 式状态：保留现有 `selectedTab` / `isNavigating` / `navJob` 三者关系；底栏点击先置 `selectedTab` 再 `animateToPage`，手指滑动时反向同步。
5. backdrop 分层沿用当前结构：每页 content Box 记录自己的 `layerBackdrop`，顶栏作为 `Scaffold.topBar` 在外；通过 CompositionLocal 把 backdrop 注入顶栏与 TabRow。

**为什么不用“共享顶栏 + translationX 跟随 pager offset”**：那样只能移动标题文字，TabRow 和按钮不会跟着走；还会让顶栏采样层和页面层错位，模糊/材质联动很难对齐。官方方案是结构性方案，不是位移动画。

**风险与成本**：改动面最大，涉及四个首页页面、导航/返回、搜索覆盖层、侧栏避让；建议最后做，并在每个页面单独回归竖屏/横屏/平板。

### 3.3 方向二：让趋势页标题可折叠、TabRow 可移动、顶部有模糊渐变

**推荐做法**：

1. 先执行方向一（或至少给趋势页独立的 `MiuixScrollBehavior`），给 `TrendScreen` 增加 `scrollBehavior: ScrollBehavior` 参数，并在 `LazyVerticalGrid` 上接 `.nestedScroll(scrollBehavior.nestedScrollConnection)` + `.overScrollVertical(...)`。
2. 把 `GlassTabRow("榜单"/"排行榜")` 从 `TrendScreen` 内容里移到该页 `GlassTopAppBar.bottomContent`；`selectedTab` 状态提升到页面顶部或 ViewModel，使 topbar 与 grid 都能读。
   - 删除现有 `topInset + 4dp` 的手动 padding 与 `Spacer(14.dp)`，改由 `innerPadding.calculateTopPadding()` 统一避让。
3. 顶栏设置 `scrollBehavior`、`isContentScrolled = gridState.canScrollBackward`、`progressiveBlur = advancedMaterial && backdrop != null`，并传 `visualContentOffset`：
   - 用 `gridState.firstVisibleItemIndex / firstVisibleItemScrollOffset` 推导负值；
   - 网格没有独立 header，可直接 `-firstVisibleItemScrollOffset`；若未来加 header，则照 `IconPage` 的 `headerHeight` 分支处理；
   - 饱和值取 `max(RampStart + RampDistance, ProgressiveBlurRampDistance) = 48dp`。
4. TabRow 的 `backdrop` 用顶栏上下文（`LocalGlassTopAppBarContext.current.backdrop`）或本项目等价的 CompositionLocal，**绝不能再用主页 content 的 `backdrop`**；`surfaceAlpha` 用 `materialProgress` / `isContentScrolled` 驱动。
5. 折叠效果由 Miuix 自带布局给出：`largeTitle = "趋势"`，`bottomContent = TabRow`，标题按 `collapsedFraction*3` 淡出/模糊，小标题弹簧出现，TabRow 随 `contentTop` 自动上移。无需自己写 `translationY`。

**如果暂时不做方向一**：最小折中是保留共享顶栏，但把趋势页 TabRow 放进共享顶栏的 `bottomContent`（条件 `selectedTab == 1`），并把 `trendScrollBehavior` 接到 grid；顶栏标题/大标题仍由共享状态驱动。这样能拿到折叠与模糊，但横向滑动时顶栏不会随页平移。

### 3.4 方向三：歌手页上滑时信息模糊消失、标题自然折叠

本项目歌手页已经有 `pagerHeaderScroll`、`headerHeightPx`、`collapsedTitleAlpha`、`pagerHeaderAlpha` 四个可靠状态，建议**在这些状态上叠加 Melox 的 compact header 语义**，而不是重写：

1. 给 `DetailPage` 增加一个可选 `expandedContent`（默认空），歌手页把头像/名字/统计作为 `expandedContent` 传入；顶栏保持 `bottomContent = 歌曲/专辑 TabRow`。
2. 折叠进度统一用现有 `pagerHeaderScroll`（它已跨 songs/albums/info 三页插值）：
   - `fade = (pagerHeaderScroll / headerHeightPx * 3).coerceIn(0,1)`，对应 Melox 的 `collapsedFraction*3`；
   - `expandedHeight = headerHeightPx - pagerHeaderScroll`，范围 `[0, headerHeightPx]`；
   - header 容器 `.graphicsLayer { alpha = 1 - fade; renderEffect = BlurEffect(radius * fade) }`，并只绘制底部锚定后的可视部分；
   - TabRow 的 y 改为 `contentTop + expandedHeight`，随之上移；
   - 小标题用 `fade >= 1` 触发弹簧 alpha/translationY，替换当前简单的 `collapsedTitleAlpha` 开关。
3. 把 `heightOffsetLimit = -headerHeightPx` 与 `heightOffset = limit * fraction` 接到现有 `scrollBehavior`，并在页面 dispose 时恢复旧值；三页共存时只让当前页响应 `nestedScroll`。
4. **不要**把 header 作为 overlay 塞进 `.layerBackdrop(backdrop)` 的 content Box；它必须和顶栏一样位于采样层之外，TabRow 采样顶栏注入的 backdrop。
5. 保留现有 `reveal` 入场动画；它与滚动折叠是两个独立阶段，不要互相覆盖。

**风险与成本**：中等；只对歌手页生效，复用现有状态，最安全，建议作为三项里的第一步落地验证。

---

## 4. 适配原理总结

```text
横向滑动：
  HorizontalPager 平移整个 page（page 内含 Scaffold + TopBar + TabRow）
  → TopBar/TabRow 天然跟随内容；底栏固定在 Pager 外

纵向折叠：
  ScrollBehavior.state.heightOffset (0 → -headerHeight)
  → collapsedFraction = |offset| / heightOffsetLimit
  → fade = collapsedFraction * 3
  → 大标题/展开区 alpha = 1 - fade，BlurEffect(radius * fade)
  → 小标题 fade>=1 时 spring 淡入 + translationY 20→0
  → barHeight / expandedHeight 收缩
  → bottomContent(TabRow) 的 y = contentTop + expandedHeight，自动上移

玻璃材质：
  backdrop 只记录 content 层（drawRect(surface) + drawContent()）
  → 顶栏/TabRow/overlay 位于该层之外
  → 通过 CompositionLocal 注入 backdrop
  → progressiveBlur 再包一层 progressiveBackdrop 供玻璃控件采样
  → 不支持运行时着色器时降级为纯色，TabRow 用 surfaceAlpha=0
```

---

## 5. 常见坑与完善修改建议

1. **模糊递归第一铁律**：玻璃组件采样到的 `backdrop` 绝不能包含它自身的绘制。`(TrendScreen → 主页 content backdrop)` 导致启动闪退就是实例。顶栏 slot、content Box、overlay 三者要拆开。
2. **顶栏高度只能有一份来源**：TabRow 进 `bottomContent` 后，`innerPadding.calculateTopPadding()` 已包含它；不要再叠加 `topInset`、Spacer 或手动 `offset`。
3. **共享顶栏与页内顶栏二选一**：共享顶栏无法让顶栏随横向 Pager 平移；页内顶栏需要把导航高亮/返回态和 scrollBehavior 状态同步好。不要两边同时画顶栏。
4. **折叠进度单一来源**：优先用 `ScrollBehavior.state.heightOffset / collapsedFraction`；只有列表前方还有 header item 时才像 `IconPage` 那样计算 `visualContentOffset`，并记得饱和到 48dp。不要混用 `firstVisibleItemIndex` 和 `heightOffset` 驱动同一段动画。
5. **`heightOffsetLimit` 生命周期**：header 测量完成后再设；页面切换/销毁时恢复旧值；多 Pager 页只用当前页接 `nestedScroll`，否则滚动会被两个页面抢。
6. **预组合与离屏页**：`HorizontalPager(beyondViewportPageCount >= 1)` 会提前组合相邻页；网络请求、动画、模糊采样都要有 `active` 门控，离屏页不要采样错误 backdrop。
7. **标题淡出阈值冲突**：`collapsedFraction*3` 在 1/3 处就让小标题出现；若项目还有多选中态标题动画，需要让两者共享同一个 `titleAlpha`，否则会出现两个标题同屏。
8. **降级路径**：`isRuntimeShaderSupported()` / `LocalAdvancedMaterialEnabled` 为 false 时，`backdrop=null`、`progressiveBlur=false`、TabRow 用 `surfaceAlpha=0`，界面仍能滑动/折叠/点击；不能只在高级材质下正确。
9. **滚动阶段避免重组**：状态读取放在 `derivedStateOf` / layout / draw lambda 中，别在 `graphicsLayer { }` 之外触发组合；Melox 与 Miuix 都用 `rememberUpdatedState` + 布局阶段读取来保证 90fps 录屏里的顺滑度。
10. **文案铁律**：本次只做调研与方案；任何顶栏标题、Tab 文案的新增/改写仍需用户明确授权。
11. **交付铁律**：真正改代码后仍按项目约定执行 `-PappVersionCode/-PappVersionName`、`:app:assembleRelease`、`aapt2 dump badging`、覆盖 release APK 与 `SHA256SUMS.txt`，不生成 zip。

---

## 6. 建议落地顺序

1. **方向三**（歌手页）：风险最低，复用现有 `pagerHeaderScroll`，可在单页内验证模糊/折叠/TabRow 上移三件套。
2. **方向二**（趋势页）：在方向一完成前可先做共享顶栏折中版；完成后再接进页内顶栏。
3. **方向一**（首页顶栏跟随滑动）：改动面最大，最后做；做完后回归底栏高亮、返回键、搜索覆盖层、横屏侧栏与播放页展开/收起。

三步都完成后，首页将同时具备：左右滑动时顶栏/TabRow 与内容同帧平移、带 TabRow 页面的标题折叠与 TabRow 上移、以及全程不递归的渐进模糊顶栏。
