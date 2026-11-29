# 播放界面展开/收起：控件运动路线 与 背景铺满 的完整调研

> 对象：Melox（`Melox-main`，底栏样式 = GLASS 分支）  
> 对照：本项目 test 分支（`5e687c2` + `7b73557`）  
> 参考素材：`Screenrecorder-2026-11-29-14-19-10-294.mp4`（Melox 录屏，89 帧 @6fps）  
> 截图：`Screenshot_2026-11-29-14-22-39-001_moe.megurine.music-edit.jpg`（本项目 bug 现场）

---

## 0. 结论速览

1. **控件没有"自己的"动画。** Melox 里标题、歌词、进度条、播放键都没有位移/淡入的独立动画，它们唯一的动画来源是"整块内容层的 alpha"和"容器矩形"。所谓"只在 Y 轴出现和消失"，是**容器下边缘往下扫、内容静止不动**造成的视觉错觉，而不是控件真的在平移。
2. **真正让控件不横向乱动的，是"内容是栅格，不是重新布局"。** Melox 把整个全屏播放页录成一个 `GraphicsLayer`，然后用"左上角为锚点 + 按宽度等比缩放"贴进正在变形的容器里。栅格不会重新测量、文字不会重新折行、`weight` 不会重新分配，所以只有"整体缩小/放大"这一种横向变化，且幅度 = `1 - 容器宽/屏宽`（竖屏约 12%）。
3. **背景和形状是两件事。** 背景是**另外一张**全屏栅格，它不参与形变，只是被容器 `clip` 裁剪后按同一个 scale 绘制。因为 `scale ≡ 容器宽 / 栅格宽`，所以"背景宽度 ≡ 容器宽度"是恒等式——**在 Melox 的结构里，"右侧缺失"在数学上不可能发生**。
4. **我们项目的"右侧缺失"不是某一处坐标写错，而是结构差异的必然产物**：我们把"活着"的 Compose 子树（里面含实时 `drawBackdrop` 模糊、实时玻璃、实时流形背景）塞进一个每帧尺寸都在变的容器里，再叠一层 `graphicsLayer` 缩放。任何"依赖窗口坐标/依赖节点尺寸"的绘制（backdrop 模糊、玻璃、dropShadow）都会在这个环境里失配，表现就是"左侧正常、右侧露底"。
5. **不需要整套搬运 Melox 的界面**。只需搬一条：**"背景/内容先画成栅格再随容器缩放"**。这一条同时解决 ②（右侧缺失）和 ①（控件横向抖动的主要来源）。

---

## 1. 先看清 Melox 的骨架

### 1.1 三个图层、一条时间轴

glass 分支下播放界面**不是**一棵会形变的 Compose 树。它由三块东西组成：

| 图层                          | 来源                                                    | 尺寸    | 用途                |
| --------------------------- | ----------------------------------------------------- | ----- | ----------------- |
| `miniPlayerContentLayer`    | 迷你播放条的内容 `recordMiniPlayerLayer`（`MiniPlayer.kt:371`） | 迷你条尺寸 | 过渡期前半段（p < 0.3）显示 |
| `fullPlayerBackgroundLayer` | 全屏播放页的**背景**（`FullPlayerScreen.kt:495`）               | 整窗尺寸  | 0 ~ 1 全程都在，是"底色"  |
| `fullPlayerContentLayer`    | 全屏播放页的**内容**（`FullPlayerScreen.kt:539`）               | 整窗尺寸  | 0.1 ~ 1，所有控件都在这里  |

三者都在 `MeloxApp` 里 `rememberGraphicsLayer()`（`:475` 等），由 `PlayerSheetRenderer.kt` 的 `PlayerSheetContentOverlay` 统一绘制。

时间轴只有一条：`transition.progress`（0 = 收起，1 = 展开）。所有 alpha、矩形、圆角、缩放都由它派生，**没有一个 `animateFloatAsState` 参与过渡**（这点很关键，见 4.1）。

### 1.2 每帧到底画了什么

`PlayerSheetRenderer.kt:453` 起的 `Canvas` 里，顺序是固定的：

```kotlin
// 1) 迷你条内容（p < 0.3）
if (miniPlayerContentLayer.size.width > 0 && progress < 0.3f) {
    miniPlayerContentLayer.alpha = playerSheetMiniContentAlpha(progress)   // 1 - easeOutCubic(p/0.3)
    // 左半段：内容按 1:1 贴左；右半段：控制组平移贴右（见 2.5）
    clipRect(right = controlsLeft) { ... scale(overlayMiniPlayerScale) ... drawLayer(...) }
}

// 2) 全屏背景（p > 0）
if (fullPlayerBackgroundLayer.size.width > 0 && progress > 0f) {
    val scale = contentBounds.width / fullPlayerBackgroundLayer.size.width
    fullPlayerBackgroundLayer.alpha = playerSheetBackgroundAlpha(progress) // easeInCubic(p/0.2)
    withTransform({ translate(contentOffset); scale(scale, pivot = Offset.Zero) }) {
        drawLayer(fullPlayerBackgroundLayer)
    }
}

// 3) 全屏内容（p > 0.1）
if (fullPlayerContentLayer.size.width > 0 && progress > 0.1f) {
    val scale = contentBounds.width / fullPlayerContentLayer.size.width
    fullPlayerContentLayer.alpha = playerSheetContentAlpha(progress)       // easeInCubic((p-0.1)/0.5)
    withTransform({ translate(contentOffset); scale(scale, pivot = Offset.Zero) }) {
        drawLayer(fullPlayerContentLayer)
    }
}
```

