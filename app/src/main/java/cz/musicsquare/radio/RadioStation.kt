package cz.musicsquare.radio

import cz.musicsquare.R
import cz.musicsquare.str

import org.json.JSONArray
import org.json.JSONObject

/** Internetová rozhlasová stanice z katalogu Radio Browser (radio-browser.info). */
data class RadioStation(
    val uuid: String,
    val name: String,
    val url: String,
    val favicon: String = "",
    val country: String = "",
    val countryCode: String = "",
    val tags: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Boolean = false,
) {
    /** Krátký popis pod názvem: styl, země, kvalita. */
    val subtitle: String
        get() = listOfNotNull(
            tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", ").ifBlank { null },
            country.ifBlank { null },
            when {
                bitrate > 0 && codec.isNotBlank() -> "$codec $bitrate kb/s"
                codec.isNotBlank() -> codec
                else -> null
            },
        ).joinToString(" · ")

    fun toJson(): JSONObject = JSONObject()
        .put("stationuuid", uuid)
        .put("name", name)
        .put("url_resolved", url)
        .put("favicon", favicon)
        .put("country", country)
        .put("countrycode", countryCode)
        .put("tags", tags)
        .put("codec", codec)
        .put("bitrate", bitrate)
        .put("hls", if (hls) 1 else 0)

    companion object {
        fun fromJson(o: JSONObject): RadioStation? {
            val uuid = o.optString("stationuuid")
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }
            if (uuid.isBlank() || url.isBlank()) return null
            return RadioStation(
                uuid = uuid,
                name = o.optString("name").trim().ifBlank { str(R.string.untitled) },
                url = url,
                favicon = o.optString("favicon"),
                country = o.optString("country"),
                countryCode = o.optString("countrycode"),
                tags = o.optString("tags"),
                codec = o.optString("codec"),
                bitrate = o.optInt("bitrate", 0),
                hls = o.optInt("hls", 0) == 1,
            )
        }

        fun listFromJson(text: String): List<RadioStation> {
            val arr = JSONArray(text)
            return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::fromJson) }
        }
    }
}
