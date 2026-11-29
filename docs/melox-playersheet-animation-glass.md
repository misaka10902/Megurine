# Melox 播放界面弹出 / 收回动画调研（限定：底栏样式 = GLASS）

调研对象：本地参考源码 `Melox-main/`（与 `Downloads/Melox-main` 同一份，已 gitignore）。
调研范围：只覆盖 **底栏样式为 `BottomBarStyle.GLASS`** 时的迷你播放条 → 播放界面（以及反向收回）的完整动画链路；`NORMAL` / `LIQUID_GLASS` / `FLOATING` 分支仅在与 glass 共用代码路径时才提及。
对照项目：Megurine（`moe.megurine.music`），现状为 `HyperPlayerLayer` 整页 `translationY` 上滑。

---

## 0. 结论摘要（先看这段）

Melox 的 glass 播放界面**不是一个"页面上滑"动画**，而是一次**单一矩形的形变**：

1. 全场只有 **一个进度量 `progress ∈ [0,1]`**（`PlayerSheetTransitionState`），迷你条、全屏页、封面、导航栏、输入层、系统栏图标全部由它派生。
2. 屏幕中央画一个**共享容器**（shared container），它的四条边在"迷你条矩形"和"全屏矩形"之间逐边线性插值；容器形状是圆角矩形，圆角从 `52dp 胶囊的 26dp` 插值到全屏（有物理屏角时用设备圆角，静止态强制归 0）。
3. 迷你条和全屏页**各自被录制成 `GraphicsLayer` 位图**，再由容器**按宽度缩放裁切绘制**进去——所以过渡期全屏页**不重新布局**，只是被"缩小的快照"，因此没有 reflow 抖动。
4. 玻璃材质**不能录制**（需要实时采样背景），所以在过渡中**实时重建** `glassPanel`，并且只在 `progress < 0.2` 存在；`progress = 0.2` 时全屏背景层刚好完全不透明、玻璃材质刚好消失，完成"材质 → 实体"的交接。
5. 专辑封面**单独一层**，用三个不同时钟运动：X 用 `easeOutCubic`、Y 用 `easeInCubic` 与线性按 0.4 混合、尺寸随 progress 线性。三者不同步，形成一条"先右再上"的弧线，且始终等比。
6. 手势是"直接映射"的：`progress = startProgress - dy / travel`，`travel` 是实测的容器上下位移；松手用 **spring(dampingRatio=1, stiffness=360, initialVelocity = -vy/travel)**，任何新请求都会打断当前动画并从当前帧续跑。
7. 三个额外的"所有权"开关保证跟手不打架：`miniPlayerAcceptsInput`（progress ≤ 0.2 时点击归迷你条）、`DragInputOverlay`（过渡期接管拖拽，且把迷你条矩形从输入形状里挖掉）、`fullPlayerDrawsInPlace`（全屏页平时直接画、过渡期只录制不画）。

---

## 1. glass 分支是怎么被选中的

`PlayerScaffold.kt`

| 位置 | 逻辑 |
|---|---|
| `PlayerScaffold.kt:183` | `effectiveStyle = resolveBottomBarStyle(bottomBarStyle, liquidGlassSupported)`（不支持时 `LIQUID_GLASS` 降级 `NORMAL`） |
| `PlayerScaffold.kt:250` | `landscape && effectiveStyle == GLASS` → `GlassLandscapePlayerScaffold` 并 `return` |
| `PlayerScaffold.kt:263` | `effectiveStyle == GLASS` → `GlassPortraitPlayerScaffold` 并 `return` |
| `PlayerScaffold.kt:588` | `shouldShowNavigation`：`requestedBottomBarStyle == GLASS` 时**任何页面都显示导航**（其他样式只在根页显示） |

也就是说：**glass 分支完全绕过** `Scaffold` 默认的 `bottomBar`、导航栏滑入滑出、`navigationRail` 那一整套（`PlayerScaffold.kt:292-533` 全部不走）。glass 只有两个 scaffold 实现，播放条和动画逻辑其余部分与样式无关。

### 1.1 glass 播放条的几何参数（动画的起点矩形）

`MiniPlayerChrome`（`PlayerScaffold.kt:96-138`）：

```kotlin
height        = miniPlayerHeight(GLASS, usesSmallPlayerBar) = 52.dp          // MiniPlayer.kt:776
cornerRadius  = height / 2 = 26.dp                                          // 胶囊
artworkSize   = 36.dp                                                       // glass 专用
glassArtworkCornerRadius = 6.dp
contentFraction = (height - 48) / (64 - 48) → 竖屏 0.25 / 横屏 1.0          // 文字/内边距微调
```

