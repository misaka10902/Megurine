# Melox 的 BottomSheet 沉浸逻辑调研（对比 miuix 实现）

调研对象：

- Melox：`Melox-main/app/src/main/java/com/melox/player/ui/component/OverlayBottomSheet.kt` 及各处调用
- 依赖库 miuix 0.9.5-rc02 上游源码：`miuix-ui/.../layout/BottomSheetContentLayout.kt`、`miuix-glass/.../glass/GlassBottomSheet.kt`、`GlassBottomSheetSurface.kt`
- 本项目：`ui/components/TrackMoreSheet.kt` 的 `HyperSheet`、`ui/components/PlaybackQueueSheet.kt`

---

## 0. 一句话结论

**miuix 的 BottomSheet 自己完全不管导航栏（小白条）。** 它只做三件事：把面板一直画到屏幕底边（沉浸）、给一个"顶部标题栏高度"的 `PaddingValues`、以及键盘（IME）时的 `imePadding()`。

"有小白条时底部抬高、需要滑动时沉浸、滑动边界仍有抬高"这套观感，全部是**调用方在可滚动内容里自己加 `WindowInsets.navigationBars` 底部内边距**换来的：

```kotlin
val navigationBarBottomPadding = WindowInsets.navigationBars
    .asPaddingValues()
    .calculateBottomPadding()

OverlayBottomSheet(...) { headerPadding ->
    Column(
        Modifier
            .verticalScroll(rememberScrollState(), overscrollEffect = null)
            .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })   // 短内容不越界
            .padding(headerPadding)                                        // 让出悬浮标题栏
            .padding(bottom = navigationBarBottomPadding + 16.dp),          // 让出小白条
    ) { ... }
}
```

面板本身仍然是"贴着屏幕最底一条边"的，所以滚动时内容会从小白条下面穿过去（沉浸），而最后一行的内边距保证滚动到底时它仍然在小白条之上（边界抬高）。

---

## 1. miuix 侧的事实（源码级）

### 1.1 `BottomSheetContentLayout` 里根本没有 `navigationBars`

`miuix-ui/src/commonMain/kotlin/top/yukonga/miuix/kmp/layout/BottomSheetContentLayout.kt` 的 import 只有：

```kotlin
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBars
```

`navigationBars` / `safeDrawing` / `windowInsetsPadding` / `consumeWindowInsets` 一个都没有出现。也就是说：**库不会替你把面板从屏幕底部抬起来。**

### 1.2 `defaultWindowInsetsPadding` 实际只管键盘

```kotlin
.then(if (defaultWindowInsetsPadding) Modifier.imePadding() else Modifier)
```

`GlassBottomSheet` 的 KDoc 也写明：

> `defaultWindowInsetsPadding` Whether to apply the host's default window insets, **including IME padding**.

本项目的 `HyperSheet` 把默认值改成了 `followIme = false`，即键盘也不避让（音乐应用没有输入场景，这个选择是对的）。

### 1.3 面板高度上限 = 窗口高 − 顶部 inset

```kotlin
val contentMaxH = (windowHeight - topInset).roundToPx().coerceAtLeast(0)
val maxSheetHeight = minOf(constraints.maxHeight, contentMaxH)
```

`topInset` 取 `statusBars / captionBar / displayCutout` 的最大值。**只有顶部被限制**，底部没有任何 inset 参与——所以面板天然可以一直铺到屏幕最下沿。

### 1.4 越界滚动只"拉伸背景"，不进内容

```kotlin
val extraBottom = (-(slideOffsetPx() + dragOffsetY.value)).fastRoundToInt().coerceAtLeast(0)
val totalHeight = (bodyHeight + extraBottom).coerceAtMost(constraints.maxHeight)
```

上滑越界时增加的高度加在 `totalHeight`（背景/表面）上，内容 `bodyPlaceable` 仍然从 0 开始摆放。这解释了"越界时玻璃面板被拉长、但文字不会跟着跑"。

### 1.5 内容 `PaddingValues` 只有顶部

- `progressiveBlur = false`（默认）：`content(PaddingValues(0.dp))`，标题栏在面板上方独立占位。
- `progressiveBlur = true`：`SubcomposeLayout` 量出标题栏高度后回写 `PaddingValues(top = headerHeight)`，用它让正文避开悬浮标题（另有 `headerBottomContent` 也计入）。

Melox 的 `OverlayBottomSheet` 的 `content` 参数就是拿这个 `headerPadding`。

### 1.6 边距参数只有两个，且都不含系统栏

