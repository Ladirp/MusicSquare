package cz.musicsquare.data.settings

import android.content.Context
import cz.musicsquare.data.db.TrackEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Skryté skladby a složky (ikona oka). Soubory zůstanou v telefonu, jen je přehrávač
 * nezobrazuje ani nepřehrává. Vrátit je jde v Nastavení → Skryté.
 */
class HiddenStore(context: Context) {

    data class Hidden(
        /** id skladby → název (pro seznam v Nastavení) */
        val tracks: Map<Long, String> = emptyMap(),
        /** relativní cesty složek, např. "Music/Podcasty/" */
        val folders: Set<String> = emptySet(),
    ) {
        fun isHidden(t: TrackEntity): Boolean =
            t.id in tracks || folders.any { f -> t.relativePath.startsWith(f) }

        val isEmpty: Boolean get() = tracks.isEmpty() && folders.isEmpty()
    }

    private val prefs = context.getSharedPreferences("hidden", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Hidden> = _state

    private fun load(): Hidden {
        val tracks = prefs.getStringSet(KEY_TRACKS, emptySet())!!.mapNotNull { e ->
            val id = e.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
            id to e.substringAfter('\t', "")
        }.toMap()
        val folders = prefs.getStringSet(KEY_FOLDERS, emptySet())!!.toSet()
        return Hidden(tracks, folders)
    }

    private fun save(h: Hidden) {
        prefs.edit()
            .putStringSet(KEY_TRACKS, h.tracks.map { (id, title) -> "$id\t$title" }.toSet())
            .putStringSet(KEY_FOLDERS, h.folders)
            .apply()
        _state.value = h
    }

    fun hideTrack(id: Long, title: String) = save(_state.value.let { it.copy(tracks = it.tracks + (id to title)) })
    fun showTrack(id: Long) = save(_state.value.let { it.copy(tracks = it.tracks - id) })
    fun hideFolder(path: String) = save(_state.value.let { it.copy(folders = it.folders + path) })
    fun showFolder(path: String) = save(_state.value.let { it.copy(folders = it.folders - path) })
    fun showAll() = save(Hidden())
    fun replaceAll(h: Hidden) = save(h)

    /** Přepíše čísla skladeb (viz TrackLinks); null = skladbu vyřadit. */
    fun remap(target: (Long) -> Long?) {
        val s = _state.value
        val moved = buildMap { s.tracks.forEach { (id, title) -> target(id)?.let { put(it, title) } } }
        if (moved != s.tracks) save(s.copy(tracks = moved))
    }

    private companion object {
        const val KEY_TRACKS = "tracks"
        const val KEY_FOLDERS = "folders"
    }
}
