package cz.musicsquare.scan

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Hrubé žánry. Jen ty, které jdou rozpoznat nejspolehlivěji; ostatní skladby zůstanou „Neurčeno“.
 * [fromAudio] = žánr se smí odhadnout i ze zvuku (Pop jen z tagu – ze zvuku je nespolehlivý).
 */
enum class Genre(private val labelRes: Int, val fromAudio: Boolean) {
    Rock(R.string.g_rock, true),
    Electronic(R.string.g_electronic, true),
    HipHop(R.string.g_hiphop, true),
    Classical(R.string.g_classical, true),
    Jazz(R.string.g_jazz, true),
    Pop(R.string.g_pop, false);

    val label: String get() = str(labelRes)

    companion object {
        fun of(name: String?): Genre? = entries.firstOrNull { it.name == name }
    }
}

/** Zdroj žánru uložený v databázi. */
object GenreSource {
    const val NONE = 0
    const val TAG = 1
    const val AUDIO = 2
}

/** Žánr z tagu souboru (ID3, Vorbis, MP4…). */
object GenreTags {

    fun read(context: Context, uri: Uri): String? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    // Číselné žánry ID3v1, např. "(17)" nebo "17"
    private val id3v1 = mapOf(
        1 to Genre.Rock, 9 to Genre.Rock, 17 to Genre.Rock, 22 to Genre.Rock, 43 to Genre.Rock,
        47 to Genre.Rock, 56 to Genre.Rock, 78 to Genre.Rock, 79 to Genre.Rock, 81 to Genre.Rock,
        7 to Genre.HipHop, 15 to Genre.HipHop,
        8 to Genre.Jazz, 29 to Genre.Jazz, 30 to Genre.Jazz, 74 to Genre.Jazz, 83 to Genre.Jazz,
        32 to Genre.Classical, 103 to Genre.Classical, 104 to Genre.Classical, 105 to Genre.Classical, 106 to Genre.Classical,
        18 to Genre.Electronic, 31 to Genre.Electronic, 35 to Genre.Electronic, 52 to Genre.Electronic,
        39 to Genre.Electronic, 3 to Genre.Electronic, 127 to Genre.Electronic,
        13 to Genre.Pop, 62 to Genre.Pop, 98 to Genre.Pop,
    )

    /** Převede text tagu na hrubý žánr; neznámé žánry → null. Pořadí řeší např. „Pop Rock“ → Rock. */
    fun map(tag: String?): Genre? {
        if (tag.isNullOrBlank()) return null
        Regex("""^\(?(\d{1,3})\)?""").find(tag.trim())?.let { m ->
            val n = m.groupValues[1].toInt()
            if (tag.trim().length <= 5) return id3v1[n]
        }
        val t = tag.lowercase()
        fun has(vararg k: String) = k.any { it in t }
        return when {
            has("classical", "klasick", "vážná", "vazna", "opera", "symphon", "baroque", "orchest", "concerto", "chamber") -> Genre.Classical
            has("jazz", "swing", "bebop", "big band", "bossa") -> Genre.Jazz
            has("hip hop", "hip-hop", "hiphop", "rap", "trap", "grime") -> Genre.HipHop
            has("techno", "house", "trance", "edm", "dubstep", "drum & bass", "drum and bass", "drum'n'bass", "dnb",
                "electro", "electronic", "elektron", "idm", "breakbeat", "dance", "synthwave") -> Genre.Electronic
            has("rock", "metal", "punk", "grunge", "hardcore", "emo", "indie rock") -> Genre.Rock
            has("pop") -> Genre.Pop
            else -> null
        }
    }
}

/**
 * Odhad žánru ze zvuku modelem YAMNet (Google, Apache 2.0; 521 tříd AudioSet).
 * Vstup: mono 16 kHz, okna 0,975 s (15 600 vzorků). Skóre žánrových tříd se zprůměruje
 * přes všechna okna ukázky; žánr se vrátí jen tehdy, když jasně převažuje.
 */
class GenreClassifier(private val context: Context, private val threads: Int = 2) : AutoCloseable {

    private val interpreter: Interpreter? by lazy {
        runCatching {
            val fd = context.assets.openFd(MODEL)
            val buffer = FileInputStream(fd.fileDescriptor).channel
                .map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            Interpreter(buffer, Interpreter.Options().setNumThreads(threads))
        }.getOrNull()
    }

    fun classify(samples: FloatArray, sampleRate: Int): Genre? {
        val tfl = interpreter ?: return null
        val pcm = resampleLinear(samples, sampleRate, RATE)
        if (pcm.size < WINDOW) return null
        val outBytes = tfl.getOutputTensor(0).numBytes()
        val classes = outBytes / 4
        if (classes < 300) return null
        val sum = DoubleArray(classes)
        var windows = 0
        val input = ByteBuffer.allocateDirect(WINDOW * 4).order(ByteOrder.nativeOrder())
        val output = ByteBuffer.allocateDirect(outBytes).order(ByteOrder.nativeOrder())
        var off = 0
        while (off + WINDOW <= pcm.size && windows < 16) {
            input.clear()
            for (i in off until off + WINDOW) input.putFloat(pcm[i].coerceIn(-1f, 1f))
            input.rewind()
            output.clear()
            runCatching { tfl.run(input, output) }.onFailure { return null }
            output.rewind()
            for (c in 0 until classes) sum[c] += output.float
            windows++
            off += WINDOW
        }
        if (windows == 0) return null
        for (c in sum.indices) sum[c] /= windows

        // Hudba musí převažovat (jinak mluvené slovo, podcast…)
        if (sum[MUSIC] < 0.3) return null
        val scores = BUCKETS.mapValues { (_, idx) -> idx.sumOf { sum[it] } }
        val pop = sum[POP]
        val best = scores.maxByOrNull { it.value } ?: return null
        val second = maxOf(scores.filterKeys { it != best.key }.values.maxOrNull() ?: 0.0, pop)
        // Jen jasné případy: dostatečné skóre a výrazný náskok před ostatními žánry i před popem
        return if (best.value >= 0.10 && best.value >= 1.6 * second) best.key else null
    }

    override fun close() {
        runCatching { interpreter?.close() }
    }

    companion object {
        private const val MODEL = "yamnet.tflite"
        private const val RATE = 16_000
        private const val WINDOW = 15_600
        private const val MUSIC = 132
        private const val POP = 211

        // Indexy tříd YAMNet (yamnet_class_map.csv)
        private val BUCKETS = mapOf(
            Genre.Rock to listOf(214, 215, 216, 217, 218, 219, 220),
            Genre.Electronic to listOf(234, 235, 236, 237, 238, 239, 240, 242),
            Genre.HipHop to listOf(212, 31),
            Genre.Classical to listOf(232, 233),
            Genre.Jazz to listOf(230, 225),
        )

        fun resampleLinear(src: FloatArray, from: Int, to: Int): FloatArray {
            if (from == to || from <= 0) return src
            val n = (src.size.toLong() * to / from).toInt()
            val out = FloatArray(n)
            val step = from.toDouble() / to
            for (i in 0 until n) {
                val pos = i * step
                val j = pos.toInt()
                val frac = (pos - j).toFloat()
                val a = src[j.coerceAtMost(src.size - 1)]
                val b = src[(j + 1).coerceAtMost(src.size - 1)]
                out[i] = a + (b - a) * frac
            }
            return out
        }
    }
}
