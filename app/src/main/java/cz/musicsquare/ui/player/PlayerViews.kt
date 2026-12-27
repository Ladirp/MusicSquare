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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.ui.platform.testTag
import cz.musicsquare.playback.PlayerUiState
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.theme.MonoFontFamily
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
    onSpeedChange: ((Float) -> Unit)? = null,
    onToggleLoop: (() -> Unit)? = null,
    onClearLoop: (() -> Unit)? = null,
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
    val topBar: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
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
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val controlsPane: @Composable (Modifier) -> Unit = { mod ->
        Column(
            modifier = mod,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    state.title.ifBlank { str(R.string.nothing_playing) },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    listOf(state.artist, state.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        formatTime(state.durationMs),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                    )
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
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(
                        if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) str(R.string.pause) else str(R.string.play),
                        modifier = Modifier.size(40.dp),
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
                if (onSpeedChange != null || onToggleLoop != null) {
                    PlaybackToolsRow(
                        state = state,
                        onSpeedChange = onSpeedChange,
                        onToggleLoop = onToggleLoop,
                        onClearLoop = onClearLoop,
                    )
                }
            }
            Text(
                str(R.string.player_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    BoxWithConstraints(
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
        val isTwoPane = maxWidth >= 640.dp || (maxWidth > maxHeight && maxWidth >= 520.dp)
        if (isTwoPane) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                topBar()
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.weight(1f).padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showLyrics && !state.isRadio) {
                            LyricsView(
                                state = state,
                                onSeek = onSeek,
                                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1f),
                            )
                        } else {
                            Artwork(
                                state.artworkUri,
                                size = 340.dp,
                                corner = 24.dp,
                                modifier = Modifier.widthIn(max = 380.dp).aspectRatio(1f),
                            )
                        }
                    }
                    controlsPane(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                topBar()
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
                controlsPane(Modifier.fillMaxWidth())
            }
        }
        if (showQueue) {
            QueueSheet(
                upcoming = state.upcoming,
                isPlaying = state.isPlaying,
                onJump = { container.playerConnection.jumpTo(it) },
                onRemove = { container.playerConnection.removeAt(it) },
                onMoveItem = { from, to -> container.playerConnection.moveItem(from, to) },
                onClearUpcoming = { container.playerConnection.clearUpcoming() },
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

private val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

private fun formatSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}" else "%.2f".format(speed).trimEnd('0')

/** Kompaktní řádek pro rychlost přehrávání a A–B smyčku. */
@Composable
private fun PlaybackToolsRow(
    state: PlayerUiState,
    onSpeedChange: ((Float) -> Unit)?,
    onToggleLoop: (() -> Unit)?,
    onClearLoop: (() -> Unit)?,
) {
    var speedMenu by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onSpeedChange != null) {
            val nonDefault = kotlin.math.abs(state.playbackSpeed - 1f) > 0.01f
            Box {
                AssistChip(
                    onClick = { speedMenu = true },
                    label = {
                        Text(
                            str(R.string.player_speed_label, formatSpeed(state.playbackSpeed)),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    },
                    colors = if (nonDefault) AssistChipDefaults.assistChipColors(
                        containerColor = primaryContainer,
                        labelColor = onPrimaryContainer,
                    ) else AssistChipDefaults.assistChipColors(),
                    modifier = Modifier.testTag("player_speed_chip"),
                )
                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                    SPEED_OPTIONS.forEach { spd ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    str(R.string.player_speed_label, formatSpeed(spd)),
                                    fontWeight = if (kotlin.math.abs(spd - state.playbackSpeed) < 0.01f) FontWeight.Bold else FontWeight.Normal,
                                    color = if (kotlin.math.abs(spd - state.playbackSpeed) < 0.01f) primary else MaterialTheme.colorScheme.onSurface,
                                    fontFamily = MonoFontFamily,
                                )
                            },
                            onClick = {
                                speedMenu = false
                                onSpeedChange(spd)
                            },
                        )
                    }
                }
            }
        }
        if (onToggleLoop != null) {
            val loopLabel = when {
                state.loopA != null && state.loopB != null ->
                    str(R.string.loop_ab_active, formatTime(state.loopA), formatTime(state.loopB))
                state.loopA != null ->
                    str(R.string.loop_a_active, formatTime(state.loopA)) + " → " + str(R.string.loop_set_b)
                else -> str(R.string.loop_set_a)
            }
            val loopActive = state.loopA != null
            AssistChip(
                onClick = onToggleLoop,
                label = {
                    Text(
                        loopLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                },
                colors = if (loopActive) AssistChipDefaults.assistChipColors(
                    containerColor = primaryContainer,
                    labelColor = onPrimaryContainer,
                ) else AssistChipDefaults.assistChipColors(),
                modifier = Modifier.testTag("player_ab_loop_chip"),
            )
            if (loopActive && onClearLoop != null) {
                AssistChip(
                    onClick = onClearLoop,
                    label = { Text(str(R.string.loop_clear)) },
                    modifier = Modifier.testTag("player_ab_loop_clear"),
                )
            }
        }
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