- 竖屏（`GlassPortraitPlayerScaffold.kt:84-142`）：`bottomBar` 是一个 `Column`，外层 `padding(horizontal = 16.dp)`，底部用 `layout{}` 预留 `bottomPadding = max(24.dp, navBars+8, caption+8, cutout+8)`；顺序是 **播放条 → GlassNavigationBar**；播放条自身 `padding(bottom = 8.dp)`。
- 横屏（`GlassLandscapePlayerScaffold.kt:108-133`）：`useIosLikeLayout = true` → `height` 改按 `FLOATING` 算 = **64.dp**、`cornerRadius = 32.dp`、`artworkSize = 44.dp`；容器 `widthIn(max = 720.dp)` 居中，`padding(horizontal = 16, vertical = 8)`；导航是左侧 `GlassNavigationRail`，不在底栏里。
- 背景采样（glass 的关键）：两个 scaffold 都用
  ```kotlin
  val backdrop = rememberLayerBackdrop { drawRect(surfaceColor); drawContent() }
  ...
  Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { content(innerPadding) }
  ```
  并把 `glassBackdrop = backdrop` 传给 `MiniPlayerChrome`。**只有页面内容进这个 backdrop，播放条自身不进**（否则玻璃会采样到自己）。

---

## 2. 层级结构：谁盖在谁上面

根 Box（`MeloxApp.kt:2700+` 附近）里的绘制顺序即 z 序：

```
├─ NavDisplay / pageScaffoldContent            ← 页面
│   └─ PlayerScaffold(glass)
│       └─ Scaffold.bottomBar
│           ├─ MiniPlayerHost                    ← 迷你条仍留在底栏里，但过渡期"只录制不绘制"
│           └─ GlassNavigationBar(translationY = playerNavigationOffset())
├─ FullPlayerHost            zIndex = drawInPlace ? 1f : -1f    ← 全屏页宿主
├─ PlayerSheetDragInputOverlay      zIndex = 2f                 ← 过渡期拖拽 + 挖洞输入形状
├─ PlayerSheetMiniControlsInputOverlay zIndex = 3f              ← 过渡期前 30% 的播放/队列点击
├─ PlayerSheetContentOverlay                                    ← 共享容器（背景页 + 迷你内容 + 全屏内容）
└─ PlayerSheetArtworkOverlay                                    ← 共享封面
```

关键点：

- **迷你条没有被移走**。它一直留在 `bottomBar` 里参与布局，因此 `onGloballyPositioned` 报告的 bounds 始终有效、`glassBackdrop` 始终有效；过渡期只是 `surfaceVisible = false`（不画表面）+ 内容层被 overlay 拿去重画。
- **全屏页宿主先"藏在屏幕下方"**：`playerSheetResidentHostTranslationY(miniPlayerAcceptsInput, windowHeight)`（`PlayerSheetTransition.kt:735`）在迷你条拥有输入权时把宿主整体 `translationY = windowHeight`（移出屏幕），只为录制、不参与显示与命中；一旦进入过渡，`takeUnless { fullPlayerRecordingActive }` 把它拉回 0。
- 宿主 `zIndex(-1f)` 时被压在页面之下（录制用），`drawInPlace` 为真时才 `1f` 直接画。**不能简单用 `alpha=0` 隐藏**：`alpha=0` 仍会阻挡命中测试与无障碍，Melox 用 `translationY` 移出 + `pointerInput` 吞事件（`FullPlayerScreen.kt:468`：`blockUnderlyingInput` 时在 `PointerEventPass.Initial` 全量 consume）。

---

## 3. 状态机：一个 progress 派生出的全部开关

`PlayerSheetTransitionState`（`PlayerSheetTransition.kt:107-640`）字段与派生量：

| 名称 | 含义 |
|---|---|
| `progress` | 渲染进度（`renderedProgress`，拖动时直接写，动画时由 `Animatable` 写） |
| `targetOpen` | 目标端点 |
| `isDragging` | 是否手指在屏上 |
| `isMounted` | `!isCollapsedMiniPlayerDrag && (isDragging \|\| targetOpen \|\| progress > 0)`——决定全屏宿主是否存活 |
| `isTransitionActive` | 需要共享容器接管绘制：`isDragging \|\| (targetOpen ? progress < 1 : progress > 0)` |
| `miniPlayerBounds / miniPlayerContentBounds / miniPlayerControlsBounds` | 迷你条实测矩形（root 坐标）/ 内容行 / 右侧控制组 |
| `fullPlayerBounds` | 全屏页实测矩形（= 整个 window） |
| `miniArtworkBounds / fullArtworkBounds` | 两端的封面可见矩形（已扣掉内边距、已按位图等比 fit） |
| `sharedLayersReady` | 三层位图（迷你、全屏背景、全屏内容）都录好且尺寸匹配 |
| `miniPlayerExpansionStarted` | 从迷你条起拖且 progress 已 > 0（用于区分"点了没动"） |
| `capturedMiniPlayerPressScale/OffsetX` | 液体玻璃按下放大/横滑位移的接续值（**glass 路径恒为 1f / 0f**） |

