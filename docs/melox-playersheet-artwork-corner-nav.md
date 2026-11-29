# Melox 播放界面：封面尺寸 / 屏幕圆角 / 导航栏跟随 三处细节调研

> 调研对象：`Melox-main`（`app/src/main/java/com/melox/player`），底栏样式限定 `BottomBarStyle.GLASS`
> 对照对象：本项目 test 分支（提交 `5e687c2` 之后的移植版本）`app/src/main/java/moe/megurine/music/ui/player/`
> 三块内容互相独立，可以分别落地：①封面尺寸恒等 → ②屏幕圆角 → ③导航栏跟随。

---

## 0. 结论速览

| 问题 | Melox 的做法 | 本质 |
|---|---|---|
| ① 播放/暂停封面大小不同，进出播放界面为什么不会突变 | 播放页上报给飞行层的矩形**是"可见矩形"**（容器尺寸减掉 `artworkPadding`），不是布局矩形；飞行路径每帧由 `(source, target, progress)` 纯函数算出，`p=1` 必然精确落在 target 上 | 端点恒等：终点值 = 当前状态的真实可见矩形，所以"起点/终点"永远不需要额外补偿 |
| ② 中途出现屏幕圆角、结束时变直角 | 圆角从胶囊半径**插值到设备圆角**（`getRoundedCorner()`），只在 `p >= 1` 那一帧才强制归 0 | 归零后露出的四个角正好被物理屏幕遮罩盖住，所以"看起来是自动变直角" |
| ③ 导航栏跟随 | `translationY = 容器.bottom(p) - 迷你条.bottom`，读在 `graphicsLayer` 的 **draw lambda** 里 | 不是独立动画，是同一个 `progress` 派生出的位移；因此天然跟手、可打断、零重组 |

---

## 1. ① 播放/暂停状态下的封面尺寸差异与"无缝"处理

### 1.1 尺寸差异是怎么造出来的

Melox 的播放页封面尺寸由三条常量决定（`ui/screen/playback/PlayerLayoutSpec.kt:306-315`）：

```kotlin
// 播放页封面区域：播放状态下封面四周内边距。
internal val PLAYER_ARTWORK_PLAYING_PADDING = 6.dp
// 播放页封面区域：暂停状态下封面四周内边距。
internal val PLAYER_ARTWORK_PAUSED_PADDING = 24.dp
// 播放页封面区域：外层容器相对封面的宽高总扩展量。
internal val PLAYER_ARTWORK_CONTAINER_EXPANSION = 12.dp
```

布局层先算出一个**固定不变**的外层槽位 `size`（由可用宽高推出来，与播放状态无关），然后：

```kotlin
// PlayerArtwork.kt:241-247
val artworkContainerSize = size + PLAYER_ARTWORK_CONTAINER_EXPANSION   // 槽位 = size + 12dp
val artworkContentSize   = (artworkContainerSize - artworkPadding * 2f).coerceAtLeast(0.dp)
```

于是同一块槽位里，可见封面尺寸是：

| 状态 | padding | 可见边长 |
|---|---|---|
| 播放中 | 6.dp | `size + 12 - 12 = size` |
| 暂停 | 24.dp | `size + 12 - 48 = size - 36.dp` |

**暂停态比播放态整整小 36dp**（每边内缩 18dp）。padding 本身是动画的（`FullPlayerScreen.kt:344-353`）：

```kotlin
val artworkPadding by animateDpAsState(
    targetValue = if (playback.playWhenReady) PLAYER_ARTWORK_PLAYING_PADDING
                  else PLAYER_ARTWORK_PAUSED_PADDING,
    animationSpec = spring(dampingRatio = 0.6f, stiffness = 200f),   // 略微过冲，有"呼吸感"
    label = "playerArtworkPadding",
)
```

> 本项目对照：我们不是改 padding，而是 `coverScale`（`HyperPlayerPage.kt:359-363`）：播放 1f，暂停竖屏 0.8f / 小窗 0.92f，`tween(420)`。**逻辑等价，但缩放发生的位置不同** —— 这是后面最大的坑，见 4.1。

### 1.2 关键：上报给飞行层的是"可见矩形"

`PlayerArtwork` 在 `onGloballyPositioned` 里拿到布局矩形后，**先减掉 padding、再按位图宽高比 fit 一次**，才上报（`PlayerArtwork.kt:294-310`）：

