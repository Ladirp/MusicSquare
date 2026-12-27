package cz.musicsquare.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.lyrics.LyricsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.pow

/**
 * Ve službě řídí hlasitost mezi skladbami:
 *  - plynulý přechod: konec skladby se ztiší a další začne zesilováním. Skladby jdoucí
 *    po sobě na stejném albu hrají bez přechodu a bez mezery (gapless), jak je album nahrané,
 *  - vyrovnání hlasitosti (ReplayGain z tagů, jinak z vlastní analýzy zvuku),
 *  - text písně z tagů předá [LyricsRepository].
 */
class SoundShaper(
    private val player: Player,
    private val mixer: VolumeMixer,
    private val prefs: PlaybackPrefs,
    private val repo: TrackRepository,
    private val lyrics: LyricsRepository,
    private val scope: CoroutineScope,
) : Player.Listener {

    private var loop: Job? = null
    /** Aktuální skladba začala automatickým přechodem (ne ťuknutím) – má se zesílit. */
    private var fadeInActive = false
    private var tagGain = ReplayGainTags(null, null)
    private var library: List<TrackEntity>? = null
    private var libraryRef: Float? = null

    fun start() {
        mixer.target = { v -> player.volume = v }
        player.addListener(this)
        scope.launch { prefs.state.collect { updateLeveling(); if (it.crossfadeSec == 0) mixer.fade = 1f } }
    }

    fun stop() {
        loop?.cancel()
        player.removeListener(this)
        mixer.target = null
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) startLoop() else loop?.cancel()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val cf = prefs.state.value.crossfadeSec
        fadeInActive = cf > 0 && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !continuesAlbum(previousIndex(), player.currentMediaItemIndex)
        mixer.fade = if (fadeInActive) 0f else 1f
        tagGain = ReplayGainTags(null, null)
        updateLeveling()
    }

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        // Nová fronta: načíst knihovnu znovu (mohla přibýt analýza)
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) { library = null; libraryRef = null }
    }

    override fun onTracksChanged(tracks: Tracks) {
        val item = player.currentMediaItem ?: return
        val info = runCatching { TagReader.read(tracks) }.getOrNull() ?: return
        lyrics.setEmbedded(item.mediaId, info.lyrics)
        tagGain = info.replayGain
        updateLeveling()
    }

    private fun previousIndex(): Int =
        player.currentTimeline.takeIf { !it.isEmpty }?.getPreviousWindowIndex(
            player.currentMediaItemIndex, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled,
        ) ?: C.INDEX_UNSET

    /** Další skladba navazuje na aktuální na stejném albu (hraje se bez přechodu, pokud je gapless zapnutý). */
    private fun continuesAlbum(from: Int, to: Int): Boolean {
        if (!prefs.state.value.gaplessAlbums) return false
        if (from == C.INDEX_UNSET || to == C.INDEX_UNSET || to != from + 1) return false
        if (from >= player.mediaItemCount || to >= player.mediaItemCount) return false
        val a = player.getMediaItemAt(from).mediaMetadata.albumTitle?.toString()
        val b = player.getMediaItemAt(to).mediaMetadata.albumTitle?.toString()
        return !a.isNullOrBlank() && a == b
    }

    private fun startLoop() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            while (isActive) {
                tick()
                delay(80)
            }
        }
    }

    private fun tick() {
        val cfMs = prefs.state.value.crossfadeSec * 1000L
        if (cfMs <= 0) { mixer.fade = 1f; return }
        val dur = player.duration
        if (dur == C.TIME_UNSET || dur <= 0 || player.isCurrentMediaItemLive) { mixer.fade = 1f; return }
        val pos = player.currentPosition
        val len = min(cfMs, dur / 3)
        var f = 1f
        if (fadeInActive) {
            if (pos < len) f = min(f, pos.toFloat() / len) else fadeInActive = false
        }
        val next = player.nextMediaItemIndex
        val remaining = dur - pos
        if (next != C.INDEX_UNSET && player.repeatMode != Player.REPEAT_MODE_ONE &&
            remaining < len && !continuesAlbum(player.currentMediaItemIndex, next)
        ) {
            f = min(f, remaining.toFloat() / len)
        }
        // Jemnější průběh (ucho vnímá hlasitost logaritmicky)
        mixer.fade = (f * f).coerceIn(0f, 1f)
    }

    // ------------------------------------------------------------------
    // Vyrovnání hlasitosti
    // ------------------------------------------------------------------

    private fun updateLeveling() {
        val mode = prefs.state.value.leveling
        if (mode == VolumeLeveling.OFF) { mixer.leveling = 1f; return }
        val item = player.currentMediaItem
        val tagDb = if (mode == VolumeLeveling.ALBUM) tagGain.albumGainDb ?: tagGain.trackGainDb else tagGain.trackGainDb
        if (tagDb != null) {
            mixer.leveling = dbToFactor(tagDb)
            return
        }
        val trackId = trackIdOf(item?.mediaId)
        if (trackId == null || isRadioId(item?.mediaId) || isNasId(item?.mediaId)) { mixer.leveling = 1f; return }
        scope.launch {
            val all = library ?: repo.getAll().also { library = it }
            val ref = libraryRef ?: referenceLevel(all).also { libraryRef = it }
            val track = all.firstOrNull { it.id == trackId } ?: return@launch
            val levelDb = if (mode == VolumeLeveling.ALBUM) {
                all.filter { it.albumId == track.albumId && it.analyzed && !it.analysisFailed }
                    .map { it.rmsDb }.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: track.rmsDb
            } else track.rmsDb
            if (!track.analyzed || track.analysisFailed || ref == null) { mixer.leveling = 1f; return@launch }
            // Jen ztišení: hlasité skladby se srovnají k tišším (zesilovat nad 100 % nejde bez zkreslení)
            if (trackIdOf(player.currentMediaItem?.mediaId) == trackId) mixer.leveling = dbToFactor(ref - levelDb)
        }
    }

    /** Referenční hlasitost knihovny: tišší pětina analyzovaných skladeb. */
    private fun referenceLevel(all: List<TrackEntity>): Float? {
        val levels = all.filter { it.analyzed && !it.analysisFailed && it.rmsDb < 0f }.map { it.rmsDb }.sorted()
        if (levels.size < 5) return null
        return levels[(levels.size * 0.2).toInt()]
    }

    private fun dbToFactor(db: Float): Float = 10f.pow(db.coerceIn(-15f, 0f) / 20f)
}
