package cz.musicsquare.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cz.musicsquare.AppContainer
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.data.SquareKind
import cz.musicsquare.data.TrackRepository
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.settings.AudioEffectsState
import cz.musicsquare.data.settings.EqPreset
import cz.musicsquare.playback.PlayerUiState
import cz.musicsquare.scan.ScanState
import cz.musicsquare.audio.EffectsStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Vytvoří ViewModel s přístupem k [AppContainer]. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer) -> VM): VM {
    val app = LocalContext.current.applicationContext as MusicSquareApp
    return viewModel { create(app.container) }
}

// ---------------------------------------------------------------------------
// Hlavní VM: knihovna, skenování, přehrávač
// ---------------------------------------------------------------------------
class MainViewModel(private val c: AppContainer) : ViewModel() {

    val tracks: StateFlow<List<TrackEntity>> =
        c.trackRepository.tracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scanState: StateFlow<ScanState> =
        c.scanManager.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScanState.Idle)

    val player: StateFlow<PlayerUiState> = c.playerConnection.state

    val query = MutableStateFlow("")

    val filteredTracks: StateFlow<List<TrackEntity>> =
        combine(tracks, query) { list, q ->
            if (q.isBlank()) list
            else {
                val needle = q.trim().lowercase()
                list.filter {
                    it.title.lowercase().contains(needle) ||
                        it.artist.lowercase().contains(needle) ||
                        it.album.lowercase().contains(needle)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Vybraný bod ve čtverci (x, y v rozsahu -1..1), null = nic nevybráno. */
    val selectedPoint = MutableStateFlow<Pair<Float, Float>?>(null)

    /** Vybraná náladová cesta (posloupnost bodů v rozsahu -1..1). */
    val selectedPath = MutableStateFlow<List<Pair<Float, Float>>>(emptyList())

    /** Zobrazený čtverec (Nálada / Charakter / Složitost). */
    val squareKind = MutableStateFlow(SquareKind.Mood)

    fun selectSquare(kind: SquareKind) {
        if (squareKind.value != kind) {
            squareKind.value = kind
            selectedPoint.value = null
            selectedPath.value = emptyList()
        }
    }

    fun onPermissionGranted() {
        c.playerConnection.connect()
        // Výsledky analýzy jsou uložené v databázi. Automaticky se knihovna prohledá jen
        // při prvním spuštění (prázdná databáze); jinak až na pokyn uživatele (tlačítko ↻).
        viewModelScope.launch {
            if (c.trackRepository.isEmpty()) c.scanManager.startScan()
        }
        // Playlisty a další údaje přenesené z jiného telefonu připojit k místním skladbám
        viewModelScope.launch { runCatching { c.trackLinks.sync() } }
    }

    fun rescan() = c.scanManager.startScan(force = true)

    fun playFromList(list: List<TrackEntity>, index: Int) = c.playerConnection.playTracks(list, index)

    /** Vygeneruje frontu seřazenou podle vzdálenosti od bodu a spustí ji. Vrací počet skladeb. */
    fun playMood(x: Float, y: Float): Int {
        selectedPoint.value = x to y
        selectedPath.value = emptyList()
        val queue = TrackRepository.nearestTo(tracks.value, x, y, limit = 100, kind = squareKind.value)
        c.playerConnection.playTracks(queue)
        return queue.size
    }

    /** Vygeneruje plynulou frontu podél nakreslené cesty ve čtverci a spustí ji. Vrací počet skladeb. */
    fun playMoodPath(points: List<Pair<Float, Float>>): Int {
        if (points.size < 2) {
            val first = points.firstOrNull() ?: return 0
            return playMood(first.first, first.second)
        }
        selectedPoint.value = points.last()
        selectedPath.value = points
        val queue = TrackRepository.alongPath(tracks.value, points, limit = 100, kind = squareKind.value)
        c.playerConnection.playTracks(queue)
        return queue.size
    }

    fun togglePlay() = c.playerConnection.togglePlayPause()
    fun next() = c.playerConnection.next()
    fun previous() = c.playerConnection.previous()
    fun seekTo(ms: Long) = c.playerConnection.seekTo(ms)
    fun toggleShuffle() = c.playerConnection.toggleShuffle()
    fun cycleRepeat() = c.playerConnection.cycleRepeat()
    fun setPlaybackSpeed(speed: Float) = c.playerConnection.setPlaybackSpeed(speed)
    fun toggleAbLoop() = c.playerConnection.toggleAbLoop()
    fun clearAbLoop() = c.playerConnection.clearAbLoop()
    fun clearError() = c.playerConnection.clearError()
    fun setSleepTimer(minutes: Int) = c.playerConnection.setSleepTimer(minutes)
    fun setSleepAtEndOfTrack() = c.playerConnection.setSleepAtEndOfTrack()

    /** Skladba byla smazána z úložiště: odebrat z fronty i z knihovny. */
    /** Skryje skladbu (oko): zmizí z knihovny, čtverců i z fronty. */
    fun hideTrack(id: Long, title: String) {
        c.hiddenStore.hideTrack(id, title)
        c.playerConnection.removeTrack(id)
    }

    /** Skryje celou složku i s podsložkami. */
    fun hideFolder(path: String) {
        val ids = tracks.value.filter { it.relativePath.startsWith(path) }.map { it.id }
        c.hiddenStore.hideFolder(path)
        ids.forEach { c.playerConnection.removeTrack(it) }
    }

    fun onTrackDeleted(id: Long) {
        c.playerConnection.removeTrack(id)
        viewModelScope.launch { c.trackRepository.remove(id) }
    }
}

// ---------------------------------------------------------------------------
// Ekvalizér
// ---------------------------------------------------------------------------
class EqualizerViewModel(private val c: AppContainer) : ViewModel() {
    private val store = c.audioSettings

    val state: StateFlow<AudioEffectsState> =
        store.state.stateIn(viewModelScope, SharingStarted.Eagerly, AudioEffectsState())

    val status: StateFlow<EffectsStatus> = c.effectsManager.status

    /** Živé hodnoty během tažení (aby UI nečekalo na zápis do DataStore). */
    val liveGains = MutableStateFlow<List<Float>?>(null)
    val liveBass = MutableStateFlow<Int?>(null)
    val liveVirt = MutableStateFlow<Int?>(null)
    val liveTreble = MutableStateFlow<Int?>(null)

    private val writeJobs = HashMap<String, Job>()

    private fun debounced(key: String, block: suspend () -> Unit) {
        writeJobs[key]?.cancel()
        writeJobs[key] = viewModelScope.launch {
            delay(40)
            block()
        }
    }

    fun setEnabled(enabled: Boolean) = viewModelScope.launch { store.setEnabled(enabled) }

    fun setBand(index: Int, gainDb: Float) {
        val current = (liveGains.value ?: state.value.gains).toMutableList()
        current[index] = gainDb
        liveGains.value = current
        debounced("band$index") { store.setBandGain(index, gainDb) }
    }

    fun endBandDrag() {
        viewModelScope.launch {
            delay(120)
            liveGains.value = null
        }
    }

    fun setBass(v: Int) {
        liveBass.value = v
        debounced("bass") { store.setBassBoost(v) }
    }

    fun setTreble(v: Int) {
        liveTreble.value = v
        debounced("treble") { store.setTreble(v) }
    }

    fun setVirtualizer(v: Int) {
        liveVirt.value = v
        debounced("virt") { store.setVirtualizer(v) }
    }

    fun endKnobDrag() {
        viewModelScope.launch {
            delay(120)
            liveBass.value = null
            liveVirt.value = null
            liveTreble.value = null
        }
    }

    fun applyPreset(p: EqPreset) = viewModelScope.launch {
        liveGains.value = null
        store.applyPreset(p)
    }

    fun savePreset(name: String) = viewModelScope.launch {
        store.saveCustomPreset(name, liveGains.value ?: state.value.gains)
    }

    fun importPreset(name: String, gains: List<Float>) = viewModelScope.launch {
        liveGains.value = null
        store.saveCustomPreset(name, gains)
    }

    fun renamePreset(id: String, name: String) = viewModelScope.launch { store.renameCustomPreset(id, name) }
    fun deletePreset(id: String) = viewModelScope.launch { store.deleteCustomPreset(id) }
}
