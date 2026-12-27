package cz.musicsquare.data

import android.content.Context
import cz.musicsquare.alarm.AlarmScheduler
import cz.musicsquare.alarm.AlarmStore
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.settings.HiddenStore
import cz.musicsquare.data.settings.PlacementStore
import cz.musicsquare.data.settings.PlaylistStore
import cz.musicsquare.data.stats.ListeningStatsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

fun TrackEntity.toRef() = TrackRef(title, artist, album, durationMs, sizeBytes, relativePath)

/** Popisy skladeb jako JSON (číslo skladby → popis); stejný tvar má soubor zálohy i [TrackLinks]. */
object TrackRefJson {
    fun write(refs: Map<Long, TrackRef>): JSONObject = JSONObject().apply {
        refs.forEach { (id, r) ->
            put(
                id.toString(),
                JSONObject()
                    .put("title", r.title)
                    .put("artist", r.artist)
                    .put("album", r.album)
                    .put("durationMs", r.durationMs)
                    .put("sizeBytes", r.sizeBytes)
                    .put("path", r.path),
            )
        }
    }

    fun read(obj: JSONObject): Map<Long, TrackRef> = buildMap {
        obj.keys().forEach { k ->
            val id = k.toLongOrNull() ?: return@forEach
            val o = obj.optJSONObject(k) ?: return@forEach
            put(
                id,
                TrackRef(
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("durationMs"),
                    sizeBytes = o.optLong("sizeBytes"),
                    path = o.optString("path"),
                ),
            )
        }
    }
}

/**
 * Drží playlisty, skryté skladby, ruční zařazení, budík a statistiky u správných skladeb.
 *
 * Ukládají se podle čísla skladby v MediaStore, a to je v každém telefonu jiné. Proto si aplikace
 * vede i popis použitých skladeb (track_refs.json). Automatická záloha Androidu ho přenese do nového
 * telefonu, kde se podle něj čísla jednou přepíšou. Skladba, která v telefonu (zatím) není, dostane
 * záporné číslo: nikde se nezobrazuje, a jakmile se v telefonu objeví, sama se zase připojí.
 */
class TrackLinks(
    context: Context,
    private val tracks: TrackRepository,
    private val playlists: PlaylistStore,
    private val hidden: HiddenStore,
    private val placement: PlacementStore,
    private val alarm: AlarmStore,
    private val stats: ListeningStatsStore,
    private val scope: CoroutineScope,
    private val main: CoroutineDispatcher = Dispatchers.Main,
) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, "track_refs.json")

    /** Do zálohy Androidu nepatří: když chybí a [file] existuje, data přišla z jiného telefonu. */
    private val marker = File(appContext.noBackupFilesDir, "track_refs_local")

    private val mutex = Mutex()
    private var refs: Map<Long, TrackRef>? = null
    private var observing = false

    /** Připojí skladby podle popisu. Volat po udělení oprávnění k hudbě a po prohledání telefonu. */
    suspend fun sync() = withContext(Dispatchers.IO) {
        val ready = mutex.withLock { relink() }
        if (ready) observeOnce()
    }

    /** Popis skladeb, které v telefonu nejsou (pro zálohu do souboru). */
    suspend fun knownRefs(): Map<Long, TrackRef> = withContext(Dispatchers.IO) { mutex.withLock { load() } }

    /** Přidá skladby ze zálohy, které v telefonu nejsou; vrátí jejich dočasná (záporná) čísla. */
    suspend fun addMissing(missing: Map<Long, TrackRef>): Map<Long, Long> = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Soubor vzniká až tady, ne přenosem z jiného telefonu
            if (!file.exists()) marker.createNewFile()
            val current = load()
            var next = minOf(0L, current.keys.minOrNull() ?: 0L)
            val ids = missing.mapValues { --next }
            if (ids.isNotEmpty()) save(current + ids.map { (old, new) -> new to missing.getValue(old) })
            ids
        }
    }

    private suspend fun relink(): Boolean {
        val device = tracks.deviceTracks().associate { it.id to it.toRef() }
        // Prázdný telefon: hudba se teprve kopíruje, zkusí se to příště
        if (device.isEmpty()) return false
        val current = load()
        val restored = !marker.exists() && file.exists()
        val lost = if (restored) current else current.filterKeys { it !in device }
        val found = TrackMatcher.match(lost, device)
        if (restored || found.isNotEmpty()) {
            var next = minOf(0L, current.keys.minOrNull() ?: 0L)
            val waiting = if (!restored) emptyMap() else (lost.keys - found.keys).associateWith { if (it < 0) it else --next }
            // Čísla bez popisu by v novém telefonu patřila cizím skladbám, proto se zahodí
            fun target(id: Long): Long? = found[id] ?: waiting[id] ?: id.takeUnless { restored }
            withContext(main) {
                playlists.remap(::target)
                hidden.remap(::target)
                placement.remap(::target)
                stats.remap(::target)
                val a = alarm.state.value
                if (a.trackId != 0L && target(a.trackId) != a.trackId) {
                    alarm.update { it.copy(trackId = target(a.trackId) ?: 0L) }
                }
                if (restored) AlarmScheduler.reschedule(appContext, alarm.state.value)
            }
            save(buildMap { current.forEach { (id, r) -> target(id)?.let { put(it, device[it] ?: r) } } })
        } else if (!file.exists()) {
            save(current)
        }
        if (!marker.exists()) marker.createNewFile()
        return true
    }

    private fun observeOnce() {
        synchronized(this) {
            if (observing) return
            observing = true
        }
        scope.launch {
            combine(playlists.state, hidden.state, placement.state, alarm.state, stats.state) { p, h, pl, a, s ->
                usedIds(p, h, pl.keys, a.trackId, s.trackPlays.keys)
            }.distinctUntilChanged().collectLatest { used ->
                delay(SAVE_DELAY_MS)
                runCatching { remember(used) }
            }
        }
    }

    private suspend fun remember(used: Set<Long>) = withContext(Dispatchers.IO) {
        val known = tracks.getByIds(used.filter { it > 0 }).associate { it.id to it.toRef() }
        mutex.withLock {
            val current = load()
            // Záporná čísla (skladby čekající na připojení) se nikdy neodstraňují
            val updated = current.filterKeys { it < 0 } +
                used.mapNotNull { id -> (known[id] ?: current[id])?.let { id to it } }
            if (updated != current) save(updated)
        }
    }

    private fun load(): Map<Long, TrackRef> = refs ?: runCatching {
        if (file.exists()) TrackRefJson.read(JSONObject(file.readText())) else emptyMap()
    }.getOrDefault(emptyMap()).also { refs = it }

    private fun save(map: Map<Long, TrackRef>) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(TrackRefJson.write(map).toString())
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        refs = map
    }

    companion object {
        private const val SAVE_DELAY_MS = 3_000L

        /** Čísla všech skladeb, na které něco odkazuje. */
        fun usedIds(
            p: cz.musicsquare.data.settings.Playlists,
            h: HiddenStore.Hidden,
            placed: Set<Long>,
            alarmTrack: Long,
            played: Set<Long>,
        ): Set<Long> = buildSet {
            addAll(p.favorites)
            p.lists.forEach { addAll(it.trackIds) }
            addAll(h.tracks.keys)
            addAll(placed)
            addAll(played)
            if (alarmTrack != 0L) add(alarmTrack)
        }
    }
}
