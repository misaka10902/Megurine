package moe.megurine.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import moe.megurine.music.music.MusicSettings

/** 一圈耗时（秒）。20 秒/圈 ≈ 3 转/分，比黑胶慢一档，圆形封面转起来不晃眼。 */
private const val CoverSpinSeconds = 20f

/**
 * 全局共享的封面旋转角度（度）。
 *
 * 播放条封面、飞行封面、播放页封面读的都是同一份角度：开合过程中三者交替出现，
 * 各转各的会在交接处跳一下。驱动只有一处（[CoverSpinDriver]），逐帧累加。
 */
internal object CoverSpinClock {
    var angle: Float by mutableFloatStateOf(0f)
}

/**
 * 旋转是否真的生效：圆形封面 + 开关打开 + 未开启沉浸封面。
 *
 * 沉浸封面自己有一套「封面铺满上半屏 + 下沿羽化」的几何，圆盘旋转会和那套结构冲突，
 * 所以只要开启沉浸封面就整体禁用旋转（设置项在圆形时置灰，见播放界面设置页）。
 */
internal fun coverSpinEnabled(settings: MusicSettings): Boolean =
    settings.coverRotate && settings.coverCircular && !settings.immersiveCover

/**
 * 旋转时钟驱动。整个播放层只挂一个。
 *
 * 只推进角度、不参与布局：读角度的三处都在绘制阶段（graphicsLayer / drawBehind），
 * 每帧只让绘制失效，不触发重组。
 *
 * @param enabled 旋转是否生效（[coverSpinEnabled]）。
 * @param playing 是否正在播放：暂停时不挂帧回调，角度停在原处，继续播放接着转。
 * @param frozen 是否冻结：开合播放界面（f 处于 0～1 之间）时暂停旋转，
 *               让「播放条 → 播放界面」的飞入过程看到一张静止的封面，f=1 落定后继续转。
 */
@Composable
internal fun CoverSpinDriver(
    enabled: Boolean,
    playing: Boolean,
    frozen: () -> Boolean,
) {
    // 关闭或暂停时不挂帧回调：否则播放器即使没有任何动画也在逐帧请求下一帧。
    // 暂停停转、继续播放从原角度接着转（角度存在 [CoverSpinClock] 里，不随副作用重建归零）。
    LaunchedEffect(enabled, playing) {
        if (!enabled || !playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = (now - last) / 1_000_000_000f
            last = now
            if (frozen()) continue
            CoverSpinClock.angle = (CoverSpinClock.angle + delta * (360f / CoverSpinSeconds)) % 360f
        }
    }
}