`contentBounds` 就是 `sharedContainerRect(miniBounds, fullBounds, progress)`——四条边各自线性插值出来的容器矩形（`PlayerSheetGeometry.kt:90`）。

`contentOffset` 是 `contentBounds.topLeft - renderBounds.topLeft`，只在 p = 1 时因为 `renderBounds` 要向外 overscan（给阴影留余量）才不为 0。

### 1.3 这套结构为什么"免疫"坐标类 bug

因为 `drawLayer()` 是**按栅格贴图**，不是重新执行那棵 UI 树：

- 文字不会重新排版、`weight` 不会重新分配、`fillMaxWidth(fraction)` 不会重算；
- `drawBackdrop` / 玻璃 / `RenderEffect` 这些"依赖窗口坐标"的东西，**在录制那一刻**就在窗口原点、1:1 的环境里算完了，之后只是把结果当图片贴；
- 缩放是纯图形变换，不触发 measure/layout，不可能出现"某一块没跟上"的错位。

我们自己踩的坑（bottomsheet 右侧模糊、这次播放页右侧缺失）全部属于"在渐变的环境里做实时坐标换算"，Melox 用"先录后贴"把这一整类问题从根上删掉了。

---

## 2. ① 控件为什么只在 Y 轴移动

### 2.1 没有任何一个控件有自己的动画

在 `FullPlayerScreen.kt` 里，标题（`PlayerDetails`）、进度条、播放键、歌词 pager 全是普通布局，没有 `AnimatedVisibility`、没有 `slideInVertically`、没有"进场位移动画"。整个展开过程中：

- **内容层的 alpha**：`easeInCubic((p-0.1)/0.5)` —— p<0.1 完全透明，0.1~0.6 之间从 0 涨到 1，之后恒 1；
- **容器矩形**：四条边各自 `lerp(barEdge, screenEdge, p)`；
- **内容缩放**：`scale = 容器宽 / 屏宽`。

就这三个量。没有第四个。

### 2.2 真正在动的是"容器的上下边缘"

```
H = 880dp，迷你条 y ∈ [747, 799]（底部留 81dp）
p = 0          容器 = [747, 799]       高 52dp
p = 0.5        容器 = [373, 840]       高 467dp
p = 0.8        容器 = [149, 864]       高 715dp
p = 1          容器 = [0, 880]         整屏
```

内容在容器坐标系里**位置不变**（永远画在容器左上角，按 scale 缩放），所以：

- 容器上边缘从"迷你条顶部"一路升到 0（这一项占位移的 93%），把内容的**上半部分**（标题区）先露出来；
- 容器下边缘从"迷你条底部"一路降到 H，把内容的**下半部分**（进度条、播放键、歌词）依次露出来。

观感就是"标题先出现，然后进度条和按钮从下面长上来"。**控件本身一毫米都没动**，动的是那块遮罩的边缘。

> 录屏实证（Melox，89 帧）：容器从 52dp 的胶囊一路撑到全屏，标题和封面的 x 坐标在整段里只在 ±4% 内随缩放变化（肉眼几乎不可察），进度条与播放键是在容器下边缘扫过它们时才"出现"的。逐帧记录见 8.2。

### 2.3 数学表达

设内容坐标系里某控件的位置是 `(x, y)`（全屏 1:1 时），则它在这一帧的屏幕位置是：

```
screenX = containerRect.left + x * scale
screenY = containerRect.top  + y * scale
        = lerp(barTop, 0, p) + y * lerp(barW/W, 1, p)
```

- `screenY` 的主要项是 `lerp(barTop, 0, p)`，也就是 `(1-p)·barTop`。竖屏 `barTop ≈ 0.91H`，所以 p 从 0 到 1，`screenY` 整体上移约 **0.91H ≈ 800dp**。
- `screenX` 的主要项是 `lerp(barLeft, 0, p) ≈ 24dp·(1-p)`，**最多 24dp**；剩下的是 `x·(scale-1)`，最多 `0.12x`。

两者差了一个数量级，所以"看起来只在纵向动"。

### 2.4 X 方向到底动了多少（量化）

屏宽 400dp，迷你条宽 0.88 → 352dp，左右各 24dp：

| 内容 x（dp）  | p=0 时 screenX         | p=1 时 screenX | 横向位移  |
| --------- | --------------------- | ------------- | ----- |
| 24（标题左边距） | 24·1 + 24·0.88 = 45.1 | 24            | −21.1 |
| 200（屏幕中线） | 24 + 200·0.88 = 200   | 200           | **0** |
| 376（右边距）  | 24 + 376·0.88 = 354.9 | 376           | +21.1 |

**结论：以屏幕中线为不动点，越靠边的元素横移越多，最大 ≈ 12% 的屏宽（约 45dp 总跨度）。这个横移在设计上是无法消除的**——它就是"整块缩小再放大"。Melox 也一样有。

差别只在于：Melox 的横向变化是"一整张图等比缩放"，人的眼睛读作"长大"；而如果内部布局在过程中**重新排版**（文字重排/省略号位置变化/`weight` 重新分配/按钮组吸边），眼睛就会读作"东西在左右乱动"。

### 2.5 迷你条为什么不会横向乱动（三段式绘制）

