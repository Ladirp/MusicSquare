package cz.musicsquare.ui.player

import cz.musicsquare.R
import cz.musicsquare.str
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import cz.musicsquare.playback.PlayerUiState
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.components.Artwork
import cz.musicsquare.ui.components.formatTime

/** Malý přehrávač nad spodní navigací. */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
) {
    if (!state.hasMedia) return
    val appColors = cz.musicsquare.ui.theme.LocalAppColors.current
    // Nový styl: mini přehrávač jako karta s jemnou linkou a zaoblením (GTW-35)
    val cardModifier = if (appColors.newStyle) {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .border(1.dp, appColors.line, MaterialTheme.shapes.medium)
            .clip(MaterialTheme.shapes.medium)
    } else Modifier.fillMaxWidth()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = cardModifier) {
        Column {
            val progress = if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f
            // Na e-inku bez průběžně se měnícího proužku (neustálé překreslování)
            if (!LocalEInk.current && !state.isRadio) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(state.artworkUri, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(
                        state.artist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onToggle) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) str(R.string.pause) else str(R.string.play),
                    )
                }
                if (!state.isRadio) {
                    IconButton(onClick = onNext) { Icon(Icons.Filled.SkipNext, contentDescription = str(R.string.next)) }
                }
            }
        }
    }
}

/** Celoobrazovkový přehrávač. */
@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    onClose: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    onSleepTimer: ((Int) -> Unit)? = null,
    onSleepAtEndOfTrack: (() -> Unit)? = null,
) {
    var dragPos by remember { mutableStateOf<Float?>(null) }
    var showLyrics by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    val container = cz.musicsquare.ui.components.rememberContainer()
    val context = androidx.compose.ui.platform.LocalContext.current
    val eInk = LocalEInk.current
    val defaultAccent = MaterialTheme.colorScheme.primary
    var extractedAccent by remember(state.artworkUri) { mutableStateOf<Color?>(null) }
    LaunchedEffect(state.artworkUri, eInk) {
        extractedAccent = if (eInk || state.artworkUri == null) null
        else cz.musicsquare.ui.art.extractArtworkAccent(context, state.artworkUri)
    }
    val targetAccent = extractedAccent ?: defaultAccent
    val animatedAccent by androidx.compose.animation.animateColorAsState(
        targetValue = targetAccent,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 600),
        label = "playerAccent",
    )
    val bgColor = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .background(
                if (eInk) Brush.verticalGradient(listOf(bgColor, bgColor))
                else Brush.verticalGradient(
                    0f to animatedAccent.copy(alpha = 0.42f),
                    0.52f to animatedAccent.copy(alpha = 0.14f),
                    1f to bgColor,
                )
            )
    ) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = str(R.string.close_player))
                }
                Spacer(Modifier.weight(1f))
                if (onSleepTimer != null && state.hasMedia) {
                    SleepTimerButton(state, onSleepTimer, onSleepAtEndOfTrack)
                }
                if (onShare != null && state.hasMedia && !state.isRadio && !state.isNas) {
                    IconButton(onClick = onShare) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = str(R.string.send_track))
                    }
                }
                if (!state.isRadio && !state.isNas && state.hasMedia) {
                    val id = cz.musicsquare.playback.trackIdOf(state.mediaId)
                    if (id != null) {
                        var placeOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { placeOpen = true }) {
                            Icon(Icons.Filled.Category, contentDescription = str(R.string.place_title))
                        }
                        if (placeOpen) {
                            cz.musicsquare.ui.components.PlacementDialog(state.title, listOf(id)) { placeOpen = false }
                        }
                    }
                }
                if (onHide != null && state.hasMedia && !state.isRadio && !state.isNas) {
                    IconButton(onClick = onHide) {
                        Icon(Icons.Filled.VisibilityOff, contentDescription = str(R.string.hide_track))
                    }
                }
                if (onDelete != null && state.hasMedia && !state.isRadio && !state.isNas) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = str(R.string.delete_track))
                    }
                }
            }

            // Pořadí ve frontě pod lištou ikon (do řádku se s ikonami nevejde)
            Text(
                if (state.isRadio) str(R.string.internet_radio)
                else if (state.queueSize > 0) str(R.string.track_n_of, state.queueIndex + 1, state.queueSize) else str(R.string.player),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )

            if (showLyrics && !state.isRadio) {
                LyricsView(
                    state = state,
                    onSeek = onSeek,
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f),
                )
            } else {
                Artwork(
                    state.artworkUri,
                    size = 320.dp,
                    corner = 24.dp,
                    modifier = Modifier.widthIn(max = 360.dp).aspectRatio(1f),
                )
            }

            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    state.title.ifBlank { str(R.string.nothing_playing) },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
                Text(
                    listOf(state.artist, state.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }

            SleepTimerInfo(state)

            if (state.isRadio) {
                Text(
                    if (state.isBuffering) str(R.string.loading_stream) else str(R.string.live_dot),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else Column(Modifier.fillMaxWidth()) {
                val dur = state.durationMs.coerceAtLeast(1)
                Slider(
                    value = dragPos ?: (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    onValueChange = { dragPos = it },
                    onValueChangeFinished = {
                        dragPos?.let { onSeek((it * dur).toLong()) }
                        dragPos = null
                    },
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        formatTime(dragPos?.let { (it * dur).toLong() } ?: state.positionMs),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val activeTint = MaterialTheme.colorScheme.primary
                val idleTint = MaterialTheme.colorScheme.onSurfaceVariant
                if (!state.isRadio) IconButton(onClick = onShuffle) {
                    Icon(Icons.Filled.Shuffle, contentDescription = str(R.string.shuffle), tint = if (state.shuffle) activeTint else idleTint)
                }
                if (!state.isRadio) IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = str(R.string.previous), modifier = Modifier.size(36.dp))
                }
                FilledIconButton(
                    onClick = onToggle,
                    modifier = Modifier.size(76.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) str(R.string.pause) else str(R.string.play),
                        modifier = Modifier.size(44.dp),
                    )
                }
                if (!state.isRadio) IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = str(R.string.next), modifier = Modifier.size(36.dp))
                }
                if (!state.isRadio) IconButton(onClick = onRepeat) {
                    Icon(
                        if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = when (state.repeatMode) {
                            Player.REPEAT_MODE_ONE -> str(R.string.repeat_one)
                            Player.REPEAT_MODE_ALL -> str(R.string.repeat_all)
                            else -> str(R.string.repeat_off)
                        },
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) activeTint else idleTint,
                    )
                }
            }
            if (state.hasMedia && !state.isRadio) {
                PlayerActionRow(
                    state = state,
                    showLyrics = showLyrics,
                    onLyrics = { showLyrics = !showLyrics },
                    onQueue = { showQueue = true },
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                str(R.string.player_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (showQueue) {
            QueueSheet(
                upcoming = state.upcoming,
                isPlaying = state.isPlaying,
                onJump = { container.playerConnection.jumpTo(it) },
                onRemove = { container.playerConnection.removeAt(it) },
                onMoveEarlier = { container.playerConnection.moveEarlier(it) },
                onDismiss = { showQueue = false },
            )
        }
    }
}

/** Řádek pod ovládáním: Oblíbená, Do playlistu, Fronta, Text písně. */
@Composable
private fun PlayerActionRow(
    state: PlayerUiState,
    showLyrics: Boolean,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
) {
    val c = cz.musicsquare.ui.components.rememberContainer()
    val playlists by c.playlistStore.state.collectAsState()
    val trackId = if (state.isNas) null else cz.musicsquare.playback.trackIdOf(state.mediaId)
    var addOpen by remember { mutableStateOf(false) }
    val active = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackId != null) {
            val fav = playlists.isFavorite(trackId)
            IconButton(onClick = { c.playlistStore.toggleFavorite(trackId) }) {
                Icon(
                    if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = str(if (fav) R.string.fav_remove else R.string.fav_add),
                    tint = if (fav) active else idle,
                )
            }
            IconButton(onClick = { addOpen = true }) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = str(R.string.add_to_playlist), tint = idle)
            }
        }
        IconButton(onClick = onQueue) {
            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = str(R.string.queue), tint = idle)
        }
        IconButton(onClick = onLyrics) {
            Icon(Icons.Filled.FormatQuote, contentDescription = str(R.string.lyrics), tint = if (showLyrics) active else idle)
        }
    }
    if (addOpen && trackId != null) {
        cz.musicsquare.ui.components.AddToPlaylistDialog(listOf(trackId), state.title) { addOpen = false }
    }
}

