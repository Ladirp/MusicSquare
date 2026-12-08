package cz.musicsquare.share

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** Způsob posílání hudby (volba v Nastavení, Alda ji chce otestovat s uživateli). */
enum class SendMode { SYSTEM, DIRECT }

object SendSettings {
    private const val PREFS = "app_settings"
    private const val KEY_MODE = "send_mode"

    fun mode(context: Context): SendMode =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, null)
            ?.let { runCatching { SendMode.valueOf(it) }.getOrNull() }
            ?: SendMode.SYSTEM

    fun setMode(context: Context, mode: SendMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
    }
}

/** Požadavek „poslat přímo“: hlavní obrazovka na něj zareaguje otevřením obrazovky posílání. */
data class SendRequest(val trackIds: List<Long>, val title: String)

object SendRouter {
    val request = MutableStateFlow<SendRequest?>(null)
}
