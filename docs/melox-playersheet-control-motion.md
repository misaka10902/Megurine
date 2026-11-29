# Melox 播放界面控件随容器生长的运动机制（glass 底栏）

> 对象：`Melox-main`（本地源码，`app/src/main/java/com/melox/player/`）
> 对照：本项目 `test` 分支 `6a5d5b8`（背景右侧缺失已修，但控件无位移）

## 1. 结论

Melox 中标题、进度条以下的操作控件、歌词，**没有任何一个控件有自己的位移动画**。

`FullPlayerScreen.kt` 里看不到 `transition.progress`，也没有 `animateFloatAsState` / `slideIn` / `AnimatedVisibility` 参与展开过渡。控件唯一的运动来源是 `PlayerSheetRenderer.kt:518-531`：

```kotlin
// fullPlayerContentLayer：整窗录制的内容栅格
val contentOffset = sharedContainerContentOffset(renderBounds, contentBounds)
val scale = contentBounds.width / fullPlayerContentLayer.size.width
fullPlayerContentLayer.alpha = playerSheetContentAlpha(progress)
withTransform({
    translate(left = contentOffset.x, top = contentOffset.y)
    scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
}) {
    drawLayer(fullPlayerContentLayer)   // 标题 / 歌词 / 进度条 / 播放键全在这张图里
}
```

即：

- **平移**：内容层左上角贴到 `sharedContainerRect(...)` 的左上角（`contentOffset = contentBounds.topLeft - renderBounds.topLeft`）；
- **缩放**：`scale = 容器宽 / 整窗宽`，竖屏约 0.88；
- **alpha**：`easeInCubic((p - 0.1) / 0.5)`；
- **裁剪**：容器本身是一个每帧由 `progress` 插值的圆角矩形，内容栅格贴在它里面被裁。

三个数字（平移、缩放、alpha）+ 一条裁剪边界，就是全部动画。

## 2. 三类控件的具体观感

| 控件 | 在内容层里的位置 | 展开时的实际运动 |
| --- | --- | --- |
| 标题（`PlayerDetails`） | 整窗顶部 | `screenY = lerp(barTop, 0, p) + y·scale`，主要项是容器顶边上移，占整体位移约 90% |
| 进度条以下操作控件 | 整窗底部 | 容器下边缘从迷你条底部扫到屏幕底部，扫到时"长出来"；控件自身不平移 |
| 歌词（`SyncedLyrics`） | 与封面同一区域 | 和标题一样随整层平移/缩放；歌词自身的滚动/跟随是播放逻辑，与展开动画无关 |

X 方向：以屏幕中线为不动点，越靠边横移越多，最大约 12% 屏宽。这是"整块缩小再放大"，不是布局重排。Melox 之所以看起来不抖，是因为它录成栅格后贴图，文字不会重新折行、`weight` 不会重新分配。

## 3. 我们这边为什么"没有运动"

`6a5d5b8` 为修复背景右侧缺失，把结构改成了「内容固定整窗 + 容器 `clipPath` 揭示」：

```kotlin
Box(Modifier.fillMaxSize().drawWithContent { clipPath(rect) { drawContent() } }
   .graphicsLayer { alpha = easeInCubic(p / 0.2) }) {
    HyperPlayerPageContent(Modifier.fillMaxSize())   // 没有平移、没有缩放
}
```

裁剪边缘仍然在动，但内容锚点永远是窗口左上角 (0,0)、缩放恒为 1，所以控件从第一帧起就停在最终位置，只是被一条边逐帧"揭开"。视觉上就是**控件没有跟着界面生长移动**。

这正是 Melox 机制的逆操作：Melox 是「内容跟着容器走、裁剪固定跟着容器」，我们是「内容固定、只有裁剪跟着容器」。

## 4. 修复方向（只改一处）

保留已修好的背景结构（外层整窗 + 容器裁剪 + 玻璃独立定位），只把**内层页面内容**恢复 Melox 的变换：

