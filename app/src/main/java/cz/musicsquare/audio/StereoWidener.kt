package cz.musicsquare.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Vlastní „prostorový zvuk“: rozšíření sterea metodou mid/side přímo v přehrávači.
 * Na rozdíl od systémového Virtualizeru funguje na každém zařízení, s reproduktory i sluchátky.
 *  L' = M + k·S, R' = M − k·S   (M = (L+R)/2, S = (L−R)/2)
 * Síla 0..1000 → k = 1..2,6; výsledek se mírně ztlumí, aby nedocházelo k ořezu.
 */
@OptIn(UnstableApi::class)
class StereoWidener : BaseAudioProcessor() {

    /** Síla efektu 0..1000 (nastavuje AudioEffectsManager). */
    @Volatile var strength: Int = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val ok = inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        // Nepodporovaný formát (mono, vícekanál, 24 bit…) se předá beze změny
        return if (ok) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val s = strength.coerceIn(0, 1000) / 1000f
        val k = 1f + 1.6f * s
        val gain = 1f / (1f + 0.35f * s)

        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            while (input.remaining() >= 8) {
                val l = input.float
                val r = input.float
                val m = (l + r) * 0.5f
                val d = (l - r) * 0.5f * k
                out.putFloat(((m + d) * gain).coerceIn(-1f, 1f))
                out.putFloat(((m - d) * gain).coerceIn(-1f, 1f))
            }
        } else {
            while (input.remaining() >= 4) {
                val l = input.short.toFloat()
                val r = input.short.toFloat()
                val m = (l + r) * 0.5f
                val d = (l - r) * 0.5f * k
                out.putShort(((m + d) * gain).coerceIn(-32768f, 32767f).toInt().toShort())
                out.putShort(((m - d) * gain).coerceIn(-32768f, 32767f).toInt().toShort())
            }
        }
        // případný neúplný zbytek rámce přeskočíme
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }
}
