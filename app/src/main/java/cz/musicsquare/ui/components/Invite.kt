package cz.musicsquare.ui.components

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Context
import android.content.Intent
import cz.musicsquare.BuildConfig

/** Otevře systémovou nabídku sdílení s pozvánkou a odkazem na nejnovější APK. */
fun shareInvite(context: Context) {
    val text = buildString {
        appendLine(str(R.string.invite_text1))
        appendLine()
        appendLine(str(R.string.invite_text2))
        appendLine(BuildConfig.INVITE_URL)
        if (BuildConfig.SELF_UPDATE) {
            appendLine()
            append(str(R.string.invite_text3))
        }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, str(R.string.invite_subject))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(
        Intent.createChooser(send, str(R.string.invite_friend)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