这是 Melox 最容易被忽略、但移植时最容易做错的一段（`PlayerSheetRenderer.kt:430-500`）：

```
1) 左侧内容（封面 + 标题/副标题）：
   以 contentBounds.left 为基准 1:1 绘制（glass 下 overlayMiniPlayerScale = 1），
   clipRect(right = 控制组左边界) 只画左半段；
2) 右侧控制组：
   用 sharedMiniPlayerControlsTranslationX() 把"控制组贴到动画中的右边缘"，
   保持与右边缘的距离恒等于迷你条态时的距离；
3) 中间走廊：
   两段 clipRect 之间空出来的部分什么都不画，等于"被拉宽的空白"。
```

也就是说：**迷你条不是被拉宽，而是"左边粘住左边、右边粘住右边、中间空出来"**。

- 封面、标题的 x 完全不变（不会随容器变宽而右移）；
- 播放/列表按钮随右边缘右移（这是"粘边"，观感自然）；
- 文字不会被重新测量，不会出现"每次宽度变一点就重新省略"的抖动。

我们的 `MiniPlayerBarContent` 是**反过来的**：它是一个真实的 `Row(fillMaxSize())`，里面 `Box(weight(1f))` 做文字走廊、尾部两个固定尺寸按钮。容器一变宽：

- `weight(1f)` 每帧重新分配 → 标题的可用宽度每帧变 → `widthIn(max = corridorDp)` 每帧变 → **文字重新裁剪/省略**，视觉上像在横向抖；
- 尾部按钮组被推到容器右边缘 → 每帧右移（这个和 Melox 一致，属于正常）；
- `AnimatedContent` 的 `slideInVertically` 在宽度变化时会重新测量，可能出现一帧错位。

这就是我们这边"控件在 X 轴运动"最主要的来源：**不是位置算错了，是它在过程中被重新排版了。**

### 2.6 时间轴对照表

| progress | 迷你条内容 | 全屏背景                | 全屏内容（标题/歌词/进度/按钮） |
| -------- | ----- | ------------------- | ----------------- |
| 0        | 1.00  | 0                   | 未绘制               |
| 0.05     | 0.58  | 0.016               | 未绘制               |
| 0.10     | 0.30  | 0.125               | 0（刚开始画）           |
| 0.15     | 0.11  | 0.42                | 0.001             |
| 0.20     | 0.04  | **1.00**（玻璃退场，实体接管） | 0.008             |
| 0.30     | 0（拆掉） | 1                   | 0.064             |
| 0.50     | —     | 1                   | 0.512             |
| 0.60     | —     | 1                   | 1.00              |
| 1        | —     | 1                   | 1                 |

注意三点：

1. **背景比内容早得多**。p=0.2 时背景已经完全实体化，内容还几乎全透明。这是刻意的：先用背景把"这是播放页"立住，控件再慢慢浮现。
2. **内容 alpha 用的是 `easeInCubic`**（先慢后快），所以控件在 p=0.3 之前几乎看不见，观感上是"p 过了三分之一才突然开始出现"，而且出现时已经是 0.4 以上的透明度——不会出现"半透明的控件在乱动"。
3. **0.1~0.2 之间有一段"两边都不太看得见"的窗口**（迷你条已淡到 0.2 以下、内容才 0.004）。这一小段靠"玻璃 + 正在实体化的背景"撑住画面，正是"材质交接"的视觉落点。这也解释了为什么 Melox 的过渡看起来特别干净：**它没有让两个状态的控件同时半透明地重叠**，而是刻意留了一小段"只有背景"的空窗。

---

## 3. ② 背景如何始终铺满、以及形状与背景如何无缝

### 3.1 背景是一张独立的全屏栅格，不参与形变

`FullPlayerScreen.kt:495`：

```kotlin
Box(Modifier.fillMaxSize().recordPlayerLayer(layer = backgroundLayer, drawInPlace = ..., backdrop = lyricActionsBackground)) {
    when (playbackBackgroundStyle) {
        BLURRED_ARTWORK -> BlurredArtworkBackground(..., modifier = Modifier.fillMaxSize())
        DYNAMIC_FLOW    -> DynamicFlowBackground(..., modifier = Modifier.fillMaxSize())
    }
}
```

它被录成一张**整窗大小**的栅格。注意：**模糊、流光、backdrop 采样都发生在录制时**，那时候节点在窗口原点 (0,0)、1:1 缩放，所有坐标类效果都是"正确姿势"。之后它只是一张位图。

### 3.2 形变只发生在 clip 上

容器（`PlayerSheetRenderer.kt:365`）是一层层 Modifier：

```
.offset{ bounds.left, bounds.top }
.size(bounds.width, bounds.height)
.glassShadow(...) / .miuixFloatingBarShadow(...)
.clip(glassShape) / .squircleClip(...)     ← 形状只在这里
.canvas { drawLayer(mini) ; drawLayer(bg) ; drawLayer(content) }
```

所以"形状"和"背景"是**彻底解耦**的两件事：

- 形状 = 一个 path，每帧由 `progress` 插值出的四个圆角决定；
- 背景 = 一张矩形位图，被这个 path 裁剪。

不存在"背景要跟着形状变形"的问题——背景永远是矩形，形状只负责裁掉四角。

### 3.3 为什么"右侧缺失"在数学上不可能发生

