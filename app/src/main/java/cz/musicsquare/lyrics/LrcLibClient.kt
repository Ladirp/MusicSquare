package cz.musicsquare.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal HTTPS client for the open LRCLIB synced-lyrics database (https://lrclib.net). */
object LrcLibClient {
    private const val ENDPOINT = "https://lrclib.net/api/get"
    private const val SEARCH_ENDPOINT = "https://lrclib.net/api/search"
    private const val USER_AGENT = "SquarePlayer/1.0 (https://github.com/Ladirp/MusicSquare)"
    private const val TIMEOUT_MS = 8_000
    private const val MAX_BYTES = 256 * 1024

    /**
     * Fetches synced LRC lyrics (preferred) or plain lyrics from LRCLIB.
     * Returns raw LRC or plain text, or null when not found / offline.
     */
    suspend fun fetch(
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 0L,
    ): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return@withContext null
        val cleanArtist = artist.trim()
        val durationSec = if (durationMs > 0) (durationMs / 1000L).toInt() else 0

        // 1) Exact match via /api/get
        val getParams = buildList {
            add("track_name=${enc(cleanTitle)}")
            if (cleanArtist.isNotEmpty()) add("artist_name=${enc(cleanArtist)}")
            if (album.isNotBlank()) add("album_name=${enc(album.trim())}")
            if (durationSec > 0) add("duration=$durationSec")
        }.joinToString("&")
        requestJsonObject("$ENDPOINT?$getParams")?.let { obj ->
            extractLyrics(obj)?.let { return@withContext it }
        }

        // 2) Fallback search via /api/search?q=...
        val query = listOf(cleanArtist, cleanTitle).filter { it.isNotEmpty() }.joinToString(" ")
        val arr = requestJsonArray("$SEARCH_ENDPOINT?q=${enc(query)}") ?: return@withContext null
        var bestSynced: String? = null
        var bestPlain: String? = null
        var bestDiff = Int.MAX_VALUE
        for (i in 0 until arr.length().coerceAtMost(10)) {
            val obj = arr.optJSONObject(i) ?: continue
            val objDur = obj.optInt("duration", 0)
            val diff = if (durationSec > 0 && objDur > 0) kotlin.math.abs(objDur - durationSec) else 0
            if (durationSec > 0 && objDur > 0 && diff > 15) continue
            val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plain = obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            if (synced != null && diff < bestDiff) {
                bestSynced = synced
                bestDiff = diff
            } else if (bestPlain == null && plain != null) {
                bestPlain = plain
            }
        }
        bestSynced ?: bestPlain
    }

    private fun extractLyrics(obj: JSONObject): String? {
        val synced = obj.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced != null) return synced
        return obj.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
    }

    private fun requestJsonObject(urlStr: String): JSONObject? =
        requestBody(urlStr)?.let { body -> runCatching { JSONObject(body) }.getOrNull() }

    private fun requestJsonArray(urlStr: String): org.json.JSONArray? =
        requestBody(urlStr)?.let { body -> runCatching { org.json.JSONArray(body) }.getOrNull() }

    private fun requestBody(urlStr: String): String? = runCatching {
        val url = URL(urlStr)
        if (!url.protocol.equals("https", ignoreCase = true)) return null
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            // Přesměrování jen v rámci HTTPS (HttpURLConnection protokol nikdy nemění)
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) return null
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
}
