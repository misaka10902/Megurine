// SPDX-License-Identifier: Apache-2.0
// 逐行位移补偿（灵动滚动）：移植自 Melox `ui/screen/playback/LyricRowMotion.kt`。
// 列表瞬移只改滚动位置，行本身不动；这里给每一行一个反向量，再用弹簧归零，
// 换行时就是逐行错峰的滑动，而不是整块硬跳。
package moe.megurine.music.ui.player

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

internal const val LYRIC_ROW_DAMPING_RATIO = 1.1f

internal data class LyricVisualRow(val index: Int, val top: Float, val height: Int)

internal fun lyricVisibleRowOrder(
    rows: List<LyricVisualRow>,
    viewportStart: Float,
    viewportEnd: Float,
): List<Int> = rows.filter { it.top + it.height > viewportStart && it.top < viewportEnd }
    .sortedWith(compareBy<LyricVisualRow> { it.top }.thenBy { it.index })
    .map { it.index }

internal fun lyricCascadeDelays(visibleOrder: List<Int>): Map<Int, Long> {
    val stepMs = minOf(50.0, 200.0 / (visibleOrder.size - 1).coerceAtLeast(1))
    return visibleOrder.mapIndexed { rank, index -> index to (rank * stepMs).roundToLong() }.toMap()
}

internal const val LYRIC_CENTERING_BASE_STIFFNESS = 80f
internal const val LYRIC_CENTERING_REFERENCE_INTERVAL_MS = 1_000L
internal const val LYRIC_CENTERING_MAX_STIFFNESS = 1_200f

/** 弹簧刚度只跟相邻两行的时间差走（Melox 原参数）。 */
internal fun lyricCenteringSpringStiffness(nextTimestampGapMs: Long?): Float {
    val gapMs = nextTimestampGapMs?.takeIf { it > 0L }
        ?: return LYRIC_CENTERING_BASE_STIFFNESS
    val speedRatio = (
        LYRIC_CENTERING_REFERENCE_INTERVAL_MS.toFloat() / gapMs.toFloat()
    ).coerceAtLeast(1f)
    return (
        LYRIC_CENTERING_BASE_STIFFNESS * speedRatio * speedRatio
    ).coerceAtMost(LYRIC_CENTERING_MAX_STIFFNESS)
}

// 以下几何全部逐字移植 Melox `LyricsView.kt`：
// 视口中心取 `(viewportStartOffset + viewportEndOffset) / 2f`，
// 锚点取「行内主歌词那一行」相对行顶的位置（本项目行结构简单，直接取行高一半）。

