package cz.musicsquare.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Režim zobrazení pro e-ink displeje (např. Onyx Boox Note Air 4 C).
 * Světlý kontrastní motiv bez přechodů a bez neustálých animací, které na e-inku
 * způsobují blikání a „duchy“. Na zařízeních Onyx/Boox se zapne automaticky,
 * jinak jde přepnout ručně v menu knihovny.
 */
object DisplayMode {
    private const val PREFS = "display"
    private const val KEY_EINK = "eink"

    var eInk by mutableStateOf(false)
        private set

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        eInk = if (p.contains(KEY_EINK)) p.getBoolean(KEY_EINK, false) else isEInkDevice()
    }

    fun changeEInk(value: Boolean) {
        eInk = value
        prefs?.edit()?.putBoolean(KEY_EINK, value)?.apply()
    }

    fun isEInkDevice(): Boolean {
        val id = "${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL}".lowercase()
        return "onyx" in id || "boox" in id || "remarkable" in id || "hisense" in id && "a5" in id
    }
}

/** true = vykreslovat pro e-ink (plné barvy, bez přechodů a animací). */
val LocalEInk = staticCompositionLocalOf { false }
