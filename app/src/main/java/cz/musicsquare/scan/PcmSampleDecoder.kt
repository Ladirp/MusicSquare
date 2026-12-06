package cz.musicsquare.scan

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import java.nio.ByteOrder

/**
 * Dekóduje krátký úsek skladby (výchozí 15 s) do mono PCM float vzorků
 * pomocí systémových dekodérů (MediaExtractor + MediaCodec).
 *
 * Úsek se bere zhruba z první třetiny skladby (mimo intro), kde je hudba nejreprezentativnější.
 */
class PcmSampleDecoder(private val context: Context) {

    class PcmClip(val samples: FloatArray, val sampleRate: Int)

    fun decode(uri: Uri, durationMs: Long, clipSeconds: Int = 15, targetRate: Int = 11_025): PcmClip? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    trackIndex = i; format = f; break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            val dur = when {
                durationMs > 0 -> durationMs
                format.containsKey(MediaFormat.KEY_DURATION) -> format.getLong(MediaFormat.KEY_DURATION) / 1000
                else -> 0L
            }
            val clipMs = clipSeconds * 1000L
            val startMs = if (dur > clipMs + 10_000) (dur * 0.33).toLong().coerceAtMost(dur - clipMs - 2_000) else 0L
            if (startMs > 0) extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var mono = FloatArray(sampleRate * clipSeconds)
            var monoCount = 0
            var targetFrames = sampleRate * clipSeconds
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + DECODE_TIMEOUT_MS

            while (!outputDone && SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        if (monoCount == 0) {
                            targetFrames = sampleRate * clipSeconds
                            mono = FloatArray(targetFrames)
                        }
                    }
                    outIndex >= 0 -> {
                        if (info.size > 0) {
                            val out = codec.getOutputBuffer(outIndex)!!
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            out.order(ByteOrder.nativeOrder())
                            monoCount = appendMono(out, pcmEncoding, channels, mono, monoCount)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || monoCount >= targetFrames) {
                            outputDone = true
                        }
                    }
                }
            }

            if (monoCount < sampleRate * 3) return null // méně než 3 s zvuku nestačí
            return downsample(mono, monoCount, sampleRate, targetRate)
        } catch (t: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Převede prokládané PCM na mono float a připojí do [dst]. Vrací nový počet vzorků. */
    private fun appendMono(
        buf: java.nio.ByteBuffer,
        encoding: Int,
        channels: Int,
        dst: FloatArray,
        start: Int,
    ): Int {
        var n = start
        val bytesPerSample = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_8BIT -> 1
            else -> 2
        }
        val frameBytes = bytesPerSample * channels
        while (buf.remaining() >= frameBytes && n < dst.size) {
            var sum = 0f
            for (ch in 0 until channels) {
                sum += when (encoding) {
                    AudioFormat.ENCODING_PCM_FLOAT -> buf.float
                    AudioFormat.ENCODING_PCM_32BIT -> buf.int / 2147483648f
                    AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                        val b0 = buf.get().toInt() and 0xFF
                        val b1 = buf.get().toInt() and 0xFF
                        val b2 = buf.get().toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0) / 8388608f
                    }
                    AudioFormat.ENCODING_PCM_8BIT -> ((buf.get().toInt() and 0xFF) - 128) / 128f
                    else -> buf.short / 32768f
                }
            }
            dst[n++] = sum / channels
        }
        return n
    }

    /** Jednoduché decimování průměrováním bloků (box filtr = základní antialiasing). */
    private fun downsample(src: FloatArray, count: Int, rate: Int, targetRate: Int): PcmClip {
        val factor = (rate / targetRate).coerceAtLeast(1)
        if (factor == 1) return PcmClip(src.copyOf(count), rate)
        val outLen = count / factor
        val out = FloatArray(outLen)
        var j = 0
        for (i in 0 until outLen) {
            var s = 0f
            for (k in 0 until factor) s += src[j++]
            out[i] = s / factor
        }
        return PcmClip(out, rate / factor)
    }

    companion object {
        private const val DECODE_TIMEOUT_MS = 20_000L
    }
}
