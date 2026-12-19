package cz.musicsquare.playback

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Vyrovnání hlasitosti (ReplayGain). */
enum class VolumeLeveling { OFF, TRACK, ALBUM }

/** Nastavení přehrávání: plynulé přechody a vyrovnání hlasitosti. */
data class PlaybackSettings(
    /** Délka plynulého přechodu mezi skladbami v sekundách, 0 = vypnuto. */
    val crossfadeSec: Int = 0,
    val leveling: VolumeLeveling = VolumeLeveling.OFF,
)

class PlaybackPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<PlaybackSettings> = _state

    private fun load() = PlaybackSettings(
        crossfadeSec = prefs.getInt(KEY_CROSSFADE, 0),
        leveling = runCatching { VolumeLeveling.valueOf(prefs.getString(KEY_LEVELING, null) ?: "OFF") }
            .getOrDefault(VolumeLeveling.OFF),
    )

    fun setCrossfade(sec: Int) {
        prefs.edit().putInt(KEY_CROSSFADE, sec).apply()
        _state.value = _state.value.copy(crossfadeSec = sec)
    }

    fun setLeveling(l: VolumeLeveling) {
        prefs.edit().putString(KEY_LEVELING, l.name).apply()
        _state.value = _state.value.copy(leveling = l)
    }

    private companion object {
        const val KEY_CROSSFADE = "crossfade_sec"
        const val KEY_LEVELING = "leveling"
    }
}

/**
 * Výsledná hlasitost přehrávače = uživatel (časovač, budík) × přechod mezi skladbami × vyrovnání.
 * Každá část se nastavuje zvlášť, takže se navzájem nepřepisují. Vše běží na hlavním vlákně.
 */
class VolumeMixer {
    var user = 1f
        set(v) { field = v.coerceIn(0f, 1f); apply() }
    var fade = 1f
        set(v) { if (field != v) { field = v.coerceIn(0f, 1f); apply() } }
    var leveling = 1f
        set(v) { if (field != v) { field = v.coerceIn(0f, 1f); apply() } }

    val value: Float get() = (user * fade * leveling).coerceIn(0f, 1f)

    /** Nastaví služba: zapíše hlasitost do přehrávače. */
    var target: ((Float) -> Unit)? = null
        set(v) { field = v; apply() }

    private fun apply() { target?.invoke(value) }
}
