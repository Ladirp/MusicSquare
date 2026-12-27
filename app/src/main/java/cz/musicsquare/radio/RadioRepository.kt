package cz.musicsquare.radio

import android.content.Context
import android.net.Uri
import cz.musicsquare.R
import cz.musicsquare.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Záznam skladby zachycené z ICY metadat internetového rádia. */
data class RadioHistoryEntry(
    val title: String,
    val stationName: String,
    val stationUuid: String,
    val timestampMs: Long,
)

/** Oblíbené stanice, vlastní streamy, historie skladeb a přístup ke katalogu. */
class RadioRepository(context: Context) {
    val api = RadioBrowserApi()

    private val appContext = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)

    private val _favorites = MutableStateFlow(load())
    val favorites: StateFlow<List<RadioStation>> = _favorites.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<RadioHistoryEntry>> = _history.asStateFlow()

    /**
     * Země uživatele pro výchozí nabídku stanic: SIM karta, pak mobilní síť, pak jazykové nastavení
     * telefonu (cs-CZ → CZ). Tablety bez SIM tak dostanou stanice podle regionu systému.
     */
    val countryCode: String by lazy {
        val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        listOfNotNull(
            runCatching { tm?.simCountryIso }.getOrNull(),
            runCatching { tm?.networkCountryIso }.getOrNull(),
            java.util.Locale.getDefault().country,
        ).map { it.trim().uppercase() }.firstOrNull { it.length == 2 } ?: "US"
    }

    /** Název země v jazyce telefonu (např. "Česko", "Germany"). */
    val countryName: String
        get() = java.util.Locale("", countryCode).getDisplayCountry(java.util.Locale.getDefault()).ifBlank { countryCode }

    fun isFavorite(uuid: String) = _favorites.value.any { it.uuid == uuid }

    fun toggleFavorite(station: RadioStation) {
        val list = _favorites.value
        val updated = if (list.any { it.uuid == station.uuid }) list.filterNot { it.uuid == station.uuid }
        else list + station
        _favorites.value = updated
        save(updated)
    }

    /** Přidá vlastní URL rádia do oblíbených a vrátí vytvořenou stanici, nebo null při neplatné URL. */
    fun addCustomStation(rawName: String, rawUrl: String): RadioStation? {
        val trimmedUrl = rawUrl.trim()
        val parsed = runCatching { Uri.parse(trimmedUrl) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase()
        val host = parsed.host?.trim().orEmpty()
        if ((scheme != "http" && scheme != "https") || host.isBlank()) return null

        val digest = MessageDigest.getInstance("SHA-256")
            .digest(trimmedUrl.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
        val uuid = "custom:$digest"
        val station = RadioStation(
            uuid = uuid,
            name = rawName.trim().ifBlank { host },
            url = trimmedUrl,
            tags = str(R.string.radio_custom_tag),
            hls = parsed.lastPathSegment?.endsWith(".m3u8", ignoreCase = true) == true,
        )
        val updated = listOf(station) + _favorites.value.filterNot { it.uuid == uuid }
        _favorites.value = updated
        save(updated)
        return station
    }

    /** Uloží název právě hrané skladby z ICY metadat rádia (bez bezprostředních duplicit). */
    fun recordHeard(stationUuid: String, stationName: String, trackTitle: String) {
        val title = trackTitle.trim()
        val station = stationName.trim()
        if (title.isBlank() || title == station) return
        val current = _history.value
        val first = current.firstOrNull()
        if (first != null && first.title == title && first.stationUuid == stationUuid) return
        val entry = RadioHistoryEntry(
            title = title.take(180),
            stationName = station.take(100),
            stationUuid = stationUuid,
            timestampMs = System.currentTimeMillis(),
        )
        val updated = (listOf(entry) + current.filterNot { it.title == entry.title && it.stationUuid == entry.stationUuid })
            .take(MAX_HISTORY)
        _history.value = updated
        saveHistory(updated)
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun byUuid(uuid: String): RadioStation? = _favorites.value.firstOrNull { it.uuid == uuid }

    fun replaceFavorites(list: List<RadioStation>) {
        val clean = list.distinctBy { it.uuid }
        _favorites.value = clean
        save(clean)
    }

    private fun load(): List<RadioStation> = runCatching {
        RadioStation.listFromJson(prefs.getString(KEY_FAVORITES, "[]") ?: "[]")
    }.getOrDefault(emptyList())

    private fun save(list: List<RadioStation>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_FAVORITES, arr.toString()).apply()
    }

    private fun loadHistory(): List<RadioHistoryEntry> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_HISTORY, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title").trim()
            if (title.isBlank()) return@mapNotNull null
            RadioHistoryEntry(
                title = title,
                stationName = o.optString("stationName"),
                stationUuid = o.optString("stationUuid"),
                timestampMs = o.optLong("timestampMs", 0L),
            )
        }
    }.getOrDefault(emptyList())

    private fun saveHistory(list: List<RadioHistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject()
                    .put("title", e.title)
                    .put("stationName", e.stationName)
                    .put("stationUuid", e.stationUuid)
                    .put("timestampMs", e.timestampMs)
            )
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HISTORY = "history"
        const val MAX_HISTORY = 30
    }
}
