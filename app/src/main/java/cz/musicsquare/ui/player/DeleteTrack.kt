package cz.musicsquare.ui.player

import cz.musicsquare.R
import cz.musicsquare.str

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Smazání skladby z úložiště telefonu přes MediaStore.
 *
 * - Android 11+: systém sám zobrazí potvrzení „Povolit aplikaci smazat tento zvukový soubor?“.
 * - Android 10: nejdřív vlastní potvrzení, pak případně systémové povolení úprav souboru.
 *
 * Vrací funkci (id skladby, název) -> Unit; po úspěšném smazání zavolá [onDeleted].
 */
@Composable
fun rememberTrackDeleter(onDeleted: (Long) -> Unit): (Long, String) -> Unit {
    val context = LocalContext.current
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    var pendingId by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf<Pair<Long, String>?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val id = pendingId ?: return@rememberLauncherForActivityResult
        pendingId = null
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Systém soubor už smazal
            finish(context, id, true, currentOnDeleted)
        } else {
            // Android 10: uživatel povolil úpravu, smazat znovu
            val ok = runCatching { context.contentResolver.delete(uriOf(id), null, null) > 0 }.getOrDefault(false)
            finish(context, id, ok, currentOnDeleted)
        }
    }

    fun deleteNow(id: Long) {
        val uri = uriOf(id)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sender = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender
            pendingId = id
            launcher.launch(IntentSenderRequest.Builder(sender).build())
        } else {
            try {
                val ok = context.contentResolver.delete(uri, null, null) > 0
                finish(context, id, ok, currentOnDeleted)
            } catch (e: RecoverableSecurityException) {
                pendingId = id
                launcher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } catch (e: SecurityException) {
                finish(context, id, false, currentOnDeleted)
            }
        }
    }

    confirm?.let { (id, title) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(str(R.string.del_title)) },
            text = { Text(str(R.string.del_text, title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    deleteNow(id)
                }) { Text(str(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(str(R.string.cancel)) } },
        )
    }

    return { id, title ->
        // Na Androidu 11+ potvrzuje systém, vlastní dialog by byl zbytečný druhý krok
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) deleteNow(id) else confirm = id to title
    }
}

private fun uriOf(id: Long) = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

private fun finish(context: Context, id: Long, ok: Boolean, onDeleted: (Long) -> Unit) {
    if (ok) {
        onDeleted(id)
        Toast.makeText(context, str(R.string.del_done), Toast.LENGTH_SHORT).show()
    } else {
        Toast.makeText(context, str(R.string.del_failed), Toast.LENGTH_SHORT).show()
    }
}
