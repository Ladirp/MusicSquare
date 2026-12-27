package cz.musicsquare.ui.stats

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import cz.musicsquare.R
import cz.musicsquare.data.stats.ListeningStats
import cz.musicsquare.data.stats.MoodPoint
import cz.musicsquare.scan.Genre
import cz.musicsquare.str
import cz.musicsquare.ui.components.rememberContainer
import cz.musicsquare.ui.square.moodColor
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.theme.MoodColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = rememberContainer().statsStore
    val stats by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(
                str(R.string.stats_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (stats.totalPlays > 0 || stats.totalListeningMs > 0) {
                IconButton(onClick = { confirmReset = true }) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = str(R.string.stats_reset))
                }
            }
        }

        if (stats.totalPlays == 0 && stats.totalListeningMs < 60_000L) {
            Box(
                Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Filled.BarChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Text(
                        str(R.string.stats_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        str(R.string.stats_empty_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Summary metrics row
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetricCard(
                        label = str(R.string.stats_time_label),
                        value = formatListeningTime(stats.totalListeningMs),
                        modifier = Modifier.weight(1f),
                    )
                    MetricCard(
                        label = str(R.string.stats_plays_label),
                        value = stats.totalPlays.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Shareable Music Map card button
                Button(
                    onClick = {
                        if (!sharing) {
                            sharing = true
                            scope.launch {
                                val ok = shareMusicMapCard(context, stats)
                                sharing = false
                                if (!ok) {
                                    Toast.makeText(context, str(R.string.stats_share_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = !sharing,
                    modifier = Modifier.fillMaxWidth().testTag("share_music_map_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.stats_share_card))
                }

                // Mood Heatmap inside the Square
                if (stats.moodPoints.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                str(R.string.stats_mood_map_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                str(R.string.stats_mood_map_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MoodHeatSquare(
                                points = stats.moodPoints,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp)),
                            )
                        }
                    }
                }

                // Top Artists
                val topArtists = remember(stats) { stats.topArtists(5) }
                if (topArtists.isNotEmpty()) {
                    RankedBarCard(
                        title = str(R.string.stats_top_artists),
                        items = topArtists,
                    )
                }

                // Top Genres
                val topGenres = remember(stats) {
                    stats.topGenres(5).map { (raw, count) ->
                        (Genre.of(raw)?.label ?: raw) to count
                    }
                }
                if (topGenres.isNotEmpty()) {
                    RankedBarCard(
                        title = str(R.string.stats_top_genres),
                        items = topGenres,
                    )
                }

                // Top Tracks
                val topTracks = remember(stats) { stats.topTracks(5) }
                if (topTracks.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                str(R.string.stats_top_tracks),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            topTracks.forEachIndexed { idx, t ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${idx + 1}.",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(28.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            t.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (t.artist.isNotBlank()) {
                                            Text(
                                                t.artist,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        "${t.count}×",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    str(R.string.stats_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(str(R.string.stats_reset)) },
            text = { Text(str(R.string.stats_reset_confirm)) },
            confirmButton = {
                Button(onClick = { store.reset(); confirmReset = false }) {
                    Text(str(R.string.stats_reset))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(str(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RankedBarCard(title: String, items: List<Pair<String, Int>>) {
    val max = items.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            items.forEachIndexed { idx, (label, count) ->
                val target = count.toFloat() / max.toFloat()
                val anim by animateFloatAsState(targetValue = target, animationSpec = tween(450), label = "bar")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${idx + 1}. $label",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${count}×",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { anim.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun MoodHeatSquare(points: List<MoodPoint>, modifier: Modifier = Modifier) {
    val eInk = LocalEInk.current
    val maxPlays = points.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
    Box(modifier) {
        ComposeCanvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val grid = 4
            val cw = w / grid
            val ch = h / grid
            for (r in 0 until grid) {
                for (c in 0 until grid) {
                    val x = (c + 0.5f) / grid * 2f - 1f
                    val y = 1f - (r + 0.5f) / grid * 2f
                    val col = moodColor(x, y)
                    drawRoundRect(
                        color = if (eInk) col.copy(alpha = 0.25f) else col.copy(alpha = 0.48f),
                        topLeft = Offset(c * cw + 2f, r * ch + 2f),
                        size = Size(cw - 4f, ch - 4f),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                }
            }
            if (!eInk) drawRect(Color.Black.copy(alpha = 0.22f))

            points.forEach { p ->
                val cx = (p.x + 1f) / 2f * w
                val cy = (1f - p.y) / 2f * h
                val ratio = (p.plays.toFloat() / maxPlays).coerceIn(0.15f, 1f)
                val radius = (w * 0.03f) + ratio * (w * 0.09f)
                if (!eInk) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.78f * ratio + 0.2f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = radius * 1.4f,
                        ),
                        radius = radius * 1.4f,
                        center = Offset(cx, cy),
                    )
                }
                drawCircle(
                    color = if (eInk) Color.Black else Color.White.copy(alpha = 0.92f),
                    radius = (radius * 0.34f).coerceAtLeast(6f),
                    center = Offset(cx, cy),
                )
            }
        }
        HeatCorner(str(R.string.mood_exciting), Modifier.align(Alignment.TopStart))
        HeatCorner(str(R.string.mood_joyful), Modifier.align(Alignment.TopEnd))
        HeatCorner(str(R.string.mood_passionate), Modifier.align(Alignment.BottomStart))
        HeatCorner(str(R.string.mood_calm), Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun HeatCorner(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = modifier
            .padding(8.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private fun formatListeningTime(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h > 0) String.format(Locale.getDefault(), "%d h %d min", h, m) else "$m min"
}

/** Renders a 1080×1350 PNG summary card of the user's Music Map and opens Android's share sheet. */
private suspend fun shareMusicMapCard(context: Context, stats: ListeningStats): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val w = 1080
            val h = 1350
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val bgPaint = Paint().apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(0xFF0E1B2A.toInt(), 0xFF132E3B.toInt(), 0xFF1A142E.toInt()),
                    null,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 68f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFB8CBD6.toInt()
                textSize = 34f
            }
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textSize = 36f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFE8F1F5.toInt()
                textSize = 34f
            }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF2EC4B6.toInt()
                textSize = 54f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            canvas.drawText(str(R.string.app_name), 72f, 118f, titlePaint)
            canvas.drawText(str(R.string.stats_title), 72f, 170f, subPaint)

            // Mood square preview (600×600)
            val sqSize = 560f
            val sqLeft = (w - sqSize) / 2f
            val sqTop = 220f
            val grid = 4
            val cell = sqSize / grid
            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (r in 0 until grid) {
                for (c in 0 until grid) {
                    val x = (c + 0.5f) / grid * 2f - 1f
                    val y = 1f - (r + 0.5f) / grid * 2f
                    cellPaint.color = moodColor(x, y).copy(alpha = 0.62f).toArgb()
                    val rect = RectF(sqLeft + c * cell + 4f, sqTop + r * cell + 4f, sqLeft + (c + 1) * cell - 4f, sqTop + (r + 1) * cell - 4f)
                    canvas.drawRoundRect(rect, 18f, 18f, cellPaint)
                }
            }
            val maxPlays = stats.moodPoints.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
            stats.moodPoints.forEach { p ->
                val cx = sqLeft + (p.x + 1f) / 2f * sqSize
                val cy = sqTop + (1f - p.y) / 2f * sqSize
                val ratio = (p.plays.toFloat() / maxPlays).coerceIn(0.2f, 1f)
                cellPaint.color = android.graphics.Color.argb((120 + 120 * ratio).toInt(), 255, 255, 255)
                canvas.drawCircle(cx, cy, 12f + 26f * ratio, cellPaint)
            }

            // Metrics
            canvas.drawText(formatListeningTime(stats.totalListeningMs), 72f, 880f, accentPaint)
            canvas.drawText(str(R.string.stats_time_label), 72f, 922f, subPaint)
            canvas.drawText("${stats.totalPlays}", 620f, 880f, accentPaint)
            canvas.drawText(str(R.string.stats_plays_label), 620f, 922f, subPaint)

            // Top artists
            canvas.drawText(str(R.string.stats_top_artists), 72f, 1005f, labelPaint)
            var yPos = 1055f
            stats.topArtists(4).forEachIndexed { idx, (artist, count) ->
                val display = if (artist.length > 32) artist.take(31) + "…" else artist
                canvas.drawText("${idx + 1}. $display  (${count}×)", 72f, yPos, bodyPaint)
                yPos += 48f
            }

            // Footer
            subPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("${str(R.string.app_name)} · Music Map", w / 2f, 1300f, subPaint)

            val dir = File(context.cacheDir, "shared_stats").apply { mkdirs() }
            val outFile = File(dir, "squareplayer_music_map.png")
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            bmp.recycle()

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, str(R.string.stats_share_card)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
