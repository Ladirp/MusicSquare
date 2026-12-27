package cz.musicsquare.ui.square

import cz.musicsquare.R
import cz.musicsquare.str
import cz.musicsquare.plural
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.launch

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import cz.musicsquare.ui.components.shareInvite
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cz.musicsquare.data.SquareKind
import cz.musicsquare.data.db.TrackEntity
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import cz.musicsquare.scan.ScanState
import cz.musicsquare.ui.components.ScanProgressCard
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.theme.MoodColors
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.BoxWithConstraints

private const val GRID = 6

/** Barva libovolného bodu čtverce – bilineární interpolace barev čtyř rohů. */
fun moodColor(x: Float, y: Float): Color {
    val u = ((x + 1f) / 2f).coerceIn(0f, 1f)        // 0 = vlevo, 1 = vpravo
    val v = ((1f - y) / 2f).coerceIn(0f, 1f)        // 0 = nahoře, 1 = dole
    val top = lerp(MoodColors.Exciting, MoodColors.Joyful, u)
    val bottom = lerp(MoodColors.Passionate, MoodColors.Calm, u)
    return lerp(top, bottom, v)
}

/** Slovní popis vybraného bodu ve zvoleném čtverci. */
fun squareLabel(kind: SquareKind, x: Float, y: Float): String {
    if (kind == SquareKind.Mood) return moodLabel(x, y)
    if (kind == SquareKind.Genre) {
        val genre = cz.musicsquare.data.GenreLayout.nearest(x, y)
        val e = cz.musicsquare.data.GenreLayout.energyOf(x, y)
        val energy = when {
            e > 0.68f -> str(R.string.en_high)
            e < 0.4f -> str(R.string.en_relaxed)
            else -> str(R.string.en_bal)
        }
        return str(R.string.music_label, energy, genre.label.lowercase())
    }
    val speed = when {
        y > 0.5f -> str(R.string.spd_vfast)
        y > 0.1f -> str(R.string.spd_faster)
        y > -0.1f -> str(R.string.spd_mid)
        y > -0.5f -> str(R.string.spd_slower)
        else -> str(R.string.spd_vslow)
    }
    val side = when {
        x > 0.5f -> str(R.string.strongly, kind.rightLabel.lowercase())
        x > 0.1f -> kind.rightLabel.lowercase()
        x > -0.1f -> str(R.string.in_between)
        x > -0.5f -> kind.leftLabel.lowercase()
        else -> str(R.string.strongly, kind.leftLabel.lowercase())
    }
    return str(R.string.music_label, speed, side)
}

/** Slovní popis nálady pro vybraný bod. */
fun moodLabel(x: Float, y: Float): String {
    val energy = when {
        y > 0.5f -> str(R.string.en_vhigh)
        y > 0.1f -> str(R.string.en_high)
        y > -0.1f -> str(R.string.en_bal)
        y > -0.5f -> str(R.string.en_relaxed)
        else -> str(R.string.en_vcalm)
    }
    val tone = when {
        x > 0.4f -> str(R.string.tone_bright)
        x > -0.4f -> str(R.string.tone_neutral)
        else -> str(R.string.tone_dark)
    }
    return str(R.string.music_label, energy, tone)
}