派生"谁接输入"（`PlayerSheetTransition.kt:708`）：

```kotlin
isDragging            -> dragStartedFromMiniPlayer ? MINI : FULL
!targetOpen && p <= 0.2 -> MINI
sharedLayersReady || (targetOpen && p >= 1) -> FULL
else                  -> NONE     // 过渡中段：谁都不接，由 DragInputOverlay 接管
```

`blocksUnderlyingInput = inputOwner == NONE && fullPlayerDrawsAboveRoot`：过渡中段吞掉页面输入，防止拖到一半点到下面的列表。

**这就是"可打断"的结构基础**：状态是数据（progress 可停在任意值），而不是一次性动画；`open()/close()/beginDrag()` 都只是改 `targetOpen` / `isDragging` 并 `animationRequest += 1`。

---

## 4. 几何：矩形怎么长成屏幕

### 4.1 容器矩形

```kotlin
sharedContainerRect(source, target, progress) = 四条边分别 lerp      // PlayerSheetGeometry.kt:90
```

`source = overlayMiniPlayerBounds`（glass 竖屏：左右各内缩 16dp、高 52dp、底边距窗口底 ≈ 32dp），`target = fullPlayerBounds`（0,0,屏宽,屏高）。

效果：胶囊**同时向上、向左右两侧展开**，最终铺满整屏。左右边到 0/宽的速度与高度增长同速（同一个 progress、同一时钟），所以观感是"一个胶囊被吹胀成屏幕"，不是"一页从下往上推"。

- `sharedContainerRenderRect`（`:169`）：`progress < 1` 时等于上面的矩形；`progress == 1` 时额外做 `endpointOverscanPx` 外扩，避免静止态出现 1px 缝（生产值默认 0）。
- **内容相对容器的偏移**（`:187`）：`contentOffset = contentBounds.topLeft - renderBounds.topLeft`；缩放 `scale = contentBounds.width / layerWidth`，`pivot = Offset.Zero`（左上角）。
  → 全屏页快照**以容器左上角为锚、按宽度等比缩放**，纵向不做居中，底部被容器裁掉。这是"内容出现方式"的核心：**内容是从左上角"长"出来的，而不是被推上来的**。

### 4.2 圆角

`sharedContainerCornerRadii`（`:218`）：四角独立插值，`fraction < 1` 才 lerp，`fraction == 1` 时**全部强制归 0**。

- 起点：`min(collapsedCornerRadius * miniScale, w/2, h/2)`（glass 竖屏 26dp、横屏 32dp；`miniScale` 在 glass 恒 1）。
- 终点：`getRoundedCorner()` 仅在**窗口真正铺满物理屏**（非多窗口、非 PiP、current == maximum bounds）时采用，否则 0（`playerWindowUsesPhysicalScreenCorners`，`:247`；判断见 `PlayerSheetRenderer.kt:762`）。
- glass 用 `GlassShape(topStart..bottomStart, smoothing = 0f)` 同时做 clip 和 stroke，注释明确写了"默认 shader 会在膨胀过程中把圆角从圆形切换成连续曲率，这里 smoothing 固定 0 以与 Compose 的圆形裁剪路径保持一致"——否则**描边与裁剪会差一条缝**。

### 4.3 导航栏被"推走"

```kotlin
playerNavigationOffset(source, target, progress) =
    sharedContainerRect(source, target, progress).bottom - source.bottom   // :437
```

`GlassNavigationBar(modifier = Modifier.graphicsLayer { translationY = playerNavigationOffset() })`（`GlassPortraitPlayerScaffold.kt:117`）。容器下沿每下移 1px，导航栏就下移 1px，于是导航条**跟着 sheet 的下边缘一起被顶出屏幕**，而不是被 sheet 直接盖住。这是 glass 分支特有的细节（其他样式导航栏走 `AnimatedVisibility`）。

---

## 5. 时间轴：0 → 1 每一段发生了什么

常量在 `PlayerSheetTransition.kt:75-97`，曲线在 `PlayerSheetRenderer.kt:69-105`：

