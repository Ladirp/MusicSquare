package cz.musicsquare.ui.components

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cz.musicsquare.BuildConfig
import cz.musicsquare.update.AppUpdater
import cz.musicsquare.update.DownloadState
import cz.musicsquare.update.InstallResult
import cz.musicsquare.update.UpdateInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private enum class Phase { Offer, Downloading, Ready, Failed }

/** Při otevření aplikace zkontroluje GitHub a případně nabídne instalaci novější verze. */
@Composable
fun UpdatePrompt() {
    // Verze z Google Play se aktualizuje přes obchod, vlastní aktualizátor je jen ve verzi z GitHubu
    if (!BuildConfig.SELF_UPDATE) return
    val context = LocalContext.current
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var phase by remember { mutableStateOf(Phase.Offer) }
    var downloadId by remember { mutableStateOf<Long?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }

    // Kontrola při každém návratu aplikace do popředí (ne jen při prvním spuštění procesu)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (info == null) {
                AppUpdater.check()?.let {
                    phase = Phase.Offer
                    info = it
                }
            }
        }
    }

    LaunchedEffect(downloadId) {
        val id = downloadId ?: return@LaunchedEffect
        while (true) {
            when (val s = AppUpdater.downloadState(context, id)) {
                is DownloadState.Running -> progress = s.fraction
                DownloadState.Done -> {
                    phase = Phase.Ready
                    if (AppUpdater.install(context) == InstallResult.NeedsPermission) {
                        hint = str(R.string.upd_allow_install)
                    }
                    break
                }
                DownloadState.Failed -> {
                    phase = Phase.Failed
                    break
                }
            }
            delay(500)
        }
    }

    val update = info ?: return
    val close = {
        AppUpdater.dismiss(update)
        info = null
    }
    val download = {
        hint = null
        progress = null
        phase = Phase.Downloading
        downloadId = runCatching { AppUpdater.startDownload(context, update) }.getOrNull()
        if (downloadId == null) phase = Phase.Failed
    }

    when (phase) {
        Phase.Offer -> AlertDialog(
            onDismissRequest = close,
            title = { Text(str(R.string.upd_available)) },
            text = {
                Text(
                    str(R.string.upd_available_text, update.versionName, BuildConfig.VERSION_NAME)
                )
            },
            confirmButton = { TextButton(onClick = download) { Text(str(R.string.upd_update)) } },
            dismissButton = { TextButton(onClick = close) { Text(str(R.string.later)) } },
        )

        Phase.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text(str(R.string.upd_downloading)) },
            text = {
                Column {
                    Text(str(R.string.upd_downloading_text, update.versionName))
                    Spacer(Modifier.height(16.dp))
                    val p = progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(str(R.string.hide)) } },
        )

        Phase.Ready -> AlertDialog(
            onDismissRequest = close,
            title = { Text(str(R.string.upd_downloaded)) },
            text = { Text(hint ?: str(R.string.upd_ready, update.versionName)) },
            confirmButton = {
                TextButton(onClick = {
                    hint = when (AppUpdater.install(context)) {
                        InstallResult.Started -> null
                        InstallResult.NeedsPermission ->
                            str(R.string.upd_allow_install)
                        InstallResult.Failed -> str(R.string.upd_install_failed)
                    }
                }) { Text(str(R.string.install)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(str(R.string.later)) } },
        )

        Phase.Failed -> AlertDialog(
            onDismissRequest = close,
            title = { Text(str(R.string.upd_failed)) },
            text = { Text(str(R.string.upd_failed_text)) },
            confirmButton = { TextButton(onClick = download) { Text(str(R.string.retry)) } },
            dismissButton = { TextButton(onClick = close) { Text(str(R.string.close)) } },
        )
    }
}
