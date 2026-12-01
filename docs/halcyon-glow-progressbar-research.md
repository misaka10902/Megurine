# Halcyon 播放页「流光」进度条调研与移植方案

调研范围：只针对播放界面进度条外观。
源码：`C:/Users/misaka10902/Downloads/Halcyon-main/Halcyon-main`
关键文件：

- `app/src/main/java/com/ella/music/ui/player/GlowGlowProgressBar.kt`（核心实现，406 行）
- `app/src/main/java/com/ella/music/ui/player/PlayerControlsInternal.kt:130-200`（接入与手势）

本项目对应位置：`app/src/main/java/moe/megurine/music/ui/player/PlayerTransport.kt`（进度条 + 时间 + 播放键）。

---

## 一、结论先讲

Halcyon 的「流光」不是用 Compose 渐变画出来的，而是**一个自定义 `View` + AGSL `RuntimeShader`**：

1. 一条 SDF（有符号距离场）胶囊体画轨道（20% 白）。
2. 同一条 SDF 画进度，长度从「圆头直径」插值到全宽（所以进度为 0 时是一个圆点，而不是消失）。
3. 进度头部叠一张**预制 PNG 光晕贴图**（base64 内嵌 75×38），用 `BitmapShader` 作为 `RuntimeShader` 的输入纹理 `uTex`，按进度定位、按 `startFade` 淡入左侧。
4. 全部在**预乘 alpha** 下做 `alphaBlend`，最后用 `uContentColor` 整体染色，从而在深色/浅色播放页上都能反相。

也就是说，视觉上的「流光」= **软边胶囊 + 头部光晕贴图 + 64 位级平滑的 SDF 抗锯齿**，本质是着色器渲染，而非动画。

## 二、实现逐层拆解

### 2.1 对外接口（`GlowGlowProgressBar`）

| 属性 | 默认 | 说明 |
| --- | --- | --- |
| `progressFraction` | 0f | 0..1，set 时 `invalidate()` |
| `trackHeightPx` | 6dp | 轨道粗细（实际播放页传 4.5dp） |
| `trackHorizontalPaddingPx` | 12dp | 轨道左右内缩（播放页传 0） |
| `trackColor` | 白 20% | 未播放轨道 |
| `fallbackProgressColor` | 白 60% | 非 AGSL / MIDDLE 模式的降级色 |
| `glowColor` | 白 | 整体染色（深色页面传深色实现反相） |
| `headGlowAlpha` | 1f | 头部光晕强度 |
| `hdrBoostEnabled` / `hdrGain` | false / 1f | 类 Lyricon 的 HDR 提亮（仅视觉增益） |

`onMeasure` 固定偏好 272dp × 38dp，由父容器决定实际尺寸。

### 2.2 绘制流程 `onDraw`

```
trackHeight  = min(trackHeightPx, height)
trackWidth   = width - 2 * padding
trackPosition= (padding, height/2)
→ 每帧 updateRuntimeShaderUniforms(...)
→ canvas.drawRect(0,0,w,h, shaderPaint)   // 整块用着色器铺满
```

注意：**每帧只更新 uniform，绝不重建 shader**。

### 2.3 着色器（HIGH_END）

```glsl
float rbx(vec2 p, vec2 b, vec4 r)   // 圆角矩形 SDF
float capsule(uv, pos, size)         // 等比修正 + SDF，得到胶囊
vec4 draw_track(uv)                  // 0.2 轨道
vec4 draw_track_progress(uv, p)      // 进度 + 头部贴图
vec4 main(fragCoord)                 // 叠加 + 染色
```

要点：

- `capsule()` 里 `p.x *= uResolution.x / uResolution.y;` ——**在宽高比归一化空间做 SDF**，否则宽屏上胶囊会被拉成椭圆。
- `p.y += (uResolution.y / 2 - pos.y - size.y/2) / uResolution.y` ——**AGSL 的 fragCoord 原点在左下**，而 View 坐标原点在左上，转式统一在 shader 内部完成，Java 侧仍按屏幕坐标传参。这是移植时最容易搞错的一处。
- 进度长度：`size.x = mix(minSize, trackSize.x, progress)` —— 进度 0 时是一个圆点。
- 头部光晕：
  ```glsl
  st.x = (st.x - pad.x) / trackW;      // 归一化到轨道
  float startFade = smoothstep(0, ... , st.x);  // 左侧渐隐，避免光晕露在轨道外
  st.x -= mix(halfH, trackW - halfH, progress) / trackW;   // 移到进度头部
  st.x /= headScale * (hsize.x / trackW);
  st.y /= headScale * (hsize.y / trackH);
  vec4 head = uTex.eval(clampedSt * uHeadSize) * (startFade * uHeadGlowAlpha * inBounds * fillGain);
  ```
  即：光晕贴图按轨道高度缩放（`headScale` 限幅 0.75~1.15），乘 `inBounds` 硬裁到 0..1，再用 `startFade` 在起点处软化。