| progress | 迷你条表面 | 迷你内容 | 全屏背景 | 全屏内容 | 玻璃材质 | 其他 |
|---|---|---|---|---|---|---|
| 0 | `barAlpha = 1` | `alpha = 1` | `0` | `0` | 存在（`glassPanel` 实时采样） | 容器 = 胶囊 |
| 0.0–0.2 | `1 - easeOutCubic(p/0.2)`：**先快后慢地消失** | 递减 | `easeInCubic(p/0.2)`：**慢启动** | `0` | 仅 `p < 0.2`；`alpha = miniChromeAlpha`；玻璃描边 `alpha = 1 - p` 线性淡出；`glassShadow(alpha = miniChromeAlpha)` | 容器圆角 26dp→屏角；导航栏同步下移 |
| 0.2 | 0 | 尚有残留 | **1（完全不透明）** | 0 | **消失** | 材质→实体交接点 |
| 0.2–0.3 | — | `1 - easeOutCubic(p/0.3)`：到 0.3 归零 | 1 | 约 0.008（≈不可见） | — | 迷你内容收尾 |
| 0.1–0.6 | — | 0 | 1 | `easeInCubic((p-0.1)/0.5)`：**内容整体晚到、且缓入**，0.3 起才明显 | — | 全屏 chrome（标题/控制/歌词）随之浮现 |
| 0.96 | — | — | — | 1 | — | `playerSheetUsesFullPlayerStatusBar` 切状态栏图标明暗/隐藏系统导航（`MeloxApp.kt:562`） |
| 1 | — | — | 1 | 1 | — | 圆角归 0、宿主 `drawInPlace` 直接绘制、容器不再参与 |

三个"错峰"是刻意设计的：**条先退（0–0.2）、背景接上（到 0.2 满）、内容后到（0.1–0.6）**。任何一段提前都会出现"白屏"或"双层可见"。

### 5.1 迷你条内容怎么在容器里变形

`PlayerSheetRenderer.kt:433-502` 是整段逻辑里最巧的一块：

1. 迷你内容层用 `sharedMiniPlayerContentOffset` 定位：`x = 内容行.left - 容器.left`（保持左侧内缩不变），`y = 内容行.top - 迷你条.top`（**锚在条顶**，所以文字停在扩张后容器的上部，不会往下跑）。
2. 用一个 `clipRect(right = controlsLeft)` 先只画**左侧部分**（封面 + 标题 + 歌手），文字**不拉伸、不缩放**，只是右侧被切开。
3. 再用 `clipRect(left = controlsLeft + controlsTranslationX)` 把同一层**整体横移到右边缘**再画一次；`sharedMiniPlayerControlsTranslationX`（`PlayerSheetGeometry.kt:379`）保持"控制组右边距不变"，让播放/队列两个按钮**始终贴着容器右边缘**。
4. 于是观感是：胶囊变宽时，**文字区被"拉长"、按钮被"推"到右边固定内缩处**——没有等比拉伸的变形感，也不需要重新布局。

### 5.2 顶部按下放大的例外

`pressEnabled = chrome.liquidGlassActive && chrome.backdrop != null`（`MiniPlayer.kt:173`）。**glass 分支 `liquidGlassActive` 恒 false，所以 glass 没有按下放大、没有横滑跟手位移**，`openingMiniPlayerScale` 恒 1、`openingMiniPlayerOffsetX` 恒 0。移植时这一整块（`pressProgress`、`swipeState`、`capturedMiniPlayerPressScale`）在 glass 下可以直接略过。

---

## 6. 封面无缝衔接

### 6.1 一条路径，三个时钟

`sharedArtworkRect`（`PlayerSheetGeometry.kt:259`）：

```kotlin
centerX = lerp(srcCx, dstCx, easeOutCubic(p))                        // 先冲出去
v = lerp(easeInCubic(p), p, 0.4f)                                   // 前段压制、后段跟上
centerY = lerp(srcCy, dstCy, v)
scale   = lerp(1f, targetWidth / sourceWidth, p)                     // 尺寸与容器同钟（线性）
w = srcW * scale; h = srcH * scale                                   // 等比，永不改高宽比
```

用单元测试里的样例可复算（`PlayerSheetLogicTest.kt:380`）：`(16,708,64,756) → (28,120,372,464)`，`p = 0.5` 时落点 `(82, 513, 278, 709)`。

- 尺寸与容器边同用线性 progress → 封面与容器边缘"同速长大"，不会脱开。
- X 用 `easeOutCubic`、Y 用 `easeInCubic` 混 40% 线性 → **封面先向右、再向上**，走一条明显的圆弧，而不是直线斜插。这是"看起来是同一个物体在飞"的关键，直线插值会显得廉价。
- 横屏改走 `trackContainerEdges = true`：位置改成四条边线性插值（跟随容器），但**尺寸仍用同一个线性时钟**，保证与容器贴合。

### 6.2 拐角半径与缩放补偿

`PlayerSheetRenderer.kt:585`：

```kotlin
artworkCornerRadius = lerp(6.dp * miniScale, 12.dp /* 或圆形=宽/2 */, progress)
localCornerRadius   = artworkCornerRadius / scaleX      // 因为整层被 graphicsLayer 缩放
```

