package cz.musicsquare.ui.components

import android.content.Context
import android.content.Intent
import cz.musicsquare.BuildConfig

/** Otevře systémovou nabídku sdílení s pozvánkou a odkazem na nejnovější APK. */
fun shareInvite(context: Context) {
    val text = buildString {
        appendLine("Ahoj! Zkus aplikaci SquarePlayer – stačí ťuknout do barevného čtverce podle nálady, charakteru nebo složitosti a pustí se ti hudba, která k ní sedí. 🎵")
        appendLine()
        appendLine("Stáhni si ji tady (Android):")
        appendLine(BuildConfig.INVITE_URL)
        appendLine()
        append("Na stránce ťukni na soubor .apk, po stažení ho otevři a povol „Instalovat neznámé aplikace“ pro prohlížeč nebo Soubory.")
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Pozvánka do aplikace SquarePlayer")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(
        Intent.createChooser(send, "Pozvat přítele").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
