package cz.musicsquare.ui.components

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.data.settings.PlacementStore
import cz.musicsquare.data.settings.PlacementStore.Placement
import cz.musicsquare.scan.Genre

/**
 * Ruční zařazení skladby nebo celého alba: žánr, roh Nálady a strana Charakteru.
 * „Automaticky“ vrací zařazení podle rozboru zvuku.
 */
@Composable
fun PlacementDialog(title: String, trackIds: List<Long>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as MusicSquareApp).container.placementStore }
    val initial = remember(trackIds) { trackIds.firstOrNull()?.let { store.get(it) } ?: Placement() }
    var genre by remember { mutableStateOf(initial.genre) }
    var mood by remember { mutableStateOf(initial.mood) }
    var character by remember { mutableStateOf(initial.character) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.place_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                Section(str(R.string.sq_genre))
                Chips(
                    options = listOf<Genre?>(null) + Genre.entries,
                    selected = genre,
                    label = { it?.label ?: str(R.string.place_auto) },
                ) { genre = it }
                Section(str(R.string.sq_mood))
                Chips(
                    options = listOf<PlacementStore.Mood?>(null) + PlacementStore.Mood.entries,
                    selected = mood,
                    label = {
                        when (it) {
                            null -> str(R.string.place_auto)
                            PlacementStore.Mood.Exciting -> str(R.string.mood_exciting)
                            PlacementStore.Mood.Joyful -> str(R.string.mood_joyful)
                            PlacementStore.Mood.Passionate -> str(R.string.mood_passionate)
                            PlacementStore.Mood.Calm -> str(R.string.mood_calm)
                        }
                    },
                ) { mood = it }
                Section(str(R.string.sq_char))
                Chips(
                    options = listOf<PlacementStore.Character?>(null) + PlacementStore.Character.entries,
                    selected = character,
                    label = {
                        when (it) {
                            null -> str(R.string.place_auto)
                            PlacementStore.Character.Soft -> str(R.string.sq_char_left)
                            PlacementStore.Character.Hard -> str(R.string.sq_char_right)
                        }
                    },
                ) { character = it }
                Text(
                    str(R.string.place_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                store.set(trackIds, Placement(genre, mood, character))
                onDismiss()
            }) { Text(str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
        }
    }
}
