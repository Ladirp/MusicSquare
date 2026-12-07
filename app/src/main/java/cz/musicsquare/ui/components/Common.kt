package cz.musicsquare.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import cz.musicsquare.scan.ScanState
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.theme.MoodColors

/** Karta s průběhem skenování / analýzy (česky). */
@Composable
fun ScanProgressCard(state: ScanState, analyzedCount: Int, totalCount: Int, modifier: Modifier = Modifier) {
    val (title, progress) = when (state) {
        ScanState.Scanning -> "Prohledávám úložiště…" to null
        is ScanState.Analyzing -> {
            val p = if (state.total > 0) state.done.toFloat() / state.total else 0f
            "Analyzuji náladu skladeb: ${state.done} / ${state.total}" to p
        }
        ScanState.Finishing -> "Rozmisťuji skladby do čtverce…" to null
        ScanState.Failed -> "Skenování selhalo. Zkontrolujte oprávnění." to 0f
        ScanState.Idle -> return
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (progress == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            if (totalCount > 0) {
                Text(
                    "Hotovo: $analyzedCount z $totalCount skladeb. Analýza běží na pozadí, můžete zatím poslouchat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Obal alba s náhradní ikonou, když obal chybí. */
@Composable
fun Artwork(model: Any?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    var failed by remember(model) { mutableStateOf(model == null) }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(
                if (LocalEInk.current) Brush.linearGradient(listOf(Color(0xFFE6E6E6), Color(0xFFE6E6E6)))
                else Brush.linearGradient(listOf(MoodColors.Passionate.copy(alpha = 0.6f), MoodColors.Calm.copy(alpha = 0.6f)))
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(size * 0.5f))
        } else {
            AsyncImage(
                model = model,
                contentDescription = "Obal alba",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
