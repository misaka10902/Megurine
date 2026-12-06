package moe.megurine.music.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

@UnstableApi
internal class ReplayGainAudioProcessor(
    private val multiplier: () -> Float,
) : BaseAudioProcessor() {
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val gain = multiplier()
        val output = replaceOutputBuffer(inputBuffer.remaining())
        when {
            gain == 1f -> output.put(inputBuffer)
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.hasRemaining()) {
                    output.putFloat((inputBuffer.getFloat() * gain).coerceIn(-1f, 1f))
                }
            }
            else -> {
                while (inputBuffer.hasRemaining()) {
                    val sample = (inputBuffer.getShort() * gain).coerceIn(-32768f, 32767f)
                    output.putShort(sample.roundToInt().toShort())
                }
            }
        }
        output.flip()
    }
}

internal fun replayGainMultiplier(decibels: Double?): Float =
    decibels
        ?.let { (10.0.pow(it / 20.0)).toFloat() }
        ?.takeIf { it.isFinite() && it > 0f }
        ?: 1f

internal object ReplayGainState {
    @Volatile
    var multiplier: Float = 1f

    fun reset() {
        multiplier = 1f
    }
}
