package cz.musicsquare.ui.player

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import cz.musicsquare.R
import cz.musicsquare.playback.QueueEntry
import cz.musicsquare.playback.isNasId
import cz.musicsquare.playback.isRadioId
import cz.musicsquare.playback.trackIdOf
import cz.musicsquare.str
import cz.musicsquare.ui.components.Artwork
import cz.musicsquare.ui.components.rememberContainer
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Interactive playback queue sheet with drag-to-reorder handles, swipe-to-remove gestures,
 * clear upcoming action, and one-tap save queue as playlist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    upcoming: List<QueueEntry>,
    isPlaying: Boolean,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMoveItem: (fromIndex: Int, toIndex: Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val container = rememberContainer()

    var items by remember { mutableStateOf(upcoming) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    // Pořadí při začátku tažení (indexy v něm platí, i když se mezitím změní hrající skladba)
    var dragStartItems by remember { mutableStateOf<List<QueueEntry>>(emptyList()) }
    var itemHeightPx by remember { mutableIntStateOf(160) }
    var showSaveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(upcoming, draggingKey) {
        if (draggingKey == null) items = upcoming
    }

    val saveableTrackIds = remember(items) {
        items.mapNotNull { e ->
            if (isRadioId(e.mediaId) || isNasId(e.mediaId)) null else trackIdOf(e.mediaId)
        }.distinct()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    str(R.string.queue),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (saveableTrackIds.isNotEmpty()) {
                    IconButton(
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.testTag("queue_save_playlist_button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = str(R.string.queue_save_playlist),
                        )
                    }
                }
                if (items.size > 1) {
                    IconButton(
                        onClick = onClearUpcoming,
                        modifier = Modifier.testTag("queue_clear_button"),
                    ) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = str(R.string.queue_clear),
                        )
                    }
                }
            }
            Text(
                str(R.string.queue_drag_swipe_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp)) {
            itemsIndexed(items, key = { _, e -> "${e.index}_${e.mediaId}" }) { pos, e ->
                val key = "${e.index}_${e.mediaId}"
                val current = pos == 0
                val isDragging = draggingKey == key

                if (pos == 1) {
                    Text(
                        str(R.string.queue_next_up),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
                    )
                }

                val rowContent: @Composable () -> Unit = {
                    Surface(
                        onClick = { if (!current && draggingKey == null) onJump(e.index) },
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = if (isDragging) 6.dp else 0.dp,
                        shadowElevation = if (isDragging) 8.dp else 0.dp,
                        color = when {
                            current -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            isDragging -> MaterialTheme.colorScheme.surfaceContainerHighest
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { if (it.height > 0 && !current) itemHeightPx = it.height },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(e.artworkUri, 40.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (e.artist.isNotBlank()) {
                                    Text(
                                        e.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (current) {
                                if (isPlaying) {
                                    Icon(
                                        Icons.Filled.Equalizer,
                                        contentDescription = str(R.string.playing),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp),
                                    )
                                }
                            } else {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .testTag("queue_drag_handle_$pos")
                                        .pointerInput(key, items.size) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    val idx = items.indexOfFirst { "${it.index}_${it.mediaId}" == key }
                                                    if (idx >= 1) {
                                                        draggingKey = key
                                                        dragStartItems = items
                                                        dragOffsetY = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    }
                                                },
                                                onDrag = { change, dragAmount ->
                                                    if (draggingKey != key) return@detectDragGestures
                                                    change.consume()
                                                    dragOffsetY += dragAmount.y
                                                    val step = itemHeightPx.coerceAtLeast(1)
                                                    val curPos = items.indexOfFirst { "${it.index}_${it.mediaId}" == key }
                                                    val shift = (dragOffsetY / step).roundToInt()
                                                    if (shift != 0 && curPos >= 1) {
                                                        val targetPos = (curPos + shift).coerceIn(1, items.lastIndex)
                                                        if (targetPos != curPos) {
                                                            val mutable = items.toMutableList()
                                                            val moved = mutable.removeAt(curPos)
                                                            mutable.add(targetPos, moved)
                                                            items = mutable
                                                            dragOffsetY -= (targetPos - curPos) * step
                                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                },
                                                onDragEnd = {
                                                    val endPos = items.indexOfFirst { "${it.index}_${it.mediaId}" == key }
                                                    val before = dragStartItems
                                                    val startPos = before.indexOfFirst { "${it.index}_${it.mediaId}" == key }
                                                    draggingKey = null
                                                    dragOffsetY = 0f
                                                    if (startPos >= 1 && endPos >= 1 && startPos != endPos) {
                                                        val fromPlayerIndex = before.getOrNull(startPos)?.index
                                                        val toPlayerIndex = before.getOrNull(endPos)?.index
                                                        if (fromPlayerIndex != null && toPlayerIndex != null) {
                                                            onMoveItem(fromPlayerIndex, toPlayerIndex)
                                                        }
                                                    }
                                                },
                                                onDragCancel = {
                                                    draggingKey = null
                                                    dragOffsetY = 0f
                                                    items = dragStartItems
                                                },
                                            )
                                        },
                                ) {
                                    Icon(
                                        Icons.Filled.DragHandle,
                                        contentDescription = str(R.string.queue_drag_handle),
                                        tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onRemove(e.index) },
                                    modifier = Modifier.testTag("queue_remove_$pos"),
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = str(R.string.queue_remove),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                        },
                ) {
                    if (current) {
                        rowContent()
                    } else {
                        val dismissState = rememberSwipeToDismissBoxState()
                        // Odebrat až po dokončení tahu a jen jednou (confirmValueChange se volá opakovaně)
                        LaunchedEffect(dismissState.currentValue) {
                            if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onRemove(e.index)
                                // Stejná skladba dvakrát za sebou: řádek zůstává, vrátí se na místo
                                delay(800)
                                dismissState.reset()
                            }
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            enableDismissFromStartToEnd = false,
                            enableDismissFromEndToStart = true,
                            // Stejný obal i při tažení, jinak by se tažení hned přerušilo
                            gesturesEnabled = !isDragging,
                            backgroundContent = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = str(R.string.queue_remove),
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            },
                        ) {
                            rowContent()
                        }
                    }
                }
                Spacer(Modifier.padding(top = 4.dp))
            }
        }
    }

    if (showSaveDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(str(R.string.queue_save_playlist)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(str(R.string.playlist_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("queue_playlist_name_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = name.trim().ifBlank { str(R.string.queue) }
                        container.playlistStore.create(finalName, saveableTrackIds)
                        Toast.makeText(
                            context,
                            str(R.string.queue_saved_playlist, finalName),
                            Toast.LENGTH_SHORT,
                        ).show()
                        showSaveDialog = false
                    },
                    modifier = Modifier.testTag("queue_save_playlist_confirm"),
                ) {
                    Text(str(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(str(R.string.cancel))
                }
            },
        )
    }
}
