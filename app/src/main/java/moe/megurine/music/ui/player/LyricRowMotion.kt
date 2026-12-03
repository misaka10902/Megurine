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
import kotlin.math.roundToLong
import kotlin.math.sqrt

import moe.megurine.music.music.LyricLine

/**
 * 歌词换行的逐行弹簧，**逐字移植自 Melox**
 * `ui/screen/playback/LyricRowMotion.kt`（Apache-2.0）。
 *
 * 核心不是给列表滚动加一条更好的曲线，而是根本不让列表动画：
 * 1. 换行时列表瞬时 `snapToItem` 到位（零动画）；
 * 2. 同一帧用 [place] 把「每一行瞬移前的视觉位置」减「瞬移后的布局位置」写进 `translationY`，
 *    所以画面一帧都不会跳；
 * 3. 之后每行跑一段 `spring(dampingRatio = 1.1)` 把这笔 `translationY` 归零。
 *
 * 这里**故意保持 Melox 的原样**：
 * - 用 `TargetBasedAnimation` 采样弹簧，而不是自己写欧拉积分——Compose 的弹簧在
 *   `visibilityThreshold` 处精确结束，不会留下自己积分时那种「越算越慢、迟迟不归零」的尾巴；
 * - 位移来自 `previousVisualOffsets[index] - placedOffsets[index]`，是**每一行自己的**差值，
 *   不是全列共用一个 delta，行高不一致也不会错位；
 * - 被打断时保留速度（`Row.place` 里的 `preservedVelocity`），所以连续换行是同一段运动被续上，
 *   不会重新起步。
 */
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
                // Sample the old trajectory at the exact deadline, even after a slow frame.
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
        // Include the old target followed during the delay, and its remaining kinetic energy.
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

    /** Positive consumed scroll moves layout upwards; compensate by the same amount. */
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
        // Distant seeks can dispose the old visible rows before the spring starts.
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
            // Do not short-circuit: every row must be sampled at the same timestamp.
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

internal const val LYRIC_ROW_DAMPING_RATIO = 1.1f

/** 与 [lyricIndexAt] 同义但不带 120ms 提前量：有逐帧时钟后提前量会让换行明显偏早。 */
internal fun lyricIndexAt(lines: List<LyricLine>, positionMs: Double): Int {
    if (lines.isEmpty()) return -1
    var index = 0
    for (i in lines.indices) {
        if (lines[i].timeMs <= positionMs) index = i else break
    }
    return index
}
