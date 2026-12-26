package cz.musicsquare.data

import cz.musicsquare.R
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.stats.TrackPlayCount

/** Playlisty, které se skládají samy podle poslechu a data přidání. */
enum class SmartPlaylist(val titleRes: Int) {
    MostPlayed(R.string.smart_most_played),
    LongUnplayed(R.string.smart_long_unplayed),
    RecentlyAdded(R.string.smart_recently_added);

    val key: String get() = PREFIX + name

    /**
     * @param tracks skladby v knihovně
     * @param plays počty přehrání ze statistik
     * @param addedOrder čísla skladeb od naposledy přidané
     */
    fun select(
        tracks: List<TrackEntity>,
        plays: Map<Long, TrackPlayCount>,
        addedOrder: List<Long>,
        now: Long = System.currentTimeMillis(),
    ): List<TrackEntity> = when (this) {
        MostPlayed -> tracks.filter { it.id in plays }
            .sortedWith(compareByDescending<TrackEntity> { plays.getValue(it.id).count }.thenByDescending { plays.getValue(it.id).lastPlayedAt })
            .take(LIMIT)
        // Nejdřív dřívější oblíbenci (nejdéle nehraní), pak skladby, které ještě nehrály
        LongUnplayed -> tracks.filter { (plays[it.id]?.lastPlayedAt ?: 0L) < now - UNPLAYED_MS }
            .sortedWith(compareBy<TrackEntity> { if (it.id in plays) 0 else 1 }.thenBy { plays[it.id]?.lastPlayedAt ?: 0L }.thenBy { it.dateModified })
            .take(LIMIT)
        RecentlyAdded -> tracks.associateBy { it.id }.let { byId -> addedOrder.mapNotNull { byId[it] } }.take(LIMIT)
    }

    companion object {
        const val PREFIX = "smart:"
        private const val LIMIT = 100
        private const val UNPLAYED_MS = 30L * 24 * 60 * 60 * 1000

        fun of(key: String): SmartPlaylist? = entries.firstOrNull { it.key == key }
    }
}
