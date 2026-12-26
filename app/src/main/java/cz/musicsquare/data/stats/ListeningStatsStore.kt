package cz.musicsquare.data.stats

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class MoodPoint(val x: Float, val y: Float, val plays: Int)

data class TrackPlayCount(
    val id: Long,
    val title: String,
    val artist: String,
    val count: Int,
    /** Kdy skladba naposledy hrála (ms). */
    val lastPlayedAt: Long = 0L,
)

data class ListeningStats(
    val totalPlays: Int = 0,
    val totalListeningMs: Long = 0L,
    val artistCounts: Map<String, Int> = emptyMap(),
    val genreCounts: Map<String, Int> = emptyMap(),
    val trackPlays: Map<Long, TrackPlayCount> = emptyMap(),
    val moodPoints: List<MoodPoint> = emptyList(),
) {
    val totalMinutes: Long get() = totalListeningMs / 60_000L
    val totalHours: Float get() = totalListeningMs / 3_600_000f

    fun topArtists(limit: Int = 5): List<Pair<String, Int>> =
        artistCounts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }

    fun topGenres(limit: Int = 5): List<Pair<String, Int>> =
        genreCounts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }

    fun topTracks(limit: Int = 5): List<TrackPlayCount> =
        trackPlays.values.sortedByDescending { it.count }.take(limit)
}

/**
 * Local-only listening history & statistics (SharedPreferences + JSON).
 * Never leaves the device unless the user explicitly shares a generated image card.
 */
class ListeningStatsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    /** Poslouchaný čas, který ještě není zapsaný (zapisuje se po [FLUSH_MS], při pauze a s další skladbou). */
    private var pendingMs = 0L

    private val _state = MutableStateFlow(load())
    val state: StateFlow<ListeningStats> = _state.asStateFlow()

    /** Records a completed/meaningful listen (called after ~15s of real playback). */
    fun recordPlay(
        trackId: Long?,
        title: String,
        artist: String,
        genre: String?,
        moodX: Float?,
        moodY: Float?,
        listenedMs: Long = 0L,
    ) {
        synchronized(lock) {
            val cur = _state.value
            val cleanArtist = artist.trim()
            val cleanGenre = genre?.trim().orEmpty()

            val newArtists = if (cleanArtist.isNotEmpty() && cleanArtist != "<unknown>") {
                cur.artistCounts + (cleanArtist to ((cur.artistCounts[cleanArtist] ?: 0) + 1))
            } else cur.artistCounts

            val newGenres = if (cleanGenre.isNotEmpty()) {
                cur.genreCounts + (cleanGenre to ((cur.genreCounts[cleanGenre] ?: 0) + 1))
            } else cur.genreCounts

            val newTracks = if (trackId != null && title.isNotBlank()) {
                val prev = cur.trackPlays[trackId]
                val updated = TrackPlayCount(
                    id = trackId,
                    title = title.trim(),
                    artist = cleanArtist,
                    count = (prev?.count ?: 0) + 1,
                    lastPlayedAt = System.currentTimeMillis(),
                )
                val map = cur.trackPlays.toMutableMap()
                map[trackId] = updated
                if (map.size > MAX_TRACKS) {
                    val oldest = map.entries.filter { it.key != trackId }
                        .minWithOrNull(compareBy({ it.value.count }, { it.value.lastPlayedAt }))?.key
                    if (oldest != null) map.remove(oldest)
                }
                map
            } else cur.trackPlays

            val newMoods = if (moodX != null && moodY != null) {
                val gx = (moodX * 5f).toInt().coerceIn(-5, 5) / 5f
                val gy = (moodY * 5f).toInt().coerceIn(-5, 5) / 5f
                val list = cur.moodPoints.toMutableList()
                val idx = list.indexOfFirst { it.x == gx && it.y == gy }
                if (idx >= 0) {
                    list[idx] = list[idx].copy(plays = list[idx].plays + 1)
                } else if (list.size < MAX_MOOD_BUCKETS) {
                    list += MoodPoint(gx, gy, 1)
                }
                list
            } else cur.moodPoints

            val next = ListeningStats(
                totalPlays = cur.totalPlays + 1,
                totalListeningMs = cur.totalListeningMs + pendingMs + listenedMs.coerceAtLeast(0L),
                artistCounts = newArtists,
                genreCounts = newGenres,
                trackPlays = newTracks,
                moodPoints = newMoods,
            )
            pendingMs = 0L
            save(next)
            _state.value = next
        }
    }

    /** Adds incremental active playback time without bumping the play counter. */
    fun addListeningTime(deltaMs: Long) {
        if (deltaMs <= 0L) return
        synchronized(lock) {
            pendingMs += deltaMs.coerceAtMost(60_000L)
            if (pendingMs >= FLUSH_MS) flush()
        }
    }

    /** Zapíše dosud nezapsaný čas (při pauze). */
    fun flush() {
        synchronized(lock) {
            if (pendingMs <= 0L) return
            val cur = _state.value
            val next = cur.copy(totalListeningMs = cur.totalListeningMs + pendingMs)
            pendingMs = 0L
            prefs.edit().putLong(KEY_TOTAL_MS, next.totalListeningMs).apply()
            _state.value = next
        }
    }

    /** Přepíše čísla skladeb (viz TrackLinks); null = skladbu vyřadit, součty zůstanou. */
    fun remap(target: (Long) -> Long?) {
        synchronized(lock) {
            val next = _state.value.copy(trackPlays = remapped(_state.value.trackPlays, target))
            if (next.trackPlays == _state.value.trackPlays) return
            save(next)
            _state.value = next
        }
    }

    /** Statistiky pro soubor zálohy. */
    fun toJson(): JSONObject {
        flush()
        val s = _state.value
        return JSONObject()
            .put("totalPlays", s.totalPlays)
            .put("totalMs", s.totalListeningMs)
            .put("artists", JSONObject(s.artistCounts))
            .put("genres", JSONObject(s.genreCounts))
            .put("tracks", tracksJson(s))
            .put("moods", moodsJson(s))
    }

    /** Nahradí statistiky těmi ze zálohy. */
    fun restore(o: JSONObject, target: (Long) -> Long?) {
        val s = ListeningStats(
            totalPlays = o.optInt("totalPlays").coerceAtLeast(0),
            totalListeningMs = o.optLong("totalMs").coerceAtLeast(0L),
            artistCounts = countsFrom(o.optJSONObject("artists")),
            genreCounts = countsFrom(o.optJSONObject("genres")),
            trackPlays = remapped(tracksFrom(o.optJSONArray("tracks")), target),
            moodPoints = moodsFrom(o.optJSONArray("moods")),
        )
        synchronized(lock) {
            pendingMs = 0L
            save(s)
            _state.value = s
        }
    }

    private fun remapped(map: Map<Long, TrackPlayCount>, target: (Long) -> Long?): Map<Long, TrackPlayCount> {
        val out = LinkedHashMap<Long, TrackPlayCount>()
        for ((id, t) in map) {
            val new = target(id) ?: continue
            val same = out[new]
            out[new] = t.copy(
                id = new,
                count = t.count + (same?.count ?: 0),
                lastPlayedAt = maxOf(t.lastPlayedAt, same?.lastPlayedAt ?: 0L),
            )
        }
        return out
    }

    fun reset() {
        synchronized(lock) {
            pendingMs = 0L
            prefs.edit().clear().apply()
            _state.value = ListeningStats()
        }
    }

    private fun load(): ListeningStats = runCatching {
        val totalPlays = prefs.getInt(KEY_TOTAL_PLAYS, 0)
        val totalMs = prefs.getLong(KEY_TOTAL_MS, 0L)

        fun obj(key: String) = prefs.getString(key, null)?.let { JSONObject(it) }
        fun arr(key: String) = prefs.getString(key, null)?.let { JSONArray(it) }
        ListeningStats(
            totalPlays, totalMs, countsFrom(obj(KEY_ARTISTS)), countsFrom(obj(KEY_GENRES)),
            tracksFrom(arr(KEY_TRACKS)), moodsFrom(arr(KEY_MOODS)),
        )
    }.getOrDefault(ListeningStats())

    private fun save(stats: ListeningStats) {
        val artistsObj = JSONObject()
        stats.artistCounts.entries.sortedByDescending { it.value }.take(MAX_ARTISTS).forEach { (k, v) ->
            artistsObj.put(k, v)
        }
        val genresObj = JSONObject()
        stats.genreCounts.forEach { (k, v) -> genresObj.put(k, v) }

        prefs.edit()
            .putInt(KEY_TOTAL_PLAYS, stats.totalPlays)
            .putLong(KEY_TOTAL_MS, stats.totalListeningMs)
            .putString(KEY_ARTISTS, artistsObj.toString())
            .putString(KEY_GENRES, genresObj.toString())
            .putString(KEY_TRACKS, tracksJson(stats).toString())
            .putString(KEY_MOODS, moodsJson(stats).toString())
            .apply()
    }

    private fun countsFrom(o: JSONObject?): Map<String, Int> = buildMap {
        o?.keys()?.forEach { k -> put(k, o.optInt(k, 0)) }
    }

    private fun tracksFrom(arr: JSONArray?): Map<Long, TrackPlayCount> = buildMap {
        // Starší záznamy čas posledního přehrání nemají; vznikly nedávno, proto se berou jako čerstvé
        val now = System.currentTimeMillis()
        for (i in 0 until (arr?.length() ?: 0)) {
            val o = arr?.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            put(id, TrackPlayCount(id, o.optString("title"), o.optString("artist"), o.optInt("count", 1), o.optLong("last", now)))
        }
    }

    private fun moodsFrom(arr: JSONArray?): List<MoodPoint> = buildList {
        for (i in 0 until (arr?.length() ?: 0)) {
            val o = arr?.optJSONObject(i) ?: continue
            add(MoodPoint(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optInt("p", 1)))
        }
    }

    private fun tracksJson(s: ListeningStats) = JSONArray().apply {
        s.trackPlays.values.forEach { t ->
            put(
                JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist)
                    .put("count", t.count).put("last", t.lastPlayedAt),
            )
        }
    }

    private fun moodsJson(s: ListeningStats) = JSONArray().apply {
        s.moodPoints.forEach { m -> put(JSONObject().put("x", m.x.toDouble()).put("y", m.y.toDouble()).put("p", m.plays)) }
    }

    private companion object {
        /** Častější zápis by zbytečně budil úložiště a vybíjel baterii. */
        const val FLUSH_MS = 15_000L
        const val PREFS_NAME = "listening_stats"
        const val KEY_TOTAL_PLAYS = "total_plays"
        const val KEY_TOTAL_MS = "total_ms"
        const val KEY_ARTISTS = "artists"
        const val KEY_GENRES = "genres"
        const val KEY_TRACKS = "tracks"
        const val KEY_MOODS = "moods"
        const val MAX_ARTISTS = 150
        const val MAX_TRACKS = 2_000
        const val MAX_MOOD_BUCKETS = 121
    }
}
