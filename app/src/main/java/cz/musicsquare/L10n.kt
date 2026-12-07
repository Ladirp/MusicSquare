package cz.musicsquare

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Přístup k přeloženým textům i mimo Compose (enumy, služby, ViewModely).
 * Kontext aplikace nastavuje [MusicSquareApp.onCreate]; texty se čtou až při použití,
 * takže po změně jazyka telefonu se zobrazí ve správném jazyce.
 */
object L10n {
    lateinit var context: Context
}

fun str(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) L10n.context.getString(id) else L10n.context.getString(id, *args)

fun plural(@PluralsRes id: Int, count: Int): String =
    L10n.context.resources.getQuantityString(id, count, count)
