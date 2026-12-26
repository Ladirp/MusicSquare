package cz.musicsquare.ui.player

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cz.musicsquare.R
import cz.musicsquare.lyrics.Lyrics
import cz.musicsquare.playback.PlayerUiState
import cz.musicsquare.playback.trackIdOf
import cz.musicsquare.str
import cz.musicsquare.ui.components.rememberContainer
import cz.musicsquare.ui.theme.LocalEInk

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

/** Text písně místo obalu. Synchronizovaný text (LRC) zvýrazní a posouvá aktuální řádek. */
@Composable
fun LyricsView(state: PlayerUiState, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val c = rememberContainer()
    val repo = c.lyricsRepository
    val folder by repo.folder.collectAsState()
    val autoFetch by repo.autoFetch.collectAsState()
    val version by repo.version.collectAsState()
    val mediaId = state.mediaId
    val scope = rememberCoroutineScope()

    var fetching by remember(mediaId) { mutableStateOf(false) }
    var onlineNotFound by remember(mediaId) { mutableStateOf(false) }
    var loaded by remember(mediaId) { mutableStateOf<Lyrics?>(null) }
    var localChecked by remember(mediaId) { mutableStateOf(false) }

    LaunchedEffect(mediaId, folder, version, state.title, state.artist) {
        localChecked = false
        // Předchozí stahování mohlo být přerušeno (např. mezitím dorazil text z tagu)
        fetching = false
        val found = mediaId?.let { repo.load(it, trackIdOf(it), state.title, state.artist) }
        loaded = found
        localChecked = true
        if (found == null && autoFetch && !state.isRadio && state.title.isNotBlank() && !onlineNotFound) {
            fetching = true
            val online = repo.fetchOnline(state.title, state.artist, state.album, state.durationMs)
            fetching = false
            if (online != null) loaded = online else onlineNotFound = true
        }
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) repo.setFolder(uri)
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        val l = loaded
        if (fetching) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(str(R.string.lyrics_searching), style = MaterialTheme.typography.bodyMedium)
            }
        } else if (l == null && localChecked) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    str(if (onlineNotFound) R.string.lyrics_online_not_found else R.string.lyrics_none),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    str(if (folder == null) R.string.lyrics_none_hint else R.string.lyrics_none_hint_granted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!state.isRadio && state.title.isNotBlank()) {
                    FilledTonalButton(
                        onClick = {
                            onlineNotFound = false
                            fetching = true
                            scope.launch {
                                val online = repo.fetchOnline(state.title, state.artist, state.album, state.durationMs)
                                fetching = false
                                if (online != null) loaded = online else onlineNotFound = true
                            }
                        },
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.lyrics_fetch_online))
                    }
                }
                if (folder == null && !state.isRadio && !state.isNas) {
                    OutlinedButton(onClick = { pickFolder.launch(musicFolderHint()) }) {
                        Text(str(R.string.lyrics_pick_folder))
                    }
                }
            }
        } else if (l != null) {
            val current = if (l.synced) l.currentIndex(state.positionMs) else -1
            val listState = rememberLazyListState()
            val eInk = LocalEInk.current
            LaunchedEffect(current) {
                if (current >= 0) {
                    if (eInk) listState.scrollToItem((current - 2).coerceAtLeast(0))
                    else listState.animateScrollToItem((current - 2).coerceAtLeast(0))
                }
            }
            Column(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 20.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (l.synced) 10.dp else 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    itemsIndexed(l.lines) { i, line ->
                        val active = i == current
                        Text(
                            line.text.ifEmpty { " " },
                            style = if (l.synced) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                !l.synced || active -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            },
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (l.synced && line.timeMs != null) Modifier.clickable { onSeek(line.timeMs) }
                                    else Modifier
                                ),
                        )
                    }
                }
                if (l.source == Lyrics.Source.ONLINE) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        str(R.string.lyrics_source_online),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Výběr složky začne ve složce Hudba. */
private fun musicFolderHint(): Uri? =
    runCatching {
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")
    }.getOrNull()
