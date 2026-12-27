package cz.musicsquare.data

import android.content.Context
import cz.musicsquare.alarm.AlarmStore
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.settings.HiddenStore
import cz.musicsquare.data.settings.PlacementStore
import cz.musicsquare.data.settings.PlaylistStore
import cz.musicsquare.data.settings.Playlists
import cz.musicsquare.data.stats.ListeningStatsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.abs

/**
 * Device-independent description of a track used inside version 2 backups so playlists,
 * favorites, manual placements, hidden items, alarms and stats can be matched on another phone.
 */
data class TrackRef(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
)

fun TrackEntity.toRef(): TrackRef = TrackRef(
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    fileName = "",
    sizeBytes = sizeBytes,
)

object TrackRefJson {
    fun write(refs: Map<Long, TrackRef>): JSONObject = JSONObject().apply {
        refs.forEach { (id, r) ->
            put(
                id.toString(),
                JSONObject()
                    .put("t", r.title)
                    .put("a", r.artist)
                    .put("al", r.album)
                    .put("d", r.durationMs)
                    .put("f", r.fileName)
                    .put("s", r.sizeBytes),
            )
        }
    }

    fun read(obj: JSONObject): Map<Long, TrackRef> = buildMap {
        obj.keys().forEach { k ->
            val id = k.toLongOrNull() ?: return@forEach
            val o = obj.optJSONObject(k) ?: return@forEach
            val title = o.optString("t").trim()
            if (title.isEmpty()) return@forEach
            put(
                id,
                TrackRef(
                    title = title,
                    artist = o.optString("a").trim(),
                    album = o.optString("al").trim(),
                    durationMs = o.optLong("d", 0L),
                    fileName = o.optString("f").trim(),
                    sizeBytes = o.optLong("s", 0L),
                ),
            )
        }
    }
}

object TrackMatcher {
    private const val DURATION_TOLERANCE_MS = 2_500L

    private fun norm(s: String): String = s.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun titleArtistKey(r: TrackRef): String = "${norm(r.artist)}|${norm(r.title)}"

    /**
     * Maps backup track IDs to local MediaStore track IDs by exact size+duration+title,
     * then artist+title+duration, then artist+title.
     */
    fun match(refs: Map<Long, TrackRef>, device: Map<Long, TrackRef>): Map<Long, Long> {
        if (refs.isEmpty() || device.isEmpty()) return emptyMap()

        val byKey = device.entries.groupBy { titleArtistKey(it.value) }
        val byTitle = device.entries.groupBy { norm(it.value.title) }
        val result = LinkedHashMap<Long, Long>()

        for ((oldId, ref) in refs) {
            val exactCandidates = byKey[titleArtistKey(ref)].orEmpty()
            val match = exactCandidates.firstOrNull { (_, d) ->
                ref.sizeBytes > 0 && d.sizeBytes == ref.sizeBytes &&
                    (ref.durationMs <= 0 || abs(d.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS)
            } ?: exactCandidates.firstOrNull { (_, d) ->
                ref.durationMs > 0 && abs(d.durationMs - ref.durationMs) <= DURATION_TOLERANCE_MS
            } ?: exactCandidates.singleOrNull()
                ?: byTitle[norm(ref.title)].orEmpty().firstOrNull { (_, d) ->
                    ref.durationMs > 0 && d.durationMs > 0 &&
                        abs(d.durationMs - ref.durationMs) <= 1_000L &&
                        ref.sizeBytes > 0 && d.sizeBytes == ref.sizeBytes
                }
            if (match != null) result[oldId] = match.key
        }
        return result
    }
}

/**
 * Tracks restored from another phone whose audio files are not yet on this device.
 * They receive temporary negative IDs; whenever a library scan finds a matching file,
 * [sync] rewrites references across playlists, placements, hidden items, alarms and stats.
 */
class TrackLinks(
    context: Context,
    private val trackRepository: TrackRepository,
    private val playlistStore: PlaylistStore,
    private val hiddenStore: HiddenStore,
    private val placementStore: PlacementStore,
    private val alarmStore: AlarmStore,
    private val statsStore: ListeningStatsStore,
    @Suppress("unused") private val appScope: CoroutineScope,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    fun knownRefs(): Map<Long, TrackRef> {
        val raw = prefs.getString(KEY_REFS, null) ?: return emptyMap()
        return runCatching { TrackRefJson.read(JSONObject(raw)) }.getOrDefault(emptyMap())
    }

    /**
     * Registers missing backup tracks under stable negative IDs.
     * Returns mapping from original backup ID -> temporary negative ID.
     */
    fun addMissing(missing: Map<Long, TrackRef>): Map<Long, Long> {
        if (missing.isEmpty()) return emptyMap()
        val current = knownRefs().toMutableMap()
        var nextId = (current.keys.minOrNull()?.coerceAtMost(0L) ?: 0L) - 1L
        val byKey = current.entries.associate { titleArtistKey(it.value) to it.key }.toMutableMap()
        val mapped = LinkedHashMap<Long, Long>()

        for ((oldId, ref) in missing) {
            val k = titleArtistKey(ref)
            val existing = byKey[k]
            if (existing != null) {
                mapped[oldId] = existing
            } else {
                val negId = nextId--
                current[negId] = ref
                byKey[k] = negId
                mapped[oldId] = negId
            }
        }
        saveRefs(current)
        return mapped
    }

    /** Attempts to match any waiting negative-ID tracks against the current MediaStore library. */
    suspend fun sync() = mutex.withLock {
        val pending = knownRefs()
        if (pending.isEmpty()) return@withLock

        val device = withContext(Dispatchers.IO) {
            runCatching { trackRepository.deviceTracks() }.getOrDefault(emptyList())
        }
        if (device.isEmpty()) return@withLock

        val matched = TrackMatcher.match(pending, device.associate { it.id to it.toRef() })
        if (matched.isEmpty()) return@withLock

        val remap: (Long) -> Long? = { id -> matched[id] ?: id }
        playlistStore.remap(remap)
        hiddenStore.remap(remap)
        placementStore.remap(remap)
        statsStore.remap(remap)

        val alarmId = alarmStore.state.value.trackId
        if (alarmId in matched) {
            alarmStore.update { it.copy(trackId = matched.getValue(alarmId)) }
        }

        val remaining = pending.filterKeys { it !in matched }
        saveRefs(remaining)
    }

    private fun saveRefs(refs: Map<Long, TrackRef>) {
        if (refs.isEmpty()) {
            prefs.edit().remove(KEY_REFS).apply()
        } else {
            prefs.edit().putString(KEY_REFS, TrackRefJson.write(refs).toString()).apply()
        }
    }

    private fun titleArtistKey(r: TrackRef): String =
        "${r.artist.trim().lowercase()}|${r.title.trim().lowercase()}"

    companion object {
        private const val PREFS_NAME = "track_links"
        private const val KEY_REFS = "pending_refs"

        fun usedIds(
            playlists: Playlists,
            hidden: HiddenStore.Hidden,
            placementIds: Set<Long>,
            alarmTrackId: Long,
            statTrackIds: Set<Long>,
        ): Set<Long> = buildSet {
            addAll(playlists.favorites)
            playlists.lists.forEach { addAll(it.trackIds) }
            addAll(hidden.tracks.keys)
            addAll(placementIds)
            if (alarmTrackId != 0L) add(alarmTrackId)
            addAll(statTrackIds)
        }
    }
}