设屏宽 `W`，容器宽 `Wc`，背景栅格宽 `Wb = W`。

```
scale = Wc / Wb
绘制矩形 = [0, Wb*scale] = [0, Wc]      ← 恰好等于容器宽度
```

因为 scale 的分母就是栅格自己的宽度，乘回去必然等于容器宽度。**只要背景栅格是"整窗录制"的，就永远不可能出现右侧/底部缺口**，与 p 取什么值无关。

（高度方向：`Wb` 换成高，`Hc` 通常小于 `Hb*scale`，所以是"溢出后被裁掉"，同样不会缺。）

### 3.4 玻璃 → 实体的材质交接（p = 0.2）

这是"无缝"的另一半：

| p    | 玻璃材质                                           | 背景层         |
| ---- | ---------------------------------------------- | ----------- |
| 0    | 实时玻璃（采样 app backdrop、实时模糊）                     | alpha 0     |
| 0.1  | 实时玻璃，alpha 随 `miniChromeAlpha` 衰减              | alpha 0.125 |
| 0.2  | **消失**（`playerSheetGlassVisible(p) = p < 0.2`） | **alpha 1** |
| >0.2 | 无                                              | 1，不透明实体     |

两个时钟在 0.2 处**刚好交接**：背景在这一帧变成完全不透明，玻璃在这一帧消失。所以观感是"玻璃里的模糊影像逐渐变成了播放页自己的背景"，而不是"玻璃淡出、背景淡入"这种两层叠加的脏过渡。

配一条描边：`drawGlassStroke(glassShape, ..., alpha = 1 - p)`，让玻璃的边也跟着一起退。

### 3.5 递归闪退：为什么会发生，Melox 怎么躲

玻璃/模糊的本质是"采样一张已经画好的图层"。如果这张图层里包含了正在采样的自己，就是递归——GPU 会把纹理读成它自己上一帧的内容，表现为"越糊越白"或直接栈溢出/驱动崩溃。

Melox 的三道防线：

1. **播放层不在被采样的 backdrop 里**。app 内容的 backdrop 只录导航区；播放层是 overlay，绘制在 backdrop 录制范围之外。
2. **`recordPlayerLayer` 的 `drawInPlace` 分支**（`PlayerSheetRenderer.kt:118`）：过渡期如果"就地绘制"，就直接 `drawContent()` 而**不再录一遍**，避免同一帧里对同一棵子树做两次录制（第二次录制会读到正在绘制的纹理）。
3. **`recordInPlace` 参数**：由外部逐帧决定"这一帧要不要录"，只在真正需要快照的帧录。

我们的现状：已经把 `HyperPlayerLayer` 移出了 `navDisplayBackdrop` 的录制范围（这条是对的，和 bottomsheet 那个 bug 同源）。但 `PlayerBackground` 内部还有第二个 backdrop（`CoverBlurLayer` 的 `layerBackdrop` + `drawBackdrop`），它是"页内自采样"，属于**另一类**风险——见 4.2。

---

## 4. 我们项目的现状与问题定位

### 4.1 结构差异对照

| 维度       | Melox（glass）                                   | 我们（test）                                                         |
| -------- | ---------------------------------------------- | ---------------------------------------------------------------- |
| 容器       | 一个 `Box`，offset+size+clip                      | 相同                                                               |
| 内容       | 两张**整窗栅格**，`drawLayer` + translate + scale     | **一棵活着的 Compose 子树**，`requiredSize(整窗)` + `graphicsLayer(scale)` |
| 背景       | 独立栅格，和内容分开                                     | 背景**在内容里**，跟着内容一起缩放                                              |
| 迷你条      | 栅格 + 三段式（左粘左/右粘右/中间空）                          | 真实 `Row(fillMaxSize)`，**每帧重新布局**                                 |
| 玻璃       | 只在 p<0.2 实时采样                                  | 相同                                                               |
| 页内模糊     | 录制时算好                                          | **每帧实时 `drawBackdrop`**                                          |
| alpha 时钟 | 背景 0~~0.2、内容 0.1~~0.6                          | 背景随内容，内容 0~0.2 单时钟                                               |
| 圆角       | 四角独立插值 + p=1 归零                                | 已对齐（`7b73557`）                                                   |
| 导航栏      | `translationY = container.bottom - bar.bottom` | 已对齐（`7b73557`）                                                   |


### 4.2 "右侧缺失"的根因分析

先量一下现场（截图 1220×2656，密度约 2.75）：

- 容器左边缘 ≈ 73px（= 24dp，和 `0.88` 宽度的迷你条一致）
- 容器右边缘 ≈ 1147px
- **内容实际覆盖到 ≈ 1085px**，右侧 62px（≈ 22dp，占容器宽 6%）是一条"干净的白"
- 白色区域的边界是**竖直硬边**（约 20px 过渡），而模糊背景在别处是几十 dp 的软过渡
- **缺口内的像素是中性纯白 `(252,252,252)`**（y=220~~240，x=110~~118 实测），而左侧是带一点青的灰 `(195,200,200)`

这一条 RGB 证据几乎可以直接定案：`FloatingBarSurface.kt:21` 的

```kotlin
internal fun hyperSurfaceColor(): Color =
    if (isLightTheme) Color(0xFFFFFFFF).copy(0.88f) else Color(0xFF121212).copy(0.84f)
```