/** Tlačítko časovače vypnutí s nabídkou délky. */
@Composable
private fun SleepTimerButton(
    state: PlayerUiState,
    onSleepTimer: (Int) -> Unit,
    onSleepAtEndOfTrack: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val active = state.sleepAt != null || state.sleepAtEndOfTrack
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Filled.Hotel, // postel s člověkem
                contentDescription = str(R.string.sleep_timer),
                tint = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                str(R.string.sleep_timer),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            listOf(15, 30, 45, 60, 90).forEach { m ->
                DropdownMenuItem(
                    text = { Text(str(R.string.sleep_minutes, m)) },
                    onClick = { open = false; onSleepTimer(m) },
                )
            }
            if (onSleepAtEndOfTrack != null && !state.isRadio) {
                DropdownMenuItem(
                    text = { Text(str(R.string.sleep_end_of_track)) },
                    onClick = { open = false; onSleepAtEndOfTrack() },
                )
            }
            if (active) {
                DropdownMenuItem(
                    text = { Text(str(R.string.sleep_off)) },
                    onClick = { open = false; onSleepTimer(0) },
                )
            }
        }
    }
}

/** Řádek „Vypne se za N min“ pod názvem skladby. */
@Composable
private fun SleepTimerInfo(state: PlayerUiState) {
    val endAt = state.sleepAt
    if (endAt == null && !state.sleepAtEndOfTrack) return
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAt) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(15_000)
        }
    }
    val text = if (endAt != null) {
        val min = ((endAt - now + 59_999) / 60_000).coerceAtLeast(1)
        str(R.string.sleep_remaining, min.toInt())
    } else str(R.string.sleep_after_track)
    Text(
        "⏾ " + text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}
