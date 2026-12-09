package moe.megurine.music.music

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal class PcmPlaybackProcessorChain(
    karaokeEnabled: (() -> Boolean)? = null,
    karaokeStrength: (() -> Float)? = null,
    equalizerGains: (() -> List<Float>)? = null,
    equalizerEnabled: (() -> Boolean)? = null,
    advancedEffectsEnabled: (() -> Boolean)? = null,
    advancedEffect: (() -> Int)? = null,
    private val useSonic: Boolean = true,
) : AudioProcessorChain {
    private val sonic = if (useSonic) SonicAudioProcessor() else null
    private val processors = listOfNotNull(
        // High resolution PCM is converted to float first so every stage below sees a width it
        // can process, including the resampler at the end of the chain.
        PcmFormatAdapter(),
        // Vocal removal runs before the equalizer so the bands shape the backing track.
        if (karaokeEnabled != null && karaokeStrength != null) {
            KaraokeAudioProcessor(karaokeEnabled, karaokeStrength)
        } else {
            null
        },
        equalizerGains?.let { EqualizerAudioProcessor(it, equalizerEnabled ?: { true }) },
        if (advancedEffectsEnabled != null && advancedEffect != null) {
            AdvancedEffectsAudioProcessor(advancedEffectsEnabled, advancedEffect)
        } else {
            null
        },
        sonic,
    ).toTypedArray<AudioProcessor>()

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(parameters: PlaybackParameters): PlaybackParameters {
        if (sonic != null) {
            sonic.setSpeed(parameters.speed)
            sonic.setPitch(parameters.pitch)
        }
        return parameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (sonic?.isActive == true) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount(): Long = 0L
}