```kotlin
fun reportArtworkBounds(bounds: Rect) {
    if (bounds.width > 0f && bounds.height > 0f) {
        val insetArtworkBounds = artworkInsetRect(               // ← 减去 artworkPadding
            bounds = bounds,
            inset = with(density) { artworkPadding.toPx() },
        )
        val visibleArtworkBounds = artworkBlend.currentBitmap?.let { bitmap ->
            playbackArtworkBounds(                                 // ← 非正方形时再 fit 到实际可见区域
                bounds = insetArtworkBounds,
                bitmapWidth = bitmap.width,
                bitmapHeight = bitmap.height,
                circular = squareClip,
            )
        } ?: insetArtworkBounds
        onArtworkBoundsChanged(visibleArtworkBounds)               // ← 只有这个值进飞行层
    }
}
```

两个配套细节：

1. **padding 变化时不会重新触发 `onGloballyPositioned`**（padding 只影响绘制，不改布局槽位），所以 Melox 补了一个 `SideEffect` 兜底重报（`PlayerArtwork.kt:311-313`）：

```kotlin
SideEffect {
    if (boundsWindowSize == artworkWindowSize) reportArtworkBounds(artworkLayoutBounds)
}
```

`SideEffect` 每次成功重组都会跑，而 `artworkPadding` 是 `animateDpAsState`、动画期间每帧都触发重组 —— 所以上报值能逐帧跟着 padding 走。

2. **解码尺寸按"最大可见边"取，避免 padding 动画触发重新解码**（`PlayerArtwork.kt:247-252`）：

```kotlin
// The playing state expands the artwork content back to the measured size.
// Decode for that maximum visible edge so padding motion never triggers new requests.
val artworkDisplaySizePx = with(LocalDensity.current) { size.roundToPx() }   // ← 用 size，不是 artworkContentSize
SideEffect { onArtworkDisplaySizeChanged(artworkDisplaySizePx) }
```

`size` 是槽位尺寸（播放态的值），比暂停态大。请求大图、绘制小图，所以来回切播放状态时**不会出现一次解码闪烁 / 图片重新渐变**。

### 1.3 飞行路径本身为什么恒等

`sharedArtworkRect`（`PlayerSheetGeometry.kt:259-291`）：

```kotlin
val fraction = progress.coerceIn(0f, 1f)
val centerX = lerp(source.center.x, target.center.x, easeOutCubic(fraction))
val verticalFraction = lerp(easeInCubic(fraction), fraction, PLAYER_ARTWORK_VERTICAL_LINEAR_WEIGHT /* 0.4f */)
val centerY = lerp(source.center.y, target.center.y, verticalFraction)
val sourceWidth = source.width.coerceAtLeast(1f)
val targetWidth = target.width.coerceAtLeast(sourceWidth)
val scale  = lerp(1f, targetWidth / sourceWidth, fraction)      // ← 尺寸是纯线性插值
val width  = sourceWidth * scale
val height = source.height.coerceAtLeast(1f) * scale
```

- `p = 0`：`scale = 1`、中心 = source 中心 → 与迷你条封面**逐像素重合**。
- `p = 1`：`scale = targetWidth / sourceWidth`、中心 = target 中心 → 与播放页封面**逐像素重合**。

也就是说：**尺寸差 36dp 这件事被完全吸收进了 `targetWidth/sourceWidth` 这个比值里**。飞行层根本不关心"播放态多大、暂停态多大"，它只做两件事——把源矩形线性放大到目标矩形、把中心按两条不同曲线搬过去。所以：
- 暂停态进入：target 是小的那个矩形 → 终点就是小封面 → 交接瞬间不跳。
- 暂停态退出：起点就是小封面 → 起步瞬间不跳。
- 中途按了播放键：`artworkPadding` 开始动画 → 上报的 target 逐帧变大 → 飞行矩形逐帧重算，曲线本身连续，只是终点在追。

圆角也是同一套（`PlayerSheetRenderer.kt:583-591`）：`lerp(迷你条封面圆角 × miniScale, 播放页封面圆角, progress)`，绘制时再除以 `scaleX` 抵消缩放：

```kotlin
val scaleX = renderedBounds.width / targetArtworkWidth
val localCornerRadius = (artworkCornerRadius / scaleX.coerceAtLeast(0.001f)).dp
```

否则"放大过程中圆角越来越大"会明显可见。

### 1.4 顺带：为什么用 `frozenArtworkBounds`

