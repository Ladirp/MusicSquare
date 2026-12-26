package cz.musicsquare.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Vlastní seznam skladeb. Pořadí skladeb je pořadí přidání (lze měnit). */
data class Playlist(val id: String, val name: String, val trackIds: List<Long>)

/** Oblíbené skladby (srdíčko) a vlastní playlisty. */
data class Playlists(
    /** Oblíbené, naposledy přidaná první. */
    val favorites: List<Long> = emptyList(),
    val lists: List<Playlist> = emptyList(),
) {
    private val favSet: Set<Long> by lazy { favorites.toHashSet() }
    fun isFavorite(trackId: Long): Boolean = trackId in favSet
    fun byId(id: String): Playlist? = lists.firstOrNull { it.id == id }
}

/**
 * Uložení oblíbených skladeb a playlistů v telefonu (SharedPreferences, JSON).
 * Skladby se ukládají podle ID z MediaStore; smazané skladby se při zobrazení vynechají.
 */
class PlaylistStore(context: Context) {

    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Playlists> = _state

    private fun load(): Playlists {
        val favorites = prefs.getString(KEY_FAV, null)?.let { ids(JSONArray(it)) } ?: emptyList()
        val lists = runCatching {
            val arr = JSONArray(prefs.getString(KEY_LISTS, "[]"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Playlist(o.getString("id"), o.getString("name"), ids(o.getJSONArray("tracks")))
            }
        }.getOrDefault(emptyList())
        return Playlists(favorites, lists)
    }

    private fun ids(a: JSONArray): List<Long> = (0 until a.length()).map { a.getLong(it) }

    private fun save(p: Playlists) {
        val lists = JSONArray()
        p.lists.forEach { pl ->
            lists.put(JSONObject().put("id", pl.id).put("name", pl.name).put("tracks", JSONArray(pl.trackIds)))
        }
        prefs.edit()
            .putString(KEY_FAV, JSONArray(p.favorites).toString())
            .putString(KEY_LISTS, lists.toString())
            .apply()
        _state.value = p
    }

    fun isFavorite(trackId: Long): Boolean = _state.value.isFavorite(trackId)

    /** Přepne srdíčko. Vrací nový stav (true = oblíbená). */
    fun toggleFavorite(trackId: Long): Boolean {
        val s = _state.value
        val fav = !s.isFavorite(trackId)
        save(s.copy(favorites = if (fav) listOf(trackId) + s.favorites else s.favorites - trackId))
        return fav
    }

    /** Vytvoří playlist (případně rovnou se skladbami) a vrátí jeho ID. */
    fun create(name: String, trackIds: List<Long> = emptyList()): String {
        val id = UUID.randomUUID().toString()
        val s = _state.value
        save(s.copy(lists = s.lists + Playlist(id, name.trim().ifBlank { "Playlist" }, trackIds.distinct())))
        return id
    }

    fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim().ifBlank { it.name }) }

    fun delete(id: String) {
        val s = _state.value
        save(s.copy(lists = s.lists.filterNot { it.id == id }))
    }

    /** Přidá skladby na konec playlistu (ty, které už v něm jsou, přeskočí). Vrací počet přidaných. */
    fun add(id: String, trackIds: List<Long>): Int {
        var added = 0
        update(id) { pl ->
            val existing = pl.trackIds.toHashSet()
            val new = trackIds.distinct().filterNot { it in existing }
            added = new.size
            pl.copy(trackIds = pl.trackIds + new)
        }
        return added
    }

    fun remove(id: String, trackId: Long) = update(id) { it.copy(trackIds = it.trackIds - trackId) }

    /** Posune skladbu v playlistu o [delta] míst (záporně = nahoru). */
    fun move(id: String, trackId: Long, delta: Int) = update(id) { pl ->
        val list = pl.trackIds.toMutableList()
        val from = list.indexOf(trackId)
        if (from < 0) return@update pl
        val to = (from + delta).coerceIn(0, list.lastIndex)
        list.add(to, list.removeAt(from))
        pl.copy(trackIds = list)
    }

    fun replaceAll(p: Playlists) = save(p)

    /** Přepíše čísla skladeb (viz TrackLinks); null = skladbu vyřadit. */
    fun remap(target: (Long) -> Long?) {
        val s = _state.value
        fun List<Long>.moved() = mapNotNull(target).distinct()
        val next = Playlists(s.favorites.moved(), s.lists.map { it.copy(trackIds = it.trackIds.moved()) })
        if (next != s) save(next)
    }

    private fun update(id: String, block: (Playlist) -> Playlist) {
        val s = _state.value
        save(s.copy(lists = s.lists.map { if (it.id == id) block(it) else it }))
    }

    private companion object {
        const val KEY_FAV = "favorites"
        const val KEY_LISTS = "lists"
    }
}