- HDR：`fillGain = clamp(uHdrBoost, 1, 1.65)`，把输出往白混合 `t = 1 - 1/uHdrBoost`，最后 `rgb *= max(uHdrGain, 1)`。
- 输出整体乘 `uContentColor`，配套注释说明「预乘输出才能反相成深色」。

### 2.4 降级路径

```kotlin
if (Build.VERSION.SDK_INT < 33) → runtimeShader = null → drawFallbackProgress()
if (shaderMode == MIDDLE)        → 先画 fallback 再画 shader
```

fallback 就是两段 `drawRoundRect`（轨道 + 进度），并处理 RTL。

### 2.5 光晕贴图预处理

`createHeadBitmapShader()` 里对 base64 PNG 做了一次**边缘像素清零**（左 3 列 + 四周一圈），再用 `TileMode.DECAL`（API 31+，低版本 CLAMP）——目的是防止纹理采样在边界 clamp 时把边缘颜色拖出一条硬边。

### 2.6 接入手势

`PlayerControlsInternal.kt`：

```kotlin
Box(Modifier.height(36.dp)) {
    AndroidView(factory = { GlowGlowProgressBar(it).apply { ... } },
                update = { it.progressFraction = displayProgress; ... })
    Box(Modifier.fillMaxSize()
        .pointerInput(Unit) { awaitEachGesture { ... progressPressed ... } }
        .pointerInput(allowTapSeek) { detectTapGestures { onSeek(progressAt(...)) } }
        .pointerInput(Unit) { detectDragGestures { ... } })
}
```

**着色器 View 完全不处理触摸**，手势由上层透明 Box 承担，这样拖动时可以让进度条按 `displayProgress`（拖动预览值）重绘，松手再交给播放器。

---

## 三、移植到本项目的方案

### 3.1 先看我们自己的约束

| 约束 | 结论 |
| --- | --- |
| `minSdk = 33` | **无需 fallback**，`RuntimeShader` 全量可用（Halcyon 的 API33 判断可删） |
| 播放页 `PlayerTransport` 进度条是 Compose `Canvas` + Glass 风格 | 需要把这一处替换成封装好的 `AndroidView` |
| 播放页有模糊背景 / RenderEffect / 整窗裁切 | 见 3.4 坑 6，需要注意合成层 |
| 包体敏感（dex 已做控制） | 新增代码极小，但 base64 PNG 约 4KB，可接受 |

### 3.2 建议落地结构

1. 新建 `ui/player/GlowProgressBar.kt`（直接移植 Halcyon 的 View，删掉 HDR / MIDDLE / 反相不需要的部分，保留 `progressFraction`、`trackHeightPx`、`trackColor`、`glowColor`、`headGlowAlpha`）。
2. 新建 Compose 包装：

```kotlin
@Composable
fun GlowProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 4.5.dp,
    accent: Color = MiuixTheme.colorScheme.primary,
    onSeek: (Float) -> Unit,
)
```

内部 `AndroidView(factory = { ... }, update = { it.progressFraction = progress; it.glowColor = accent.toArgb() })`，外加一层透明手势 Box（tap / drag），手势语义与我们现有 `PlayerTransport` 保持一致（拖动时用本地 `dragProgress` 预览，`onSeek` 在松手时提交）。

3. 在 `PlayerTransport` 里用 `GlowProgress` 替换现在的轨道绘制，时间文本与播放键不动。

### 3.3 参数对齐建议

| 参数 | Halcyon 播放页实值 | 建议本项目 |
| --- | --- | --- |
| 轨道高 | 4.5dp（外部 `trackHeight` 可变） | 沿用我们页面现有高度（约 4~5dp） |
| 水平内缩 | 0 | 0（Glass 容器自己已有 padding） |
| 轨道色 | `LocalPlayerContentColor.copy(alpha = .19)` | `onSurface.copy(alpha = .19)` |
| 发光色 | `LocalPlayerContentColor` | `onSurface`（浅色页面自动反相）或 `primary` |
| 头部光晕 | `headGlowAlpha = 1f` | 先 1f，实机看是否过亮 |
| 容器高 | 36dp | 与现进度条行高一致 |

