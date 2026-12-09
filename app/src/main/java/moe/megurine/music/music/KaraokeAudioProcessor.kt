package moe.megurine.music.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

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
        val target = if (enabled() && stereo) strength().coerceIn(0f, 1f).toDouble() else 0.0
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
        private val lowA = Biquad.lowPass(150.0, rate, BUTTERWORTH)
        private val lowB = Biquad.lowPass(150.0, rate, BUTTERWORTH)
        private val highA = Biquad.highPass(150.0, rate, BUTTERWORTH)
        private val highB = Biquad.highPass(150.0, rate, BUTTERWORTH)

        // 5.5 kHz Linkwitz-Riley 4th order on the branch above 150 Hz.
        private val vocalA = Biquad.lowPass(5500.0, rate, BUTTERWORTH)
        private val vocalB = Biquad.lowPass(5500.0, rate, BUTTERWORTH)
        private val airA = Biquad.highPass(5500.0, rate, BUTTERWORTH)
        private val airB = Biquad.highPass(5500.0, rate, BUTTERWORTH)

        private val envelope = 1.0 - exp(-1.0 / (rate * 0.025))
        private var midEnergy = 1e-6
        private var sideEnergy = 1e-6

        fun process(left: Double, right: Double, strength: Double): Pair<Double, Double> {
            val mid = (left + right) * 0.5
            val side = (left - right) * 0.5

            val low = lowB.process(lowA.process(mid))
            val above = highB.process(highA.process(mid))
            val vocal = vocalB.process(vocalA.process(above))
            val air = airB.process(airA.process(above))

            midEnergy += (vocal * vocal - midEnergy) * envelope
            sideEnergy += (side * side - sideEnergy) * envelope
            val confidence = (midEnergy / (midEnergy + sideEnergy * 0.65 + 1e-9)).coerceIn(0.0, 1.0)

            // Centered vocals get the full attenuation, wide stereo passages are held back a bit
            // so the instrumental does not turn hollow.
            val attenuation = strength * (0.76 + 0.24 * confidence)
            val newMid = low + vocal * (1.0 - attenuation) + air
            val newSide = side * (1.0 + 0.16 * strength)
            return (newMid + newSide).coerceIn(-1.0, 1.0) to
                (newMid - newSide).coerceIn(-1.0, 1.0)
        }
    }
}

private const val BUTTERWORTH = 0.7071067811865476

/** Direct form II transposed biquad used for the crossover sections. */
private class Biquad(
    private val b0: Double,
    private val b1: Double,
    private val b2: Double,
    private val a1: Double,
    private val a2: Double,
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(input: Double): Double {
        val output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }

    companion object {
        fun lowPass(frequency: Double, sampleRate: Double, q: Double): Biquad {
            val omega = 2 * PI * frequency / sampleRate
            val alpha = sin(omega) / (2 * q)
            val cosine = cos(omega)
            val a0 = 1 + alpha
            return Biquad(
                b0 = (1 - cosine) / 2 / a0,
                b1 = (1 - cosine) / a0,
                b2 = (1 - cosine) / 2 / a0,
                a1 = -2 * cosine / a0,
                a2 = (1 - alpha) / a0,
            )
        }

        fun highPass(frequency: Double, sampleRate: Double, q: Double): Biquad {
            val omega = 2 * PI * frequency / sampleRate
            val alpha = sin(omega) / (2 * q)
            val cosine = cos(omega)
            val a0 = 1 + alpha
            return Biquad(
                b0 = (1 + cosine) / 2 / a0,
                b1 = -(1 + cosine) / a0,
                b2 = (1 + cosine) / 2 / a0,
                a1 = -2 * cosine / a0,
                a2 = (1 - alpha) / a0,
            )
        }
    }
}
