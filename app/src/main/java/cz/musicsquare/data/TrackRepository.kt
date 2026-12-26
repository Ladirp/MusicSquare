package cz.musicsquare.data

import cz.musicsquare.data.db.TrackDao
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.scan.MediaStoreScanner
import cz.musicsquare.scan.MoodMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class TrackRepository(
    private val dao: TrackDao,
    private val scanner: MediaStoreScanner,
    private val hidden: cz.musicsquare.data.settings.HiddenStore,
    private val placement: cz.musicsquare.data.settings.PlacementStore,
) {
    private fun visible(all: List<TrackEntity>): List<TrackEntity> {
        val h = hidden.state.value
        val p = placement.state.value
        val shown = if (h.isEmpty) all else all.filterNot { h.isHidden(it) }
        return if (p.isEmpty()) shown else shown.map { cz.musicsquare.data.settings.PlacementStore.apply(it, p[it.id]) }
    }

    /** Skladby bez skrytých (ikona oka) – to vidí celá aplikace. */
    val tracks: Flow<List<TrackEntity>> =
        kotlinx.coroutines.flow.combine(dao.observeAll(), hidden.state, placement.state) { all, _, _ -> visible(all) }

    suspend fun getByIds(ids: List<Long>): List<TrackEntity> {
        if (ids.isEmpty()) return emptyList()
        val p = placement.state.value
        val byId = ids.chunked(500).flatMap { dao.getByIds(it) }
            .map { cz.musicsquare.data.settings.PlacementStore.apply(it, p[it.id]) }
            .associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    suspend fun getAll(): List<TrackEntity> = visible(dao.getAll())

    /** Hudba, která je právě teď v telefonu (přímo z MediaStore, i skrytá). */
    suspend fun deviceTracks(): List<TrackEntity> = withContext(Dispatchers.IO) { scanner.queryAudio() }

    /** Čísla skladeb od naposledy přidané do telefonu. */
    suspend fun recentlyAddedIds(): List<Long> = withContext(Dispatchers.IO) { scanner.recentlyAddedIds() }

    /** Všechny známé skladby včetně skrytých, bez ručního zařazení (pro zálohu). */
    suspend fun allKnownTracks(): List<TrackEntity> =
        (dao.getAll() + deviceTracks()).associateBy { it.id }.values.toList()

    /**
     * Porovná databázi s MediaStore: přidá nové skladby, odstraní smazané a změněné
     * soubory označí k nové analýze. Vrací počet skladeb ke zpracování.
     */
    suspend fun syncWithMediaStore(): Int = withContext(Dispatchers.IO) {
        val fromStore = scanner.queryAudio()
        val existing = dao.getAll().associateBy { it.id }
        val storeIds = HashSet<Long>(fromStore.size)
        val toUpsert = ArrayList<TrackEntity>()
        for (t in fromStore) {
            storeIds += t.id
            val old = existing[t.id]
            when {
                old == null -> toUpsert += t
                old.dateModified != t.dateModified || old.sizeBytes != t.sizeBytes -> toUpsert += t
                old.title != t.title || old.artist != t.artist || old.album != t.album ->
                    toUpsert += old.copy(title = t.title, artist = t.artist, album = t.album, albumId = t.albumId)
            }
        }
        val removed = existing.keys.filter { it !in storeIds }
        if (removed.isNotEmpty()) removed.chunked(500).forEach { dao.deleteByIds(it) }
        if (toUpsert.isNotEmpty()) toUpsert.chunked(500).forEach { dao.upsertAll(it) }
        dao.getUnanalyzed().size
    }

    /**
     * Přidá do knihovny skladbu, která už je v MediaStore (např. přijatou od jiného telefonu),
     * a umožní k ní rovnou doplnit rozbor zvuku. Vrací uloženou skladbu, nebo null.
     */
    suspend fun addFromMediaStore(id: Long, transform: (TrackEntity) -> TrackEntity): TrackEntity? =
        withContext(Dispatchers.IO) {
            val t = scanner.queryById(id) ?: return@withContext null
            transform(t).also { dao.upsert(it) }
        }

    suspend fun getUnanalyzed(): List<TrackEntity> = dao.getUnanalyzed()

    suspend fun save(track: TrackEntity) = dao.upsert(track)

    suspend fun isEmpty(): Boolean = dao.count() == 0

    suspend fun remove(id: Long) = dao.deleteByIds(listOf(id))

    /** Přepočítá X/Y všech skladeb (percentilová normalizace přes celou knihovnu). */
    suspend fun recomputeMoodCoordinates() = withContext(Dispatchers.Default) {
        val all = dao.getAll()
        val coords = MoodMapper.computeLibraryCoordinates(all)
        dao.updateAllCoords(coords)
    }

    companion object {
        /** Seřadí skladby podle euklidovské vzdálenosti od bodu (x, y) ve zvoleném čtverci. */
        fun nearestTo(
            tracks: List<TrackEntity>,
            x: Float,
            y: Float,
            limit: Int = 100,
            kind: SquareKind = SquareKind.Mood,
        ): List<TrackEntity> =
            tracks.asSequence()
                .filter { kind.isPlaced(it) }
                .sortedBy { t ->
                    val dx = kind.xOf(t) - x
                    val dy = kind.yOf(t) - y
                    dx * dx + dy * dy
                }
                .take(limit)
                .toList()
    }
}