`PlayerSheetTransition.kt:174 / 223-228 / 302-306`：打开或开始拖拽时 `freezeArtworkBounds()` 把 `(miniArtwork, fullArtwork)` 存一份快照，后续 `updateMiniArtworkBounds/updateFullArtworkBounds` 会同步刷新这份快照。作用不是"锁死"，而是**避免过渡首帧拿到 `Rect.Zero` 导致飞行层缺席一帧**（飞行层 `!enabled || bounds 不可用` 会直接 return，视觉上就是"封面闪一下"）。

### 1.5 时间轴总结（暂停态展开）

| progress | 播放页封面 | 迷你条封面 | 飞行层 | 视觉 |
|---|---|---|---|---|
| 0 | 布局完成、`sharedArtworkVisible=false`（alpha 0） | alpha 0（`isMounted`） | 画在 `sourceBounds`（= 迷你条封面可见矩形） | 与迷你条完全一致 |
| 0 → 1 | 保持隐藏 | 保持隐藏 | 中心 + 尺寸按 1.3 的公式插值 | 封面从迷你条"长"到播放页 |
| 1（精确） | alpha 1 | — | `isTransitionActive` 变 false → **整层不再绘制** | 交接发生在同一像素位置 |

---

## 2. ② 屏幕圆角识别与"中途变圆、结束变直角"

### 2.1 三个阶段的圆角

`PlayerSheetRenderer.kt:723-747`：

```kotlin
private fun playerSheetContainerCornerRadii(
    transition: PlayerSheetTransitionState,
    collapsedCornerRadius: Dp,
): SharedContainerCornerRadii {
    val density = LocalDensity.current
    val deviceCornerRadius = getRoundedCorner()                       // ← 设备物理圆角（Dp）
    val expandedCornerRadius = if (rememberPlayerWindowUsesPhysicalScreenCorners()) {
        deviceCornerRadius
    } else {
        0.dp                                                          // ← 多窗口/PiP 时不认设备圆角
    }
    val sourceBounds = transition.overlayMiniPlayerBounds
    val sourceRadius = with(density) {
        sharedContainerSourceCornerRadius(
            nominalRadius = collapsedCornerRadius.value * transition.overlayMiniPlayerScale,
            sourceWidth = sourceBounds.width.toDp().value,
            sourceHeight = sourceBounds.height.toDp().value,
        )
    }
    return sharedContainerCornerRadii(
        source = SharedContainerCornerRadii.uniform(sourceRadius),
        target = SharedContainerCornerRadii.uniform(expandedCornerRadius.value),
        progress = transition.progress,
    )
}
```

插值函数里藏了一个**硬归零**（`PlayerSheetGeometry.kt:218-235`）：

```kotlin
fun interpolate(sourceRadius: Float, targetRadius: Float): Float = if (fraction < 1f) {
    lerp(sourceRadius, targetRadius, fraction)
} else {
    0f          // ← progress 恰好等于 1 时，直接归零，不参与插值
}
```

于是圆角随 progress 的轨迹是：

| progress | 圆角 | 说明 |
|---|---|---|
| 0 | `min(32dp, 高/2, 宽/2)` = **26dp**（glass 迷你条 52dp 高，被胶囊钳制） | 与迷你条一致 |
| 0 → 1 | `lerp(26dp, 设备圆角, p)`，单调放大，`p→1` 时逼近设备圆角 | 中途是一张"圆角很大"的浮动卡片，边缘贴合屏幕轮廓 |
| = 1 | **0dp（直角）** | 归零那一帧露出的角正好被物理屏幕遮罩吃掉 |

`sharedContainerSourceCornerRadius`（`PlayerSheetGeometry.kt:212-216`）负责把标称圆角钳到 `min(标称值, 宽/2, 高/2)`，所以 glass 传进来的 32dp 实际是 26dp —— 迷你条是标准胶囊。

### 2.2 `getRoundedCorner()` 到底读的是什么

它是 miuix 的 `@Composable` 工具函数，**rc02 就有**（`miuix-core` → `top.yukonga.miuix.kmp.utils.Utils_androidKt`）。反编译 `0.9.5-rc02` 的实现：