就是**玻璃的 fallback 底色**，浅色主题下是 88% 白。`floatingBarGlass(fallback = clip(shape).background(hyperSurfaceColor()))`——fallback 只是一块纯色，它没有"被模糊过的背景"，所以：

> **缺口 = 玻璃真正采样出来的那层模糊内容没有铺满整个节点，剩下的部分露出了纯白的 fallback 底色。**

也就是说：**问题不在页内背景（`PlayerBackground`），而在"玻璃面板本身的覆盖范围"。** 页内背景如果缺，缺口里应该出现"封面模糊图的边缘"或者渐变，而不是纯白。

`62px / 1012px ≈ 6%`，和 `1 - 0.94`（该 p 下的 scale）、也和"p≈0.06 时的容器宽度 1083px"是同一量级——两种解释都能对上，所以下面四条要按实验区分。

#### 候选 D：`floatingBarShadow()` 的离屏层没有跟着节点变大（先查这条，最便宜）

`FloatingBarSurface.kt:46` 的 `floatingBarShadow()` = `dropShadow(shape = RoundedCornerShape(percent = 50), ...)`。`dropShadow` 必须先把内容渲染到一张**离屏层**（才知道哪里不透明、好做阴影）。如果这张离屏层是按"第一次绘制时的节点尺寸"分配、之后只做平移不扩容，那么：

- 超出那张离屏的内容**不会被绘制**；
- 缺口宽度 = 离屏尺寸与当前容器尺寸之差；
- 缺口是**竖直硬边**（离屏边界）；
- 因为 `floatingBarShadow()` 只在 `glassVisible`（p < 0.2）时挂上，缺口只在动画早期出现。

实测缺口右边缘 1085px ≈ "p≈0.06 时的容器右边缘"（`1074 + 146×0.06 ≈ 1083`），和"离屏层在第二三帧就定死了尺寸"吻合。

> 验证：把 `floatingBarShadow()` 从 `HyperPlayerLayer` 临时去掉再展开一次；白条消失 → 就是它。修法最省事：过渡期不挂阴影（p<0.2 时阴影本来也被面板挡住），或者换成 Compose 原生 `Modifier.shadow(elevation, shape, clip = false)`（尺寸驱动、不会错）。

#### 候选 A：玻璃的 backdrop 采样在"有位移/缩放的节点"上失配

`glassPanel` 内部走 `Backdrop.drawBackdrop(...)`（miuix-blur 0.9.5-rc02，反编译 `LayerBackdrop.drawBackdrop`）：

1. `localPositionOf(layerCoordinates, ...)`（只取平移分量）；
2. `positionInWindow(layerCoords) - positionInWindow(drawCoords)` 得到 `Offset`；
3. `translate(offset)` + `scale(...)` 后 `drawLayer(graphicsLayer)`，小数残差记进 `offsetResidualX/Y`。

它是**按"窗口坐标差"贴图**的。只要被采样的层和绘制节点之间存在"非纯平移"的关系（我们的容器每帧变宽、外层还有 `graphicsLayer` 缩放），这个差就不等于真实相对位置，贴出来的图会偏——**偏出去的那条正好露 fallback 白**。

> 验证：关掉"高级材质"（`enabled=false` 时 `floatingBarGlass` 传 `backdrop = null`，玻璃退化成纯 fallback 纯色）。若缺口"变成整块纯白"→ 说明 fallback 一直在兜底、缺口来自采样覆盖不足；若缺口消失 → 是采样路径本身。

#### 候选 B：`DynamicFlowBackground` 的"旧帧 + 近白 fallback"

`DynamicFlowBackground` 只在 `renderedSize == viewportSize` 时发布新帧，否则画上一帧（`drawTo` 用 `max()` 等比 + CLAMP，理论上不会缺）。但 `state.displayedFrame == null` 时（刚开始 1~2 帧、切歌瞬间）`drawTo` 什么都不画，露出 `Box.background(fallbackColor)`；浅色主题下 `FlowLightFallbackColor = 0xFFF2F2F2` 也是近白。

它解释不了"只有右侧一条"，但能解释"某几帧整块发白"，要一起修。

#### 候选 C：容器矩形与内容矩形不同源

`containerRect()` 用 `sheet.barBounds`（`boundsInRoot`）当起点，`transform.scale` 用 `windowWidthPx`。这两个值分别在两处写：

- `barBounds`：`HyperMiniPlayer.onGloballyPositioned`，且只在 `!isDragging && progress <= 0.0005f` 时刷新；
- `windowWidthPx/windowHeightPx`：`HyperPlayerLayer` 的 `SideEffect`。

如果 `barBounds` 是在"迷你条带 `offset(y = miniPlayerShift)` / `AnimatedVisibility` 入场未结束"时采到的，或者带着 `railInset` 的 padding，容器起点和内容原点就不是同一个坐标系，误差会全部体现在右侧/底部。

> 验证：p=0 时打日志比对 `barBounds` 与迷你条真实 `boundsInRoot`。

> **判定实验（按顺序，每个 1 分钟）**
>
> 1. 去掉 `floatingBarShadow()` → 缺口消失 = 候选 D。
> 2. 关掉"高级材质" → 观察缺口是"变大成整块纯白"还是"消失"（见候选 A 的判读方式）。
> 3. 背景样式切"流光" → 若缺口消失 = `CoverBlurLayer` 专属（候选 A/页内 backdrop）。
> 4. p=0 比对 `barBounds` 与迷你条 `boundsInRoot` → 不等 = 候选 C。

