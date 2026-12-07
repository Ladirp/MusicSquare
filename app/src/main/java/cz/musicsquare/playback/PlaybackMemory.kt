package cz.musicsquare.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.radio.RadioStation
import org.json.JSONArray
import org.json.JSONObject

/**
 * Zapamatování fronty a pozice přehrávání, aby po zavření a novém otevření aplikace
 * šlo pokračovat tam, kde uživatel skončil.
 */
class PlaybackMemory(context: Context, private val tracks: TrackRepository) {
    private val prefs = context.applicationContext.getSharedPreferences("playback_memory", Context.MODE_PRIVATE)

    /** Uloží aktuální frontu, skladbu a pozici (volá se z hlavního vlákna služby). */
    fun save(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) {
            prefs.edit().remove(KEY).apply()
            return
        }
        val current = player.currentMediaItemIndex.coerceIn(0, count - 1)
        // Velké fronty ořízneme kolem aktuální skladby
        val from = (current - MAX_ITEMS / 2).coerceAtLeast(0)
        val to = (from + MAX_ITEMS).coerceAtMost(count)
        val items = JSONArray()
        for (i in from until to) {
            val item = player.getMediaItemAt(i)
            val o = JSONObject().put("id", item.mediaId)
            if (isRadioId(item.mediaId)) {
                val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri
                o.put("uri", uri?.toString().orEmpty())
                o.put("name", item.mediaMetadata.artist?.toString().orEmpty())
                o.put("art", item.mediaMetadata.artworkUri?.toString().orEmpty())
                o.put("hls", item.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8)
            } else if (isNasId(item.mediaId)) {
                o.put("name", item.mediaMetadata.displayTitle?.toString().orEmpty())
                o.put("album", item.mediaMetadata.albumTitle?.toString().orEmpty())
            }
            items.put(o)
        }
        val state = JSONObject()
            .put("items", items)
            .put("index", current - from)
            .put("position", if (isRadioId(player.currentMediaItem?.mediaId)) 0L else player.currentPosition.coerceAtLeast(0))
            .put("shuffle", player.shuffleModeEnabled)
            .put("repeat", player.repeatMode)
        prefs.edit().putString(KEY, state.toString()).apply()
    }

    data class Restored(
        val items: MediaSession.MediaItemsWithStartPosition,
        val shuffle: Boolean,
        val repeatMode: Int,
    )

    /** Načte uloženou frontu. Smazané skladby se přeskočí. */
    suspend fun restore(): Restored? = runCatching {
        val state = JSONObject(prefs.getString(KEY, null) ?: return null)
        val arr = state.getJSONArray("items")
        val savedIndex = state.optInt("index", 0)
        val ids = (0 until arr.length()).map { arr.getJSONObject(it) }
        val trackIds = ids.mapNotNull { o -> o.getString("id").takeUnless { isRadioId(it) || isNasId(it) }?.let { trackIdOf(it) } }
        val byId = tracks.getByIds(trackIds).associateBy { it.id }
        var index = 0
        val items = ids.mapIndexedNotNull { i, o ->
            val id = o.getString("id")
            val item = if (isRadioId(id)) {
                val url = o.optString("uri")
                if (url.isBlank()) null else RadioStation(
                    uuid = id.removePrefix(RADIO_PREFIX),
                    name = o.optString("name"),
                    url = url,
                    favicon = o.optString("art"),
                    hls = o.optBoolean("hls"),
                ).toMediaItem()
            } else if (isNasId(id)) {
                nasMediaItem(
                    android.net.Uri.parse(id.removePrefix(NAS_PREFIX)),
                    o.optString("name").ifBlank { null },
                    o.optString("album").ifBlank { null },
                )
            } else trackIdOf(id)?.let { byId[it] }?.toMediaItem()
            if (item != null && i <= savedIndex) index = i
            item
        }
        if (items.isEmpty()) return null
        // index v seznamu bez vynechaných položek
        val kept = ids.take(index + 1).count { o ->
            val id = o.getString("id")
            if (isNasId(id)) true else if (isRadioId(id)) o.optString("uri").isNotBlank() else trackIdOf(id)?.let { byId[it] } != null
        }
        val startIndex = (kept - 1).coerceIn(0, items.lastIndex)
        val position = if (index == savedIndex) state.optLong("position", 0L) else 0L
        Restored(
            MediaSession.MediaItemsWithStartPosition(items, startIndex, if (position > 0) position else C.TIME_UNSET),
            state.optBoolean("shuffle"),
            state.optInt("repeat", Player.REPEAT_MODE_OFF),
        )
    }.getOrNull()

    private companion object {
        const val KEY = "state"
        const val MAX_ITEMS = 300
    }
}
