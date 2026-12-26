package cz.musicsquare.data.settings

import android.content.Context
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.scan.Genre
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Ruční zařazení skladeb (když se uživateli nelíbí, kam je analýza zařadila).
 * Ukládá se zvlášť, takže přežije novou analýzu i přepočet souřadnic.
 */
class PlacementStore(context: Context) {

    /** Roh čtverce Nálada. */
    enum class Mood(val sx: Float, val sy: Float) { Exciting(-1f, 1f), Joyful(1f, 1f), Passionate(-1f, -1f), Calm(1f, -1f) }

    /** Strana čtverce Charakter. */
    enum class Character(val sx: Float) { Soft(-1f), Hard(1f) }

    /** null = automaticky (podle analýzy). */
    data class Placement(val genre: Genre? = null, val mood: Mood? = null, val character: Character? = null) {
        val isEmpty: Boolean get() = genre == null && mood == null && character == null
    }

    private val prefs = context.getSharedPreferences("placement", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Map<Long, Placement>> = _state

    private fun load(): Map<Long, Placement> = prefs.all.mapNotNull { (k, v) ->
        val id = k.toLongOrNull() ?: return@mapNotNull null
        val parts = (v as? String)?.split('|') ?: return@mapNotNull null
        id to Placement(
            genre = Genre.of(parts.getOrNull(0)),
            mood = parts.getOrNull(1)?.let { n -> Mood.entries.firstOrNull { it.name == n } },
            character = parts.getOrNull(2)?.let { n -> Character.entries.firstOrNull { it.name == n } },
        )
    }.toMap()

    fun get(id: Long): Placement = _state.value[id] ?: Placement()

    /** Nastaví stejné zařazení všem skladbám [ids] (jedna skladba nebo celé album). */
    fun set(ids: Collection<Long>, p: Placement) {
        val e = prefs.edit()
        val map = _state.value.toMutableMap()
        for (id in ids) {
            if (p.isEmpty) {
                e.remove(id.toString()); map.remove(id)
            } else {
                e.putString(id.toString(), "${p.genre?.name ?: ""}|${p.mood?.name ?: ""}|${p.character?.name ?: ""}")
                map[id] = p
            }
        }
        e.apply()
        _state.value = map
    }

    /** Přepíše čísla skladeb (viz TrackLinks); null = skladbu vyřadit. */
    fun remap(target: (Long) -> Long?) {
        val s = _state.value
        val moved = buildMap { s.forEach { (id, p) -> target(id)?.let { put(it, p) } } }
        if (moved != s) replaceAll(moved)
    }

    fun replaceAll(entries: Map<Long, Placement>) {
        val e = prefs.edit().clear()
        val clean = entries.filterValues { !it.isEmpty }
        for ((id, p) in clean) {
            e.putString(id.toString(), "${p.genre?.name ?: ""}|${p.mood?.name ?: ""}|${p.character?.name ?: ""}")
        }
        e.apply()
        _state.value = clean
    }

    companion object {
        /** Minimální vzdálenost od středu, aby skladba byla zřetelně ve zvoleném rohu / na straně. */
        private const val MIN = 0.3f

        fun apply(t: TrackEntity, p: Placement?): TrackEntity {
            if (p == null || p.isEmpty) return t
            var r = t
            p.genre?.let { r = r.copy(genre = it.name, genreSource = 3) }
            p.mood?.let { m ->
                r = r.copy(
                    analyzed = true,
                    moodX = m.sx * maxOf(abs(r.moodX), MIN),
                    moodY = m.sy * maxOf(abs(r.moodY), MIN),
                )
            }
            p.character?.let { c ->
                r = r.copy(characterX = c.sx * maxOf(abs(r.characterX), MIN))
            }
            return r
        }
    }
}