```kotlin
@Composable
fun getRoundedCorner(): Dp {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val view = LocalView.current
    val insets = view.rootWindowInsets
    val radiusPx = remember(context, insets) {
        if (Build.VERSION.SDK_INT >= 31) {
            val r = insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius
            if (r != null && r > 0) r else context.getCornerRadiusBottom()   // ← 兜底读 framework dimen
        } else {
            context.getCornerRadiusBottom()
        }
    }
    return (radiusPx / density).dp
}

// 兜底：android:dimen/rounded_corner_radius_bottom，读不到返回 0
fun Context.getCornerRadiusBottom(): Int { ... getIdentifier("rounded_corner_radius_bottom", "dimen", "android") ... }
```

要点：
- 取的是**左下角**（`POSITION_BOTTOM_LEFT`，API 31+）。手机上四角半径通常一致，个别机型底部更圆。
- `remember(context, insets)` 的 key 里有 `insets` —— 窗口尺寸变化（小窗 ↔ 全屏）时 `rootWindowInsets` 会变，会自动重算。**这是它能适配小窗/旋转的关键**。
- API 30 及以下、或读不到时返回 0dp → 退化成"26dp → 0"的线性，也就是我们现在的行为，不会崩。

### 2.3 什么情况下才认"物理屏幕圆角"

`PlayerSheetGeometry.kt:247-257` + `PlayerSheetRenderer.kt:749-786`：

```kotlin
fun playerWindowUsesPhysicalScreenCorners(currentW, currentH, maxW, maxH, isInMultiWindow, isInPip): Boolean =
    !isInMultiWindow && !isInPip && currentW >= maxW && currentH >= maxH
```

```kotlin
private fun Context.playerWindowUsesPhysicalScreenCorners(): Boolean {
    val activity = findActivity() ?: return false
    if (activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true      // API<30 无条件认为占满屏幕
    val current = activity.windowManager.currentWindowMetrics.bounds
    val maximum = activity.windowManager.maximumWindowMetrics.bounds
    return playerWindowUsesPhysicalScreenCorners(current.width(), current.height(), maximum.width(), maximum.height(), false, false)
}
```

- 分屏 / 自由窗口（`isInMultiWindowMode`）/ 画中画 → 目标圆角 0（**因为容器只覆盖那个窗口，窗口本身已被系统加圆角了**）。
- 全屏（当前 metrics == 最大 metrics）→ 认设备圆角。

### 2.4 为什么"结束时自动变直角"看不出来

1. `p >= 1` 时 `isTransitionActive` 为 false，整张 overlay 直接 `return`，不再绘制（`PlayerSheetRenderer.kt:311-312`）。
2. 归一化之前 `sharedContainerCornerRadii` 已经把半径按到 0，所以**不存在"用设备圆角画了一帧再切成直角"**的中间态。
3. 真正落地的播放页本身是直角的，只是它画到了屏幕最角上，被**显示面板的物理圆角遮罩**切掉了。

换句话说：所谓"能识别屏幕圆角"，只服务于**动画中途那张浮动面板**，终点仍然是直角 —— 因为终点根本看不到角。这也是为什么必须 `p>=1` 硬归零：只要留一点点圆角，全屏时四角就会露出背景色（我们的窗口是 edge-to-edge，不会被系统再裁一次）。

### 2.5 与本项目现状的差异

我们 test 分支（`HyperPlayerLayer.kt:91`）：

```kotlin
fun cornerPx(): Float = (barCornerPx * (1f - sheet.progress.coerceIn(0f, 1f))).coerceAtLeast(0f)
```

是**线性收敛到 0**，没有"设备圆角"这一段。表现差异：
- Melox：进度 50% 时是一张圆角 ~40dp 的大卡片，边缘贴合屏幕轮廓；
- 我们：进度 50% 时圆角只剩 13dp，等同直角，面板四角"顶"在屏幕角上，看起来是硬切。

---

## 3. ③ 导航栏如何跟随播放界面

### 3.1 公式

`PlayerSheetGeometry.kt:437-440`：

```kotlin
internal fun playerNavigationOffset(source: Rect, target: Rect, progress: Float): Float {
    if (source.isEmpty || target.isEmpty) return 0f
    return sharedContainerRect(source, target, progress).bottom - source.bottom
}
```

即：**共享容器下边缘相对迷你条下边缘的位移量**。`source` = 迷你条矩形，`target` = 播放页矩形（整个窗口）。

代入 `sharedContainerRect` 的线性插值，退化成：

```
offset(p) = p × (windowHeight − miniBar.bottom)
```

### 3.2 挂在哪、怎么读（关键实现细节）

`MeloxApp.kt:1849-1855` 传的是**lambda**，不是值：

