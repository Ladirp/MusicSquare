package cz.musicsquare.playback

import cz.musicsquare.str

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.IOException
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import cz.musicsquare.MainActivity
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.R
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

/**
 * Služba pro přehrávání na pozadí.
 *  - ExoPlayer s FFmpeg rozšířením (Jellyfin media3-ffmpeg-decoder) – načítá se automaticky
 *    přes DefaultRenderersFactory v režimu EXTENSION_RENDERER_MODE_PREFER.
 *  - MediaLibrarySession => notifikace, zamčená obrazovka, Bluetooth (AVRCP) a Android Auto.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val container get() = (application as MusicSquareApp).container

    override fun onCreate() {
        super.onCreate()

        // Vlastní audio sink s procesorem pro rozšíření sterea („prostorový zvuk“)
        val widener = container.effectsManager.stereoWidener
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): androidx.media3.exoplayer.audio.AudioSink =
                androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf<androidx.media3.common.audio.AudioProcessor>(widener))
                    .build()
        }
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)

        // WMA: ExoPlayer nezná kontejner ASF, proto se soubor při otevření převede přes LibVLC na WAV.
        // ResolvingDataSource běží na vlákně načítání, takže blokující převod nebrzdí UI.
        val transcoder = container.wmaTranscoder
        // Adresy smb:// (NAS) čte vlastní zdroj, ostatní výchozí.
        val baseFactory = cz.musicsquare.nas.NasAwareDataSource.Factory(container.nasClient, DefaultDataSource.Factory(this))
        val dataSourceFactory = ResolvingDataSource.Factory(baseFactory) { spec ->
            if (transcoder.isWma(spec.uri)) {
                val converted = transcoder.convertBlocking(spec.uri)
                    ?: throw IOException(str(R.string.wma_failed))
                spec.withUri(converted)
            } else spec
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pauza po odpojení sluchátek
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        // Vlastní, stabilní audio session => ekvalizér je připojen od první skladby
        val audioSessionId = Util.generateAudioSessionIdV21(this)
        player.audioSessionId = audioSessionId
        container.effectsManager.attach(audioSessionId)

        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )

        // Pokračování tam, kde uživatel skončil: uložená fronta se připraví (bez spuštění)
        val memory = container.playbackMemory
        serviceScope.launch {
            if (player.mediaItemCount == 0) {
                memory.restore()?.let { r ->
                    if (player.mediaItemCount == 0) {
                        player.setMediaItems(r.items.mediaItems, r.items.startIndex, r.items.startPositionMs)
                        player.shuffleModeEnabled = r.shuffle
                        player.repeatMode = r.repeatMode
                    }
                }
            }
            restored = true
        }
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (restored && events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) memory.save(p)
            }
        })
        // Průběžné ukládání pozice během přehrávání
        serviceScope.launch {
            while (true) {
                kotlinx.coroutines.delay(10_000)
                if (restored && player.isPlaying) memory.save(player)
            }
        }
    }

    /** Uložená fronta je načtená (do té doby se nic nepřepisuje). */
    private var restored = false

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        session?.player?.let { if (restored) container.playbackMemory.save(it) }
        container.effectsManager.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        serviceScope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Strom procházení pro Android Auto / Bluetooth / jiné přehrávače
    // ------------------------------------------------------------------

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(browsableFolder(ROOT_ID, "SquarePlayer"), params))

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            if (mediaId == RADIO_FOLDER_ID) return@future LibraryResult.ofItem(browsableFolder(RADIO_FOLDER_ID, str(R.string.fav_radios)), null)
            radioFromFavorites(mediaId)?.let { return@future LibraryResult.ofItem(it, null) }
            val folder = FOLDERS.firstOrNull { it.id == mediaId }
            if (folder != null) return@future LibraryResult.ofItem(browsableFolder(folder.id, str(folder.title)), null)
            val track = trackIdOf(mediaId)?.let { container.trackRepository.getByIds(listOf(it)).firstOrNull() }
            if (track != null) LibraryResult.ofItem(track.toMediaItem(mediaId), null)
            else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val items: List<MediaItem> = if (parentId == ROOT_ID) {
                FOLDERS.map { browsableFolder(it.id, str(it.title), it.subtitle?.let { s -> str(s) }) } +
                    browsableFolder(RADIO_FOLDER_ID, str(R.string.fav_radios), str(R.string.internet_radios))
            } else if (parentId == RADIO_FOLDER_ID) {
                container.radioRepository.favorites.value.map { it.toMediaItem() }
            } else {
                childrenOf(parentId).map { it.toMediaItem("$parentId|${it.id}") }
            }
            val from = (page * pageSize).coerceAtMost(items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params)
        }

        /** Obnovení přehrávání ze systému (např. tlačítko Play na sluchátkách po restartu). */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            container.playbackMemory.restore()?.items
                ?: throw UnsupportedOperationException("Není co obnovit")
        }

        /** Převede ID z ovladače (aplikace, Auto, Bluetooth) na přehratelné položky. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future {
            val radios = mediaItems.mapNotNull { it.resolveRadio() ?: it.resolveNas() ?: radioFromFavorites(it.mediaId) }
            if (radios.isNotEmpty()) return@future radios.toMutableList()
            val ids = mediaItems.mapNotNull { trackIdOf(it.mediaId) }
            container.trackRepository.getByIds(ids).map { it.toMediaItem() }.toMutableList()
        }

        /** Výběr jedné skladby v Android Auto spustí celou složku od této skladby. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            val single = mediaItems.singleOrNull()?.mediaId
            val radios = mediaItems.mapNotNull { it.resolveRadio() ?: it.resolveNas() ?: radioFromFavorites(it.mediaId) }
            if (radios.isNotEmpty()) {
                MediaSession.MediaItemsWithStartPosition(radios, startIndex.coerceIn(0, radios.lastIndex), C.TIME_UNSET)
            } else if (single != null && single.contains('|')) {
                val parent = single.substringBefore('|')
                val trackId = single.substringAfter('|').toLongOrNull()
                val list = childrenOf(parent)
                val idx = list.indexOfFirst { it.id == trackId }.coerceAtLeast(0)
                MediaSession.MediaItemsWithStartPosition(list.map { it.toMediaItem() }, idx, startPositionMs)
            } else {
                val ids = mediaItems.mapNotNull { trackIdOf(it.mediaId) }
                val resolved = container.trackRepository.getByIds(ids).map { it.toMediaItem() }
                MediaSession.MediaItemsWithStartPosition(
                    resolved,
                    if (startIndex in resolved.indices) startIndex else 0,
                    startPositionMs,
                )
            }
        }
    }

    private suspend fun childrenOf(parentId: String): List<TrackEntity> {
        val all = container.trackRepository.getAll()
        val folder = FOLDERS.firstOrNull { it.id == parentId } ?: return emptyList()
        return if (folder.x == null || folder.y == null) {
            all.sortedBy { it.title.lowercase() }.take(500)
        } else {
            TrackRepository.nearestTo(all, folder.x, folder.y, limit = 60)
        }
    }

    /** Stanice vybraná v Android Auto (bez adresy proudu) se dohledá mezi oblíbenými. */
    private fun radioFromFavorites(mediaId: String): MediaItem? =
        if (isRadioId(mediaId)) container.radioRepository.byUuid(mediaId.removePrefix(RADIO_PREFIX))?.toMediaItem()
        else null

    private fun trackIdOf(mediaId: String): Long? = mediaId.substringAfterLast('|').toLongOrNull()

    private data class Folder(val id: String, val title: Int, val subtitle: Int?, val x: Float?, val y: Float?)

    companion object {
        private const val ROOT_ID = "root"
        private const val RADIO_FOLDER_ID = "radio_favorites"
        private val FOLDERS = listOf(
            Folder("mood_tl", R.string.mood_exciting, R.string.mood_exciting_d, -0.8f, 0.8f),
            Folder("mood_tr", R.string.mood_joyful, R.string.mood_joyful_d, 0.8f, 0.8f),
            Folder("mood_center", R.string.mood_balanced, R.string.mood_balanced_d, 0f, 0f),
            Folder("mood_bl", R.string.mood_passionate, R.string.mood_passionate_d, -0.8f, -0.8f),
            Folder("mood_br", R.string.mood_calm, R.string.mood_calm_d, 0.8f, -0.8f),
            Folder("all", R.string.all_tracks, null, null, null),
        )
    }
}