因为封面层是**按目标尺寸布局 + graphicsLayer 缩放**，圆角必须除掉 `scaleX` 才能得到视觉上的目标圆角；否则过渡中圆角会被一起放大成"越来越圆"的错相。

阴影同理：`playbackArtworkShadow(cornerRadius, alpha = progress)`，全屏态阴影随 progress 长出来。

### 6.3 只画一份封面

- 迷你条与全屏页各自有一份封面，过渡期两边都被 `sharedArtworkVisible = false` 隐藏（`MeloxApp.kt:1944/2791`，条件是 `separateArtworkOverlayReady && isTransitionActive`）。
- 单独一层 `PlayerSheetArtworkOverlay` 用 `artworkState`（两端共用的 `ArtworkTransitionState<Bitmap>`）的 `currentBitmap` 绘制。
- 可见性判定用 `sharedArtworkTargetIsOnscreen`：**只看目标矩形中心的 X 是否在视口内**（`PlayerSheetGeometry.kt:293`），因为全屏页是横向 Pager，歌词页时目标是"在屏幕外"，此时不接管、让迷你条自己画。
- `fullPlayerArtworkPageSelected` 决定是否启用共享封面，并且**跨开合保存**（测试 `lyricsPageKeepsSharedArtworkDisabledAcrossCloseAndReopen`）。

---

## 7. 手势：跟手与打断

### 7.1 拖拽映射

```kotlin
travel   = max(|target.top - source.top|, |target.bottom - source.bottom|)   // 实测
progress = (startProgress - dragDistanceY / travel).coerceIn(0f, 1f)
```

`travel` 用"上下边位移的较大者"，所以竖屏 ≈ 屏高 − 胶囊上沿（~700dp+），横屏用另一套端点也正确（`PlayerSheetLogicTest.kt:710`）。

### 7.2 松手判定

`playerSheetDragTarget`（`:360`）：

- 速度阈值 `125f * density`（dp/s）：向上超阈值一律开、向下超阈值一律关——**即使进度已被 clamp 在端点**，也尊重有意的甩动。
- 否则看位移：门槛 `min(56f * density, travel)`，与 `startProgress` 比较决定是否越过。
- 位移为 0（点了没动）→ 回到 `originOpen`，不会误触。

### 7.3 轴判定

`playerSheetDragAxis`（`:352`）：`|dy| / |dx|` 角度 ≤ 30° 判为横向并**主动放弃**（避免和页面横滑/Pager 抢），`|dy| ≤ touchSlop` 继续 PENDING，超过 slop 才起步，并且起步时**扣掉 slop** 再喂第一段位移（`:679`：`delta.y - sign(delta.y) * touchSlop`）。PENDING 阶段还会在 `PointerEventPass.Final` 检查是否已被祖先消费（`:683`）。

### 7.4 动画与打断

```kotlin
// PlayerSheetTransition.kt:569
progressAnimation.snapTo(renderedProgress)
progressAnimation.animateTo(
    target = if (targetOpen) 1f else 0f,
    spec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 360f,
                  visibilityThreshold = 0.5f / fullPlayerBounds.height),
    initialVelocity = requestedInitialVelocity,
) { if (!isDragging) renderedProgress = value }
```

- `dampingRatio = 1f`（无回弹）、`stiffness = 360f` → 约 0.35–0.45s 落位，观感"稳"而非"弹"。
- `initialVelocity = -velocityY / travel`（单位：progress/秒），把手指速度原生接到弹簧上，松手不"顿一下"。
- 打断：`LaunchedEffect(animationRequest, canSettle)`（`MeloxApp.kt:633`）→ `withFrameNanos{}` 一帧 → `animateToTarget()`。任何 `open/close/beginDrag/endDrag/updateWindowSize` 都会 `animationRequest += 1`，旧协程随之取消，新动画从 `renderedProgress` 续跑。**不要用 `AnimatedFloat`/`animateFloatAsState`**——它们没有"从当前帧带初速重定向"的语义。
- `updateWindowSize` 还会强制 `isDragging = false` 并把所有 bounds 归零重测（`:230`），避免旋转/分屏时用旧矩形插值。

### 7.5 从迷你条起拖的两个细节

- `isCollapsedMiniPlayerDrag`（`:332`）：从迷你条起拖但 `progress == 0` 时，**整个 sheet 视为未挂载**（`isMounted = false`），所以轻轻一划不会闪一下全屏页。
- 只有 `progress > 0` 才置 `miniPlayerExpansionStarted`；`DragInputOverlay` 在 `miniPlayerAcceptsInput` 时把迷你条矩形从输入形状里**挖掉**（`PlayerSheetInputShape` 的 `PathOperation.Difference`，`:155-166`），保证前 20% 里播放条上的按钮还能点。

