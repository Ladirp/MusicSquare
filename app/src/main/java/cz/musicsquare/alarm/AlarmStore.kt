package cz.musicsquare.alarm

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

/** Čím budík vzbudí. */
enum class AlarmSource { RESUME, RADIO, TRACK }

data class AlarmSettings(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 0,
    /** Dny v týdnu (Calendar.MONDAY…); prázdné = jen jednou. */
    val days: Set<Int> = setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY),
    val source: AlarmSource = AlarmSource.RESUME,
    val radioUuid: String = "",
    val radioName: String = "",
    val trackId: Long = 0L,
    val trackTitle: String = "",
    /** Postupné zesilování během první půlminuty. */
    val fadeIn: Boolean = true,
    /** Čas odloženého buzení (ms), 0 = žádné. */
    val snoozeAt: Long = 0L,
)

/** Nastavení budíku (SharedPreferences). */
class AlarmStore(context: Context) {
    private val prefs = context.getSharedPreferences("alarm", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AlarmSettings> = _state

    private fun load() = AlarmSettings(
        enabled = prefs.getBoolean("enabled", false),
        hour = prefs.getInt("hour", 7),
        minute = prefs.getInt("minute", 0),
        days = prefs.getStringSet("days", null)?.mapNotNull { it.toIntOrNull() }?.toSet() ?: AlarmSettings().days,
        source = runCatching { AlarmSource.valueOf(prefs.getString("source", null) ?: "RESUME") }.getOrDefault(AlarmSource.RESUME),
        radioUuid = prefs.getString("radioUuid", "") ?: "",
        radioName = prefs.getString("radioName", "") ?: "",
        trackId = prefs.getLong("trackId", 0L),
        trackTitle = prefs.getString("trackTitle", "") ?: "",
        fadeIn = prefs.getBoolean("fadeIn", true),
        snoozeAt = prefs.getLong("snoozeAt", 0L),
    )

    fun update(transform: (AlarmSettings) -> AlarmSettings): AlarmSettings {
        val s = transform(_state.value)
        prefs.edit()
            .putBoolean("enabled", s.enabled)
            .putInt("hour", s.hour)
            .putInt("minute", s.minute)
            .putStringSet("days", s.days.map { it.toString() }.toSet())
            .putString("source", s.source.name)
            .putString("radioUuid", s.radioUuid)
            .putString("radioName", s.radioName)
            .putLong("trackId", s.trackId)
            .putString("trackTitle", s.trackTitle)
            .putBoolean("fadeIn", s.fadeIn)
            .putLong("snoozeAt", s.snoozeAt)
            .apply()
        _state.value = s
        return s
    }
}

/** Nejbližší čas zazvonění podle nastavení (ms), nebo null když je budík vypnutý. */
fun AlarmSettings.nextTrigger(now: Calendar = Calendar.getInstance()): Long? {
    if (!enabled) return null
    val c = now.clone() as Calendar
    c.set(Calendar.HOUR_OF_DAY, hour)
    c.set(Calendar.MINUTE, minute)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    if (!c.after(now)) c.add(Calendar.DAY_OF_YEAR, 1)
    if (days.isNotEmpty()) {
        var guard = 0
        while (c.get(Calendar.DAY_OF_WEEK) !in days && guard++ < 8) c.add(Calendar.DAY_OF_YEAR, 1)
    }
    return c.timeInMillis
}
