package cz.musicsquare.ui.nas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.musicsquare.AppContainer
import cz.musicsquare.R
import cz.musicsquare.nas.NasClient
import cz.musicsquare.nas.NasConfig
import cz.musicsquare.nas.NasEntry
import cz.musicsquare.playback.nasMediaItem
import cz.musicsquare.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NasUiState(
    /** Uložené připojení; null = zobrazí se formulář. */
    val config: NasConfig? = null,
    /** Formulář je otevřený (první nastavení nebo úprava). */
    val editing: Boolean = false,
    val connecting: Boolean = false,
    val formError: String? = null,
    /** Aktuální složka relativně ke sdílené složce ("" = kořen). */
    val path: String = "",
    val loading: Boolean = false,
    val entries: List<NasEntry> = emptyList(),
    val error: String? = null,
)

class NasViewModel(private val c: AppContainer) : ViewModel() {
    private val settings = c.nasSettings
    private val nas = c.nasClient

    private val _state = MutableStateFlow(
        settings.config.value.let { NasUiState(config = it, editing = it == null || it.needsPassword) }
    )
    val state: StateFlow<NasUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        if (!_state.value.editing) open("")
        // Nastavení se může změnit i mimo tuto obrazovku (obnovení ze zálohy)
        viewModelScope.launch {
            settings.config.collect { cfg ->
                if (cfg == _state.value.config) return@collect
                loadJob?.cancel()
                _state.value = NasUiState(config = cfg, editing = cfg == null || cfg.needsPassword)
                if (!_state.value.editing) open("")
            }
        }
    }

    fun edit() { _state.value = _state.value.copy(editing = true, formError = null) }

    fun cancelEdit() {
        if (_state.value.config != null) _state.value = _state.value.copy(editing = false, formError = null)
    }

    /** Ověří připojení a teprve pak ho uloží. */
    fun connect(host: String, share: String, user: String, password: String) {
        val cfg = NasConfig(
            host = host.trim().removePrefix("smb://").removePrefix("\\\\").trim('/', '\\'),
            share = share.trim().trim('/', '\\'),
            user = user.trim(),
            password = password,
        )
        if (cfg.host.isEmpty() || cfg.share.isEmpty()) {
            _state.value = _state.value.copy(formError = str(R.string.nas_fill_in))
            return
        }
        _state.value = _state.value.copy(connecting = true, formError = null)
        viewModelScope.launch {
            val result = runCatching { nas.test(cfg) }
            result.onSuccess {
                _state.value = _state.value.copy(config = cfg, editing = false, connecting = false)
                settings.save(cfg)
                open("")
            }.onFailure { e ->
                withContext(Dispatchers.IO) { nas.closeQuietly() }
                _state.value = _state.value.copy(connecting = false, formError = describe(e))
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) { nas.closeQuietly() }
        settings.clear()
        _state.value = NasUiState(editing = true)
    }

    fun open(path: String) {
        loadJob?.cancel()
        _state.value = _state.value.copy(path = path, loading = true, error = null, entries = emptyList())
        loadJob = viewModelScope.launch {
            val result = runCatching { nas.list(path) }
            _state.value = result.fold(
                onSuccess = { _state.value.copy(loading = false, entries = it) },
                onFailure = { _state.value.copy(loading = false, error = describe(it)) },
            )
        }
    }

    /** O úroveň výš; vrací false, když už jsme v kořeni. */
    fun up(): Boolean {
        val p = _state.value.path
        if (p.isEmpty()) return false
        open(p.substringBeforeLast('/', ""))
        return true
    }

    fun retry() = open(_state.value.path)

    /** Přehraje všechny skladby v aktuální složce od zvolené. */
    fun play(entry: NasEntry) {
        val cfg = _state.value.config ?: return
        val files = _state.value.entries.filter { !it.isDir }
        val folder = _state.value.path.substringAfterLast('/').ifEmpty { cfg.share }
        val items = files.map { nasMediaItem(NasClient.uriOf(cfg, it.path), album = folder) }
        c.playerConnection.playNas(items, files.indexOf(entry).coerceAtLeast(0))
    }

    fun playAll() {
        _state.value.entries.firstOrNull { !it.isDir }?.let(::play)
    }

    private fun describe(e: Throwable): String {
        val msg = generateSequence(e) { it.cause }.map { it.javaClass.simpleName + " " + it.message.orEmpty() }.joinToString(" ").lowercase()
        return when {
            "logon" in msg || "access_denied" in msg || "password" in msg -> str(R.string.nas_err_login)
            "bad_network_name" in msg || "not a disk share" in msg -> str(R.string.nas_err_share)
            "unknownhost" in msg || "unable to resolve" in msg || "connect" in msg || "timeout" in msg || "timed out" in msg ->
                str(R.string.nas_err_unreachable)
            else -> str(R.string.nas_err_other, e.message ?: e.javaClass.simpleName)
        }
    }
}
