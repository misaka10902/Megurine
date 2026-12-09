package moe.megurine.music.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Removes the centered vocal of a stereo track, leaving the backing track.
 *
 * The mid channel [L + R] / 2 carries everything mixed to the center, and vocals are almost
 * always mixed dead center. Instead of subtracting the whole mid channel (which also guts the
 * kick, bass and centered piano), the mid signal is split into three phase aligned bands and
 * only the 150 Hz .. 5.5 kHz band is attenuated. The attenuation is scaled by a center
 * confidence estimate built from the mid/side energy ratio, so instrumental breaks where the
 * sides dominate keep their body.
 *
 * Strength is read on every buffer, so the slider takes effect without rebuilding the renderer.
 * Mono output and unsupported encodings pass through untouched.
 */
@UnstableApi
internal class KaraokeAudioProcessor(
    private val enabled: () -> Boolean,
    private val strength: () -> Float,
) : BaseAudioProcessor() {

    private var splitter: VocalSplitter? = null
    private var smoothStrength = 0.0
    private var smoothCoefficient = 0.002

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        splitter = null
        smoothStrength = 0.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val output = replaceOutputBuffer(inputBuffer.remaining())
        val stereo = inputAudioFormat.channelCount == 2
        val target = if (enabled() && stereo) {
            strength().coerceIn(0f, 1f) * STRENGTH_SCALE
        } else {
            0.0
        }
        // Fully bypassed: no filters, no per-sample work at all.
        if (target == 0.0 && smoothStrength < 1e-4) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        val split = if (stereo) splitter ?: VocalSplitter(inputAudioFormat.sampleRate).also {
            smoothStrength = target
            splitter = it
        } else null

        if (split == null) {
            output.put(inputBuffer)
            output.flip()
            return
        }

        // Ramp the wet amount so toggling the switch and dragging the slider never click.
        smoothCoefficient = 1.0 - exp(-1.0 / (inputAudioFormat.sampleRate * 0.02))
        val floatingPoint = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = inputAudioFormat.bytesPerFrame.coerceAtLeast(1)
        val frames = inputBuffer.remaining() / frameBytes
        for (frame in 0 until frames) {
            val left = if (floatingPoint) inputBuffer.getFloat().toDouble() else inputBuffer.getShort() / 32768.0
            val right = if (floatingPoint) inputBuffer.getFloat().toDouble() else inputBuffer.getShort() / 32768.0
            smoothStrength += (target - smoothStrength) * smoothCoefficient
            val (outLeft, outRight) = split.process(left, right, smoothStrength)
            if (floatingPoint) {
                output.putFloat(outLeft.toFloat())
                output.putFloat(outRight.toFloat())
            } else {
                output.putShort((outLeft * 32768.0).coerceIn(-32768.0, 32767.0).roundToInt().toShort())
                output.putShort((outRight * 32768.0).coerceIn(-32768.0, 32767.0).roundToInt().toShort())
            }
        }
        // Anything left over (partial frame) is copied verbatim so no byte is dropped.
        while (inputBuffer.hasRemaining() && output.hasRemaining()) output.put(inputBuffer.get())
        output.flip()
    }

    private class VocalSplitter(sampleRate: Int) {
        private val rate = sampleRate.coerceAtLeast(8000).toDouble()

        // 150 Hz Linkwitz-Riley 4th order: two cascaded Butterworth sections per branch.
        private val lowA = AudioBiquad.lowPass(150.0, rate, BUTTERWORTH, 1)
        private val lowB = AudioBiquad.lowPass(150.0, rate, BUTTERWORTH, 1)
        private val highA = AudioBiquad.highPass(150.0, rate, BUTTERWORTH, 1)
        private val highB = AudioBiquad.highPass(150.0, rate, BUTTERWORTH, 1)

        // 5.5 kHz Linkwitz-Riley 4th order on the branch above 150 Hz.
        private val vocalA = AudioBiquad.lowPass(5500.0, rate, BUTTERWORTH, 1)
        private val vocalB = AudioBiquad.lowPass(5500.0, rate, BUTTERWORTH, 1)
        private val airA = AudioBiquad.highPass(5500.0, rate, BUTTERWORTH, 1)
        private val airB = AudioBiquad.highPass(5500.0, rate, BUTTERWORTH, 1)

        private val envelope = 1.0 - exp(-1.0 / (rate * 0.025))
        private var midEnergy = 1e-6
        private var sideEnergy = 1e-6

        fun process(left: Double, right: Double, strength: Double): Pair<Double, Double> {
            val mid = (left + right) * 0.5
            val side = (left - right) * 0.5

            val low = lowB.process(lowA.process(mid, 0), 0)
            val above = highB.process(highA.process(mid, 0), 0)
            val vocal = vocalB.process(vocalA.process(above, 0), 0)
            val air = airB.process(airA.process(above, 0), 0)

            midEnergy += (vocal * vocal - midEnergy) * envelope
            sideEnergy += (side * side - sideEnergy) * envelope
            val confidence = (midEnergy / (midEnergy + sideEnergy * 0.65 + 1e-9)).coerceIn(0.0, 1.0)

            // Centered vocals get the full attenuation, wide stereo passages are held back a bit
            // so the instrumental does not turn hollow. The working range spans twice the plain
            // 0..1 scale, so the attenuation saturates instead of flipping the vocal out of phase.
            val attenuation = (strength * (0.76 + 0.24 * confidence)).coerceAtMost(1.0)
            val newMid = low + vocal * (1.0 - attenuation) + air
            val newSide = side * (1.0 + 0.16 * strength)
            return (newMid + newSide).coerceIn(-1.0, 1.0) to
                (newMid - newSide).coerceIn(-1.0, 1.0)
        }
    }
}

private const val BUTTERWORTH = 0.7071067811865476

/** The slider covers 0..100%; the processor maps it onto twice that span. */
private const val STRENGTH_SCALE = 2.0
