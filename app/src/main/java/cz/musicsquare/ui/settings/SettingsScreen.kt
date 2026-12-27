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
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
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
import kotlinx.coroutines.launch

/** Nastavení (ozubené kolečko v Knihovně). Zatím hlavně způsob posílání hudby. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onReceive: () -> Unit,
    onHelp: () -> Unit,
    onAlarm: () -> Unit = {},
    onStats: () -> Unit = {},
) {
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
            PlaybackSettingsCard()
            LyricsFolderCard()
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
            StatsEntryCard(onStats)
            BackupRestoreCard()
            LanguageCard()
            cz.musicsquare.ui.components.SupportDeveloperCard()
            OutlinedButton(onClick = onHelp, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Info, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.help))
            }
            val appPrefs = cz.musicsquare.ui.components.rememberContainer().appPrefs
            TextButton(
                onClick = { appPrefs.resetOnboarding() },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(str(R.string.onboard_replay))
            }
            Text(
                str(R.string.app_version_label, cz.musicsquare.BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            )
        }
    }
}

/** Language card opening Android 13+ per-app language settings when available. */
@Composable
private fun LanguageCard() {
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.language_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                str(R.string.language_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) {
                Icon(Icons.Filled.Language, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.language_change))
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

/** Plynulé přechody mezi skladbami a vyrovnání hlasitosti. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsCard() {
    val prefs = cz.musicsquare.ui.components.rememberContainer().playbackPrefs
    val st by prefs.state.collectAsState()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            val crossfadeOn = st.crossfadeSec > 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { prefs.setCrossfade(if (crossfadeOn) 0 else prefs.lastCrossfadeSec()) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(str(R.string.crossfade_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        str(R.string.crossfade_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(
                    checked = crossfadeOn,
                    onCheckedChange = { on -> prefs.setCrossfade(if (on) prefs.lastCrossfadeSec() else 0) },
                )
            }
            if (crossfadeOn) {
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    listOf(2, 4, 6, 8, 12).forEach { sec ->
                        androidx.compose.material3.FilterChip(
                            selected = st.crossfadeSec == sec,
                            onClick = { prefs.setCrossfade(sec) },
                            label = { Text("$sec s") },
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { prefs.setGaplessAlbums(!st.gaplessAlbums) }
                        .padding(top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(str(R.string.gapless_albums_title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            str(R.string.gapless_albums_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = st.gaplessAlbums,
                        onCheckedChange = { prefs.setGaplessAlbums(it) },
                    )
                }
            }
            Spacer(Modifier.padding(top = 12.dp))
            val levelingOn = st.leveling != cz.musicsquare.playback.VolumeLeveling.OFF
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        prefs.setLeveling(if (levelingOn) cz.musicsquare.playback.VolumeLeveling.OFF else prefs.lastLevelingMode())
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(str(R.string.leveling_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        str(R.string.leveling_switch_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(
                    checked = levelingOn,
                    onCheckedChange = { on ->
                        prefs.setLeveling(if (on) prefs.lastLevelingMode() else cz.musicsquare.playback.VolumeLeveling.OFF)
                    },
                )
            }
            if (levelingOn) {
                listOf(
                    cz.musicsquare.playback.VolumeLeveling.TRACK to (R.string.leveling_track to R.string.leveling_track_desc),
                    cz.musicsquare.playback.VolumeLeveling.ALBUM to (R.string.leveling_album to R.string.leveling_album_desc),
                ).forEach { (mode, texts) ->
                    ModeOption(
                        selected = st.leveling == mode,
                        title = str(texts.first),
                        description = str(texts.second),
                    ) { prefs.setLeveling(mode) }
                }
            }
            val context = LocalContext.current
            val transcoder = cz.musicsquare.ui.components.rememberContainer().wmaTranscoder
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var wmaBytes by remember { mutableStateOf(0L) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                wmaBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { transcoder.cacheSizeBytes() }
            }
            if (wmaBytes > 0L) {
                val sizeLabel = if (wmaBytes >= 1_048_576L) "%.1f MB".format(wmaBytes / 1_048_576.0)
                else "${(wmaBytes / 1024L).coerceAtLeast(1L)} KB"
                Spacer(Modifier.padding(top = 8.dp))
                TextButton(
                    onClick = {
                        scope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { transcoder.clearCache() }
                            wmaBytes = 0L
                            android.widget.Toast.makeText(
                                context,
                                str(R.string.wma_cache_cleared),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                ) {
                    Text(str(R.string.wma_cache_clear, sizeLabel))
                }
            }
        }
    }
}

/** Povolení složky s hudbou kvůli .lrc a volitelné automatické stahování textů z LRCLIB. */
@Composable
private fun LyricsFolderCard() {
    val context = LocalContext.current
    val repo = cz.musicsquare.ui.components.rememberContainer().lyricsRepository
    val folder by repo.folder.collectAsState()
    val autoFetch by repo.autoFetch.collectAsState()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> if (uri != null) repo.setFolder(uri) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(str(R.string.lyrics), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                if (folder == null) str(R.string.lyrics_folder_none)
                else str(R.string.lyrics_folder_set, android.net.Uri.decode(folder.toString()).substringAfterLast(':')),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pick.launch(null) }) {
                    Icon(Icons.Filled.Folder, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(if (folder == null) R.string.lyrics_pick_folder else R.string.lyrics_change_folder))
                }
                if (folder != null) {
                    TextButton(onClick = { repo.clearFolder() }) { Text(str(R.string.lyrics_forget_folder)) }
                }
            }
            Spacer(Modifier.padding(top = 8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { repo.setAutoFetch(!autoFetch) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(str(R.string.lyrics_auto_fetch_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        str(R.string.lyrics_auto_fetch_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(
                    checked = autoFetch,
                    onCheckedChange = { repo.setAutoFetch(it) },
                )
            }
            TextButton(onClick = {
                val removed = repo.clearOnlineCache()
                android.widget.Toast.makeText(
                    context,
                    str(R.string.lyrics_cache_cleared, removed),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }) {
                Text(str(R.string.lyrics_clear_cache))
            }
        }
    }
}

@Composable
private fun StatsEntryCard(onStats: () -> Unit) {
    val stats by cz.musicsquare.ui.components.rememberContainer().statsStore.state.collectAsState()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.BarChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.stats_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                if (stats.totalPlays == 0) str(R.string.stats_card_empty)
                else str(R.string.stats_card_summary, stats.totalPlays),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Button(onClick = onStats) {
                Text(str(R.string.stats_open))
            }
        }
    }
}

@Composable
private fun BackupRestoreCard() {
    val context = LocalContext.current
    val container = cz.musicsquare.ui.components.rememberContainer()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = cz.musicsquare.data.BackupManager.exportToUri(context, container, uri)
                val msg = if (res is cz.musicsquare.data.BackupResult.Success) R.string.backup_export_ok else R.string.backup_export_fail
                android.widget.Toast.makeText(context, str(msg), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = cz.musicsquare.data.BackupManager.importFromUri(context, container, uri)
                val msg = when (res) {
                    is cz.musicsquare.data.BackupResult.Success ->
                        if (res.missingTracks == 0) str(R.string.backup_import_ok)
                        else str(R.string.backup_import_missing, res.missingTracks)
                    cz.musicsquare.data.BackupResult.InvalidFile -> str(R.string.backup_import_invalid)
                    cz.musicsquare.data.BackupResult.IoError -> str(R.string.backup_import_fail)
                }
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(str(R.string.backup_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                str(R.string.backup_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportLauncher.launch("squareplayer-backup.json") }) {
                    Text(str(R.string.backup_export))
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                    Text(str(R.string.backup_import))
                }
            }
        }
    }
}