/** 把某行锚点对到视口中心还差多少像素（正数 = 需要往下滚）。 */
internal fun lyricCenterScrollDelta(
    itemOffset: Int,
    anchorFromItemTopPx: Float,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Float = itemOffset + anchorFromItemTopPx -
    ((viewportStartOffset + viewportEndOffset) / 2f + centerOffsetPx)

/** 把某行锚点对到视口中心所需的 scrollOffset。 */
internal fun lyricTargetScrollOffset(
    anchorFromItemTopPx: Float,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Int = -(
    (viewportStartOffset + viewportEndOffset) / 2f +
        centerOffsetPx -
        anchorFromItemTopPx
    ).roundToInt()

/** 目标行在视口外侧时，它应该从多远处滑进来。 */
internal fun lyricOffscreenTranslationDistance(
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    itemSize: Int,
): Float = (viewportEndOffset - viewportStartOffset).coerceAtLeast(0) / 2f +
    itemSize.coerceAtLeast(0) / 2f

internal fun lyricProgrammaticTranslationStart(
    currentTranslationY: Float,
    measuredScrollDelta: Float?,
    targetRenderIndex: Int,
    previousRenderIndex: Int,
    offscreenTravelPx: Float,
): Float = currentTranslationY + when {
    measuredScrollDelta != null -> measuredScrollDelta
    targetRenderIndex > previousRenderIndex -> offscreenTravelPx
    targetRenderIndex < previousRenderIndex -> -offscreenTravelPx
    else -> 0f
}

/** 这次位移需要的总保留量：初始位移 + 弹簧剩余动能。 */
internal fun lyricRetainedTravelPx(
    translationStartPx: Float,
    velocityPxPerSecond: Float,
    stiffness: Float,
): Float = abs(translationStartPx) +
    abs(velocityPxPerSecond) / sqrt(stiffness.coerceAtLeast(1f))

/**
 * 保留区是否已经重测到位。
 *
 * 三条必须同时成立：撑高后的测量高度、上下两段留白都跟着 `reservePx` 更新完。
 * 只等高度的话，padding 可能还差一帧 —— 那一刻瞬移会落在旧窗口里，旧行已经被回收。
 */
internal fun lyricRetentionIsMeasured(
    viewportHeightPx: Int,
    reservePx: Int,
    measuredHeightPx: Int,
    beforePaddingPx: Int,
    afterPaddingPx: Int,
): Boolean {
    // dp→px 往返会差 1px，这里给 1px 容差；否则判定永远不成立、后面的瞬移一直卡住。
    val expectedPadding = viewportHeightPx / 2 + reservePx
    return abs(measuredHeightPx - (viewportHeightPx + reservePx * 2)) <= 1 &&
        abs(beforePaddingPx - expectedPadding) <= 1 &&
        abs(afterPaddingPx - expectedPadding) <= 1
}

/** 瞬移后每行的初始位移：优先用真实落位差，拿不到才退回方向性位移。 */
internal fun lyricActualPlacementTranslation(
    previousTranslationPx: Float,
    previousTargetOffsetPx: Int?,
    placedTargetOffsetPx: Int?,
    offscreenTranslationPx: Float,
): Float = if (previousTargetOffsetPx != null && placedTargetOffsetPx != null) {
    previousTranslationPx + previousTargetOffsetPx - placedTargetOffsetPx
} else {
    offscreenTranslationPx
}

/** 行对象按 index 常驻（不随 LazyColumn 回收），所有行共用一个帧时钟采样。 */
internal class LyricRowMotion {
    private class Row {
        val translation = mutableFloatStateOf(0f)
        var velocity = 0f
        var target = 0f

        fun place(value: Float, preservedVelocity: Float, animate: Boolean) {
            target = if (animate) target + value - translation.floatValue else 0f
            translation.floatValue = if (animate) value else 0f
            velocity = if (animate) preservedVelocity else 0f
        }

        fun springTo(stiffness: Float, destination: Float) = TargetBasedAnimation(
            animationSpec = spring<Float>(
                dampingRatio = LYRIC_ROW_DAMPING_RATIO,
                stiffness = stiffness,
                visibilityThreshold = 0.01f,
            ),
            typeConverter = Float.VectorConverter,
            initialValue = translation.floatValue,
            targetValue = destination,
            initialVelocityVector = AnimationVector1D(velocity),
        )
    }

    private class RunningRow(val row: Row, stiffness: Float, val waitNanos: Long) {
        private var animation = row.springTo(stiffness, row.target)
        private var switched = false
        private val stiffness = stiffness

        fun sample(elapsedNanos: Long): Boolean {
            if (!switched && elapsedNanos >= waitNanos) {
                // 慢帧也要在截止时刻取旧轨迹，否则会跳一下。
                row.translation.floatValue = animation.getValueFromNanos(waitNanos)
                row.velocity = animation.getVelocityVectorFromNanos(waitNanos).value
                row.target = 0f
                animation = row.springTo(stiffness, 0f)
                switched = true
            }
            val playTime = if (switched) elapsedNanos - waitNanos else elapsedNanos
            row.translation.floatValue = animation.getValueFromNanos(playTime)
            row.velocity = animation.getVelocityVectorFromNanos(playTime).value
            return switched && animation.isFinishedFromNanos(playTime)
        }
    }

    private val reference = Row()
    private val rows = mutableStateMapOf<Int, Row>()

    fun offset(index: Int): Float = (rows[index] ?: reference).translation.floatValue
    fun velocity(index: Int): Float = (rows[index] ?: reference).velocity

    fun retainedTravel(stiffness: Float): Float = (rows.values + reference).maxOf { row ->
        abs(row.target) + abs(row.translation.floatValue - row.target) +
            abs(row.velocity) / sqrt(stiffness.coerceAtLeast(1f))
    }

    fun place(
        previousVisualOffsets: Map<Int, Float>,
        placedOffsets: Map<Int, Int>,
        fallbackTranslation: Float,
        fallbackVelocity: Float,
        animate: Boolean,
    ) {
        for ((index, offset) in placedOffsets) {
            val oldVelocity = rows[index]?.velocity ?: fallbackVelocity
            val translation = previousVisualOffsets[index]?.minus(offset) ?: fallbackTranslation
            rows.getOrPut(index) { Row() }.place(translation, oldVelocity, animate)
        }
        rows.keys.retainAll(placedOffsets.keys)
        reference.place(fallbackTranslation, fallbackVelocity, animate)
    }

    /** 手动滚动：位移被原生滚动吃掉，直接抵消，别让弹簧再补一次。 */
    fun absorbScroll(consumedPx: Float) {
        for (row in rows.values + reference) {
            row.translation.floatValue += consumedPx
            row.velocity = 0f
            row.target = row.translation.floatValue
        }
    }

    suspend fun settle(
        stiffness: Float,
        visibleOrder: List<Int> = emptyList(),
        cascade: Boolean = false,
    ) {
        val retainedVisibleOrder = visibleOrder.filter { it in rows }
        val delays = if (cascade) lyricCascadeDelays(retainedVisibleOrder) else emptyMap()
        val lastVisibleIndex = retainedVisibleOrder.maxOrNull()
        val running = (rows.map { (index, row) ->
            val delay = delays[index] ?: if (
                cascade && lastVisibleIndex != null && index > lastVisibleIndex
            ) delays.values.maxOrNull() ?: 0L else 0L
            RunningRow(row, stiffness, delay * 1_000_000L)
        } + RunningRow(reference, stiffness, 0L))
        val context = currentCoroutineContext()
        var previousFrame = withFrameNanos { it }
        var elapsedNanos = 0L
        while (true) {
            val scale = context[MotionDurationScale]?.scaleFactor ?: 1f
            if (scale <= 0f) {
                for (row in rows.values + reference) row.place(0f, 0f, false)
                return
            }
            // 不能提前短路：每行必须在同一时间戳采样。
            var finished = true
            for (row in running) {
                if (!row.sample(elapsedNanos)) finished = false
            }
            if (finished) {
                for (row in rows.values + reference) row.place(0f, 0f, false)
                return
            }
            val frame = withFrameNanos { it }
            elapsedNanos += ((frame - previousFrame).coerceAtLeast(0L) / scale).roundToLong()
            previousFrame = frame
        }
    }
}