```kotlin
// BottomSheetDefaults
val outsideMargin = DpSize(0.dp, 0.dp)      // 只用于 .padding(horizontal = ...)
val insideMargin  = DpSize(24.dp, 0.dp)     // 水平 + .padding(bottom = insideMargin.height)

// GlassBottomSheetDefaults
val InsideMargin = DpSize(12.dp, 0.dp)      // 玻璃版默认更窄
```

`insideMargin.height` 默认 0：库默认就让面板贴底。

### 1.7 GlassBottomSheet 的 KDoc 直接把答案写出来了

> The glass extends to the **screen edge** and fills upward overscroll. **Apply navigation-bar padding inside scrollable content when that spacing should scroll with the content.**

翻译：玻璃面板要延伸到屏幕边缘；小白条的留白应该加在**可滚动内容内部**，这样它会跟着内容一起滚。

---

## 2. Melox 是怎么落地的（三种场景）

Melox 的 `OverlayBottomSheet` 只是 `GlassBottomSheet` 的薄封装，默认：

```kotlin
insideMargin = GlassBottomSheetDefaults.InsideMargin,   // DpSize(12.dp, 0.dp)
outsideMargin = BottomSheetDefaults.outsideMargin,      // DpSize(0.dp, 0.dp)
defaultWindowInsetsPadding = true,                      // 仅 IME
enableNestedScroll = true,
```

真正决定"底部抬高多少"的，是每个 sheet 自己的内容底部内边距。

### 2.1 场景 A：列表可滚动（播放队列）

`ui/screen/playback/QueueSheet.kt`

```kotlin
val queueListBottomPadding = WindowInsets.navigationBars
    .asPaddingValues().calculateBottomPadding() + 12.dp

OverlayBottomSheet(
    show = show,
    insideMargin = DpSize(0.dp, 0.dp),          // 面板左右不留白，列表通栏
    scrollOffset = { /* 首个可见项偏移，供渐进模糊头部用 */ },
) { headerPadding ->
    val listPadding = object : PaddingValues by headerPadding {
        override fun calculateBottomPadding() = queueListBottomPadding   // 只换底部
    }
    LazyColumn(contentPadding = listPadding) { ... }
}
```

要点：
- 面板贴底 → 列表滚动时条目从小白条下面穿过（沉浸）；
- `contentPadding.bottom = nav + 12dp` → 滚到最后一条仍然在小白条上方；
- `PaddingValues by headerPadding` 只覆盖 `bottom`，顶部继续用悬浮标题高度。

### 2.2 场景 B：内容短、可能根本不能滚（歌曲操作 / 歌单选择 / 歌手列表）

`ui/component/library/TrackActionsOverlay.kt`、`ui/component/playlist/PlaylistOverlays.kt`

```kotlin
val navigationBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

OverlayBottomSheet(...) { headerPadding ->
    SheetScrollableContent(
        headerPadding = headerPadding,
        bottomPadding = navigationBarBottomPadding + 16.dp,
        headerTopReduction = 12.dp,
    ) { ... }
}

@Composable
private fun SheetScrollableContent(headerPadding: PaddingValues, bottomPadding: Dp, ...) {
    val scrollState = rememberScrollState()
    Column(
        Modifier
            .overScrollVertical(isEnabled = { scrollState.maxValue > 0 })   // 关键：没得滚就不给越界
            .verticalScroll(scrollState, overscrollEffect = null)
            .padding(adjustedPadding)
            .padding(bottom = bottomPadding),
    ) { ... }
}
```

要点：
- 即使内容很短，也套 `verticalScroll`——目的是让底部内边距"属于内容"，短内容时整块被抬高 `nav + 16dp`（视觉上就是"抬高一小部分"），长内容时自动变成可滚动并沉浸；
- `overScrollVertical(isEnabled = { scrollState.maxValue > 0 })`：短内容时禁用越界回弹，避免"面板能被上拉但内容不动"的怪异手感；
- `overscrollEffect = null` 关掉默认越界，交给 miuix 的 `overScrollVertical`；
- 空状态（歌单为空）也主动加 `height(120.dp + bottomPadding).padding(bottom = bottomPadding)`，保证空态不被小白条压住。

### 2.3 场景 C：需要键盘（Melox 里只有极少数）

`defaultWindowInsetsPadding` 保持 `true`，靠 `imePadding()` 在键盘弹出时把面板整体上推；滚动内容里**不需要**再补 IME 内边距。音乐类 sheet 一般不涉及。

### 2.4 头部与渐进模糊