### 3.4 移植必踩的坑

1. **Y 轴翻转**：AGSL `fragCoord` 原点左下，View 坐标左上。Halcyon 在 `capsule()` 里用 `uResolution.y - pos.y` 做转换。直接按 View 坐标写 SDF，进度条会上下镜像、卡在屏幕底边。
2. **宽高比归一化**：不乘 `uResolution.x / uResolution.y`，横屏（我们横屏播放页是主场景）胶囊会被拉伸成"药丸变扁条"。这条必须原样保留。
3. **每帧重建 shader**：把 `RuntimeShader(...)` 放进 `onDraw` 会导致每帧编译 + 分配，中低端机直接掉帧甚至 ANR。必须 `init`/`configureShader()` 建一次，`onDraw` 只 `setFloatUniform`。
4. **纹理边缘 clamp 拖边**：直接用 PNG 做 `BitmapShader`，边界采样会把边缘色拉出一条亮线。必须像 Halcyon 一样清零外圈像素 + `TileMode.DECAL`（我们 minSdk 33，DECAL 可用）。
5. **Compose 重组导致 View 重建**：`AndroidView(factory = ...)` 的 factory 若捕获了会变化的参数（如 `accent`），重组会让 lambda 变化 → 但 factory 不会重跑；真正的坑是**把 progress 也塞进 factory**，导致进度不更新。所有随时间变化的量必须放 `update`。
6. **合成层冲突（本项目特有）**：播放页有 `.layerBackdrop` / `graphicsLayer { renderEffect }` / 整窗 `clipPath` 揭示。`RuntimeShader` 绘制在 AndroidView 里，若被放进 `graphicsLayer(alpha)` 或离屏合成层，可能出现：
   - AGSL 输出未预乘导致边缘发白/发黑（Halcyon 全程预乘并乘 `uContentColor`，照抄即可）；
   - 被 `clipPath` 裁切时硬件层重建，首帧闪烁；
   - 与模糊背景叠加时，光晕外侧发灰。
   建议把进度条放在**不带 alpha 变换的层**里，横向揭示/收起用父级 `clipPath` 可以，但不要额外加 `graphicsLayer { alpha < 1 }`；如必须淡入，对整个播放页统一淡，而不是单独给进度条上 alpha。
7. **触摸被 View 吞掉**：`View` 默认不消费触摸，但如果你给它 `onTouchListener` 就与 Compose 手势打架。照 Halcyon 做：View 只画，手势放透明 Box。另注意 `AndroidView` 在 `pointerInput` 之下时，`detectDragGestures` 的滑动会与播放页的上下滑（切歌词/收起播放页）冲突，需要 `awaitEachGesture` 判断是否横向位移为主再 claim，否则一拖进度条播放页就收起来了。
8. **横屏/平板尺寸**：`onMeasure` 里的 `resolveSize(272.dp, spec)` 只是偏好，正常 `fillMaxWidth` 不受影响；但若父级给的是 `wrapContent`，会莫名变成 272dp 宽。
9. **RTL**：Halcyon 有 `uIsRtl` 翻转；我们只有 LTR，可删，但**别删掉对应 uniform 又在 shader 里引用**，AGSL 未设置的 uniform 为 0，会导致整条进度条消失（排查很痛）。
10. **截图/分享/录屏**：AGSL 在 `PixelCopy` / `MediaProjection` 下正常，但在某些模拟器软件渲染路径下不生效 → 会走 fallback，测试要覆盖真机。
11. **HDR 增益别一起搬**：`hdrBoost`/`LyricHdrWindow` 与歌词高亮共享设置，搬进来会引入一套无关的亮度阈值逻辑。建议只保留 `fillGain = 1`，需要提亮就调 `glowColor` 的白度。

### 3.5 降级（可选）

虽然 minSdk 33 不需要，但如果哪天要兼容更低版本，最省事的 fallback 是 Compose 里画：`drawRoundRect` 轨道 + `Brush.horizontalGradient` 的进度 + `drawCircle` 头部 + `radialGradient` 光晕，视觉能到 80%。

---

## 四、一句话总结

把 `GlowGlowProgressBar` 原样搬成一个自定义 `View`（删 HDR / MIDDLE / 版本判断），用 `AndroidView` 包成 Compose 组件，外部保留一层透明手势 Box，参数按 4.5dp 轨道 + `onSurface` 染色起步；坑集中在 **AGSL 的 Y 轴翻转、宽高比归一化、每帧重建 shader、BitmapShader 边缘 clamp、以及本项目播放页的离屏合成层**。
