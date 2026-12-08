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
