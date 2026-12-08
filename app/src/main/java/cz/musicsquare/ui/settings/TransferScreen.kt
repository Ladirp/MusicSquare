package cz.musicsquare.ui.settings

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.share.NearbyTransfer
import cz.musicsquare.share.NearbyTransfer.Phase
import cz.musicsquare.share.SendRequest

/**
 * Obrazovka přímého posílání ([request] != null) nebo příjmu hudby mezi dvěma SquarePlayery.
 */
@Composable
fun TransferScreen(request: SendRequest?, onBack: () -> Unit) {
    val context = LocalContext.current
    val transfer = remember { (context.applicationContext as MusicSquareApp).container.nearbyTransfer }
    val state by transfer.state.collectAsState()
    val isSender = request != null

    val perms = remember { NearbyTransfer.requiredPermissions() }
    fun granted() = perms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var hasPerms by remember { mutableStateOf(granted()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerms = granted()
        asked = true
    }

    LaunchedEffect(Unit) { if (!hasPerms) launcher.launch(perms) }
    LaunchedEffect(hasPerms) {
        if (hasPerms) {
            if (request != null) transfer.startSending(request) else transfer.startReceiving()
        }
    }
    DisposableEffect(Unit) { onDispose { transfer.stop() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(
                str(if (isSender) R.string.send_music else R.string.receive_music),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isSender && request != null) {
                Text(
                    str(R.string.send_what, request.title, request.trackIds.size),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (!hasPerms) {
                Text(str(R.string.send_no_permission), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { launcher.launch(perms) }) { Text(str(R.string.send_grant)) }
                if (asked) {
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) { Text(str(R.string.open_settings_short)) }
                }
                return@Column
            }

            when (state.phase) {
                Phase.Idle, Phase.Searching -> {
                    Busy(str(R.string.send_searching))
                    if (state.peers.isNotEmpty()) {
                        Text(str(R.string.send_pick), style = MaterialTheme.typography.bodyMedium)
                        state.peers.forEach { peer ->
                            Card(onClick = { transfer.connectTo(peer) }, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null)
                                    Spacer(Modifier.width(12.dp))
                                    Text(peer.name, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
                Phase.Waiting -> Busy(str(R.string.send_waiting, state.myName))
                Phase.Incoming -> {
                    Text(str(R.string.send_incoming, state.peerName), style = MaterialTheme.typography.titleMedium)
                    Code(state.code)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { transfer.accept() }) { Text(str(R.string.send_accept)) }
                        OutlinedButton(onClick = { transfer.reject() }) { Text(str(R.string.send_reject)) }
                    }
                }
                Phase.Connecting -> {
                    Busy(str(R.string.send_connecting, state.peerName))
                    if (state.code.isNotEmpty()) Code(state.code)
                }
                Phase.Transferring -> {
                    Text(
                        str(R.string.send_transferring, state.countDone, state.count),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val fraction = if (state.totalBytes > 0) (state.bytesDone.toFloat() / state.totalBytes).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${mb(state.bytesDone)} / ${mb(state.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(str(R.string.send_keep_open), style = MaterialTheme.typography.bodySmall)
                }
                Phase.Done -> {
                    Text(
                        if (state.isSender) str(R.string.send_done_sent, state.count)
                        else str(R.string.send_done_received, state.received.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    state.received.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    Button(onClick = onBack) { Text(str(R.string.send_close)) }
                }
                Phase.Failed -> {
                    Text(
                        str(R.string.send_failed, state.error ?: ""),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = {
                            if (request != null) transfer.startSending(request) else transfer.startReceiving()
                        }) { Text(str(R.string.send_retry)) }
                        OutlinedButton(onClick = onBack) { Text(str(R.string.send_close)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Busy(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.padding(end = 16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Code(code: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            code,
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            str(R.string.send_code_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun mb(bytes: Long): String = "%.1f MB".format(bytes / 1_048_576.0)