```kotlin
Box(Modifier.requiredSize(整窗).graphicsLayer {
    val rect = sheet.containerRect(p)
    val s = rect.width / windowWidthPx
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = s; scaleY = s
    translationX = rect.left; translationY = rect.top
}) { HyperPlayerPageContent(...) }
```

为什么这次不会重新引入背景缺口：

- 布局仍是整窗（`requiredSize`），不随 `rect.width` 重新测量，文字/控件不重排；
- `clipPath(rect)` 留在外层整窗节点上，仍在窗口坐标系里裁剪，不会跟着内容一起被缩放；
- 内容宽度 `W·s = rect.width` 是恒等式，横向恰好铺满裁剪框；高度方向 `H·s ≥ rect.height`，溢出被裁；
- 之前的白条来自 `floatingBarShadow()` 的离屏层与随容器重新测量的 `Layout`，这两处已经不在内容链路上（阴影已门控到 `p<0.01` 且移到了独立玻璃盒上）。

`LocalSheetTransform` 保持 `scale=1 / origin=0` 不动：过渡期页面封面本来就被 `LocalSharedArtwork` 隐藏，飞封面层独立在裁剪框之外，目标矩形仍是正确的整窗终点；改它反而会动到已调好的封面飞行路径。

## 4.1 上一版方案被推翻：内容层整体变换会污染封面（637cb7f → 修正）

上一轮确实按 4 节给 `HyperPlayerPageContent` 套了 `graphicsLayer(scale = rect.width/windowWidth, translation = rect.topLeft)`。结果封面飞行异常：控件虽然动了，但**封面脱离了播放界面、曲线很怪**。

根因不是标题行的局部动画，而是**这层变换加在了整个内容层上**：

- `PlayerCoverLayer` 在内容层内部，它上报的 `pageArtworkBounds` 来自 `onGloballyPositioned` 的**整窗布局坐标**（当时 `transform.scale=1 / origin=0`）；
- 内容层被 graphicsLayer 缩放+平移后，内容层里的封面槽位视觉上挪走了，但 `FlyingArtwork` 画在内容层**之外**、仍按原始整窗坐标飞向那个未变换的终点；
- 于是封面终点和内容层里封面的实际位置错位，两条曲线对不上。

**修正（当前版本）**：

1. `HyperPlayerLayer` 完整回退到 6a5d5b8（与完好状态逐字节一致）——封面飞行层与播放页内容重新共用到一套整窗坐标，封面恢复正常；背景修复也原样保留（本轮未碰 `PlayerBackground` / 玻璃层 / clipPath）。
2. 不再动内容层整体坐标系。改为给三组控件**各自的根 graphicsLayer** 叠加一条独立位移，统一采用封面 Y 曲线 `lerp(easeInCubic(p), p, 0.4f)`：
   - 标题行 `PlayerTitle`（`HyperPlayerPage.kt`）：`SheetTitleRise = 20.dp`
   - 操作区 `PlayerTransport`（`HyperPlayerPage.kt`）：`SheetControlsRise = 36.dp`
   - 歌词 `PlayerLyricLayer`（`PlayerStage.kt`）：`SheetLyricsRise = 28.dp`
   - 均以可选 `sheet: PlayerSheetState?` 传入，默认 `null` 时位移为 0，不影响其它页面/沉浸模式。

这样"背景正常 + 封面正常 + 三组控件都有配套动画"三者同时成立，且彼此不共享坐标系。

## 5. 边界条件

- `p = 1`：`rect` 即整窗，`s = 1`，平移为 0，静止态与现在逐像素一致；
- `p = 0`：内容 alpha = 0，变换不可见，迷你条不受影响；
- 小窗 / 平板 / 横屏：只用 `containerRect()` 这一处来源，四套布局都不需要改；
- 封面、导航栏、圆角、拖拽、沉浸切换全部沿用现有逻辑。