### 4.3 无论哪条，结构上都该这么改

四个候选的共同点是：**"依赖窗口坐标/依赖自身尺寸的绘制"被放进了"每帧都在变形、且外面还套着缩放"的容器里**。Melox 的答案是把它们移出这个环境（先录后贴）。我们有两个层级的改法，见第 5 节。

---

## 5. 修复方案

### 5.1 最小改动（治标，1~2 天，按优先级）

**(1) 摘掉过渡期的阴影离屏（对应候选 D）**

```kotlin
Box(
    modifier = Modifier
        .fillMaxSize()
        .then(if (glassVisible && sheet.progress < 0.01f) Modifier.floatingBarShadow() else Modifier)
        ...
)
```

阴影只在"还是胶囊"的时候有意义。一旦开始变形，面板下缘本来就要压过导航栏，阴影没人看得见，却是整条链路里最容易出问题的一层离屏（`dropShadow` 必须先把内容渲染进一张离屏层）。要么像上面这样门控，要么直接换 `Modifier.shadow(elevation, shape, clip = false)`——尺寸驱动，不会残留旧尺寸。

**(2) 页内模糊改成"对位图本身做 RenderEffect"（对应候选 A 的页内部分）**

`CoverBlurLayer` 模糊的对象就是封面位图自己，完全不需要 backdrop：

```kotlin
Image(
    bitmap = coverBitmap,
    contentScale = ContentScale.Crop,
    modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
            scaleX = 1.2f; scaleY = 1.2f
            if (advancedMaterial) {
                renderEffect = BlurEffect(48f, 48f, TileMode.Clamp)   // API 31+，minSdk 33 可用
            }
        },
)
// 删掉 layerBackdrop(...) 与 drawBackdrop(blur) 两个 Box，其余渐变保持不变
```

这样这条路径不再依赖任何"窗口坐标"，缩放/位移都不影响；同时把"页内自采样"的递归风险也去掉了。

**(3) 守住"内容只按整窗测量"这条线（治"控件横移"的根）**

现在内容的外层是 `Box(Modifier.fillMaxSize())`，被 `Layout` 用 `Constraints.fixed(rect.width, rect.height)` 测量——**这一层是容器尺寸**；里面真正的页面是 `requiredSize(windowWidth, windowHeight)`，`requiredSize` 会无视父约束，所以页面本身是整窗，没问题。

**危险的是"容器尺寸"这一层里的东西**：`MiniPlayerBarContent` 就是 `fillMaxWidth()` + `Row(weight(1f))`，它会拿容器宽度，每帧重排。两个选择：

```kotlin
// A. 迷你条内容脱离容器约束（推荐，见 (4)）
Box(Modifier.align(Alignment.TopStart).width(barWidthDp).height(barHeight)) { MiniPlayerBarContent(...) }

// B. 或者把容器的测量也改成整窗（玻璃/裁剪要另外处理，不推荐现在动）
```

**规则**：过渡期允许依赖容器尺寸的只有"裁剪形状"和"玻璃面板本身"；任何**文字/图标**的布局都不能依赖容器尺寸。这条守住，就不会再有横向重排。

**(4) 迷你条内容定宽 + 两端粘边**

见 6.1。核心是让 `MiniPlayerBarContent` 的布局宽度恒等于迷你条宽度，而不是 `fillMaxSize()`。

**(5) 背景 alpha 时钟拆成两段**

现在背景和内容共用一个 `alpha = easeInCubic(p/0.2)`。按 Melox 拆开：

```kotlin
val contentAlpha = easeInCubic(((p - 0.1f) / 0.5f).coerceIn(0f, 1f))   // 0.1 ~ 0.6
val bgAlpha      = easeInCubic((p / 0.2f).coerceIn(0f, 1f))             // 0 ~ 0.2
```

观感上是"先立住背景，再浮现控件"，而且背景更早不透明 → 早期那几帧即使还有残余误差也看不见。

### 5.2 结构性改造（治本，和 Melox 对齐）

把"活的内容"换成"栅格"：

```kotlin
// 1) 全屏页照常组合，但录进 layer（只在需要的帧录）
val contentLayer = rememberGraphicsLayer()
Box(
    Modifier.requiredSize(windowWidthDp, windowHeightDp)
        .drawWithContent { contentLayer.record { drawContent() }; drawContent() }
) { HyperPlayerPageContent(...) }

// 2) 容器里只贴图
Canvas(Modifier.fillMaxSize()) {
    val scale = rect.width / windowWidthPx
    translate(rect.left, rect.top)
    scale(scale, scale, pivot = Offset.Zero)
    drawLayer(contentLayer)
}
```

要点：

- `record` 只在 p 变化超过阈值或内容真的变了时做（否则每帧录全屏 = 每帧一次全屏离屏渲染，中端机会掉帧）；
- 录制时必须 `drawInPlace`（直接把内容画到当前画布），否则会"看不见内容但录制在跑"；
- 录制的坐标系就是整窗，所以页内任何 backdrop/模糊都回到"正确姿势"。

代价：内存 +2 张全屏位图（约 `2 × W×H×4B`，1080p 约 16MB），过渡期首帧有一次性录制开销。收益：这一类问题**全部消失**。

### 5.3 具体 patch 草图（最小改动版）

