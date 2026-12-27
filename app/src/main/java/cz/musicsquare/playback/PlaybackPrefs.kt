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
    /** Skladby po sobě na stejném albu hrát bez přechodu (gapless). */
    val gaplessAlbums: Boolean = true,
    val leveling: VolumeLeveling = VolumeLeveling.OFF,
)

class PlaybackPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<PlaybackSettings> = _state

    private fun load() = PlaybackSettings(
        crossfadeSec = prefs.getInt(KEY_CROSSFADE, 0),
        gaplessAlbums = prefs.getBoolean(KEY_GAPLESS_ALBUMS, true),
        leveling = runCatching { VolumeLeveling.valueOf(prefs.getString(KEY_LEVELING, null) ?: "OFF") }
            .getOrDefault(VolumeLeveling.OFF),
    )

    fun lastCrossfadeSec(): Int = prefs.getInt(KEY_LAST_CROSSFADE, 4).coerceIn(2, 12)

    fun lastLevelingMode(): VolumeLeveling =
        runCatching { VolumeLeveling.valueOf(prefs.getString(KEY_LAST_LEVELING, null) ?: VolumeLeveling.TRACK.name) }
            .getOrDefault(VolumeLeveling.TRACK)
            .takeIf { it != VolumeLeveling.OFF } ?: VolumeLeveling.TRACK

    fun setCrossfade(sec: Int) {
        val clamped = sec.coerceIn(0, 12)
        val edit = prefs.edit().putInt(KEY_CROSSFADE, clamped)
        if (clamped > 0) edit.putInt(KEY_LAST_CROSSFADE, clamped)
        edit.apply()
        _state.value = _state.value.copy(crossfadeSec = clamped)
    }

    fun setGaplessAlbums(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GAPLESS_ALBUMS, enabled).apply()
        _state.value = _state.value.copy(gaplessAlbums = enabled)
    }

    fun setLeveling(l: VolumeLeveling) {
        val edit = prefs.edit().putString(KEY_LEVELING, l.name)
        if (l != VolumeLeveling.OFF) edit.putString(KEY_LAST_LEVELING, l.name)
        edit.apply()
        _state.value = _state.value.copy(leveling = l)
    }

    private companion object {
        const val KEY_CROSSFADE = "crossfade_sec"
        const val KEY_LAST_CROSSFADE = "last_crossfade_sec"
        const val KEY_GAPLESS_ALBUMS = "gapless_albums"
        const val KEY_LEVELING = "leveling"
        const val KEY_LAST_LEVELING = "last_leveling"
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