```kotlin
PlayerScaffold(
    playerNavigationOffset = {
        playerNavigationOffset(
            source = playerTransition.overlayMiniPlayerBounds,
            target = playerTransition.fullPlayerBounds,
            progress = playerTransition.progress,
        )
    },
    ...
```

`GlassPortraitPlayerScaffold.kt:117` / `PlayerScaffold.kt:678` / `IosLikeFloatingPlayerScaffold.kt:193` 都是在 **draw 阶段**读：

```kotlin
GlassNavigationBar(
    ...
    modifier = Modifier.graphicsLayer { translationY = playerNavigationOffset() },
)
```

为什么必须是 lambda + draw 阶段：
- 读 `progress` 在 `graphicsLayer` 块里 → 只触发**重绘**，不触发重组/重新布局；
- 如果写成 `Modifier.offset(y = offsetPx.dp)` 在组合期读 → 每帧一次重组 + 重排，拖动时必掉帧。

### 3.3 为什么用"容器下边缘"而不是自己算一条动画

1. **同一个 progress**：导航栏位移与面板下边缘是同一变量的一次线性映射，所以拖到一半松手回弹时，导航栏跟着原路返回，天然可打断。
2. **不需要额外的 enter/exit 动画**：glass 样式下 `shouldShowNavigation()` 恒为 true（`PlayerScaffold.kt:588-595`）：

```kotlin
internal fun shouldShowNavigation(currentRouteIsRoot, landscape, requestedBottomBarStyle, renderedBottomBarStyle) =
    requestedBottomBarStyle == BottomBarStyle.GLASS || currentRouteIsRoot && (...)
```

所以 `AnimatedVisibility(visible = showNavigation)` 一直是 true，导航栏**不会自己播 exit 位移**，屏幕上看到的位移全部来自这一个 `translationY`。

3. **布局零变化**：`translationY` 不改 Scaffold bottomBar 的测量结果，页面内容区 padding 不会跟着抖。

### 3.4 几何上"刚好推干净"是设计出来的

glass 竖屏底栏（`GlassPortraitPlayerScaffold.kt:84-118`）是一个 `Column`：`miniPlayer` 在上、`GlassNavigationBar` 在下、整体底部 padding 为 `maxOf(24.dp, 系统导航栏 inset + 8.dp, 手势条 + 8.dp, cutout + 8.dp)`，左右同为 16dp gutter。代入尺寸：

- 迷你条 52dp（`miniPlayerHeight(GLASS) = 52.dp`，`MiniPlayer.kt:776-783`）
- 导航栏 54dp（`GlassNavigationBarDefaults.Height`，反编译 `bipush 54`）
- 底部 padding 记为 `B`（手势导航下是 32dp = 24+8，无 inset 时是 24dp，三键导航更大）

于是 `barBottom = H − B − 54`，`navBottom = H − B`，`navTop = H − B − 54`。

```
offset(1)      = H − barBottom = B + 54
完全出屏所需    = H − navTop    = B + 54
```

**恒等**。这不是巧合，而是 Column 堆叠的必然结果：两者共用同一个 `B`、上下紧邻，所以 `navBottom − barBottom ≡ navHeight`，`offset(1) ≡ B + navHeight ≡ H − navTop`。**只要迷你条和导航栏是同一个 Column 里的兄弟节点，任意 inset、任意高度都自动成立**；多一分则提前消失，少一分则露出 1px 边。

反过来说：本项目里两者不是同一个容器（迷你条是带固定 bottom padding 的浮层，导航栏单独 BottomCenter 对齐），这个恒等式**需要人工验算**，见 4.3 第 3 条。

---

## 4. 移植到本项目（test 分支）：坑与建议

### 4.1 ①【已存在的 bug】`pageArtworkBounds` 报的是外框，没算 `coverScale`

现状（`PlayerStage.kt:331-350`）：

```kotlin
.onGloballyPositioned { coords ->
    ... sheet.pageArtworkBounds = Rect(origin..., size...)     // ← 外框，100%
}
```
而可见封面是在**更内层**才缩放的（`CoverArt`，`PlayerStage.kt:416-422`）：

```kotlin
Box(modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = coverScale; scaleY = coverScale } ...)
```

后果（暂停态时必然出现，播放态看不出来）：
- 展开：飞行封面终点 = 100% 外框，交接瞬间真实封面是 0.8× → **"啪"地缩一下**（竖屏 0.8，小窗 0.92）。
- 收起：飞行起点 = 100%，真实封面 0.8 → 起步瞬间先"胀"一下。
- 位置也会跳：中心不动，但四条边一起外扩 `0.2 × coverSize / 2`（竖屏 360dp 封面上约 36dp）。

