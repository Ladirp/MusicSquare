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
                )
                val map = cur.trackPlays.toMutableMap()
                map[trackId] = updated
                if (map.size > MAX_TRACKS) {
                    val oldest = map.entries.minByOrNull { it.value.count }?.key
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
                totalListeningMs = cur.totalListeningMs + listenedMs.coerceAtLeast(0L),
                artistCounts = newArtists,
                genreCounts = newGenres,
                trackPlays = newTracks,
                moodPoints = newMoods,
            )
            save(next)
            _state.value = next
        }
    }

    /** Adds incremental active playback time without bumping the play counter. */
    fun addListeningTime(deltaMs: Long) {
        if (deltaMs <= 0L) return
        synchronized(lock) {
            val cur = _state.value
            val next = cur.copy(totalListeningMs = cur.totalListeningMs + deltaMs.coerceAtMost(60_000L))
            prefs.edit().putLong(KEY_TOTAL_MS, next.totalListeningMs).apply()
            _state.value = next
        }
    }

    fun reset() {
        synchronized(lock) {
            prefs.edit().clear().apply()
            _state.value = ListeningStats()
        }
    }

    private fun load(): ListeningStats = runCatching {
        val totalPlays = prefs.getInt(KEY_TOTAL_PLAYS, 0)
        val totalMs = prefs.getLong(KEY_TOTAL_MS, 0L)

        val artists = mutableMapOf<String, Int>()
        prefs.getString(KEY_ARTISTS, null)?.let { raw ->
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> artists[k] = obj.optInt(k, 0) }
        }

        val genres = mutableMapOf<String, Int>()
        prefs.getString(KEY_GENRES, null)?.let { raw ->
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> genres[k] = obj.optInt(k, 0) }
        }

        val tracks = mutableMapOf<Long, TrackPlayCount>()
        prefs.getString(KEY_TRACKS, null)?.let { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", -1L)
                if (id < 0) continue
                tracks[id] = TrackPlayCount(
                    id = id,
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    count = o.optInt("count", 1),
                )
            }
        }

        val moods = mutableListOf<MoodPoint>()
        prefs.getString(KEY_MOODS, null)?.let { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                moods += MoodPoint(
                    x = o.optDouble("x", 0.0).toFloat(),
                    y = o.optDouble("y", 0.0).toFloat(),
                    plays = o.optInt("p", 1),
                )
            }
        }

        ListeningStats(totalPlays, totalMs, artists, genres, tracks, moods)
    }.getOrDefault(ListeningStats())

    private fun save(stats: ListeningStats) {
        val artistsObj = JSONObject()
        stats.artistCounts.entries.sortedByDescending { it.value }.take(MAX_ARTISTS).forEach { (k, v) ->
            artistsObj.put(k, v)
        }
        val genresObj = JSONObject()
        stats.genreCounts.forEach { (k, v) -> genresObj.put(k, v) }

        val tracksArr = JSONArray()
        stats.trackPlays.values.forEach { t ->
            tracksArr.put(JSONObject().put("id", t.id).put("title", t.title).put("artist", t.artist).put("count", t.count))
        }

        val moodsArr = JSONArray()
        stats.moodPoints.forEach { m ->
            moodsArr.put(JSONObject().put("x", m.x.toDouble()).put("y", m.y.toDouble()).put("p", m.plays))
        }

        prefs.edit()
            .putInt(KEY_TOTAL_PLAYS, stats.totalPlays)
            .putLong(KEY_TOTAL_MS, stats.totalListeningMs)
            .putString(KEY_ARTISTS, artistsObj.toString())
            .putString(KEY_GENRES, genresObj.toString())
            .putString(KEY_TRACKS, tracksArr.toString())
            .putString(KEY_MOODS, moodsArr.toString())
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "listening_stats"
        const val KEY_TOTAL_PLAYS = "total_plays"
        const val KEY_TOTAL_MS = "total_ms"
        const val KEY_ARTISTS = "artists"
        const val KEY_GENRES = "genres"
        const val KEY_TRACKS = "tracks"
        const val KEY_MOODS = "moods"
        const val MAX_ARTISTS = 150
        const val MAX_TRACKS = 200
        const val MAX_MOOD_BUCKETS = 121
    }
}