```kotlin
// PlayerBackground.kt
@Composable
private fun CoverBlurLayer(...) {
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = coverBitmap, ...) { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.2f; scaleY = 1.2f
                            if (advancedMaterial) {
                                renderEffect = BlurEffect(48f, 48f, TileMode.Clamp)
                            }
                        },
                )
            } else { /* 原来的渐变兜底 */ }
        }
        // 删掉 layerBackdrop + drawBackdrop 两个 Box
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(...)))
    }
}
```

```kotlin
// DynamicFlowBackground.kt：给"还没有帧"的时候一个安全的底色
Box(modifier.fillMaxSize().background(if (dark) FlowFallbackColor else FlowLightFallbackColor))
```

（已经是这样了，但要确认 `fallbackColor` 用的是**当前主题**的值，而不是写死的深色。截图是浅色主题，如果这里拿到的是深色 fallback，就不会出现白条；反过来说，白条更像是玻璃 fallback。）

```kotlin
// HyperPlayerLayer.kt：去掉过渡期的阴影离屏（候选 D）
.then(if (glassVisible && sheet.progress < 0.01f) Modifier.floatingBarShadow() else Modifier)

// HyperPlayerLayer.kt：把内容 alpha 拆成两段，和 Melox 对齐
val contentAlpha = easeInCubic(((p - 0.1f) / 0.5f).coerceIn(0f, 1f))
val bgAlpha      = easeInCubic((p / 0.2f).coerceIn(0f, 1f))   // 背景单独一层时才需要
```

---

## 6. ① 的修法：让控件"不重新排版"

对照 2.5，我们只需要三件事，**不需要动封面/歌词/圆角那些已经调好的逻辑**：

### 6.1 迷你条内容改成"定宽绘制 + 两端粘边"

```kotlin
// HyperMiniPlayer.kt / HyperPlayerLayer.kt 过渡期分支
Box(Modifier.align(Alignment.TopStart).height(barHeight)) {
    // 左段：固定用"迷你条宽度"布局，不跟随容器
    Box(Modifier.width(barWidthDp).height(barHeight)) {
        MiniPlayerBarContent(...)          // 内部 Row 不再 fillMaxSize，而是定宽
    }
    // 右段：控制组单独平移贴右边
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset { IntOffset((containerWidth - barWidth).roundToInt() - rightGroupInset, 0) }
    ) { ControlGroup(...) }
}
```

要点：**`MiniPlayerBarContent` 的布局宽度必须是常量（迷你条宽度），不能是 `fillMaxSize`**。这样它的内部 `weight` / `widthIn` 在整个过渡期一次都不会重算，文字不重排，控件不横移。

### 6.2 过渡期禁止改布局参数

过渡期允许改的只有：`alpha`、`graphicsLayer` 的 `scale/translation`、`clip` 的形状。  
**不允许**改：`padding`、`size`、`weight`、`fillMaxWidth(fraction)`、`AnimatedVisibility` 的显隐（会引起 measure）、`Crossfade`/`AnimatedContent` 的 target（会引起重排）。

我们现在的 `HyperPlayerPageContent` 里 `compact`/`isTablet`/`scale` 都是组合期算的，只要 `maxWidth/maxHeight` 不变就不会重算——页面本身是 `requiredSize(整窗)`，安全。**不安全的是与它同级的 `MiniPlayerBarContent`**（`fillMaxWidth` + `weight`），它拿的是容器宽度，每帧重排。见 5.1(3)/(4)。

### 6.3 别碰封面那条线

封面的飞行是独立的（`FlyingArtwork` + `pageArtworkBounds` + `pageArtworkCorner`）。改控件运动时：

- 不要改 `PlayerCoverLayer.report()` 的调用时机（`onGloballyPositioned` + `SideEffect` 两条路都要保留）；
- 不要把封面也塞进"内容栅格"，否则 `pageArtworkBounds` 的采样会失效；
- 如果做 5.2 的栅格化，**封面必须排除在栅格之外**（Melox 就是单独一层 `PlayerSheetArtworkOverlay`）。

---

## 7. 完整搬运 Melox 播放界面：要做什么、牺牲什么、值不值


### 7.1 工作量清单

| 模块          | Melox 文件                                                   | 迁到我们这里要做什么                                                                                                     |
| ----------- | ---------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------- |
| 过渡状态机       | `PlayerSheetTransition.kt`（~700 行）                         | 基本可照抄，但要把我们的 `PlayerSheetState` 替换掉，或反向把它的 `sharedLayersReady / overlay*Bounds / recordingGeneration` 剥出来      |
| 几何          | `PlayerSheetGeometry.kt`（440 行）                            | 纯函数，可直接抄（`squircleClip` 我们有）                                                                                   |
| 渲染器         | `PlayerSheetRenderer.kt`（~750 行）                           | 需要 `GraphicsLayer.record / drawLayer`（Compose 1.7+，我们有）                                                        |
| 布局          | `FullPlayerScreen.kt`（~900 行）                              | **重写**：竖屏/横屏/平板/小窗四套全要按 Melox 的 `playerLayout()` 体系重做                                                          |
| 歌词          | `LyricsView.kt`（2000+ 行）+ `CompactLyrics.kt`               | **重写**：我们用的是 `HyperLyricsView`，行为差异很大（滚动、翻译、居中策略）                                                              |
| 详情/控制       | `PlayerDetails.kt`、`PlaybackControls*`                     | 重写，接我们的 `PlaybackController`                                                                                   |
| 背景          | `BlurredArtworkBackground` / `DynamicFlowBackground`       | 我们已有等价物（就是从这里抄的）                                                                                               |
| 圆角/squircle | miuix 的 `squircleClip` + 自带 fork 的 `GlassShape(smoothing)` | squircle 我们有（`miuix-squircle` 已在依赖里，`CoverShape.kt` 在用）；**但 `GlassShape` 没有 smoothing 参数**，玻璃描边的连续圆角拿不到，只能是圆弧角 |