**修法（对齐 Melox）**：上报"可见矩形" = 外框绕中心 × `coverScale`；圆角同步乘 `coverScale`。

```kotlin
// PlayerCoverLayer 内
val sheet = state.sheet
val transform = LocalSheetTransform.current
val density = LocalDensity.current
var layoutRect by remember { mutableStateOf(Rect.Zero) }   // 已除以 transform.scale 的"全屏态"外框

fun report(scale: Float) {
    val r = layoutRect
    if (r.width <= 0f || r.height <= 0f) return
    val w = r.width * scale
    val h = r.height * scale
    val visible = Rect(
        r.center.x - w / 2f, r.center.y - h / 2f,
        r.center.x + w / 2f, r.center.y + h / 2f,
    )
    val prev = sheet.pageArtworkBounds
    if (abs(prev.width - visible.width) > 0.15f || abs(prev.left - visible.left) > 0.15f) {
        sheet.pageArtworkBounds = visible
    }
    val corner = (if (circular) r.width / 2f else with(density) { pageCorner.toPx() }) * scale
    if (abs(sheet.pageArtworkCorner - corner) > 0.15f) sheet.pageArtworkCorner = corner
}

.onGloballyPositioned { coords ->
    val origin = coords.positionInRoot()
    val s = transform.scale.takeIf { it > 0.0001f } ?: 1f
    layoutRect = Rect(
        (origin.x - transform.origin.x) / s,
        (origin.y - transform.origin.y) / s,
        (origin.x - transform.origin.x) / s + coords.size.width / s,
        (origin.y - transform.origin.y) / s + coords.size.height / s,
    )
    report(coverScale)
}
// 关键：coverScale 动画不改布局，onGloballyPositioned 不会重跑，必须靠 SideEffect 逐帧重报
SideEffect { report(coverScale) }
```

三个必须注意的点：

1. **必须加 `SideEffect`**。`coverScale` 是 `graphicsLayer` 缩放，不改变 `coords.size`，`onGloballyPositioned` 不会因它重跑。少了这一行，飞行层永远拿到旧尺寸。
2. **阈值要收紧到 0.15px 级**。原来用 0.75px 的抖动过滤，是因为只关心布局；现在要跟 400ms 的缩放动画，0.75px 会造成每帧丢一步、边缘轻微颤抖。
3. **`pageArtworkCorner` 也要乘 `coverScale`**。Melox 在绘制时除 `scaleX` 抵消；我们是先乘好再上报，等价（FlyingArtwork 里 `lerp(barCorner, targetCorner, p)` 用的就是屏幕上的真实圆角）。

另外确认过：我们 `NetCover` 用的是 `ContentScale.Crop`（`CoverImage.kt:262`），可见区域 == 容器，不需要 Melox 的 `fittedArtworkRect` 那一步；若将来改成 `Fit`，必须补 `playbackArtworkBounds` 的等比 fit，否则非正方形封面会偏移。

解码尺寸：我们用固定 `maxSize = CoverSize.LARGE.decode`，不存在"padding 变化触发重新解码"的问题，不用抄 Melox 的 `onArtworkDisplaySizeChanged`。

### 4.2 ②【改法明确】圆角要插值到设备圆角

现状只有一句 `barCornerPx * (1-p)`。改成：

```kotlin
// HyperPlayerLayer：都是组合期求一次即可
val density = LocalDensity.current
val deviceCorner = getRoundedCorner()                       // miuix-core，@Composable，rc02 可用
val deviceCornerPx = if (rememberWindowUsesPhysicalScreenCorners()) {
    with(density) { deviceCorner.toPx() }
} else {
    0f
}

fun cornerPx(): Float {
    val p = sheet.progress.coerceIn(0f, 1f)
    if (p >= 1f) return 0f                                  // ← 必须硬归零
    return lerpF(barCornerPx, deviceCornerPx, p)
}
```

判定函数（照抄 Melox 语义，去掉 tailrec 样板）：

