package cz.musicsquare.ui.radio

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.musicsquare.AppContainer
import cz.musicsquare.radio.RadioHistoryEntry
import cz.musicsquare.radio.RadioStation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/** Hrubé žánry pro filtr. [tag] = štítek v katalogu Radio Browser. */
enum class RadioGenre(val tag: String, private val labelRes: Int) {
    Pop("pop", R.string.rg_pop),
    Rock("rock", R.string.rg_rock),
    Dance("dance", R.string.rg_dance),
    Electronic("electronic", R.string.rg_electronic),
    HipHop("hip", R.string.rg_hiphop),
    Jazz("jazz", R.string.rg_jazz),
    Classical("classical", R.string.rg_classical),
    Oldies("oldies", R.string.rg_oldies),
    Country("country", R.string.rg_country),
    Folk("folk", R.string.rg_folk),
    Metal("metal", R.string.rg_metal),
    Chillout("chill", R.string.rg_chillout),
    News("news", R.string.rg_news),
    Talk("talk", R.string.rg_talk);

    val label: String get() = str(labelRes)
}

/** Řazení stanic. [order] = parametr katalogu Radio Browser. */
enum class RadioSort(val order: String, private val labelRes: Int, val headerRes: Int) {
    /** Nejvíc poslechů za posledních 24 hodin – nejblíž „kolik lidí to teď poslouchá“. */
    Listened("clickcount", R.string.radio_sort_listened, R.string.radio_top_listened),
    /** Nejvíc hlasů – dlouhodobě nejoblíbenější. */
    Votes("votes", R.string.radio_sort_votes, R.string.radio_top_votes);

    val label: String get() = str(labelRes)
}

/** Kolik prvních stanic se očísluje jako žebříček. */
const val RADIO_TOP_N = 10

data class RadioCountry(val code: String, val stations: Int) {
    val name: String get() = countryName(code)
}

fun countryName(code: String): String =
    Locale("", code).getDisplayCountry(Locale.getDefault()).ifBlank { code }

data class RadioUiState(
    val query: String = "",
    /** Zvolená země (ISO kód), null = všechny země. */
    val country: String? = null,
    /** Zvolený žánr, null = všechny. */
    val genre: RadioGenre? = null,
    val sort: RadioSort = RadioSort.Listened,
    val loading: Boolean = false,
    val results: List<RadioStation> = emptyList(),
    val error: String? = null,
)

class RadioViewModel(private val c: AppContainer) : ViewModel() {
    private val repo = c.radioRepository

    val favorites: StateFlow<List<RadioStation>> = repo.favorites
    val history: StateFlow<List<RadioHistoryEntry>> = repo.history
    val player = c.playerConnection.state

    /** Země telefonu (nabízí se jako první). */
    val homeCountry: String get() = repo.countryCode

    private val _state = MutableStateFlow(RadioUiState(country = repo.countryCode))
    val state: StateFlow<RadioUiState> = _state.asStateFlow()

    private val _countries = MutableStateFlow<List<RadioCountry>>(emptyList())
    /** Země z katalogu podle počtu stanic; načtou se při prvním otevření výběru. */
    val countries: StateFlow<List<RadioCountry>> = _countries.asStateFlow()

    private var searchJob: Job? = null

    init { reload() }

    fun onQueryChange(q: String) {
        _state.value = _state.value.copy(query = q)
        reload(debounce = true)
    }

    fun selectCountry(code: String?) {
        if (_state.value.country == code) return
        _state.value = _state.value.copy(country = code)
        reload()
    }

    fun selectGenre(genre: RadioGenre?) {
        if (_state.value.genre == genre) return
        _state.value = _state.value.copy(genre = genre)
        reload()
    }

    fun selectSort(sort: RadioSort) {
        if (_state.value.sort == sort) return
        _state.value = _state.value.copy(sort = sort)
        reload()
    }

    fun loadCountries() {
        if (_countries.value.isNotEmpty()) return
        viewModelScope.launch {
            runCatching { repo.api.countries() }.onSuccess { list ->
                _countries.value = list.map { RadioCountry(it.first, it.second) }
            }
        }
    }

    fun retry() = reload()

    private fun reload(debounce: Boolean = false) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounce) delay(450) // počkáme, až uživatel dopíše
            fetch()
        }
    }

    private suspend fun fetch() {
        val s = _state.value
        val q = s.query.trim().takeIf { it.length >= 2 }
        _state.value = s.copy(loading = true, error = null)
        val result = runCatching { repo.api.search(q, s.country, s.genre?.tag, s.sort.order) }
        _state.value = result.fold(
            onSuccess = { list -> _state.value.copy(loading = false, results = list.distinctBy { it.uuid }) },
            onFailure = { _state.value.copy(loading = false, error = str(R.string.radio_load_failed)) },
        )
    }

    fun play(station: RadioStation) {
        c.playerConnection.playRadio(station)
        viewModelScope.launch { repo.api.reportClick(station.uuid) }
    }

    fun toggleFavorite(station: RadioStation) = repo.toggleFavorite(station)

    fun addCustomStation(name: String, url: String): Boolean =
        repo.addCustomStation(name, url) != null

    fun clearHistory() = repo.clearHistory()
}