粗估：**4 套布局 × (布局 + 控件 + 歌词) ≈ 3000~~4000 行重写，2~~3 周**，并且要重新适配我们特有的：电台模式、WebDAV/云端歌曲、小窗、平板左右分栏、沉浸模式、歌词按钮行。

### 7.2 牺牲

1. **现有四套布局全部作废**。平板左右分栏、小窗封面锁定、竖屏歌词下边界延展这些刚调好的东西，都要在新体系里重做一遍。
2. **玻璃的连续圆角拿不到**。Melox 的观感有一半来自 squircle + 自带 fork 的玻璃（`GlassShape(smoothing = 0)` 可调）。我们的 `miuix 0.9.5-rc02` 只有 `GlassShape(CornerSize × 4)`，squircle 有（`squircleClip`）但玻璃描边的连续圆角没有。搬过来也只能是"圆弧角版 Melox"。
3. **调试成本翻倍**。栅格方案下，"为什么这一帧不对"要同时看录制和贴图两条链；我们现在只有一个坐标系。
4. **内存 +2 张全屏位图**（约 16MB @1080p），低端机可能触发 GC 抖动。
5. **和 Miuix 组件的交互**（下拉刷新、Sheet、glass 导航栏）要重新验证一遍层级关系。

### 7.3 结论：**不必要     &#x20;**

- 问题 ②（右侧缺失）的根因是"实体表面在形变容器里没铺满"，**不是布局**。5.1 的 (1)(2)(5) 三步就能收敛，工作量 1 天以内。
- 问题 ①（控件横向动）的根因是"迷你条内容随容器重新排版"，6.1 的"定宽绘制 + 两端粘边"就能解决，工作量半天。
- 只有在"想要 Melox 那种逐帧一致的观感"（比如 p=0.5 时内容的位置和它一模一样）时，才需要 5.2 的栅格化——那是 **200~300 行**的改动，仍然远小于整套搬运。

**建议顺序**：先做 5.1(1)（摘掉过渡期阴影，最便宜，先排掉候选 D）→ 再看白条是否还在 → 还在就做 5.1(2)（去页内 backdrop）→ 然后 6.1（定宽迷你条）→ 最后才考虑 5.2 的栅格化。

---

## 8. 附录

### 8.1 关键常量

| 常量                                      | 值                                      | 位置            |
| --------------------------------------- | -------------------------------------- | ------------- |
| `PLAYER_LAYER_HANDOFF_END_PROGRESS`     | 0.2                                    | 玻璃消失 / 背景实体化  |
| `PLAYER_MINI_CONTENT_FADE_END_PROGRESS` | 0.3                                    | 迷你条内容拆掉       |
| `PLAYER_CONTENT_APPEAR_START_PROGRESS`  | 0.1                                    | 内容开始出现        |
| `PLAYER_CONTENT_APPEAR_END_PROGRESS`    | 0.6                                    | 内容完全出现        |
| `PLAYER_ARTWORK_VERTICAL_LINEAR_WEIGHT` | 0.4                                    | 封面纵向缓动里掺的线性比例 |
| `PLAYER_FULL_ARTWORK_CORNER_RADIUS`     | 12.dp                                  | 全屏封面圆角        |
| 圆角插值                                    | `fraction < 1 ? lerp(src, dst, p) : 0` | p=1 强制归零      |
| 弹簧                                      | `dampingRatio = 1, stiffness = 360`    | 展开/收起同一个 spec |

### 8.2 录屏逐帧观察（89 帧 @6fps）

- 轨道封面缺失的曲目（`cet6_2020_12_1`），所以背景是中性灰蓝渐变，正好能看清"形状"和"背景"是两层；
- 帧 1~2：容器还很小，内部只有标题和封面的上半部分，**控件位置在整段动画里没有左右移动过**；
- 帧 3~5：容器下边缘往下走，封面完整出现，进度条/按钮还没出现；
- 帧 6 起：进度条、播放键依次"从下边缘长出来"；
- 全程：**面板是"从底部往上撑开"的，左右边缘几乎不动**（玻璃条左右各 16dp gutter，到全屏只差 4%）；
- 背景：从头到尾填满容器，没有任何一侧露底。

### 8.3 落地验证清单

1. 暂停态展开/收起，封面在交接帧前后尺寸位置一致（7b73557 已修，回归确认）。
2. 播放态展开，慢放录屏看 p=0.3 / 0.5 / 0.7 三帧，**容器四边内是否有任何一条边露白**。
3. 关闭"高级材质"重复步骤 2（排查玻璃路径）。
4. 切换背景样式为"流光"重复步骤 2（排查 backdrop 路径）。
5. 从迷你条中部的标题字样上盯着看完整段展开，标题**不应该**重新折行/改变省略位置。
6. 拖动到 p=0.5 松手回弹，观察容器右边缘与背景右边缘是否始终重合（重合 = 没有坐标失配）。
