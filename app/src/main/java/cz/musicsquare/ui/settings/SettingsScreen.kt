package cz.musicsquare.ui.settings

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.musicsquare.share.SendMode
import cz.musicsquare.share.SendSettings

/** Nastavení (ozubené kolečko v Knihovně). Zatím hlavně způsob posílání hudby. */
@Composable
fun SettingsScreen(onBack: () -> Unit, onReceive: () -> Unit, onHelp: () -> Unit, onAlarm: () -> Unit = {}) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(SendSettings.mode(context)) }
    val hiddenStore = remember { (context.applicationContext as cz.musicsquare.MusicSquareApp).container.hiddenStore }
    val hidden by hiddenStore.state.collectAsState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(str(R.string.settings), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(str(R.string.look_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.padding(top = 4.dp))
                    val look = cz.musicsquare.ui.theme.DisplayMode.look
                    listOf(
                        cz.musicsquare.ui.theme.AppLook.SYSTEM to (R.string.look_system to R.string.look_system_desc),
                        cz.musicsquare.ui.theme.AppLook.LIGHT to (R.string.look_light to R.string.look_light_desc),
                        cz.musicsquare.ui.theme.AppLook.DARK to (R.string.look_dark to R.string.look_dark_desc),
                        cz.musicsquare.ui.theme.AppLook.ORIGINAL to (R.string.look_original to R.string.look_original_desc),
                    ).forEach { (option, texts) ->
                        ModeOption(
                            selected = look == option,
                            title = str(texts.first),
                            description = str(texts.second),
                        ) { cz.musicsquare.ui.theme.DisplayMode.changeLook(option) }
                    }
                    if (cz.musicsquare.ui.theme.DisplayMode.eInk) {
                        Text(
                            str(R.string.look_eink_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(str(R.string.alarm), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        alarmSummary(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Button(onClick = onAlarm) {
                        Icon(Icons.Filled.Alarm, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.alarm_set))
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(str(R.string.settings_send), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.padding(top = 4.dp))
                    ModeOption(
                        selected = mode == SendMode.SYSTEM,
                        title = str(R.string.send_mode_system),
                        description = str(R.string.send_mode_system_desc),
                    ) { mode = SendMode.SYSTEM; SendSettings.setMode(context, SendMode.SYSTEM) }
                    ModeOption(
                        selected = mode == SendMode.DIRECT,
                        title = str(R.string.send_mode_direct),
                        description = str(R.string.send_mode_direct_desc),
                    ) { mode = SendMode.DIRECT; SendSettings.setMode(context, SendMode.DIRECT) }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(str(R.string.receive_music), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        str(R.string.receive_music_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Button(onClick = onReceive) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.receive_music))
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(str(R.string.hidden_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        str(if (hidden.isEmpty) R.string.hidden_empty else R.string.hidden_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    hidden.folders.sorted().forEach { path ->
                        HiddenRow(Icons.Filled.Folder, path.trimEnd('/')) { hiddenStore.showFolder(path) }
                    }
                    hidden.tracks.entries.sortedBy { it.value.lowercase() }.forEach { (id, title) ->
                        HiddenRow(Icons.Filled.MusicNote, title) { hiddenStore.showTrack(id) }
                    }
                    if (hidden.tracks.size + hidden.folders.size > 1) {
                        TextButton(onClick = { hiddenStore.showAll() }) { Text(str(R.string.hidden_show_all)) }
                    }
                }
            }
            OutlinedButton(onClick = onHelp, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Info, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.help))
            }
        }
    }
}

@Composable
private fun HiddenRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onShow: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onShow) {
            Icon(Icons.Filled.Visibility, contentDescription = str(R.string.hidden_show))
        }
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, description: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(top = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
