package cz.musicsquare.playback

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import cz.musicsquare.data.db.TrackEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val connected: Boolean = false,
    val hasMedia: Boolean = false,
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUri: Uri? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queueIndex: Int = 0,
    val queueSize: Int = 0,
    val error: String? = null,
    /** Hraje internetové rádio (živé vysílání bez posuvníku a fronty). */
    val isRadio: Boolean = false,
    /** Skladba ze sdílené složky na NAS. */
    val isNas: Boolean = false,
    /** Časovač vypnutí: čas konce (System.currentTimeMillis), null = vypnuto. */
    val sleepAt: Long? = null,
    /** Časovač vypnutí: zastavit na konci aktuální skladby. */
    val sleepAtEndOfTrack: Boolean = false,
    /** Rychlost přehrávání (0.5×–2.0×). */
    val playbackSpeed: Float = 1f,
    /** Smyčka A–B (ms), null = nenastaveno. */
    val loopA: Long? = null,
    val loopB: Long? = null,
    /** Fronta: co hraje teď a co bude následovat (v pořadí přehrávání). */
    val upcoming: List<QueueEntry> = emptyList(),
)

/** Položka fronty pro zobrazení; [index] je pozice v seznamu přehrávače. */
data class QueueEntry(
    val index: Int,
    val mediaId: String,
    val title: String,
    val artist: String,
    val artworkUri: Uri?,
)

/**
 * Spojení UI s PlaybackService přes MediaController.
 * Vystavuje stav přehrávače jako StateFlow pro Compose.
 */
class PlayerConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    /** Hlasitost časovače a budíku (násobí se s přechody a vyrovnáním hlasitosti ve službě). */
    private val mixer: VolumeMixer,
    private val statsStore: cz.musicsquare.data.stats.ListeningStatsStore? = null,
    private val trackLookup: (suspend (Long) -> TrackEntity?)? = null,
    private val onRadioTrackHeard: ((stationUuid: String, stationName: String, title: String) -> Unit)? = null,
) {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val controllerDeferred = CompletableDeferred<MediaController>()
    private var connectStarted = false
    private var currentController: MediaController? = null
    private var tickerJob: Job? = null
    private var statsMediaId: String? = null
    private var statsAccumulatedMs: Long = 0L
    private var statsPlayRecorded: Boolean = false
    private var lastTickAtMs: Long = 0L

    private var sleepJob: Job? = null

    /** Časovač vypnutí po [minutes] minutách (posledních 10 s se plynule ztiší). 0 = zrušit. */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        _state.value = _state.value.copy(sleepAt = null, sleepAtEndOfTrack = false)
        mixer.user = 1f
        if (minutes <= 0) return
        val endAt = System.currentTimeMillis() + minutes * 60_000L
        _state.value = _state.value.copy(sleepAt = endAt)
        sleepJob = scope.launch {
            val fadeMs = 10_000L
            delay((endAt - System.currentTimeMillis() - fadeMs).coerceAtLeast(0))
            val c = controller()
            val steps = 20
            for (i in steps downTo 1) {
                mixer.user = i / steps.toFloat()
                delay(fadeMs / steps)
            }
            c.pause()
            mixer.user = 1f
            _state.value = _state.value.copy(sleepAt = null)
            sleepJob = null
        }
    }

    /** Časovač vypnutí: zastavit po dohrání aktuální skladby. */
    fun setSleepAtEndOfTrack() {
        setSleepTimer(0)
        _state.value = _state.value.copy(sleepAtEndOfTrack = true)
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (_state.value.loopA != null || _state.value.loopB != null) {
                _state.value = _state.value.copy(loopA = null, loopB = null)
            }
            if (_state.value.sleepAtEndOfTrack &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            ) {
                currentController?.let { it.pause(); it.seekTo(0) }
                _state.value = _state.value.copy(sleepAtEndOfTrack = false)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // Poslední skladba fronty dohrála
            if (playbackState == Player.STATE_ENDED && _state.value.sleepAtEndOfTrack) {
                _state.value = _state.value.copy(sleepAtEndOfTrack = false)
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                )
            ) refreshQueue(player)
            refresh(player)
            if (player.isPlaying) startTicker() else stopTicker()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val msg = if (isRadioId(currentController?.currentMediaItem?.mediaId)) R.string.err_station else R.string.err_track
            _state.value = _state.value.copy(error = str(msg, error.errorCodeName))
            // Přeskočíme nepřehratelnou skladbu
            currentController?.let { c ->
                if (c.hasNextMediaItem()) { c.seekToNextMediaItem(); c.prepare(); c.play() }
            }
        }
    }

    fun connect() {
        if (connectStarted) return
        connectStarted = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        scope.launch {
            val controller = runCatching { future.await() }.getOrNull() ?: run {
                connectStarted = false
                return@launch
            }
            controller.addListener(listener)
            currentController = controller
            controllerDeferred.complete(controller)
            refreshQueue(controller)
            refresh(controller)
            if (controller.isPlaying) startTicker()
        }
    }

    private suspend fun controller(): MediaController {
        connect()
        return controllerDeferred.await()
    }

    private fun withController(block: (MediaController) -> Unit) {
        scope.launch { block(controller()) }
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        withController { c ->
            c.setMediaItems(tracks.map { it.toMediaItem() }, startIndex.coerceIn(0, tracks.lastIndex), 0L)
            c.prepare()
            c.play()
            _state.value = _state.value.copy(error = null)
        }
    }

    /** Spustí stanici internetového rádia (nahradí frontu). */
    /** Přehraje skladby z NAS (např. celou složku) od zvolené. */
    fun playNas(items: List<MediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        withController { c ->
            c.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
            c.prepare()
            c.play()
            _state.value = _state.value.copy(error = null)
        }
    }

    fun playRadio(station: cz.musicsquare.radio.RadioStation) {
        withController { c ->
            c.setMediaItem(station.toMediaItem())
            c.repeatMode = Player.REPEAT_MODE_OFF
            c.shuffleModeEnabled = false
            c.prepare()
            c.play()
            _state.value = _state.value.copy(error = null)
        }
    }

    /** Spustí libovolnou frontu (budík: rozposlouchaná hudba). */
    fun playItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long, shuffle: Boolean = false, repeatMode: Int = Player.REPEAT_MODE_OFF) {
        if (items.isEmpty()) return
        withController { c ->
            c.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), startPositionMs)
            c.shuffleModeEnabled = shuffle
            c.repeatMode = repeatMode
            c.prepare()
            c.play()
            _state.value = _state.value.copy(error = null)
        }
    }

    /** Pokračuje v aktuální frontě (např. připravené po startu služby). Vrací false, když je fronta prázdná. */
    suspend fun resumeIfQueued(): Boolean {
        val c = controller()
        if (c.mediaItemCount == 0) return false
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
        return true
    }

    fun pause() = withController { it.pause() }

    /** Hlasitost přehrávače 0..1 (budík ji postupně zvyšuje). */
    fun setVolume(v: Float) { mixer.user = v.coerceIn(0f, 1f) }

    fun togglePlayPause() = withController { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Nastaví rychlost přehrávání v bezpečném rozsahu 0.5×–2.0×. */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _state.value = _state.value.copy(playbackSpeed = clamped)
        withController { it.setPlaybackSpeed(clamped) }
    }

    /** Přepíná body smyčky A–B: první klik uloží A, druhý B a spustí smyčku, třetí ji zruší. */
    fun toggleAbLoop() = withController { c ->
        if (isRadioId(c.currentMediaItem?.mediaId)) return@withController
        val pos = c.currentPosition.coerceAtLeast(0L)
        val s = _state.value
        when {
            s.loopA == null -> _state.value = s.copy(loopA = pos, loopB = null)
            s.loopB == null -> {
                if (pos > s.loopA + 500L) {
                    _state.value = s.copy(loopB = pos)
                    c.seekTo(s.loopA)
                } else {
                    _state.value = s.copy(loopA = pos, loopB = null)
                }
            }
            else -> _state.value = s.copy(loopA = null, loopB = null)
        }
    }

    fun clearAbLoop() {
        _state.value = _state.value.copy(loopA = null, loopB = null)
    }

    /** Odebere z fronty všechny položky dané skladby (přehrávání pokračuje další skladbou). */
    fun removeTrack(trackId: Long) = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (trackIdOf(c.getMediaItemAt(i).mediaId) == trackId) c.removeMediaItem(i)
        }
    }

    // ------------------------------------------------------------------
    // Fronta: Hrát další / Přidat do fronty
    // ------------------------------------------------------------------

    /** Zařadí skladby hned za aktuální (Hrát další). Když nic nehraje, rovnou je spustí. */
    fun playNext(tracks: List<TrackEntity>) = enqueue(tracks.map { it.toMediaItem() }, next = true)

    /** Přidá skladby na konec fronty. */
    fun addToQueue(tracks: List<TrackEntity>) = enqueue(tracks.map { it.toMediaItem() }, next = false)

    private fun enqueue(items: List<MediaItem>, next: Boolean) {
        if (items.isEmpty()) return
        val direct = PlayerHolder.player
        if (direct != null) QueueOps.insert(direct, items, next)
        else withController { c -> QueueOps.insert(c, items, next) }
    }

    /** Skok na položku fronty. */
    fun jumpTo(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekTo(index, 0L)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    /** Odebere položku z fronty. */
    fun removeAt(index: Int) {
        val direct = PlayerHolder.player
        if (direct != null) { if (index in 0 until direct.mediaItemCount) direct.removeMediaItem(index) }
        else withController { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }
    }

    /** Posune položku fronty o jedno místo dřív. */
    fun moveEarlier(index: Int) {
        val direct = PlayerHolder.player
        if (direct != null) QueueOps.moveEarlier(direct, index)
        else withController { c -> QueueOps.moveEarlier(c, index) }
    }

    /** Přesune položku fronty na novou pozici (přetažením prstem). */
    fun moveItem(fromIndex: Int, toIndex: Int) {
        val direct = PlayerHolder.player
        if (direct != null) QueueOps.moveItem(direct, fromIndex, toIndex)
        else withController { c -> QueueOps.moveItem(c, fromIndex, toIndex) }
    }

    /** Odebere z fronty všechny následující skladby. */
    fun clearUpcoming() {
        val direct = PlayerHolder.player
        if (direct != null) QueueOps.clearUpcoming(direct)
        else withController { c -> QueueOps.clearUpcoming(c) }
    }

    private fun refreshQueue(player: Player) {
        val order = QueueOps.shuffledOrder(player)
        val cur = player.currentMediaItemIndex
        val start = order.indexOf(cur).coerceAtLeast(0)
        val entries = order.drop(start).take(MAX_QUEUE_SHOWN).mapNotNull { i ->
            if (i >= player.mediaItemCount) return@mapNotNull null
            val item = player.getMediaItemAt(i)
            val md = item.mediaMetadata
            QueueEntry(
                index = i,
                mediaId = item.mediaId,
                title = (md.title ?: md.displayTitle ?: md.artist)?.toString().orEmpty(),
                artist = if (md.title != null) md.artist?.toString().orEmpty() else "",
                artworkUri = md.artworkUri,
            )
        }
        _state.value = _state.value.copy(upcoming = entries)
    }

    fun clearError() { _state.value = _state.value.copy(error = null) }

    private fun refresh(player: Player) {
        val item: MediaItem? = player.currentMediaItem
        val md = player.mediaMetadata
        val radio = isRadioId(item?.mediaId)
        // U rádia: title = právě hraná skladba z proudu (ICY), artist = název stanice
        val streamTitle = md.title?.toString()?.trim().orEmpty()
        val station = md.artist?.toString().orEmpty()
        if (radio && streamTitle.isNotBlank() && streamTitle != station) {
            val uuid = item?.mediaId?.removePrefix(RADIO_PREFIX).orEmpty()
            if (uuid.isNotBlank()) onRadioTrackHeard?.invoke(uuid, station, streamTitle)
        }
        val speed = if (radio) 1f else player.playbackParameters.speed.coerceIn(0.5f, 2.0f)
        _state.value = _state.value.copy(
            connected = true,
            hasMedia = item != null,
            mediaId = item?.mediaId,
            isRadio = radio,
            isNas = isNasId(item?.mediaId),
            title = if (radio) streamTitle.ifBlank { station } else (md.title ?: md.displayTitle)?.toString() ?: "",
            artist = if (radio) (if (streamTitle.isBlank()) str(R.string.live) else station) else md.artist?.toString() ?: "",
            album = md.albumTitle?.toString() ?: "",
            artworkUri = md.artworkUri,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.takeIf { it > 0 } ?: 0,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            playbackSpeed = speed,
            queueIndex = player.currentMediaItemIndex,
            queueSize = player.mediaItemCount,
        )
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        lastTickAtMs = android.os.SystemClock.elapsedRealtime()
        tickerJob = scope.launch {
            while (isActive) {
                currentController?.let { c ->
                    val a = _state.value.loopA
                    val b = _state.value.loopB
                    if (a != null && b != null && !isRadioId(c.currentMediaItem?.mediaId) && c.currentPosition >= b) {
                        c.seekTo(a)
                    }
                    refresh(c)
                    trackStatsTick(c)
                }
                val loopActive = _state.value.loopA != null && _state.value.loopB != null
                delay(if (loopActive) 250 else 500)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
        lastTickAtMs = 0L
        statsStore?.flush()
    }

    private fun trackStatsTick(player: Player) {
        val store = statsStore ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        val delta = if (lastTickAtMs > 0L) (now - lastTickAtMs).coerceIn(0L, 2_000L) else 0L
        lastTickAtMs = now
        if (!player.isPlaying) return

        val item = player.currentMediaItem ?: return
        val mediaId = item.mediaId
        if (isRadioId(mediaId)) {
            if (delta > 0L) store.addListeningTime(delta)
            return
        }

        if (mediaId != statsMediaId) {
            statsMediaId = mediaId
            statsAccumulatedMs = 0L
            statsPlayRecorded = false
        }
        statsAccumulatedMs += delta
        if (delta > 0L) store.addListeningTime(delta)

        if (!statsPlayRecorded && statsAccumulatedMs >= 15_000L) {
            statsPlayRecorded = true
            val md = player.mediaMetadata
            val title = (md.title ?: md.displayTitle)?.toString().orEmpty()
            val artist = md.artist?.toString().orEmpty()
            val trackId = if (isNasId(mediaId)) null else trackIdOf(mediaId)
            scope.launch {
                val track = trackId?.let { id -> trackLookup?.invoke(id) }
                store.recordPlay(
                    trackId = trackId,
                    title = track?.title ?: title,
                    artist = track?.artist ?: artist,
                    genre = track?.genre,
                    moodX = track?.takeIf { it.analyzed && !it.analysisFailed }?.moodX,
                    moodY = track?.takeIf { it.analyzed && !it.analysisFailed }?.moodY,
                    listenedMs = 0L,
                )
            }
        }
    }
}

private const val MAX_QUEUE_SHOWN = 300

/** ID skladby z mediaId ("123" nebo "složka|123" z Android Auto). */
fun trackIdOf(mediaId: String?): Long? = mediaId?.substringAfterLast('|')?.toLongOrNull()
