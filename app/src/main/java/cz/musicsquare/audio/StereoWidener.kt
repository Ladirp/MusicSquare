package cz.musicsquare.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Vlastní „prostorový zvuk“ přímo v přehrávači, funguje na každém zařízení.
 *
 * Má dvě složky:
 * 1. Rozšíření sterea (mid/side): L' = M + k·S, R' = M − k·S. Je slyšet hlavně ve sluchátkách.
 * 2. Prostor (lehký dozvuk typu Freeverb s rozdílnými zpožděními pro levý a pravý kanál).
 *    Ten je slyšet i z jednoho reproduktoru telefonu nebo čtečky, kde samotné rozšíření
 *    sterea nemá co rozšiřovat (mono reproduktor nebo reproduktory těsně u sebe).
 *
 * Síla 0..1000 řídí obojí; výsledek se mírně ztlumí, aby nedocházelo k ořezu.
 */
@OptIn(UnstableApi::class)
class StereoWidener : BaseAudioProcessor() {

    /** Síla efektu 0..1000 (nastavuje AudioEffectsManager). */
    @Volatile var strength: Int = 0

    private var reverbL: Reverb? = null
    private var reverbR: Reverb? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val ok = (inputAudioFormat.channelCount == 2 || inputAudioFormat.channelCount == 1) &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        if (!ok) return AudioProcessor.AudioFormat.NOT_SET // nepodporovaný formát projde beze změny
        val scale = inputAudioFormat.sampleRate / 44100f
        reverbL = Reverb(scale, 0)
        reverbR = Reverb(scale, STEREO_SPREAD)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val s = strength.coerceIn(0, 1000) / 1000f
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val stereo = inputAudioFormat.channelCount == 2
        val frameBytes = (if (float) 4 else 2) * inputAudioFormat.channelCount
        // v1.18: silnější efekt (širší stereo, víc dozvuku, delší dozvuk)
        val k = 1f + 2.4f * s
        val wet = 1.5f * s
        val gain = 1f / (1f + 0.5f * s + 0.35f * s)
        val revL = reverbL
        val revR = reverbR

        while (input.remaining() >= frameBytes) {
            val l: Float
            val r: Float
            if (float) {
                l = input.float
                r = if (stereo) input.float else l
            } else {
                l = input.short / 32768f
                r = if (stereo) input.short / 32768f else l
            }
            var outL = l
            var outR = r
            if (s > 0f) {
                val m = (l + r) * 0.5f
                val d = (l - r) * 0.5f * k
                // Dozvuk se počítá ze součtu kanálů, levý a pravý mají jiná zpoždění → pocit prostoru
                val send = m * 0.07f
                val rl = revL?.process(send) ?: 0f
                val rr = revR?.process(send) ?: 0f
                outL = (m + d + wet * rl) * gain
                outR = (m - d + wet * rr) * gain
            }
            if (float) {
                out.putFloat(softClip(outL))
                if (stereo) out.putFloat(softClip(outR))
            } else {
                out.putShort((softClip(outL) * 32767f).toInt().toShort())
                if (stereo) out.putShort((softClip(outR) * 32767f).toInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit()) // neúplný zbytek rámce přeskočíme
        out.flip()
    }

    /** Měkké omezení špiček místo tvrdého ořezu (do 0,9 beze změny). */
    private fun softClip(x: Float): Float {
        val a = kotlin.math.abs(x)
        if (a <= 0.9f) return x
        val y = 0.9f + 0.1f * kotlin.math.tanh((a - 0.9f) / 0.1f)
        return if (x < 0f) -y else y
    }

    override fun onFlush() {
        reverbL?.clear()
        reverbR?.clear()
    }

    override fun onReset() {
        reverbL = null
        reverbR = null
    }

    /** Jednoduchý dozvuk (4 hřebenové filtry s tlumením + 2 všepropustné), podle Freeverbu. */
    private class Reverb(scale: Float, spread: Int) {
        private val combs = COMB_TUNING.map { Comb(((it + spread) * scale).toInt().coerceAtLeast(1)) }
        private val allpasses = ALLPASS_TUNING.map { Allpass(((it + spread) * scale).toInt().coerceAtLeast(1)) }

        fun process(x: Float): Float {
            var acc = 0f
            for (c in combs) acc += c.process(x)
            for (a in allpasses) acc = a.process(acc)
            return acc
        }

        fun clear() {
            combs.forEach { it.clear() }
            allpasses.forEach { it.clear() }
        }
    }

    private class Comb(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0
        private var store = 0f
        fun process(x: Float): Float {
            val y = buf[idx]
            store = y * (1f - DAMP) + store * DAMP
            buf[idx] = x + store * FEEDBACK
            if (++idx >= buf.size) idx = 0
            return y
        }
        fun clear() { buf.fill(0f); store = 0f; idx = 0 }
    }

    private class Allpass(size: Int) {
        private val buf = FloatArray(size)
        private var idx = 0
        fun process(x: Float): Float {
            val b = buf[idx]
            buf[idx] = x + b * 0.5f
            if (++idx >= buf.size) idx = 0
            return b - x
        }
        fun clear() { buf.fill(0f); idx = 0 }
    }

    private companion object {
        val COMB_TUNING = intArrayOf(1116, 1277, 1422, 1557)
        val ALLPASS_TUNING = intArrayOf(556, 341)
        const val STEREO_SPREAD = 23
        const val FEEDBACK = 0.84f
        const val DAMP = 0.25f
    }
}
