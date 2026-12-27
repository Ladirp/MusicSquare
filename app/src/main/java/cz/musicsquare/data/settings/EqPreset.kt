package cz.musicsquare.data.settings

import cz.musicsquare.R
import cz.musicsquare.str

/** 10 pásem grafického ekvalizéru (Hz). */
val EQ_BAND_FREQUENCIES = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
const val EQ_MAX_DB = 12f

fun formatFrequency(hz: Float): String =
    if (hz >= 1000f) {
        val k = hz / 1000f
        if (k % 1f == 0f) "${k.toInt()}k" else "%.1fk".format(k)
    } else hz.toInt().toString()

/** Předvolba ekvalizéru. Zisky v dB pro každé z 10 pásem. */
data class EqPreset(
    val id: String,
    val name: String,
    val gains: List<Float>,
    val builtIn: Boolean,
)

object BuiltInPresets {
    const val CUSTOM_ID = "custom"
    const val FLAT_ID = "flat"

    val all: List<EqPreset> get() = listOf(
        EqPreset(FLAT_ID, str(R.string.eq_flat), listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), true),
        EqPreset("rock", str(R.string.eq_rock), listOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 5f), true),
        EqPreset("pop", str(R.string.eq_pop), listOf(-1f, 0f, 2f, 4f, 5f, 4f, 2f, 0f, -1f, -1f), true),
        EqPreset("jazz", str(R.string.eq_jazz), listOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f), true),
        EqPreset("classical", str(R.string.eq_classical), listOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f), true),
        EqPreset("electronic", str(R.string.eq_electronic), listOf(6f, 5f, 2f, 0f, -2f, 1f, 0f, 2f, 4f, 5f), true),
        EqPreset("hiphop", str(R.string.eq_hiphop), listOf(6f, 5f, 3f, 1f, -1f, -1f, 1f, 0f, 2f, 3f), true),
        EqPreset("acoustic", str(R.string.eq_acoustic), listOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f), true),
        EqPreset("vocal", str(R.string.eq_vocal), listOf(-2f, -3f, -2f, 1f, 3f, 4f, 4f, 3f, 1f, 0f), true),
    )
}

/** Kompletní stav zvukových efektů ukládaný do DataStore. */
data class AudioEffectsState(
    val enabled: Boolean = true,
    val gains: List<Float> = List(EQ_BAND_FREQUENCIES.size) { 0f },
    val presetId: String = BuiltInPresets.FLAT_ID,
    /** 0..1000 */
    val bassBoost: Int = 0,
    /** 0..1000 */
    val virtualizer: Int = 0,
    /** 0..1000 */
    val treble: Int = 0,
    val customPresets: List<EqPreset> = emptyList(),
) {
    val allPresets: List<EqPreset> get() = BuiltInPresets.all + customPresets
}

/** Parser textových profilů AutoEq / GraphicEQ ("GraphicEQ: 25 -2.1; 50 0.5; ..."). */
object AutoEqParser {
    private val pairRegex = Regex("""(\d+(?:[.,]\d+)?)\s+([+-]?\d+(?:[.,]\d+)?)""")

    fun parse(raw: String): List<Float>? {
        val cleaned = raw.trim()
        if (cleaned.isBlank() || cleaned.length > 20_000) return null
        val body = cleaned.substringAfter("GraphicEQ:", missingDelimiterValue = cleaned)
        val points = pairRegex.findAll(body).mapNotNull { m ->
            val freq = m.groupValues[1].replace(',', '.').toFloatOrNull() ?: return@mapNotNull null
            val gain = m.groupValues[2].replace(',', '.').toFloatOrNull() ?: return@mapNotNull null
            if (freq !in 10f..40_000f || !gain.isFinite()) return@mapNotNull null
            freq to gain.coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
        }.toList().sortedBy { it.first }
        if (points.size < 2) return null

        val logPoints = points.map { kotlin.math.ln(it.first) to it.second }
        return EQ_BAND_FREQUENCIES.map { targetHz ->
            val lt = kotlin.math.ln(targetHz)
            when {
                lt <= logPoints.first().first -> logPoints.first().second
                lt >= logPoints.last().first -> logPoints.last().second
                else -> {
                    var i = 1
                    while (i < logPoints.size - 1 && logPoints[i].first < lt) i++
                    val (lx0, g0) = logPoints[i - 1]
                    val (lx1, g1) = logPoints[i]
                    val denom = (lx1 - lx0).takeIf { it > 1e-5f } ?: 1f
                    val t = ((lt - lx0) / denom).coerceIn(0f, 1f)
                    val interpolated = g0 + (g1 - g0) * t
                    (kotlin.math.round(interpolated * 2f) / 2f).coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
                }
            }
        }
    }
}
