package cz.musicsquare.data.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Stores one-time onboarding completion and tasteful Play Store rating prompt state. */
class AppPrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        // Kdo aplikaci jen aktualizoval, průvodce nepotřebuje (v Nastavení si ho může pustit znovu)
        if (!prefs.contains(KEY_ONBOARDING_DONE) && wasUpdated(context)) {
            prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        }
    }

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING_DONE, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _ratingDismissedForever = MutableStateFlow(prefs.getBoolean(KEY_RATING_FOREVER, false))
    val ratingDismissedForever: StateFlow<Boolean> = _ratingDismissedForever.asStateFlow()

    private val _ratingSnoozedAtPlays = MutableStateFlow(prefs.getInt(KEY_RATING_SNOOZED_AT, 0))
    val ratingSnoozedAtPlays: StateFlow<Int> = _ratingSnoozedAtPlays.asStateFlow()

    fun completeOnboarding() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
        _onboardingDone.value = true
    }

    fun resetOnboarding() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, false).apply()
        _onboardingDone.value = false
    }

    fun shouldShowRatingPrompt(totalPlays: Int): Boolean {
        if (!_onboardingDone.value) return false
        if (_ratingDismissedForever.value) return false
        val threshold = if (_ratingSnoozedAtPlays.value == 0) FIRST_PROMPT_PLAYS
        else _ratingSnoozedAtPlays.value + SNOOZE_PLAYS
        return totalPlays >= threshold
    }

    fun snoozeRatingPrompt(currentPlays: Int) {
        prefs.edit().putInt(KEY_RATING_SNOOZED_AT, currentPlays.coerceAtLeast(1)).apply()
        _ratingSnoozedAtPlays.value = currentPlays.coerceAtLeast(1)
    }

    fun dismissRatingForever() {
        prefs.edit().putBoolean(KEY_RATING_FOREVER, true).apply()
        _ratingDismissedForever.value = true
    }

    private fun wasUpdated(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)

    private companion object {
        const val PREFS_NAME = "app_ux_prefs"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_RATING_FOREVER = "rating_forever"
        const val KEY_RATING_SNOOZED_AT = "rating_snoozed_at"
        const val FIRST_PROMPT_PLAYS = 8
        const val SNOOZE_PLAYS = 25
    }
}
