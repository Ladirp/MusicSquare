package cz.musicsquare.ui.components

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast

/**
 * Pošle skladby jinému telefonu přes systémové sdílení Androidu
 * (Quick Share / Rychlé sdílení používá Wi‑Fi Direct, takže je přenos rychlý).
 * Druhý telefon soubor uloží a SquarePlayer ho najde při dalším prohledání knihovny.
 */
fun shareTracks(context: Context, trackIds: List<Long>, title: String) {
    if (trackIds.isEmpty()) return
    if (cz.musicsquare.share.SendSettings.mode(context) == cz.musicsquare.share.SendMode.DIRECT) {
        // Varianta 2: přímo do druhého SquarePlayeru (obrazovku otevře MainActivity)
        cz.musicsquare.share.SendRouter.request.value = cz.musicsquare.share.SendRequest(trackIds, title)
        return
    }
    val uris = ArrayList<Uri>(trackIds.map { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) })
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }.apply {
        type = "audio/*"
        putExtra(Intent.EXTRA_SUBJECT, title)
        // Oprávnění ke čtení se předá přijímající aplikaci (Quick Share, Bluetooth, e‑mail…)
        clipData = ClipData.newRawUri(title, uris[0]).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, str(R.string.send_music)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure {
        Toast.makeText(context, str(R.string.send_music_failed), Toast.LENGTH_SHORT).show()
    }
}
