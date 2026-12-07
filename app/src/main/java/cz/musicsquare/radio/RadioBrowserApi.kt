package cz.musicsquare.radio

import cz.musicsquare.R
import cz.musicsquare.str

import cz.musicsquare.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

/**
 * Veřejný katalog internetových rádií https://www.radio-browser.info (zdarma, bez klíče).
 * Server se vybírá podle doporučení provozovatele: DNS záznam all.api.radio-browser.info
 * vrací adresy všech zrcadel, při výpadku se zkusí další.
 */
class RadioBrowserApi {

    private var servers: List<String>? = null

    private suspend fun servers(): List<String> = servers ?: withContext(Dispatchers.IO) {
        val found = runCatching {
            InetAddress.getAllByName("all.api.radio-browser.info")
                .mapNotNull { addr -> addr.canonicalHostName.takeIf { it.endsWith("radio-browser.info") } }
                .distinct()
                .shuffled()
        }.getOrDefault(emptyList())
        (found + FALLBACK_SERVERS).distinct().also { servers = it }
    }

    /** Nejoblíbenější stanice dané země (např. "CZ"). */
    suspend fun topByCountry(countryCode: String, limit: Int = 100): List<RadioStation> =
        get("/json/stations/search", mapOf(
            "countrycode" to countryCode,
            "order" to "votes",
            "reverse" to "true",
            "hidebroken" to "true",
            "limit" to limit.toString(),
        ))

    /** Hledání podle názvu; když název nic nenajde, zkusí se styl (tag). */
    suspend fun search(query: String, limit: Int = 100): List<RadioStation> {
        val common = mapOf("order" to "votes", "reverse" to "true", "hidebroken" to "true", "limit" to limit.toString())
        val byName = get("/json/stations/search", common + ("name" to query))
        if (byName.isNotEmpty()) return byName
        return get("/json/stations/search", common + ("tag" to query.lowercase()))
    }

    /** Oznámí katalogu poslech stanice (doporučeno provozovatelem, slouží k řazení podle oblíbenosti). */
    suspend fun reportClick(uuid: String) {
        runCatching { request("/json/url/${enc(uuid)}") }
    }

    private suspend fun get(path: String, params: Map<String, String>): List<RadioStation> {
        val query = params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val body = request("$path?$query")
        return withContext(Dispatchers.Default) { RadioStation.listFromJson(body) }
    }

    private suspend fun request(pathAndQuery: String): String = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (host in servers()) {
            try {
                val conn = URL("https://$host$pathAndQuery").openConnection() as HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 12_000
                conn.setRequestProperty("User-Agent", "SquarePlayer/${BuildConfig.VERSION_NAME}")
                conn.setRequestProperty("Accept", "application/json")
                try {
                    if (conn.responseCode != 200) throw java.io.IOException("HTTP ${conn.responseCode}")
                    return@withContext conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                last = e
                // přednostně příště použijeme jiný server
                servers = servers?.let { it.filter { h -> h != host } + host }
            }
        }
        throw last ?: java.io.IOException(str(R.string.radio_catalog_down))
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        private val FALLBACK_SERVERS = listOf(
            "de2.api.radio-browser.info",
            "fi1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
            "at1.api.radio-browser.info",
            "de1.api.radio-browser.info",
        )
    }
}
