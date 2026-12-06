package cz.musicsquare.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalContext
import cz.musicsquare.ui.components.shareInvite
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.musicsquare.data.db.TrackEntity
import cz.musicsquare.data.db.artworkUri
import cz.musicsquare.scan.ScanState
import cz.musicsquare.ui.components.Artwork
import cz.musicsquare.ui.components.ScanProgressCard
import cz.musicsquare.ui.components.formatTime
import cz.musicsquare.ui.square.moodColor

@Composable
fun LibraryScreen(
    allCount: Int,
    analyzedCount: Int,
    tracks: List<TrackEntity>,
    query: String,
    onQueryChange: (String) -> Unit,
    scanState: ScanState,
    currentMediaId: String?,
    isPlaying: Boolean,
    onPlay: (List<TrackEntity>, Int) -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Knihovna", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "$allCount skladeb · analyzováno $analyzedCount",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val context = LocalContext.current
                IconButton(onClick = { shareInvite(context) }) {
                    Icon(Icons.Filled.Share, contentDescription = "Pozvat přítele")
                }
                IconButton(onClick = onRescan) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Znovu prohledat")
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                placeholder = { Text("Hledat skladbu, interpreta nebo album") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Vymazat")
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
        }
        item { ScanProgressCard(scanState, analyzedCount, allCount) }
        if (tracks.isNotEmpty()) {
            item {
                FilledTonalButton(
                    onClick = { onPlay(tracks.shuffled(), 0) },
                    modifier = Modifier.padding(vertical = 4.dp),
                ) {
                    Icon(Icons.Filled.Shuffle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Náhodně přehrát vše")
                }
            }
        }
        if (tracks.isEmpty() && scanState == ScanState.Idle) {
            item {
                Text(
                    if (query.isBlank()) "Nebyla nalezena žádná hudba. Nahrajte do telefonu hudební soubory a klepněte na ↻."
                    else "Nic nenalezeno.",
                    modifier = Modifier.padding(vertical = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { index, t ->
            TrackRow(
                track = t,
                isCurrent = currentMediaId == t.id.toString(),
                isPlaying = isPlaying,
                onClick = { onPlay(tracks, index) },
            )
        }
    }
}

@Composable
private fun TrackRow(track: TrackEntity, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track.artworkUri, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${track.artist} · ${formatTime(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (isCurrent && isPlaying) {
                Icon(Icons.Filled.Equalizer, contentDescription = "Hraje", tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
            }
            if (track.analyzed && !track.analysisFailed) {
                Column(horizontalAlignment = Alignment.End) {
                    Surface(
                        shape = CircleShape,
                        color = moodColor(track.moodX, track.moodY),
                        modifier = Modifier.size(12.dp).clip(CircleShape),
                    ) {}
                    if (track.bpm > 0) {
                        Text(
                            "${track.bpm.toInt()} BPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
