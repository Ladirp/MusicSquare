package cz.musicsquare.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Size
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import cz.musicsquare.playback.isNasId
import cz.musicsquare.playback.isRadioId
import cz.musicsquare.playback.trackIdOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ve službě: při změně skladby nebo přehrávání překreslí widget (včetně obalu). */
class WidgetUpdater(
    private val context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
) : Player.Listener {

    private var coverFor: String? = null
    private var cover: Bitmap? = null
    private var job: Job? = null

    fun start() {
        player.addListener(this)
        push()
    }

    fun stop() {
        player.removeListener(this)
        // Po ukončení služby ukázat ikonu Přehrát
        if (PlayerWidget.hasWidgets(context)) {
            val i = PlayerWidget.WidgetState.load(context)
            PlayerWidget.push(context, i.copy(playing = false), cover)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
            )
        ) push()
    }

    private fun push() {
        if (!PlayerWidget.hasWidgets(context)) return
        val item = player.currentMediaItem
        val md = player.mediaMetadata
        val radio = isRadioId(item?.mediaId)
        val title = (if (radio) md.title?.toString()?.ifBlank { null } ?: md.artist else md.title ?: md.displayTitle)?.toString().orEmpty()
        val artist = md.artist?.toString().orEmpty()
        val info = PlayerWidget.Info(title, if (radio && title == artist) "" else artist, player.playWhenReady)
        val key = item?.mediaId
        if (key != null && key == coverFor) {
            PlayerWidget.push(context, info, cover)
            return
        }
        PlayerWidget.push(context, info, null)
        job?.cancel()
        job = scope.launch {
            val bmp = withContext(Dispatchers.IO) { loadCover(item?.mediaId, md) }
            coverFor = key
            cover = bmp
            PlayerWidget.push(context, info.copy(playing = player.playWhenReady), bmp)
        }
    }

    private fun loadCover(mediaId: String?, md: MediaMetadata): Bitmap? = runCatching {
        md.artworkData?.let { data ->
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, opts)
            var sample = 1
            while (opts.outWidth / (sample * 2) >= SIZE && opts.outHeight / (sample * 2) >= SIZE) sample *= 2
            return@runCatching BitmapFactory.decodeByteArray(
                data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }
        if (isRadioId(mediaId) || isNasId(mediaId)) return@runCatching null
        val id = trackIdOf(mediaId) ?: return@runCatching null
        val uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        context.contentResolver.loadThumbnail(uri, Size(SIZE, SIZE), null)
    }.getOrNull()

    private companion object {
        const val SIZE = 256
    }
}
