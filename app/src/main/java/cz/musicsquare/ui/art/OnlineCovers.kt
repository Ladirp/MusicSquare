package cz.musicsquare.ui.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import cz.musicsquare.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Dohledání chybějících obalů alb na internetu: MusicBrainz najde album podle interpreta a názvu,
 * obrázek se stáhne z Cover Art Archive. Výsledek (i „nenalezeno“) se uloží do telefonu,
 * takže se každé album hledá jen jednou. MusicBrainz povoluje nejvýš 1 dotaz za sekundu.
 */
object OnlineCovers {
    private const val PREFS = "covers"
    const val KEY_ENABLED = "online_enabled"
    private const val RETRY_MS = 30L * 24 * 3600 * 1000 // „nenalezeno“ zkusíme znovu za 30 dní
    private val mutex = Mutex()
    private var lastRequest = 0L

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "covers").apply { mkdirs() }

    /** Obal z mezipaměti v telefonu, případně stažený (blokující, volat mimo hlavní vlákno). */
    suspend fun get(ctx: Context, albumId: Long, artist: String, album: String, px: Int): Bitmap? {
        val file = File(dir(ctx), "$albumId.jpg")
        val miss = File(dir(ctx), "$albumId.none")
        if (file.exists()) return decode(file, px)
        if (!isEnabled(ctx)) return null
        if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < RETRY_MS) return null
        if (!usable(album)) return null

        return mutex.withLock {
            if (file.exists()) return@withLock decode(file, px)
            val bytes = runCatching { download(artist, album) }.getOrNull()
            if (bytes == null) {
                runCatching { miss.writeText("") ; miss.setLastModified(System.currentTimeMillis()) }
                null
            } else {
                file.writeBytes(bytes)
                miss.delete()
                decode(file, px)
            }
        }
    }

    /** Názvy, podle kterých nemá smysl hledat. */
    private fun usable(album: String): Boolean {
        val a = album.trim().lowercase()
        return a.isNotEmpty() && a != "<unknown>" && a != "unknown" && a !in setOf(
            "music", "hudba", "download", "downloads", "audio", "media", "sdcard", "0", "emulated",
        )
    }

    private suspend fun download(artist: String, album: String): ByteArray? {
        val q = buildString {
            append("releasegroup:\"").append(escape(album)).append('"')
            val a = artist.trim()
            if (a.isNotEmpty() && !a.equals("<unknown>", true)) append(" AND artist:\"").append(escape(a)).append('"')
        }
        val searchUrl = "https://musicbrainz.org/ws/2/release-group/?fmt=json&limit=3&query=" + URLEncoder.encode(q, "UTF-8")
        val json = JSONObject(String(get(searchUrl, throttle = true) ?: return null))
        val groups = json.optJSONArray("release-groups") ?: return null
        for (i in 0 until groups.length()) {
            val g = groups.getJSONObject(i)
            if (g.optInt("score", 0) < 90) continue
            val id = g.optString("id")
            if (id.isEmpty()) continue
            get("https://coverartarchive.org/release-group/$id/front-500", throttle = false)?.let { return it }
        }
        return null
    }

    private suspend fun get(url: String, throttle: Boolean): ByteArray? {
        if (throttle) {
            val wait = 1100 - (System.currentTimeMillis() - lastRequest)
            if (wait > 0) kotlinx.coroutines.delay(wait)
            lastRequest = System.currentTimeMillis()
        }
        var target = URL(url)
        repeat(5) { // Cover Art Archive přesměrovává na archive.org (i mezi http/https)
            val conn = (target.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "SquarePlayer/${BuildConfig.VERSION_NAME} ( https://github.com/Ladirp/MusicSquare )")
                setRequestProperty("Accept", "application/json, image/*")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    target = URL(target, loc)
                    return@repeat
                }
                if (code != 200) return null
                return conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }
        return null
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun decode(file: File, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