---

## 8. 玻璃材质在动画里的特殊处理（本次限定条件的核心）

1. **实时重建，不能录制**。`PlayerSheetContentOverlay` 里当 `playerSheetGlassVisible(progress)`（`< 0.2`）时，直接用同一个 `glassBackdrop` 重新 `miniPlayerSurface(style = GLASS, glassShape = 动态圆角, showGlassStroke = false, ...)`（`PlayerSheetRenderer.kt:341-379`）。原因：玻璃是"实时采样背景"的材质，录成位图后一旦容器移动/缩放，采样内容就错位；重建成"同一材质、不同形状"才无缝。
2. **描边和阴影在 overlay 上补**：`showGlassStroke = style != GLASS` → glass 的 `glassPanel` 不带 stroke，改由 overlay 自己 `drawGlassStroke(glassShape, ..., alpha = 1 - progress)`（`:426-430`），阴影用 `glassShadow(glassShape, GlassShadows.Float, miniChromeAlpha)`（`:397`）。两者都随 progress 消失，避免全屏态边缘出现一圈玻璃高光。
3. **采样范围**沿用 scaffold 的 `rememberLayerBackdrop { drawRect(surfaceColor); drawContent() }`：先铺一层 surface 再画页面，玻璃永远不会采到透明区（否则膨胀中会"发黑"）。
4. **同形状的 clip 必须先于材质**：`Modifier.clip(glassShape).then(glassSurfaceModifier)`。顺序反了会出现"材质按旧圆角画、裁剪按新圆角切"的双轮廓。
5. **`smoothing = 0f`**：`GlassShape` 默认会把胶囊的圆角从圆形平滑成连续曲率；这里固定 0，让 stroke 与 Compose 的 `clip` 路径完全一致（注释在 `:330-334`）。
6. **迷你条表面不画但仍在录制**：`surfaceVisible = !isMounted || !sharedLayersReady`。过渡期表面交给 overlay，内容层交给 overlay，迷你条本体只剩"录制"和"报告 bounds"两个职责。

---

## 9. 移植到 Megurine 的坑（结合本项目现状）

### 9.1 现状差距

| 维度 | Melox（glass） | Megurine 现状 |
|---|---|---|
| 展开方式 | 共享容器矩形形变（四边插值 + 圆角插值） | `HyperPlayerLayer` 整页 `translationY = (1-p) * height`（`HyperPlayerLayer.kt:40-45`） |
| 进度 | `PlayerSheetTransitionState`（含 bounds / 输入权 / 录制就绪） | `HyperPlayerState.expandAnimatable`（只有进度 + 简单 drag） |
| 迷你条 | 52dp 胶囊、左右 16dp、仍在底栏内报告 bounds | `HyperMiniPlayer` 88% 宽居中、52dp、在 `AnimatedVisibility` 内、带 `miniPlayerShift` / `railInset` 偏移 |
| 封面 | 两端共用 `ArtworkTransitionState<Bitmap>` | 迷你条走 `NetCover`（网络图），全屏用 `PlayerArtwork` 的 `ImageBitmap` 缓存 |
| 全屏页布局 | 过渡期不重排（录制成位图缩放） | 过渡期照常布局，只是被平移 |
| 导航栏 | 被 sheet 下沿推走 | 底栏在 `AnimatedVisibility` 里，与播放层无耦合 |

### 9.2 具体坑

