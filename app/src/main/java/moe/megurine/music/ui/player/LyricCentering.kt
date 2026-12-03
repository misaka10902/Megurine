package moe.megurine.music.ui.player

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 歌词居中所需的几何与弹簧参数，逐字移植自 Melox
 * `ui/screen/playback/LyricsView.kt`（Apache-2.0）。
 *
 * 这套公式是 Melox 滚动观感的地基，不要按「项目口味」改写：
 * 刚度只跟相邻两行的时间差走，位移量只跟「目标行中心到视口中心的距离」走，
 * 任何一处换成别的近似都会让节奏对不上。
 */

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

internal fun lyricCenterScrollDelta(
    itemOffset: Int,
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Float = itemOffset + itemSize / 2f -
    ((viewportStartOffset + viewportEndOffset) / 2f + centerOffsetPx)

internal fun lyricTargetScrollOffset(
    itemSize: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    centerOffsetPx: Float = 0f,
): Int = -(
    (viewportStartOffset + viewportEndOffset) / 2f +
        centerOffsetPx -
        itemSize / 2f
    ).roundToInt()

internal fun lyricSeekUsesAnimatedCentering(
    hasPositionedInitialFocus: Boolean,
    centerOffsetUnchanged: Boolean,
    isPreviewing: Boolean = false,
    active: Boolean = true,
): Boolean = hasPositionedInitialFocus && centerOffsetUnchanged && !isPreviewing && active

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

internal fun lyricRetainedTravelPx(
    translationStartPx: Float,
    velocityPxPerSecond: Float,
    stiffness: Float,
): Float = abs(translationStartPx) + abs(velocityPxPerSecond) / sqrt(stiffness.coerceAtLeast(1f))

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

internal fun lyricOffscreenTranslationDistance(
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    itemSize: Int,
): Float =
    (viewportEndOffset - viewportStartOffset).coerceAtLeast(0) / 2f +
        itemSize.coerceAtLeast(0) / 2f