- `progressiveBlur = true` 时，头部悬浮在正文之上，`headerPadding.top` = 标题栏实测高度；内容必须用这个 `PaddingValues`，否则首屏内容会被标题栏压住。
- 模糊带参数（`GlassBottomSheetDefaults`）：`ProgressiveBlurRadius = 32.dp`、`ProgressiveBlurOverhang = 24.dp`（标题行下方额外延伸）、`ProgressiveBlurRampDistance = 32.dp`（滚动多少距离淡入）。
- `scrollOffset` 由调用方注入（`firstVisibleItemIndex > 0 -> Float.MAX_VALUE`，否则取 `firstVisibleItemScrollOffset`），用来驱动"是否已滚动"的头部材质切换。

---

## 3. "三种状态"的对应关系（把问题描述对齐到实现）

| 用户描述的状态 | 实现来源 |
|---|---|
| 有小白条时底部抬高一些 | 内容 `padding(bottom = navigationBars + 12/16.dp)`；面板本身不抬 |
| 需要滑动时沉浸于小白条 | 面板/totalHeight 一直铺到屏幕最底（miuix 不消费 navigationBars） |
| 滑动边界仍有抬高 | 底部内边距属于**内容**，滚动到底时最后一行依旧在 `nav + 12/16dp` 之上 |
| 没有小白条时 | `WindowInsets.navigationBars` 的 bottom = 0，自动退化为只剩 `12/16dp` |
| 不可滑动时抬高一小部分 | 短内容依旧是 `verticalScroll` + 底部内边距，整块被顶起 `nav + 12/16dp` |
| 不可滑动时不越界 | `overScrollVertical(isEnabled = { scrollState.maxValue > 0 })` |
| 键盘 | `defaultWindowInsetsPadding = true` → `imePadding()` |

---

## 4. 与本项目的差异

| 项 | Melox | 本项目现状 | 影响 |
|---|---|---|---|
| 面板底部 | 贴屏幕底边 | 同（`insideMargin.height = 0`） | 一致 |
| 队列 sheet 内容底部内边距 | `nav + 12dp` | `QueueListVerticalPadding = 4.dp`，无 `navigationBars` | 最后一条可能压在小白条上 |
| 短内容 sheet | 统一 `verticalScroll + nav + 16dp` | `TrackMoreSheet` 用固定 Column + `HyperSheet` | 手势导航条机型底部偏紧 |
| 键盘 | `imePadding` 默认开 | `HyperSheet(followIme = false)` | 音乐应用无输入，合理 |
| 面板左右 | `insideMargin = 12dp`（glass 默认） | 同样 12dp | 一致 |

如果要对齐，最小改动是给 `PlaybackQueueSheet` 的两个 `contentPadding` 加 `WindowInsets.navigationBars` 的 bottom（`+ 12dp`），以及给 `TrackMoreSheet` 的根 Column 补 `nav + 16dp`。

---

## 5. 容易踩的坑

1. **不要在面板外层套 `navigationBarsPadding()`。** 那会让玻璃面板缩到小白条上方，丢失"内容从白条下穿过"的沉浸感，而且圆角/边缘描边会在底部露出假边。
2. **不要把 nav 内边距加到 `insideMargin`。** `insideMargin` 会同时影响头部按钮的水平位置，且它作用于面板内边距而不是滚动内容，滚到底时依然没有"末端留白"。
3. **`PaddingValues` 别整体覆盖。** 顶部必须保留 `headerPadding`（悬浮标题高度），只覆盖 `calculateBottomPadding()`，否则首屏内容钻到标题下面。
4. **短内容也要 `verticalScroll`。** 否则底部内边距不会参与"内容整体抬升"，出现"卡片贴着白条"或者"内边距吃掉卡片高度"。
5. **`overScrollVertical` 要按 `scrollState.maxValue > 0` 开。** 无条件开会得到"面板能上拉但列表纹丝不动"，观感上像卡死。
6. **`overscrollEffect = null`**：默认越界效果会和 miuix 的越界拉伸（`extraBottom`）叠在一起，出现双重回弹。
7. **`progressiveBlur = true` 时必须用 `headerPadding`**，否则首条内容被 32dp 模糊带盖住；`progressiveBlur = false` 时 `PaddingValues` 是 0dp，多减会把内容顶下去。
8. **键盘 inset 只走 `defaultWindowInsetsPadding`**，不要在内容里再叠 `imePadding()`，双重叠加会在键盘收起时留一条空白。
9. **面板最大高度是 `windowHeight - topInset`**，`fillMaxHeight()` 的列表不会盖住状态栏；但如果你自己再写死高度（如 `screenHeight * 0.75f`），在小屏 + 大字体下会超过上限被裁。
10. **导航栏高度在不同机型差异大**（手势条 0~24dp、三键 48dp），一律用 `WindowInsets.navigationBars` 实时读取，不要写常量。