1. **迷你条 bounds 必须在"最终坐标"上报告**。本项目迷你条外层有 `offset(y = miniPlayerShift)`、`padding(bottom = BottomBarAreaHeight + MiniPlayerToNavBarSpacing)`，宽屏还有 `railInset`。`boundsInRoot()` 能覆盖这些，但 `miniPlayerShift` 是动画值——过渡期它还在动的话，`miniPlayerBounds` 会每帧变化，`sharedLayersReady` 反复失效（`updateMiniPlayerBounds` 里 `size` 变就 `miniFrameReady = false`）。**必须在打开时冻结一次起点矩形**，过渡期不再接受新的迷你条 bounds。
2. **不能把 overlay 放进 `layerBackdrop` 的捕获范围**。我们刚修过同类 bug：`NavPage` 的 `onDispose` 回退到根 `backdrop`（含 NavDisplay 的 dim 与圆角裁剪）导致 bottomsheet 右侧模糊错位。共享容器 overlay 必须放在 root 层、**在 backdrop 捕获之外**，否则录制层会把"上一帧的自己"采进去，出现递归模糊/闪屏（和之前 `DetailPage.overlay` 必须放在 `.layerBackdrop(backdrop)` 外面是同一个道理）。
3. **本项目 glass 的 API 不同版本**。Melox 自带 fork，用 `top.yukonga.miuix.kmp.upstream.glass.*` 且 `GlassShape` 带 `smoothing`、四角用 Dp；我们是 0.9.5-rc02 的 `top.yukonga.miuix.kmp.glass.glassPanel`，`GlassShape` 是四个 `CornerSize`（见 `ui/GlassCapsule.kt`）。要动圆角就必须传 `CornerSize(26.dp)` 这类**绝对圆角**逐角构造，且**没有 smoothing 参数**，无法像 Melox 那样做"连续曲率→圆形"的切换——只能固定圆形，反而和 Melox 的 `smoothing = 0` 结果一致。
4. **封面必须收敛到同一张位图**。迷你条现在是 `NetCover` + `Crossfade`，全屏是 `PlayerArtwork` 的 `ImageBitmap`。要做无缝，得让两端都从 `PlayerArtwork.peek(url)` 取 `ImageBitmap` 绘制，并在过渡期两边都置 `alpha = 0`/不画；否则会出现"两张封面互相淡入淡出"而不是"一张在飞"。
5. **沉浸模式与 progress 会打架**。本项目的封面尺寸锁定依赖 `frameHeight - chromeBudget` 与 `chromeSettling` 门控（就是为了解决"沉浸切换封面跳变"）。而 sheet 动画本身要让封面飞向全屏矩形；如果两个机制同时改封面大小，会互相抵消出现抖动。**建议：过渡期（`isTransitionActive`）完全接管封面绘制，`PlayerStage` 内的封面与 `fixedCoverSize` 逻辑在此期间不参与。**
6. **全屏页内容是"左上锚定按宽缩放"**。本项目的播放页有底部固定控制行、以及竖屏时 `LyricsActionsHeight` 作为底部覆盖层的布局。缩放快照会把"底部控制行"一起缩小并贴到左上，视觉上控制行会显得离底部很远。Melox 之所以没有这个问题，是因为它的全屏页本身就是"内容贴顶、控制行靠下但也在缩放范围内"并被容器裁切。移植时要么接受（裁切会遮蔽暂时看不到的部分），要么把底部控制行也做成两层（内容层 + 独立 overlay）。
7. **`GraphicsLayer.record` 的成本**。过渡期每帧要录 3 层（迷你内容、全屏背景、全屏内容），全屏背景层是模糊封面/动态流，分辨率为全屏。Blur 场景下这可能比直接绘制更贵。Melox 的做法是"**平时不录**"：`recordPlayerLayer` 只有 `!drawInPlace || recordInPlace` 才录，否则直接 `drawContent()`；且 `recordInPlace` 只在尺寸变化后为真。移植必须保留这两个开关，否则静止时也每帧录全屏 = 白烧 GPU。
8. **系统栏时机**。Melox 在 `progress >= 0.96` 才切状态栏（`MeloxApp.kt:562`：隐藏导航条 + 图标明暗）。本项目现在进入播放页是立即改系统栏；若改成 0.96，需要确认 `WindowInsets` 变化不会反过来触发 `updateWindowSize` → 重测 bounds → 打断动画。**建议先不移植这一条**，保持现有的立即切换，只在容器铺满后处理。
9. **返回栈**。Melox 在 root 用 `BackHandler(enabled = isMounted)`。本项目播放层已经在 `HyperPlayerLayer` 里挂了 `BackHandler(enabled = isExpanded)`，而 NavDisplay 也在处理返回；`isMounted`（>0 就挂）比 `isExpanded`（targetOpen）更激进——**过渡中按返回应该"反向"，用 `isExpanded` 语义更安全**，别照抄 `isMounted`。
10. **输入抢占**。本项目的迷你条在 `AnimatedVisibility` 里，过渡期如果它还在层级中且 `alpha` 未归零，会抢走 overlay 的拖拽。要么像 Melox 一样保留但 `surfaceVisible=false` 且内容由 overlay 接管，要么在 `isTransitionActive` 时给迷你条 `pointerInput { }` 空实现；**不要直接 `alpha = 0` 了事**（会保留命中）。
11. **`travel` 必须实测**。本项目竖屏胶囊底部距窗口底 ≈ `BottomBarAreaHeight + spacing`，与 Melox 的 32dp 不同；写死 `screenHeight` 会让 progress 与视觉位移不一致（拖 100dp 只走 80dp 的路），松手速度映射也会偏。直接用两端实测矩形。
12. **圆角终点**。Melox 的 `fraction == 1 → 0` 是刻意让静止态无圆角。本项目播放页如果在平板上不是严格全屏（有边距/圆角窗口），必须走 `playerWindowUsesPhysicalScreenCorners` 的等价判断，否则会看到"全屏页四角被切掉一小块"。

---

## 10. 建议的落地顺序（每步都能单独验收）

