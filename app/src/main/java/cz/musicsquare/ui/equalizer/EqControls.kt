package cz.musicsquare.ui.equalizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cz.musicsquare.data.settings.EQ_BAND_FREQUENCIES
import cz.musicsquare.ui.theme.LocalEInk
import cz.musicsquare.ui.theme.LocalAppColors
import cz.musicsquare.data.settings.EQ_MAX_DB
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Vertikální posuvník pásma
// ---------------------------------------------------------------------------
@Composable
fun VerticalEqSlider(
    valueDb: Float,
    onValueChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
) {
    val haptics = LocalHapticFeedback.current
    val currentValue by rememberUpdatedState(valueDb)
    val primary = MaterialTheme.colorScheme.primary
    val appColors = LocalAppColors.current
    val track = if (appColors.newStyle) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surfaceVariant
    val zeroLine = if (appColors.isLight) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.35f)

    fun yToDb(y: Float, h: Float): Float {
        val v = (1f - (y / h)) * 2f * EQ_MAX_DB - EQ_MAX_DB
        // Přichycení na 0,5 dB
        return ((v * 2f).roundToInt() / 2f).coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
    }

    Canvas(
        modifier = modifier
            .size(width = 36.dp, height = height)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { o ->
                    onValueChange(yToDb(o.y, size.height.toFloat()))
                    onDragEnd()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                ) { change, _ ->
                    change.consume()
                    val newDb = yToDb(change.position.y.coerceIn(0f, size.height.toFloat()), size.height.toFloat())
                    if (newDb != currentValue) {
                        if (newDb == 0f) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        else if ((newDb * 2).roundToInt() % 4 == 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onValueChange(newDb)
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val trackW = 6.dp.toPx()
        val alpha = if (enabled) 1f else 0.35f
        // Dráha
        drawLine(track, Offset(cx, 0f), Offset(cx, h), strokeWidth = trackW, cap = StrokeCap.Round)
        // Nulová čárka
        drawLine(zeroLine, Offset(cx - 10.dp.toPx(), h / 2), Offset(cx + 10.dp.toPx(), h / 2), 1.dp.toPx())
        val y = (1f - (valueDb + EQ_MAX_DB) / (2 * EQ_MAX_DB)) * h
        // Výplň od 0 dB k jezdci
        drawLine(
            primary.copy(alpha = alpha), Offset(cx, h / 2), Offset(cx, y),
            strokeWidth = trackW, cap = StrokeCap.Round,
        )
        // Jezdec
        drawCircle(primary.copy(alpha = 0.25f * alpha), radius = 15.dp.toPx(), center = Offset(cx, y))
        drawCircle(Color.White.copy(alpha = alpha), radius = 9.dp.toPx(), center = Offset(cx, y))
        drawCircle(primary.copy(alpha = alpha), radius = 5.dp.toPx(), center = Offset(cx, y))
    }
}

// ---------------------------------------------------------------------------
// Otočný knoflík (basy / prostorový zvuk)
// ---------------------------------------------------------------------------
@Composable
fun RotaryKnob(
    label: String,
    value: Int,          // 0..1000
    onValueChange: (Int) -> Unit,
    onDragEnd: () -> Unit,
    enabled: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    knobSize: Dp = 110.dp,
) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    var acc by remember { mutableFloatStateOf(0f) }
    val knobColors = LocalAppColors.current
    val track = if (knobColors.newStyle) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surfaceVariant
    val eInk = LocalEInk.current

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                Modifier
                    .size(knobSize)
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        detectDragGestures(
                            onDragStart = { acc = current.toFloat() },
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragEnd,
                        ) { change, drag ->
                            change.consume()
                            // Nahoru / doprava = více
                            acc = (acc + (drag.x - drag.y) * 3f).coerceIn(0f, 1000f)
                            val stepped = (acc / 10f).roundToInt() * 10
                            if (stepped != current) {
                                if (stepped % 100 == 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onValueChange(stepped)
                            }
                        }
                    }
            ) {
                val stroke = 10.dp.toPx()
                val inset = stroke / 2 + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                val topLeft = Offset(inset, inset)
                val alpha = if (enabled) 1f else 0.35f
                drawArc(track, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(
                    Brush.sweepGradient(listOf(accent.copy(alpha = 0.5f * alpha), accent.copy(alpha = alpha), accent.copy(alpha = 0.5f * alpha))),
                    135f, 270f * (value / 1000f), false, topLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                // Tělo knoflíku
                val r = size.minDimension / 2 - stroke * 2.2f
                if (eInk) {
                    drawCircle(Color(0xFFEEEEEE), radius = r)
                    drawCircle(Color.Black, radius = r, style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(
                        Brush.radialGradient(listOf(knobColors.knobTop, knobColors.knobBottom), center = center, radius = r),
                        radius = r,
                    )
                    if (knobColors.newStyle) drawCircle(knobColors.line, radius = r, style = Stroke(1.dp.toPx()))
                }
                // Ukazatel
                val angle = Math.toRadians((135.0 + 270.0 * value / 1000.0))
                val p1 = Offset(center.x + (r * 0.45f) * cos(angle).toFloat(), center.y + (r * 0.45f) * sin(angle).toFloat())
                val p2 = Offset(center.x + (r * 0.85f) * cos(angle).toFloat(), center.y + (r * 0.85f) * sin(angle).toFloat())
                drawLine((if (eInk) Color.Black else knobColors.knobPointer).copy(alpha = alpha), p1, p2, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
            Text(
                "${(value / 10f).roundToInt()} %",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------------------------------------------------------------------------
// Frekvenční charakteristika (výpočet z biquad filtrů RBJ)
// ---------------------------------------------------------------------------

private const val FS = 48_000.0
private const val Q = 1.41

/** Zisk (dB) jednoho peaking filtru RBJ na frekvenci f. */
private fun peakingResponseDb(f0: Double, gainDb: Double, f: Double): Double {
    if (gainDb == 0.0) return 0.0
    val a = 10.0.pow(gainDb / 40.0)
    val w0 = 2 * PI * f0 / FS
    val alpha = sin(w0) / (2 * Q)
    val b0 = 1 + alpha * a
    val b1 = -2 * cos(w0)
    val b2 = 1 - alpha * a
    val a0 = 1 + alpha / a
    val a1 = -2 * cos(w0)
    val a2 = 1 - alpha / a
    return biquadDb(b0, b1, b2, a0, a1, a2, f)
}

/** Nízký šelf – vizualizace zvýraznění basů. */
private fun lowShelfDb(f0: Double, gainDb: Double, f: Double): Double {
    if (gainDb == 0.0) return 0.0
    val a = 10.0.pow(gainDb / 40.0)
    val w0 = 2 * PI * f0 / FS
    val alpha = sin(w0) / 2 * sqrt(2.0)
    val cosw = cos(w0)
    val sa = 2 * sqrt(a) * alpha
    val b0 = a * ((a + 1) - (a - 1) * cosw + sa)
    val b1 = 2 * a * ((a - 1) - (a + 1) * cosw)
    val b2 = a * ((a + 1) - (a - 1) * cosw - sa)
    val a0 = (a + 1) + (a - 1) * cosw + sa
    val a1 = -2 * ((a - 1) + (a + 1) * cosw)
    val a2 = (a + 1) + (a - 1) * cosw - sa
    return biquadDb(b0, b1, b2, a0, a1, a2, f)
}

/** Vysoký šelf – vizualizace zvýraznění výšek. */
private fun highShelfDb(f0: Double, gainDb: Double, f: Double): Double {
    if (gainDb == 0.0) return 0.0
    val a = 10.0.pow(gainDb / 40.0)
    val w0 = 2 * PI * f0 / FS
    val alpha = sin(w0) / 2 * sqrt(2.0)
    val cosw = cos(w0)
    val sa = 2 * sqrt(a) * alpha
    val b0 = a * ((a + 1) + (a - 1) * cosw + sa)
    val b1 = -2 * a * ((a - 1) + (a + 1) * cosw)
    val b2 = a * ((a + 1) + (a - 1) * cosw - sa)
    val a0 = (a + 1) - (a - 1) * cosw + sa
    val a1 = 2 * ((a - 1) - (a + 1) * cosw)
    val a2 = (a + 1) - (a - 1) * cosw - sa
    return biquadDb(b0, b1, b2, a0, a1, a2, f)
}

private fun biquadDb(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, f: Double): Double {
    val w = 2 * PI * f / FS
    val c1 = cos(w); val s1 = sin(w)
    val c2 = cos(2 * w); val s2 = sin(2 * w)
    val nr = b0 + b1 * c1 + b2 * c2
    val ni = -(b1 * s1 + b2 * s2)
    val dr = a0 + a1 * c1 + a2 * c2
    val di = -(a1 * s1 + a2 * s2)
    val num = nr * nr + ni * ni
    val den = dr * dr + di * di
    return 10 * log10(num / den)
}

@Composable
fun FrequencyResponseCurve(
    gains: List<Float>,
    bassBoost: Int,
    enabled: Boolean,
    treble: Int = 0,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val eInkCurve = LocalEInk.current

    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val minF = 20.0
            val maxF = 20_000.0
            val range = EQ_MAX_DB + 3f
            fun xOf(f: Double) = (log10(f / minF) / log10(maxF / minF)).toFloat() * w
            fun yOf(db: Float) = h / 2 - (db / range) * (h / 2)

            // Mřížka
            listOf(-12f, -6f, 0f, 6f, 12f).forEach { db ->
                drawLine(if (db == 0f) grid.copy(alpha = 0.3f) else grid, Offset(0f, yOf(db)), Offset(w, yOf(db)), 1.dp.toPx())
            }
            listOf(50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0).forEach { f ->
                drawLine(grid, Offset(xOf(f), 0f), Offset(xOf(f), h), 1.dp.toPx())
            }

            val points = 160
            val path = Path()
            val fill = Path()
            for (i in 0..points) {
                val f = minF * (maxF / minF).pow(i / points.toDouble())
                var db = 0.0
                if (enabled) {
                    EQ_BAND_FREQUENCIES.forEachIndexed { b, fc ->
                        db += peakingResponseDb(fc.toDouble(), gains.getOrElse(b) { 0f }.toDouble(), f)
                    }
                    db += lowShelfDb(120.0, bassBoost / 1000.0 * 9.0, f)
                    db += highShelfDb(5000.0, treble / 1000.0 * 9.0, f)
                }
                val x = xOf(f)
                val y = yOf(db.toFloat().coerceIn(-range, range))
                if (i == 0) { path.moveTo(x, y); fill.moveTo(x, h / 2); fill.lineTo(x, y) }
                else { path.lineTo(x, y); fill.lineTo(x, y) }
            }
            fill.lineTo(w, h / 2)
            fill.close()
            if (!eInkCurve) drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.35f), primary.copy(alpha = 0.02f))))
            drawPath(path, primary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
        Text("+15 dB", style = MaterialTheme.typography.labelSmall, color = labelColor, modifier = Modifier.align(Alignment.TopStart))
        Text("−15 dB", style = MaterialTheme.typography.labelSmall, color = labelColor, modifier = Modifier.align(Alignment.BottomStart))
        Text("20 Hz – 20 kHz", style = MaterialTheme.typography.labelSmall, color = labelColor, modifier = Modifier.align(Alignment.BottomEnd))
    }
}
