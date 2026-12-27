package cz.musicsquare.data

import cz.musicsquare.R
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.stats.TrackPlayCount

/**
 * Built-in smart playlists generated dynamically from listening statistics and MediaStore metadata.
 */
enum class SmartPlaylist(val key: String, val titleRes: Int) {
    MostPlayed("smart:most_played", R.string.smart_most_played),
    LongUnplayed("smart:long_unplayed", R.string.smart_long_unplayed),
    RecentlyAdded("smart:recently_added", R.string.smart_recently_added);

    fun select(
        tracks: List<TrackEntity>,
        plays: Map<Long, TrackPlayCount>,
        addedOrder: List<Long>,
        limit: Int = DEFAULT_LIMIT,
    ): List<TrackEntity> {
        if (tracks.isEmpty()) return emptyList()
        return when (this) {
            MostPlayed -> {
                val byId = tracks.associateBy { it.id }
                plays.values
                    .asSequence()
                    .filter { it.count > 0 && it.id in byId }
                    .sortedWith(compareByDescending<TrackPlayCount> { it.count }.thenByDescending { it.lastPlayedAt })
                    .mapNotNull { byId[it.id] }
                    .take(limit)
                    .toList()
            }
            LongUnplayed -> {
                val cutoffMs = System.currentTimeMillis() - LONG_UNPLAYED_DAYS * 86_400_000L
                tracks.asSequence()
                    .filter { t ->
                        val info = plays[t.id]
                        info == null || info.lastPlayedAt in 1L..cutoffMs
                    }
                    .sortedBy { t -> plays[t.id]?.lastPlayedAt ?: 0L }
                    .take(limit)
                    .toList()
            }
            RecentlyAdded -> {
                if (addedOrder.isEmpty()) return emptyList()
                val byId = tracks.associateBy { it.id }
                addedOrder.asSequence()
                    .mapNotNull { byId[it] }
                    .take(limit)
                    .toList()
            }
        }
    }

    companion object {
        private const val DEFAULT_LIMIT = 50
        private const val LONG_UNPLAYED_DAYS = 30L

        fun of(key: String?): SmartPlaylist? = entries.firstOrNull { it.key == key }
    }
}
