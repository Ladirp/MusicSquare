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

/** Text písně místo obalu. Synchronizovaný text (LRC) zvýrazní a posouvá aktuální řádek. */
@Composable
fun LyricsView(state: PlayerUiState, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val c = rememberContainer()
    val repo = c.lyricsRepository
    val folder by repo.folder.collectAsState()
    val version by repo.version.collectAsState()
    val mediaId = state.mediaId
    val lyrics: Lyrics? by produceState<Lyrics?>(null, mediaId, folder, version) {
        value = mediaId?.let { repo.load(it, trackIdOf(it)) }
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) repo.setFolder(uri)
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        val l = lyrics
        if (l == null) {
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(str(R.string.lyrics_none), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(
                    str(if (folder == null) R.string.lyrics_none_hint else R.string.lyrics_none_hint_granted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (folder == null && !state.isRadio && !state.isNas) {
                    FilledTonalButton(onClick = { pickFolder.launch(musicFolderHint()) }) {
                        Text(str(R.string.lyrics_pick_folder))
                    }
                }
            }
        } else {
            val current = if (l.synced) l.currentIndex(state.positionMs) else -1
            val listState = rememberLazyListState()
            val eInk = LocalEInk.current
            LaunchedEffect(current) {
                if (current >= 0) {
                    if (eInk) listState.scrollToItem((current - 2).coerceAtLeast(0))
                    else listState.animateScrollToItem((current - 2).coerceAtLeast(0))
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 24.dp, horizontal = 8.dp),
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
        }
    }
}

/** Výběr složky začne ve složce Hudba. */
private fun musicFolderHint(): Uri? =
    runCatching {
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")
    }.getOrNull()
