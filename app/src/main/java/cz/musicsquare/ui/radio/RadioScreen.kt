package cz.musicsquare.ui.radio

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.musicsquare.playback.RADIO_PREFIX
import cz.musicsquare.radio.RadioStation
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import android.widget.Toast
import cz.musicsquare.radio.RadioHistoryEntry
import cz.musicsquare.ui.components.Artwork
import cz.musicsquare.ui.theme.MonoFontFamily

/** Záložka Rádia: oblíbené stanice nahoře, pod nimi hledání v katalogu Radio Browser. */
@Composable
fun RadioScreen(vm: RadioViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val playingUuid = player.mediaId?.takeIf { it.startsWith(RADIO_PREFIX) }?.removePrefix(RADIO_PREFIX)
    val favIds = favorites.map { it.uuid }.toSet()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showAddDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                str(R.string.radio_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("radio_add_custom_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(str(R.string.radio_add_custom))
            }
        }
        cz.musicsquare.ui.components.SearchField(
            value = state.query,
            onValueChange = vm::onQueryChange,
            placeholder = str(R.string.radio_search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        // Filtry: země (výběr ze seznamu) a žánr (řada čipů)
        var showCountries by remember { mutableStateOf(false) }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            item {
                AssistChip(
                    onClick = { vm.loadCountries(); showCountries = true },
                    label = { Text(state.country?.let(::countryName) ?: str(R.string.all_countries)) },
                    leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
                )
            }
            item {
                FilterChip(
                    selected = state.genre == null,
                    onClick = { vm.selectGenre(null) },
                    label = { Text(str(R.string.all_genres)) },
                )
            }
            items(RadioGenre.entries) { g ->
                FilterChip(
                    selected = state.genre == g,
                    onClick = { vm.selectGenre(if (state.genre == g) null else g) },
                    label = { Text(g.label) },
                )
            }
        }
        // Řazení: nejposlouchanější teď / nejoblíbenější
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RadioSort.entries.forEach { so ->
                FilterChip(
                    selected = state.sort == so,
                    onClick = { vm.selectSort(so) },
                    label = { Text(so.label) },
                )
            }
        }
        if (showCountries) {
            CountryDialog(
                countries = vm.countries.collectAsStateWithLifecycle().value,
                home = vm.homeCountry,
                selected = state.country,
                onSelect = { vm.selectCountry(it); showCountries = false },
                onDismiss = { showCountries = false },
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp, top = 8.dp),
        ) {
            if (favorites.isNotEmpty() && state.query.isBlank()) {
                item { SectionHeader(str(R.string.favorites)) }
                items(favorites, key = { "f_" + it.uuid }) { st ->
                    StationRow(st, true, st.uuid == playingUuid && player.isPlaying, vm::play, vm::toggleFavorite)
                }
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            }

            if (history.isNotEmpty() && state.query.isBlank()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            str(R.string.radio_history),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = vm::clearHistory,
                            modifier = Modifier.testTag("radio_clear_history_button"),
                        ) {
                            Text(str(R.string.radio_history_clear))
                        }
                    }
                }
                items(history.take(8), key = { "h_${it.stationUuid}_${it.timestampMs}" }) { entry ->
                    RadioHistoryRow(
                        entry = entry,
                        onCopy = {
                            clipboard.setText(AnnotatedString(entry.title))
                            Toast.makeText(context, str(R.string.radio_copied), Toast.LENGTH_SHORT).show()
                        },
                    )
                }
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            }

            item {
                val filters = listOfNotNull(
                    state.country?.let(::countryName) ?: str(R.string.all_countries),
                    state.genre?.label,
                ).joinToString(" · ")
                SectionHeader(
                    if (state.query.trim().length < 2) str(state.sort.headerRes, filters)
                    else str(R.string.search_results) + " · " + filters
                )
            }
            when {
                state.loading && state.results.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.error != null -> item {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(state.error!!, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = vm::retry) { Text(str(R.string.retry)) }
                    }
                }
                state.results.isEmpty() -> item {
                    Text(
                        str(R.string.radio_none),
                        modifier = Modifier.padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> itemsIndexed(state.results, key = { _, st -> "r_" + st.uuid }) { i, st ->
                    // Prvních 10 stanic (bez hledaného textu) je očíslovaných jako žebříček.
                    val rank = if (state.query.trim().length < 2 && i < RADIO_TOP_N) i + 1 else null
                    StationRow(st, st.uuid in favIds, st.uuid == playingUuid && player.isPlaying, vm::play, vm::toggleFavorite, rank)
                }
            }
        }
    }
    if (showAddDialog) {
        AddCustomStationDialog(
            onAdd = { name, url ->
                val ok = vm.addCustomStation(name, url)
                if (ok) {
                    Toast.makeText(context, str(R.string.radio_custom_added), Toast.LENGTH_SHORT).show()
                    showAddDialog = false
                }
                ok
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun RadioHistoryRow(entry: RadioHistoryEntry, onCopy: () -> Unit) {
    val timeText = remember(entry.timestampMs) {
        if (entry.timestampMs <= 0L) "" else
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(entry.timestampMs))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                listOf(entry.stationName, timeText).filter { it.isNotBlank() }.joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = MonoFontFamily,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = str(R.string.radio_copy_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AddCustomStationDialog(
    onAdd: (name: String, url: String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.radio_custom_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text(str(R.string.radio_custom_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("radio_custom_name_input"),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text(str(R.string.radio_custom_url)) },
                    placeholder = { Text("https://...") },
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("radio_custom_url_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!onAdd(name, url)) error = str(R.string.radio_custom_invalid)
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("radio_custom_save_button"),
            ) {
                Text(str(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun StationRow(
    station: RadioStation,
    favorite: Boolean,
    playing: Boolean,
    onPlay: (RadioStation) -> Unit,
    onToggleFavorite: (RadioStation) -> Unit,
    rank: Int? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onPlay(station) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                rank.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Artwork(station.favicon.ifBlank { null }, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (playing) {
                    Icon(
                        Icons.Filled.GraphicEq, contentDescription = str(R.string.playing),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    station.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                    color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (station.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    station.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = { onToggleFavorite(station) }) {
            Icon(
                if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = if (favorite) str(R.string.fav_remove) else str(R.string.fav_add),
                tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Výběr země: země telefonu a „všechny země“ nahoře, pak země podle počtu stanic. */
@Composable
private fun CountryDialog(
    countries: List<RadioCountry>,
    home: String,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.close)) } },
        title = { Text(str(R.string.choose_country)) },
        text = {
            Column {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text(str(R.string.search_country)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val needle = filter.trim().lowercase()
                val shown = countries.filter { needle.isEmpty() || it.name.lowercase().contains(needle) || it.code.lowercase() == needle }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    if (needle.isEmpty()) {
                        item { CountryRow(countryName(home), null, selected == home) { onSelect(home) } }
                        item { CountryRow(str(R.string.all_countries), null, selected == null) { onSelect(null) } }
                        item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
                    }
                    if (countries.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    items(shown, key = { it.code }) { c ->
                        CountryRow(c.name, c.stations, selected == c.code) { onSelect(c.code) }
                    }
                }
            }
        },
    )
}

@Composable
private fun CountryRow(name: String, stations: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (stations != null) {
            Text(
                stations.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