@Composable
fun MusicSquareScreen(
    tracks: List<TrackEntity>,
    scanState: ScanState,
    selected: Pair<Float, Float>?,
    kind: SquareKind,
    onKindChange: (SquareKind) -> Unit,
    onPick: (Float, Float) -> Int,
    onAnalyze: () -> Unit,
    modifier: Modifier = Modifier,
    onHelp: () -> Unit = {},
    selectedPath: List<Pair<Float, Float>> = emptyList(),
    onPickPath: ((List<Pair<Float, Float>>) -> Int)? = null,
) {
    // Ve čtverci Žánrů jen žánry, které mají aspoň jednu skladbu (musí být před výpočtem bodů)
    remember(tracks) {
        cz.musicsquare.data.GenreLayout.setPresent(tracks.mapNotNull { cz.musicsquare.scan.Genre.of(it.genre) }.toSet())
    }
    val analyzed = remember(tracks) { tracks.filter { it.analyzed } }
    val placed = remember(tracks, kind) { tracks.filter { kind.isPlaced(it) } }
    val waiting = remember(tracks, kind) { tracks.count { it.analyzed && !it.analysisFailed && !kind.isPlaced(it) } }
    var lastQueueSize by remember { mutableStateOf<Int?>(null) }
    var pathMode by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Vlastní obrázek čtverce: verze se zvýší po změně, aby se obrázek načetl znovu
    var bgVersion by remember { mutableIntStateOf(0) }
    var background by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(kind, bgVersion) { background = SquareBackground.load(context, kind) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (SquareBackground.save(context, kind, uri)) bgVersion++
        }
    }
    var menuOpen by remember { mutableStateOf(false) }

    val headerRow: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "SquarePlayer",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = { shareInvite(context) }) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(str(R.string.invite))
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = str(R.string.more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.square_custom_image)) },
                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.help)) },
                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        onClick = { menuOpen = false; onHelp() },
                    )
                    if (background != null) {
                        DropdownMenuItem(
                            text = { Text(str(R.string.square_reset_colors)) },
                            leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                SquareBackground.reset(context, kind)
                                bgVersion++
                            },
                        )
                    }
                }
            }
        }
    }

    val controlsContent: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            SquareKind.entries.forEach { k ->
                FilterChip(
                    selected = k == kind,
                    onClick = { onKindChange(k) },
                    label = { Text(k.label) },
                )
            }
        }
        if (onPickPath != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                FilterChip(
                    selected = !pathMode,
                    onClick = { pathMode = false },
                    label = { Text(str(R.string.sq_mode_point)) },
                    modifier = Modifier.testTag("square_mode_point"),
                )
                FilterChip(
                    selected = pathMode,
                    onClick = { pathMode = true },
                    label = { Text(str(R.string.sq_mode_path)) },
                    modifier = Modifier.testTag("square_mode_path"),
                )
            }
        }
        Text(
            if (pathMode) str(R.string.sq_path_hint) else str(R.string.square_help, kind.description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        ScanProgressCard(scanState, analyzedCount = analyzed.size, totalCount = tracks.size)
        if (kind == SquareKind.Genre) {
            val noGenre = tracks.size - placed.size
            if (noGenre > 0) {
                Text(
                    str(R.string.sq_genre_missing, plural(R.plurals.tracks, noGenre)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (kind == SquareKind.Character && waiting > 0 && scanState == ScanState.Idle) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    str(R.string.square_waiting, plural(R.plurals.tracks, waiting)),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Button(onClick = onAnalyze) { Text(str(R.string.analyze)) }
            }
        }
    }

    val info = when {
        pathMode && selectedPath.size >= 2 && lastQueueSize != null ->
            str(R.string.sq_path_queue, plural(R.plurals.tracks, lastQueueSize!!))
        selected != null ->
            squareLabel(kind, selected.first, selected.second) +
                (lastQueueSize?.let { str(R.string.in_queue, plural(R.plurals.tracks, it)) } ?: "")
        placed.isEmpty() -> str(R.string.square_empty)
        else -> str(R.string.square_count, plural(R.plurals.tracks, placed.size))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val isTwoPane = maxWidth >= 680.dp || (maxWidth > maxHeight && maxWidth >= 540.dp)
        if (isTwoPane) {
            val squareSize = minOf(maxWidth * 0.54f, maxHeight - 16.dp, 640.dp).coerceAtLeast(220.dp)
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1.1f),
                    contentAlignment = Alignment.Center,
                ) {
                    MoodSquare(
                        tracks = placed,
                        kind = kind,
                        background = background,
                        selected = selected,
                        pathMode = pathMode && onPickPath != null,
                        selectedPath = selectedPath,
                        onPick = { x, y -> lastQueueSize = onPick(x, y) },
                        onPickPath = { pts -> onPickPath?.let { lastQueueSize = it(pts) } },
                        modifier = Modifier.size(squareSize),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(0.9f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    headerRow()
                    controlsContent()
                    Text(
                        info,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                headerRow()
                controlsContent()
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val maxSquare = if (maxWidth >= 600.dp) 620.dp else 520.dp
                    MoodSquare(
                        tracks = placed,
                        kind = kind,
                        background = background,
                        selected = selected,
                        pathMode = pathMode && onPickPath != null,
                        selectedPath = selectedPath,
                        onPick = { x, y -> lastQueueSize = onPick(x, y) },
                        onPickPath = { pts -> onPickPath?.let { lastQueueSize = it(pts) } },
                        modifier = Modifier
                            .widthIn(max = maxSquare)
                            .fillMaxWidth()
                            .aspectRatio(1f),
                    )
                }
                Text(
                    info,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MoodSquare(
    tracks: List<TrackEntity>,
    kind: SquareKind,
    background: ImageBitmap?,
    selected: Pair<Float, Float>?,
    pathMode: Boolean,
    selectedPath: List<Pair<Float, Float>>,
    onPick: (Float, Float) -> Unit,
    onPickPath: (List<Pair<Float, Float>>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragPoint by remember { mutableStateOf<Offset?>(null) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var lastCell by remember { mutableIntStateOf(-1) }

    val eInk = LocalEInk.current
    // Na e-inku žádná nekonečná animace (displej by neustále překresloval a blikal)
    val pulse = if (eInk) 1f else {
        val p by rememberInfiniteTransition(label = "pulse").animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulseAnim",
        )
        p
    }

    fun toCoords(o: Offset): Pair<Float, Float> {
        val w = size.width.coerceAtLeast(1)
        val h = size.height.coerceAtLeast(1)
        val x = (o.x / w * 2f - 1f).coerceIn(-1f, 1f)
        val y = (1f - o.y / h * 2f).coerceIn(-1f, 1f)
        return x to y
    }

    fun cellOf(o: Offset): Int {
        val cx = (o.x / size.width.coerceAtLeast(1) * GRID).toInt().coerceIn(0, GRID - 1)
        val cy = (o.y / size.height.coerceAtLeast(1) * GRID).toInt().coerceIn(0, GRID - 1)
        return cy * GRID + cx
    }

    val squareBg = cz.musicsquare.ui.theme.LocalAppColors.current.squareBackground
    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(20.dp))
                .background(if (eInk) Color.White else squareBg)
                .pointerInput(pathMode) {
                    size = this.size
                    detectTapGestures { o ->
                        size = this.size
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val (x, y) = toCoords(o)
                        onPick(x, y)
                    }
                }
                .pointerInput(pathMode) {
                    detectDragGestures(
                        onDragStart = { o ->
                            size = this.size
                            dragPoint = o
                            if (pathMode) activeStroke = listOf(o)
                            lastCell = cellOf(o)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val p = Offset(
                                change.position.x.coerceIn(0f, this.size.width.toFloat()),
                                change.position.y.coerceIn(0f, this.size.height.toFloat()),
                            )
                            dragPoint = p
                            if (pathMode) {
                                val prev = activeStroke.lastOrNull()
                                if (prev == null || kotlin.math.hypot(p.x - prev.x, p.y - prev.y) >= 12f) {
                                    activeStroke = activeStroke + p
                                }
                            }
                            val cell = cellOf(p)
                            if (cell != lastCell) {
                                lastCell = cell
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = {
                            if (pathMode && activeStroke.size >= 2) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPickPath(activeStroke.map(::toCoords))
                            } else {
                                dragPoint?.let { p ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val (x, y) = toCoords(p)
                                    onPick(x, y)
                                }
                            }
                            activeStroke = emptyList()
                            dragPoint = null
                        },
                        onDragCancel = {
                            activeStroke = emptyList()
                            dragPoint = null
                        },
                    )
                },
        ) {
            val w = this.size.width
            val h = this.size.height
            val gap = with(density) { 3.dp.toPx() }
            val cellW = w / GRID
            val cellH = h / GRID
            val corner = CornerRadius(with(density) { 10.dp.toPx() })

            val activePoint: Offset? = dragPoint ?: selected?.let { (x, y) ->
                Offset((x + 1f) / 2f * w, (1f - y) / 2f * h)
            }
            val activeCell = activePoint?.let {
                val cx = (it.x / cellW).toInt().coerceIn(0, GRID - 1)
                val cy = (it.y / cellH).toInt().coerceIn(0, GRID - 1)
                cy * GRID + cx
            } ?: -1

            // 1a) Vlastní obrázek místo barev: obrázek + jemná mřížka pro orientaci
            if (background != null) {
                drawImage(
                    background,
                    dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()),
                )
                drawRect(Color.Black.copy(alpha = if (eInk) 0.08f else 0.22f))
                val line = if (eInk) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.22f)
                for (i in 1 until GRID) {
                    drawLine(line, Offset(i * cellW, 0f), Offset(i * cellW, h), strokeWidth = with(density) { 1.dp.toPx() })
                    drawLine(line, Offset(0f, i * cellH), Offset(w, i * cellH), strokeWidth = with(density) { 1.dp.toPx() })
                }
                if (activeCell >= 0) {
                    val col = activeCell % GRID
                    val row = activeCell / GRID
                    drawRoundRect(
                        color = if (eInk) Color.Black else Color.White.copy(alpha = 0.9f),
                        topLeft = Offset(col * cellW + gap / 2, row * cellH + gap / 2),
                        size = Size(cellW - gap, cellH - gap),
                        cornerRadius = corner,
                        style = Stroke(width = with(density) { 2.dp.toPx() }),
                    )
                }
            }

            // 1) Barevná mřížka s jemným přechodem uvnitř buněk
            if (background == null && kind != SquareKind.Genre) for (row in 0 until GRID) {
                for (col in 0 until GRID) {
                    val left = col * cellW
                    val top = row * cellH
                    val x0 = left / w * 2f - 1f
                    val x1 = (left + cellW) / w * 2f - 1f
                    val y0 = 1f - top / h * 2f
                    val y1 = 1f - (top + cellH) / h * 2f
                    val isActive = row * GRID + col == activeCell
                    val alpha = if (isActive || eInk) 1f else 0.78f
                    if (eInk) {
                        // Plná barva bez přechodu – na barevném e-inku je nejčitelnější
                        drawRoundRect(
                            color = moodColor((x0 + x1) / 2f, (y0 + y1) / 2f),
                            topLeft = Offset(left + gap / 2, top + gap / 2),
                            size = Size(cellW - gap, cellH - gap),
                            cornerRadius = corner,
                        )
                    } else drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                moodColor(x0, y0).copy(alpha = alpha),
                                moodColor(x1, y1).copy(alpha = alpha * 0.85f),
                            ),
                            start = Offset(left, top),
                            end = Offset(left + cellW, top + cellH),
                        ),
                        topLeft = Offset(left + gap / 2, top + gap / 2),
                        size = Size(cellW - gap, cellH - gap),
                        cornerRadius = corner,
                    )
                    if (isActive) {
                        drawRoundRect(
                            color = if (eInk) Color.Black else Color.White.copy(alpha = 0.9f),
                            topLeft = Offset(left + gap / 2, top + gap / 2),
                            size = Size(cellW - gap, cellH - gap),
                            cornerRadius = corner,
                            style = Stroke(width = with(density) { 2.dp.toPx() }),
                        )
                    }
                }
            }

            if (!eInk && background == null) {
                // Ztmavení, aby body vynikly
                drawRect(Color.Black.copy(alpha = 0.18f))
            }

            // Žánry ve čtverci: barevné výseče od středu k okraji, každý žánr má svůj úsek hrany
            if (kind == SquareKind.Genre) {
                val layout = cz.musicsquare.data.GenreLayout
                fun px(x: Float, y: Float) = Offset((x + 1f) / 2f * w, (1f - y) / 2f * h)
                fun edge(deg: Float): Offset = layout.edgePoint(deg).let { (x, y) -> px(x, y) }
                if (background == null) drawRect(if (eInk) Color.White else squareBg)
                val center = px(0f, 0f)
                val selectedGenre = activePoint?.let { layout.nearest(it.x / w * 2f - 1f, 1f - it.y / h * 2f) }
                val half = layout.width / 2f
                layout.sectors.forEach { (g, angle) ->
                    // Okrajová lomená čára výseče (projde i rohy čtverce)
                    val rim = (0..48).map { i -> edge(angle - half + layout.width * i / 48f) }
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(center.x, center.y)
                        rim.forEach { lineTo(it.x, it.y) }
                        close()
                    }
                    val col = genreColor(g)
                    val active = g == selectedGenre
                    if (eInk) {
                        drawPath(path, col.copy(alpha = if (active) 1f else 0.75f))
                    } else {
                        drawPath(
                            path,
                            Brush.radialGradient(
                                listOf(col.copy(alpha = 0.22f), col.copy(alpha = if (active) 0.9f else 0.62f)),
                                center = center,
                                radius = w / 2f * 1.2f,
                            ),
                        )
                    }
                    drawPath(
                        path,
                        if (eInk) Color.Black else Color.White.copy(alpha = if (active) 0.9f else 0.22f),
                        style = Stroke(width = with(density) { (if (active) 2.dp else 1.dp).toPx() }),
                    )
                    // Výrazná linka hrany v barvě žánru
                    val edgePath = androidx.compose.ui.graphics.Path().apply {
                        moveTo(rim.first().x, rim.first().y)
                        rim.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        edgePath,
                        if (eInk) Color.Black else col,
                        style = Stroke(width = with(density) { 6.dp.toPx() }, cap = StrokeCap.Butt),
                    )
                }
            }

            // 2) Zářící body – rozložení knihovny
            val glowR = with(density) { 7.dp.toPx() }
            val coreR = with(density) { 1.8.dp.toPx() }
            if (eInk) {
                // E-ink: černé body s bílým lemem, bez záře
                val r = with(density) { 2.6.dp.toPx() }
                for (t in tracks) {
                    val c = Offset((kind.xOf(t) + 1f) / 2f * w, (1f - kind.yOf(t)) / 2f * h)
                    drawCircle(Color.White, radius = r + with(density) { 1.2.dp.toPx() }, center = c)
                    drawCircle(Color.Black, radius = r, center = c)
                }
            } else for (t in tracks) {
                val c = Offset((kind.xOf(t) + 1f) / 2f * w, (1f - kind.yOf(t)) / 2f * h)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.45f * pulse), Color.Transparent),
                        center = c,
                        radius = glowR,
                    ),
                    radius = glowR,
                    center = c,
                )
                drawCircle(Color.White.copy(alpha = 0.92f), radius = coreR, center = c)
            }

            // 3) Náladová cesta (křivka)
            val drawnOffsets = if (activeStroke.size >= 2) activeStroke
            else if (pathMode && selectedPath.size >= 2) selectedPath.map { (x, y) ->
                Offset((x + 1f) / 2f * w, (1f - y) / 2f * h)
            } else emptyList()
            if (drawnOffsets.size >= 2) {
                val strokePath = Path().apply {
                    moveTo(drawnOffsets.first().x, drawnOffsets.first().y)
                    for (i in 1 until drawnOffsets.size) lineTo(drawnOffsets[i].x, drawnOffsets[i].y)
                }
                drawPath(
                    strokePath,
                    color = if (eInk) Color.White else Color.Black.copy(alpha = 0.45f),
                    style = Stroke(width = with(density) { 8.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    strokePath,
                    color = if (eInk) Color.Black else Color.White,
                    style = Stroke(width = with(density) { 4.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                val dotR = with(density) { 6.dp.toPx() }
                drawCircle(if (eInk) Color.Black else Color.White, radius = dotR, center = drawnOffsets.first())
                drawCircle(if (eInk) Color.Black else MoodColors.Joyful, radius = dotR, center = drawnOffsets.last())
                drawCircle(
                    if (eInk) Color.White else Color.Black.copy(alpha = 0.5f),
                    radius = dotR,
                    center = drawnOffsets.last(),
                    style = Stroke(width = with(density) { 2.dp.toPx() }),
                )
            }

            // 4) Výběr bodu
            if (drawnOffsets.size < 2) activePoint?.let { p ->
                val r = with(density) { 22.dp.toPx() }
                if (eInk) {
                    drawCircle(Color.White, radius = r, center = p, style = Stroke(width = with(density) { 6.dp.toPx() }))
                    drawCircle(Color.Black, radius = r, center = p, style = Stroke(width = with(density) { 3.dp.toPx() }))
                    drawCircle(Color.Black, radius = with(density) { 5.dp.toPx() }, center = p)
                    return@let
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                        center = p, radius = r * 2f,
                    ),
                    radius = r * 2f, center = p,
                )
                drawCircle(
                    Color.White, radius = r * (0.85f + 0.15f * pulse), center = p,
                    style = Stroke(width = with(density) { 3.dp.toPx() }),
                )
                drawCircle(Color.White, radius = with(density) { 4.dp.toPx() }, center = p)
            }
        }

        if (kind == SquareKind.Mood) {
            CornerLabel(str(R.string.mood_exciting), MoodColors.Exciting, Modifier.align(Alignment.TopStart))
            CornerLabel(str(R.string.mood_joyful), MoodColors.Joyful, Modifier.align(Alignment.TopEnd))
            CornerLabel(str(R.string.mood_passionate), MoodColors.Passionate, Modifier.align(Alignment.BottomStart))
            CornerLabel(str(R.string.mood_calm), MoodColors.Calm, Modifier.align(Alignment.BottomEnd))
        }
        else if (kind == SquareKind.Genre) {
            // Názvy žánrů u „jejich“ hrany; body končí dřív, takže je názvy nezakrývají
            cz.musicsquare.data.GenreLayout.sectors.forEach { (g, angle) ->
                val (bx, by) = cz.musicsquare.data.GenreLayout.edgePoint(angle)
                GenreLabel(g.label, Modifier.align(BiasAlignment(bx.coerceIn(-1f, 1f), -by.coerceIn(-1f, 1f))))
            }
        }
        else {
            // Popisky v rozích jako u Nálady: nahoře rychlá, dole pomalá, vlevo jemná, vpravo tvrdá
            CornerLabel(str(R.string.char_fast_soft), Color.Unspecified, Modifier.align(Alignment.TopStart))
            CornerLabel(str(R.string.char_fast_hard), Color.Unspecified, Modifier.align(Alignment.TopEnd))
            CornerLabel(str(R.string.char_slow_soft), Color.Unspecified, Modifier.align(Alignment.BottomStart))
            CornerLabel(str(R.string.char_slow_hard), Color.Unspecified, Modifier.align(Alignment.BottomEnd))
        }
    }
}

/** Barva výseče a hrany žánru. */
private fun genreColor(g: cz.musicsquare.scan.Genre): Color = when (g) {
    cz.musicsquare.scan.Genre.Rock -> MoodColors.Exciting
    cz.musicsquare.scan.Genre.Pop -> MoodColors.Joyful
    cz.musicsquare.scan.Genre.Electronic -> Color(0xFF51CF66)
    cz.musicsquare.scan.Genre.HipHop -> Color(0xFFFF922B)
    cz.musicsquare.scan.Genre.Jazz -> MoodColors.Passionate
    cz.musicsquare.scan.Genre.Classical -> MoodColors.Calm
}

/** Název žánru bez podkladu, jen se stínem kvůli čitelnosti. */
@Composable
private fun GenreLabel(text: String, modifier: Modifier) {
    val eInk = LocalEInk.current
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(
            shadow = if (eInk) null else androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f),
        ),
        fontWeight = FontWeight.Bold,
        color = if (eInk) Color.Black else Color.White.copy(alpha = 0.9f),
        modifier = modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    )
}

@Composable
private fun CornerLabel(text: String, color: Color, modifier: Modifier) {
    val eInk = LocalEInk.current
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = if (eInk) Color.Black else Color.White,
        modifier = modifier
            .padding(10.dp)
            .clip(RoundedCornerShape(50))
            .background(if (eInk) Color.White else Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