```kotlin
@Composable
private fun rememberWindowUsesPhysicalScreenCorners(): Boolean {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(context, config.screenWidthDp, config.screenHeightDp) {
        val activity = context.findActivity() ?: return@remember false
        if (activity.isInMultiWindowMode || activity.isInPictureInPictureMode) return@remember false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@remember true
        val cur = activity.windowManager.currentWindowMetrics.bounds
        val max = activity.windowManager.maximumWindowMetrics.bounds
        cur.width() >= max.width() && cur.height() >= max.height()
    }
}
```

坑位：

1. **`getRoundedCorner()` 是 `@Composable`，不能写在 `graphicsLayer{}` / `drawBehind{}` 里**。必须在组合期取值，再在 lambda 里用。
2. **`p >= 1` 归零不能省**。我们是 edge-to-edge + 无系统圆角裁剪，一旦留 40dp 圆角，全屏静止时四角会露出下层内容（Melox 有 overlay 卸载兜底，我们是在同一层直接画，没有兜底）。
3. **必须和玻璃形状同步**。`floatingBarGlass(shape = GlassShape(CornerSize(corner), ...))` 与 `graphicsLayer { shape = RoundedCornerShape(cornerPx()) }` 现在共用同一个 `cornerPx()`，改完要继续共用；否则 p<0.2 时玻璃描边会与裁剪路径错位（玻璃只在 p<0.2 存在，这段圆角变化只有 26→约 28dp，很小但会露边）。
4. **小窗/分屏自动降级**。本项目"小窗"是系统自由窗口，`isInMultiWindowMode == true` → 目标 0，行为与今天一致，不会出现"小窗里贴着设备圆角"的怪相。
5. **`getRoundedCorner()` 在 API 30 及以下或有坑的机型上返回 0** → 退化成今天的行为，无需额外分支。

### 4.3 ③【新功能】导航栏跟随

现状：`HyperBottomBar` 完全不动，播放界面展开时它被面板"盖住"但仍有 8dp 露在面板下沿。

改法：给 `HyperBottomBar` 加 `modifier` 参数，挂在最外层 `Box` 上（`HyperBottomBar.kt:49-54`）：

```kotlin
HyperBottomBar(
    selectedTab = selectedTab,
    onTabSelected = selectTab,
    hyperBackdrop = activeBackdrop,
    widthFraction = dockFraction,
    trailingAction = ...,
    modifier = Modifier.graphicsLayer {
        val bar = playerState.sheet.barBounds
        if (bar.height > 0f) {
            val p = playerState.sheet.progress
            if (p > 0f) {
                translationY = playerState.sheet.containerRect(p).bottom - bar.bottom
            }
        }
    },
)
```

注意：

1. **一定要在 `graphicsLayer` 的 lambda 里读 `progress`**（draw 阶段），不能 `val p = state.sheet.progress` 写在组合作用域 —— 后者每帧一次重组，拖动必掉帧。
2. **`barBounds` 用冻结值**。`HyperMiniPlayer` 只在 `!isDragging && progress <= 0.0005f` 时才更新 `barBounds`（`HyperMiniPlayer.kt:133-137`），已满足；不要改成常驻更新，否则拖动中会被面板自身的动画写脏。
3. **几何余量刚好够，别改常量**。我们的数值：
   - 迷你条底边 = `H − (52 + 21 + 8) = H − 81dp`（`BottomBarAreaHeight 73 + MiniPlayerToNavBarSpacing 8`）
   - 导航栏：`HyperBottomBar` 外框底部 padding 21dp、内部 `GlassNavigationBar` 高 52dp（`defaultWindowInsetsPadding = false`，不吃系统 inset）→ `navTop = H − 73dp`
   - 完全出屏所需位移 = `H − navTop = 73dp`；可用位移 = `H − barBottom = 81dp` → **富余 8dp**，正好是 `MiniPlayerToNavBarSpacing`。
   - 结论：不需要额外补偿。但**如果将来调小 `MiniPlayerToNavBarSpacing` 或加大底部 padding，必须重新验算**：约束是 `navBottom − barBottom ≥ navHeight`。
