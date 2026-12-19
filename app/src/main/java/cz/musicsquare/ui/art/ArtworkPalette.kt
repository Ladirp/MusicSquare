package cz.musicsquare.ui.art

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracts a pleasing dominant accent color from an album artwork URI using Coil
 * and a small downsampled pixel grid (no extra dependency required).
 */
suspend fun extractArtworkAccent(context: Context, uri: Uri?): Color? {
    if (uri == null) return null
    return withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context)
            .data(uri)
            .size(36, 36)
            .allowHardware(false)
            .build()
        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        val bmp = (result as? SuccessResult)?.drawable?.toBitmap(36, 36, Bitmap.Config.ARGB_8888)
            ?: return@withContext null
        sampleVibrantColor(bmp)
    }
}

private fun sampleVibrantColor(bitmap: Bitmap): Color? {
    val hsv = FloatArray(3)
    var bestR = 0f
    var bestG = 0f
    var bestB = 0f
    var totalWeight = 0f

    var fallbackR = 0f
    var fallbackG = 0f
    var fallbackB = 0f
    var fallbackCount = 0f

    val w = bitmap.width
    val h = bitmap.height
    for (y in 0 until h step 2) {
        for (x in 0 until w step 2) {
            val pixel = bitmap.getPixel(x, y)
            val a = android.graphics.Color.alpha(pixel)
            if (a < 200) continue
            val r = android.graphics.Color.red(pixel)
            val g = android.graphics.Color.green(pixel)
            val b = android.graphics.Color.blue(pixel)
            fallbackR += r
            fallbackG += g
            fallbackB += b
            fallbackCount += 1f

            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val valBright = hsv[2]
            // Favor saturated mid-bright tones for pleasant player backdrops
            if (sat >= 0.22f && valBright in 0.18f..0.95f) {
                val weight = sat * (1f - kotlin.math.abs(valBright - 0.55f))
                bestR += r * weight
                bestG += g * weight
                bestB += b * weight
                totalWeight += weight
            }
        }
    }

    val (fr, fg, fb) = if (totalWeight > 0.5f) {
        Triple(bestR / totalWeight, bestG / totalWeight, bestB / totalWeight)
    } else if (fallbackCount > 0f) {
        Triple(fallbackR / fallbackCount, fallbackG / fallbackCount, fallbackB / fallbackCount)
    } else {
        return null
    }
    return Color(
        red = (fr / 255f).coerceIn(0f, 1f),
        green = (fg / 255f).coerceIn(0f, 1f),
        blue = (fb / 255f).coerceIn(0f, 1f),
    )
}
