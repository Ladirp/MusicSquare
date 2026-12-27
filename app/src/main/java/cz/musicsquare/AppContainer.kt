package cz.musicsquare

import android.content.Context
import cz.musicsquare.audio.AudioEffectsManager
import cz.musicsquare.compat.WmaTranscoder
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.AppDatabase
import cz.musicsquare.data.settings.AudioSettingsStore
import cz.musicsquare.playback.PlayerConnection
import cz.musicsquare.radio.RadioRepository
import cz.musicsquare.scan.MediaStoreScanner
import cz.musicsquare.scan.ScanManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Jednoduchý ruční "DI kontejner" – jedna instance na proces aplikace. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val database: AppDatabase by lazy { AppDatabase.create(appContext) }
    val trackRepository: TrackRepository by lazy {
        TrackRepository(database.trackDao(), MediaStoreScanner(appContext), hiddenStore, placementStore)
    }
    val hiddenStore: cz.musicsquare.data.settings.HiddenStore by lazy {
        cz.musicsquare.data.settings.HiddenStore(appContext)
    }
    val alarmStore: cz.musicsquare.alarm.AlarmStore by lazy { cz.musicsquare.alarm.AlarmStore(appContext) }
    val placementStore: cz.musicsquare.data.settings.PlacementStore by lazy {
        cz.musicsquare.data.settings.PlacementStore(appContext)
    }
    val playlistStore: cz.musicsquare.data.settings.PlaylistStore by lazy {
        cz.musicsquare.data.settings.PlaylistStore(appContext)
    }
    val trackLinks: cz.musicsquare.data.TrackLinks by lazy {
        cz.musicsquare.data.TrackLinks(
            appContext, trackRepository, playlistStore, hiddenStore, placementStore, alarmStore, statsStore, appScope,
        )
    }
    val audioSettings: AudioSettingsStore by lazy { AudioSettingsStore(appContext) }
    val effectsManager: AudioEffectsManager by lazy { AudioEffectsManager(audioSettings, appScope) }
    val scanManager: ScanManager by lazy { ScanManager(appContext) }
    val volumeMixer = cz.musicsquare.playback.VolumeMixer()
    val playbackPrefs: cz.musicsquare.playback.PlaybackPrefs by lazy { cz.musicsquare.playback.PlaybackPrefs(appContext) }
    val lyricsRepository: cz.musicsquare.lyrics.LyricsRepository by lazy { cz.musicsquare.lyrics.LyricsRepository(appContext) }
    val statsStore: cz.musicsquare.data.stats.ListeningStatsStore by lazy {
        cz.musicsquare.data.stats.ListeningStatsStore(appContext)
    }
    val appPrefs: cz.musicsquare.data.settings.AppPrefsStore by lazy {
        cz.musicsquare.data.settings.AppPrefsStore(appContext)
    }
    val playerConnection: PlayerConnection by lazy {
        PlayerConnection(
            context = appContext,
            scope = appScope,
            mixer = volumeMixer,
            statsStore = statsStore,
            trackLookup = { id -> runCatching { database.trackDao().getById(id) }.getOrNull() },
            onRadioTrackHeard = { uuid, station, title -> radioRepository.recordHeard(uuid, station, title) },
        )
    }
    val billing: cz.musicsquare.billing.PlayBillingManager by lazy { cz.musicsquare.billing.PlayBillingManager(appContext) }
    val radioRepository: RadioRepository by lazy { RadioRepository(appContext) }
    val nasSettings: cz.musicsquare.nas.NasSettings by lazy { cz.musicsquare.nas.NasSettings(appContext) }
    val nasClient: cz.musicsquare.nas.NasClient by lazy { cz.musicsquare.nas.NasClient(nasSettings) }
    val playbackMemory: cz.musicsquare.playback.PlaybackMemory by lazy {
        cz.musicsquare.playback.PlaybackMemory(appContext, trackRepository)
    }
    val wmaTranscoder: WmaTranscoder by lazy { WmaTranscoder(appContext, nasClient) }
    val nearbyTransfer: cz.musicsquare.share.NearbyTransfer by lazy {
        cz.musicsquare.share.NearbyTransfer(appContext, trackRepository, appScope)
    }
}