1. **抽 `PlayerSheetTransitionState`（不含玻璃）**：只做 progress / targetOpen / 拖拽 / spring / bounds 报告 / 输入权。先把 `HyperPlayerLayer` 的 `translationY` 换成"容器矩形插值 + 圆角插值"，用纯色/普通 surface 验证"胶囊吹胀"的观感与跟手手感。
2. **接入录制层**：迷你内容、全屏背景、全屏内容各一个 `rememberGraphicsLayer`，按 `recordPlayerLayer` 的两个开关控制录制；内容缩放锚定左上。此时应该已经"不 reflow"。
3. **接入共享封面**：统一 bitmap 源，两端隐藏自有封面，按三时钟路径绘制，补偿圆角。
4. **最后接玻璃材质**：overlay 内实时 `glassPanel` + 自绘 stroke/shadow，只在 `progress < 0.2` 生效，与背景层满不透明点对齐；再把导航栏位移接上（本项目是底栏，注意 `AnimatedVisibility` 的滑出不能被双重驱动）。

每步完成后跑一次真机：小窗 ↔ 竖屏切换、沉浸模式进出、歌词页翻页、旋转/分屏，这四种场景最容易暴露 bounds 失效与封面双份。

---

## 11. 可直接抄的参数表

```kotlin
// 进度与阈值
HANDOFF_END            = 0.2f     // 玻璃/迷你条→全屏背景的交接点
MINI_CONTENT_FADE_END  = 0.3f     // 迷你内容彻底消失
CONTENT_APPEAR_START   = 0.1f
CONTENT_APPEAR_END     = 0.6f     // 全屏内容完全可见
FULL_STATUS_BAR_AT     = 0.96f
DRAG_VELOCITY_THRESHOLD = 125f    // dp/s
DRAG_POSITION_THRESHOLD = 56f     // dp
HORIZONTAL_REJECT_ANGLE = 30°     // atan2(|dy|,|dx|) <= 30° 判横向

// 曲线
barAlpha          = 1 - easeOutCubic(p / 0.2)
backgroundAlpha   = easeInCubic(p / 0.2)
miniContentAlpha  = 1 - easeOutCubic(p / 0.3)
contentAlpha      = easeInCubic((p - 0.1) / 0.5)
glassStrokeAlpha  = 1 - p
placeholderAlpha  = lerp(0.3f, 0.9f, easeOutCubic(p / 0.2))

// 封面
centerX = lerp(sx, tx, easeOutCubic(p))
v       = lerp(easeInCubic(p), p, 0.4f)
centerY = lerp(sy, ty, v)
scale   = lerp(1f, targetW / sourceW, p)
corner  = lerp(6.dp, 12.dp, p) / (frameW / targetW)

// 弹簧
spring(dampingRatio = 1f, stiffness = 360f,
       visibilityThreshold = 0.5f / fullPlayerHeight,
       initialVelocity = -velocityY / travel)

// 容器
rect     = 四边分别 lerp(miniRect, fullRect, p)
corner   = p < 1 ? lerp(miniCorner, screenCorner, p) : 0f
navOffsetY = rect.bottom - miniRect.bottom
```

---

## 12. 关键文件索引

| 文件 | 作用 |
|---|---|
| `Melox-main/.../ui/PlayerScaffold.kt` | glass 分支选择、`MiniPlayerChrome` 几何（52dp / 26dp / 36dp） |
| `Melox-main/.../ui/GlassPortraitPlayerScaffold.kt` | 竖屏 glass 底栏：16dp 边距、8dp 间距、玻璃 backdrop、导航栏位移 |
| `Melox-main/.../ui/GlassLandscapePlayerScaffold.kt` | 横屏 glass：64dp / 32dp / 720dp 宽、左侧 rail |
| `Melox-main/.../component/playback/MiniPlayer.kt` | 迷你条实现、录制修饰符挂点、glass 无按下放大 |
| `Melox-main/.../component/playback/PlayerSheetTransition.kt` | 进度状态机、拖拽、弹簧、输入权 |
| `Melox-main/.../component/playback/PlayerSheetGeometry.kt` | 矩形/圆角/封面/拖拽的全部纯函数 |
| `Melox-main/.../component/playback/PlayerSheetRenderer.kt` | 共享容器绘制、时间轴曲线、玻璃材质重建、封面层 |
| `Melox-main/.../screen/playback/FullPlayerScreen.kt` | 全屏页录制挂点、bounds 报告、blockUnderlyingInput |
| `Melox-main/.../ui/MeloxApp.kt` | 宿主层级、动画驱动 `LaunchedEffect(animationRequest)`、overlay 顺序 |
| `Melox-main/.../test/.../PlayerSheetLogicTest.kt` | 全部数值行为的断言（移植时的对照标准） |