4. **`wideScreen` 不要动**。宽屏下导航是左侧 rail（`Box(!wideScreen)` 之外的另一个分支），播放界面展开时不应平移；而且那时候 `HyperBottomBar` 本身不显示（`AnimatedVisibility(visible = ... && !wideScreen)`）。
5. **`miniPlayerShift` 已自动兼容**。二级页面时迷你条下移 60dp、同时导航栏隐藏（`visible = route == null && ...`），此时 `barBottom` 跟着下移，位移量自动变小，不会出现"导航栏飞出去"。
6. **点击热区会跟着移**。`graphicsLayer` 的 `translationY` 同时影响绘制与命中测试，所以导航栏在 p=0.5 时只有一半可点、p=1 时完全不可点 —— 这正是期望行为（面板已经把底部遮住了）。如果发现 p 很小（比如 0.05）时底栏仍有部分可点，可在 `p > 0.02` 时给它加 `pointerInput { }` 吞掉事件。
7. **与 `AnimatedVisibility` 的关系**：我们的底栏由 `route/selectionActive/searchExpanded/wideScreen` 控制显隐，展开播放界面不会改变这些值 → 一直可见 → 只需平移。不要顺手把它接到 `sheet.isMounted` 上，否则会多出一次 fade，破坏"被推走"的观感。

### 4.4 通用坑（三块共用）

1. **`sheet.progress` 是 `mutableFloatStateOf`，任何在组合期读它的地方都会每帧重组**。本次新增的三个消费点全部限定在 `graphicsLayer`/`layout` 的 lambda 或 `derivedStateOf` 内。
2. **`containerRect(p)` 每次调用都会分配一个 `Rect`**。放在 draw lambda 里每帧一次分配是可接受的；但不要放进 `Canvas` 内部的多次绘制循环。
3. **`barBounds` / `pageArtworkBounds` 的坐标系**：`barBounds` 是 `boundsInRoot`（窗口坐标），`pageArtworkBounds` 是"除以 `transform.scale` 后的内容坐标"。二者能直接混用，是因为 `p=1` 时容器恰好等于整个窗口、`scale=1`。**如果以后给播放层加了外边距或缩放，这个等价关系会断**，届时需要把 `barBounds` 也换算到同一空间。
4. **不要为这三件事各建一套动画**。三块全部由同一个 `progress` 派生，才能保证"拖到一半反悔"时三者同步回头；一旦有任何一个用了独立的 `animateFloatAsState`，就会出现"面板回来了、导航栏还在半路"的错位。

---

## 5. 建议落地顺序（每步都可单独构建验证）

| 步骤 | 改动 | 验证点 |
|---|---|---|
| 1 | `PlayerCoverLayer` 上报可见矩形（4.1） | 暂停态展开/收起，封面在交接帧前后**尺寸与位置完全一致**；播放态行为不变 |
| 2 | `HyperPlayerLayer` 圆角插值到设备圆角（4.2） | 慢放录屏：进度 30~70% 时四角贴合屏幕轮廓；静止全屏时四角无露底 |
| 3 | `HyperBottomBar` 加 `translationY`（4.3） | 拖动到任意位置松手，导航栏与面板下边缘间距恒定；全屏时完全不可见、不可点 |

三处互不依赖，但都依赖 `sheet.progress`；建议同一次构建一起验，因为观感是三者合成的。

---

## 6. 关键常量/代码位置索引

| 内容 | Melox | 本项目 |
|---|---|---|
| 播放/暂停封面 padding | `PlayerLayoutSpec.kt:307/309`（6dp / 24dp） | `HyperPlayerPage.kt:359-363`（1f / 0.8f / 0.92f） |
| 容器扩展量 | `PlayerLayoutSpec.kt:311`（12dp） | — |
| 可见矩形上报 | `PlayerArtwork.kt:294-313` | `PlayerStage.kt:331-350` |
| padding 动画 | `FullPlayerScreen.kt:344-353` | `HyperPlayerPage.kt:359-363` |
| 飞行路径 | `PlayerSheetGeometry.kt:259-291` | `HyperPlayerLayer.kt:224-241` |
| 圆角插值 + 归零 | `PlayerSheetGeometry.kt:218-235` | `HyperPlayerLayer.kt:91`（待改） |
| 设备圆角 | `PlayerSheetRenderer.kt:728`（`getRoundedCorner()`） | 待接（miuix-core rc02 已提供） |
| 物理屏幕判定 | `PlayerSheetGeometry.kt:247-257` | 待补 |
| 导航栏位移 | `PlayerSheetGeometry.kt:437-440` | 待补 |
| 导航栏挂载点 | `GlassPortraitPlayerScaffold.kt:117` | `HyperBottomBar.kt:49`（待加 modifier） |
| 导航栏高度 | `GlassNavigationBarDefaults.Height = 54dp` | `BottomFloatingHeight = 52dp` |
| 迷你条高度 | `miniPlayerHeight(GLASS) = 52dp` | `MiniPlayerHeight = 52dp` |
