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
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import android.os.Bundle
import cz.musicsquare.plural
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import cz.musicsquare.MainActivity
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.R
import cz.musicsquare.data.SmartPlaylist
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

        PlayerHolder.player = player
        // Plynulé přechody, vyrovnání hlasitosti a text písně z tagů
        shaper = SoundShaper(
            player, container.volumeMixer, container.playbackPrefs, container.trackRepository,
            container.lyricsRepository, serviceScope,
        ).also { it.start() }
        widget = cz.musicsquare.widget.WidgetUpdater(this, player, serviceScope).also { it.start() }
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateFavoriteButton()
                // Živé vysílání nejde zrychlit ani zpomalit (zrychlená skladba by se přenesla na rádio)
                if (isRadioId(mediaItem?.mediaId) && player.playbackParameters.speed != 1f) player.setPlaybackSpeed(1f)
            }
        })
        serviceScope.launch {
            container.playlistStore.state
                .map { it.favorites }
                .distinctUntilChanged()
                .collect { updateFavoriteButton() }
        }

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

    private var shaper: SoundShaper? = null
    private var widget: cz.musicsquare.widget.WidgetUpdater? = null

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
        PlayerHolder.player = null
        shaper?.stop()
        widget?.stop()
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
            Futures.immediateFuture(
                LibraryResult.ofItem(
                    browsableFolder(ROOT_ID, str(R.string.app_name)),
                    LibraryParams.Builder().setExtras(
                        Bundle().apply {
                            // Android Auto: vyhledávání a vzhled seznamů
                            putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                            putInt(
                                androidx.media3.session.MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                                androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
                            )
                            putInt(
                                androidx.media3.session.MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                                androidx.media3.session.MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
                            )
                        }
                    ).build(),
                )
            )

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            if (mediaId == RADIO_FOLDER_ID) return@future LibraryResult.ofItem(browsableFolder(RADIO_FOLDER_ID, str(R.string.fav_radios)), null)
            folderItem(mediaId)?.let { return@future LibraryResult.ofItem(it, null) }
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
                listOfNotNull(
                    folderItem(FAVORITES_ID),
                    folderItem(PLAYLISTS_ID),
                    folderItem(MOODS_ID),
                    browsableFolder(RADIO_FOLDER_ID, str(R.string.fav_radios), str(R.string.internet_radios)),
                    FOLDERS.first { it.id == "all" }.let { browsableFolder(it.id, str(it.title)) },
                )
            } else if (parentId == MOODS_ID) {
                FOLDERS.filter { it.x != null }.map { browsableFolder(it.id, str(it.title), it.subtitle?.let { s -> str(s) }) }
            } else if (parentId == PLAYLISTS_ID) {
                SmartPlaylist.entries.map { browsableFolder(it.key, str(it.titleRes)) } + container.playlistStore.state.value.lists.map {
                    browsableFolder(PLAYLIST_PREFIX + it.id, it.name, plural(R.plurals.tracks, it.trackIds.size))
                }
            } else if (parentId == RADIO_FOLDER_ID) {
                container.radioRepository.favorites.value.map { it.toMediaItem() }
            } else {
                childrenOf(parentId).map { it.toMediaItem("$parentId|${it.id}") }
            }
            val from = (page * pageSize).coerceAtMost(items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params)
        }

        /** Hlasové hledání a hledání v Android Auto: skladby podle názvu, interpreta nebo alba. */
        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = serviceScope.future {
            session.notifySearchResultChanged(browser, query, search(query).size, params)
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val items = search(query).map { it.toMediaItem() }
            val from = (page * pageSize).coerceAtMost(items.size)
            val to = (from + pageSize).coerceAtMost(items.size)
            LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(from, to)), params)
        }

        /** Srdíčko v notifikaci a v Android Auto. */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(FAVORITE_COMMAND)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == FAVORITE_COMMAND.customAction) {
                trackIdOf(session.player.currentMediaItem?.mediaId)
                    ?.takeUnless { isRadioId(session.player.currentMediaItem?.mediaId) || isNasId(session.player.currentMediaItem?.mediaId) }
                    ?.let { container.playlistStore.toggleFavorite(it) }
                updateFavoriteButton()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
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
            // „Pusť … v SquarePlayeru“ (Asistent / Android Auto): položka nese jen hledaný text
            val voice = mediaItems.singleOrNull()?.requestMetadata?.searchQuery
            if (voice != null && mediaItems.single().mediaId.isEmpty()) {
                val found = if (voice.isBlank()) container.trackRepository.getAll().shuffled().take(200) else search(voice)
                return@future MediaSession.MediaItemsWithStartPosition(found.map { it.toMediaItem() }, 0, C.TIME_UNSET)
            }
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

    /** Složky stromu pro Android Auto (Oblíbené, Playlisty, Nálady, jednotlivé playlisty). */
    private fun folderItem(id: String): MediaItem? = when {
        id == FAVORITES_ID -> browsableFolder(FAVORITES_ID, str(R.string.favorites))
        id == PLAYLISTS_ID -> browsableFolder(PLAYLISTS_ID, str(R.string.lt_playlists))
        id == MOODS_ID -> browsableFolder(MOODS_ID, str(R.string.lt_moods))
        id.startsWith(PLAYLIST_PREFIX) ->
            container.playlistStore.state.value.byId(id.removePrefix(PLAYLIST_PREFIX))?.let { browsableFolder(id, it.name) }
        else -> SmartPlaylist.of(id)?.let { browsableFolder(id, str(it.titleRes)) }
    }

    private suspend fun search(query: String): List<TrackEntity> =
        container.trackRepository.search(query, limit = 100)

    /** Ikona srdíčka v notifikaci podle aktuální skladby. */
    private fun updateFavoriteButton() {
        val s = session ?: return
        val item = s.player.currentMediaItem
        val id = trackIdOf(item?.mediaId)?.takeUnless { isRadioId(item?.mediaId) || isNasId(item?.mediaId) }
        val buttons = if (id == null) ImmutableList.of() else {
            val fav = container.playlistStore.isFavorite(id)
            ImmutableList.of(
                androidx.media3.session.CommandButton.Builder()
                    .setDisplayName(str(if (fav) R.string.fav_remove else R.string.fav_add))
                    .setIconResId(if (fav) R.drawable.ic_w_heart else R.drawable.ic_w_heart_border)
                    .setSessionCommand(FAVORITE_COMMAND)
                    .build()
            )
        }
        s.setCustomLayout(buttons)
    }

    private suspend fun childrenOf(parentId: String): List<TrackEntity> {
        if (parentId == FAVORITES_ID || parentId.startsWith(PLAYLIST_PREFIX)) {
            val p = container.playlistStore.state.value
            val ids = if (parentId == FAVORITES_ID) p.favorites
            else p.byId(parentId.removePrefix(PLAYLIST_PREFIX))?.trackIds ?: emptyList()
            return container.trackRepository.getByIds(ids)
        }
        val all = container.trackRepository.getAll()
        SmartPlaylist.of(parentId)?.let { smart ->
            val added = if (smart == SmartPlaylist.RecentlyAdded) container.trackRepository.recentlyAddedIds() else emptyList()
            return smart.select(all, container.statsStore.state.value.trackPlays, added)
        }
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
        private const val FAVORITES_ID = "favorites"
        private const val PLAYLISTS_ID = "playlists"
        private const val MOODS_ID = "moods"
        private const val PLAYLIST_PREFIX = "pl:"
        private val FAVORITE_COMMAND = SessionCommand("cz.musicsquare.FAVORITE", Bundle.EMPTY)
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
