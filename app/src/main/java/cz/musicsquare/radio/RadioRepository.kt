package cz.musicsquare.radio

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** Oblíbené stanice (uložené v telefonu) a přístup ke katalogu. */
class RadioRepository(context: Context) {
    val api = RadioBrowserApi()

    private val appContext = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)

    private val _favorites = MutableStateFlow(load())
    val favorites: StateFlow<List<RadioStation>> = _favorites.asStateFlow()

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

    private companion object {
        const val KEY_FAVORITES = "favorites"
    }
}
