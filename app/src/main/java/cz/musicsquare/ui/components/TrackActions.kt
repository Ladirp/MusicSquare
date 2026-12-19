package cz.musicsquare.ui.components

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cz.musicsquare.AppContainer
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.R
import cz.musicsquare.plural
import cz.musicsquare.str
import kotlinx.coroutines.launch

/** Kontejner aplikace z Compose. */
@Composable
fun rememberContainer(): AppContainer {
    val context = LocalContext.current
    return remember { (context.applicationContext as MusicSquareApp).container }
}

/** Zařadí skladby (podle ID) do fronty: hned jako další, nebo na konec. */
fun enqueueTracks(c: AppContainer, ids: List<Long>, next: Boolean) {
    if (ids.isEmpty()) return
    c.appScope.launch {
        val tracks = c.trackRepository.getByIds(ids)
        if (next) c.playerConnection.playNext(tracks) else c.playerConnection.addToQueue(tracks)
        val msg = if (next) R.string.queued_next else R.string.queued_end
        Toast.makeText(cz.musicsquare.L10n.context, str(msg, plural(R.plurals.tracks, tracks.size)), Toast.LENGTH_SHORT).show()
    }
}

/**
 * Nabídka akcí se skladbou nebo skupinou skladeb (⋮ / dlouhé podržení):
 * Hrát další, Přidat do fronty, Oblíbená, Přidat do playlistu, případně Odebrat z playlistu.
 */
@Composable
fun TrackActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    trackIds: List<Long>,
    title: String,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val c = rememberContainer()
    val playlists by c.playlistStore.state.collectAsState()
    var addOpen by remember { mutableStateOf(false) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(str(R.string.play_next)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null) },
            onClick = { onDismiss(); enqueueTracks(c, trackIds, next = true) },
        )
        DropdownMenuItem(
            text = { Text(str(R.string.add_to_queue)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
            onClick = { onDismiss(); enqueueTracks(c, trackIds, next = false) },
        )
        val single = trackIds.singleOrNull()
        if (single != null) {
            val fav = playlists.isFavorite(single)
            DropdownMenuItem(
                text = { Text(str(if (fav) R.string.fav_remove else R.string.fav_add)) },
                leadingIcon = {
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = null,
                        tint = if (fav) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
                    )
                },
                onClick = { onDismiss(); c.playlistStore.toggleFavorite(single) },
            )
        }
        DropdownMenuItem(
            text = { Text(str(R.string.add_to_playlist)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
            onClick = { onDismiss(); addOpen = true },
        )
        if (onRemoveFromPlaylist != null) {
            DropdownMenuItem(
                text = { Text(str(R.string.remove_from_playlist)) },
                leadingIcon = { Icon(Icons.Filled.RemoveCircleOutline, contentDescription = null) },
                onClick = { onDismiss(); onRemoveFromPlaylist() },
            )
        }
    }
    if (addOpen) AddToPlaylistDialog(trackIds, title) { addOpen = false }
}

/** Výběr playlistu, do kterého se skladby přidají (nebo založení nového). */
@Composable
fun AddToPlaylistDialog(trackIds: List<Long>, title: String, onDismiss: () -> Unit) {
    val c = rememberContainer()
    val context = LocalContext.current
    val playlists by c.playlistStore.state.collectAsState()
    var newName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(playlists.lists.isEmpty()) }

    fun done(name: String, added: Int) {
        Toast.makeText(context, str(R.string.added_to_playlist, plural(R.plurals.tracks, added), name), Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.add_to_playlist)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    playlists.lists.forEach { pl ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { done(pl.name, c.playlistStore.add(pl.id, trackIds)) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(pl.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    plural(R.plurals.tracks, pl.trackIds.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (playlists.lists.isNotEmpty()) HorizontalDivider()
                if (creating) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(str(R.string.playlist_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    TextButton(onClick = { creating = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.playlist_new))
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        c.playlistStore.create(newName, trackIds)
                        done(newName.trim(), trackIds.distinct().size)
                    },
                ) { Text(str(R.string.playlist_create)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}

/** Dialog pro zadání názvu (nový playlist / přejmenování). */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(str(R.string.playlist_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()); onDismiss() }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}
