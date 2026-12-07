package cz.musicsquare.ui.square

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import cz.musicsquare.data.SquareKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/**
 * Vlastní obrázek na pozadí čtverce (zvlášť pro každý druh čtverce).
 * Vybraný obrázek se ořízne na čtverec, zmenší a uloží do soukromé složky aplikace,
 * takže nezávisí na tom, zda originál v galerii později zmizí.
 */
object SquareBackground {
    private const val SIZE = 1080

    private fun file(context: Context, kind: SquareKind) =
        File(context.filesDir, "square_bg_${kind.name.lowercase()}.jpg")

    fun has(context: Context, kind: SquareKind): Boolean = file(context, kind).exists()

    suspend fun load(context: Context, kind: SquareKind): ImageBitmap? = withContext(Dispatchers.IO) {
        val f = file(context, kind)
        if (!f.exists()) null
        else runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
    }

    /** Uloží obrázek z galerie jako pozadí čtverce. Vrací true při úspěchu. */
    suspend fun save(context: Context, kind: SquareKind, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // Zmenšení při dekódování: kratší strana zhruba na SIZE (šetří paměť u velkých fotek)
                val shorter = minOf(info.size.width, info.size.height).coerceAtLeast(1)
                if (shorter > SIZE) {
                    val scale = SIZE.toFloat() / shorter
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt()),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            // Oříznutí na střed do čtverce
            val side = minOf(decoded.width, decoded.height)
            val cropped = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val tmp = File(context.filesDir, "square_bg.tmp")
            tmp.outputStream().use { cropped.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            tmp.renameTo(file(context, kind))
        }.getOrDefault(false)
    }

    /** Vrátí čtverci výchozí barvy (obrázek se smaže z úložiště aplikace). */
    fun reset(context: Context, kind: SquareKind) {
        file(context, kind).delete()
    }
}
