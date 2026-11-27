package moe.megurine.music.music

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi

/**
 * 高精度输出用的音频处理器链：只保留同时支持整数与 32-bit 浮点 PCM 的 Sonic，
 * 去掉 Media3 默认链里只支持整数的 SilenceSkippingAudioProcessor——后者会破坏浮点输出。
 * 变速/变调统一交给 Sonic；1x 且不变调时 Sonic 处于 inactive，会被 sink 旁路，零开销。
 */
@UnstableApi
internal class PcmPlaybackProcessorChain : AudioProcessorChain {
    private val sonic = SonicAudioProcessor()
    private val processors = arrayOf<AudioProcessor>(sonic)

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(parameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(parameters.speed)
        sonic.setPitch(parameters.pitch)
        return parameters
    }

    // 浮点路径下不提供静音跳过（Media3 默认处理器不支持浮点）。
    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = 0L
}
