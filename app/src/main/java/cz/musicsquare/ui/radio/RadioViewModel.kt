package cz.musicsquare.ui.radio

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.musicsquare.AppContainer
import cz.musicsquare.radio.RadioStation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RadioUiState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<RadioStation> = emptyList(),
    val error: String? = null,
    /** Výsledky = nejoblíbenější české stanice (bez hledaného výrazu). */
    val showingTop: Boolean = true,
)

class RadioViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.radioRepository

    val favorites: StateFlow<List<RadioStation>> = repo.favorites
    val player = c.playerConnection.state

    val countryName: String get() = repo.countryName

    private val _state = MutableStateFlow(RadioUiState())
    val state: StateFlow<RadioUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    init { load("") }

    fun onQueryChange(q: String) {
        _state.value = _state.value.copy(query = q)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(450) // počkáme, až uživatel dopíše
            fetch(q)
        }
    }

    fun retry() = load(_state.value.query)

    private fun load(q: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { fetch(q) }
    }

    private suspend fun fetch(q: String) {
        val trimmed = q.trim()
        _state.value = _state.value.copy(loading = true, error = null)
        val result = runCatching {
            if (trimmed.length < 2) repo.api.topByCountry(repo.countryCode) else repo.api.search(trimmed)
        }
        _state.value = result.fold(
            onSuccess = { list ->
                _state.value.copy(loading = false, results = list.distinctBy { it.uuid }, showingTop = trimmed.length < 2)
            },
            onFailure = {
                _state.value.copy(loading = false, error = str(R.string.radio_load_failed))
            },
        )
    }

    fun play(station: RadioStation) {
        c.playerConnection.playRadio(station)
        viewModelScope.launch { repo.api.reportClick(station.uuid) }
    }

    fun toggleFavorite(station: RadioStation) = repo.toggleFavorite(station)
}
