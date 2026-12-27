package cz.musicsquare.ui.nas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.musicsquare.R
import cz.musicsquare.nas.NasClient
import cz.musicsquare.nas.NasEntry
import cz.musicsquare.playback.NAS_PREFIX
import cz.musicsquare.str

/** Záložka NAS: nastavení připojení, procházení složek a přehrávání. */
@Composable
fun NasScreen(vm: NasViewModel, currentMediaId: String?, isPlaying: Boolean, onHelp: (String) -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    if (state.editing || state.config == null) {
        NasForm(state, vm, onHelp)
    } else {
        NasBrowser(state, vm, currentMediaId, isPlaying)
    }
}

@Composable
private fun NasForm(state: NasUiState, vm: NasViewModel, onHelp: (String) -> Unit) {
    val cfg = state.config
    var host by rememberSaveable(cfg) { mutableStateOf(cfg?.host.orEmpty()) }
    var share by rememberSaveable(cfg) { mutableStateOf(cfg?.share.orEmpty()) }
    var user by rememberSaveable(cfg) { mutableStateOf(cfg?.user.orEmpty()) }
    var password by rememberSaveable(cfg) { mutableStateOf(cfg?.password.orEmpty()) }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    if (cfg != null) BackHandler { vm.cancelEdit() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(str(R.string.nas_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Text(
            str(R.string.nas_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onHelp("nas") }) { Text(str(R.string.help_how)) }
            OutlinedButton(onClick = { onHelp("ha") }) { Text("Home Assistant") }
        }
        OutlinedTextField(
            value = host, onValueChange = { host = it },
            label = { Text(str(R.string.nas_host)) },
            placeholder = { Text("192.168.1.10") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = share, onValueChange = { share = it },
            label = { Text(str(R.string.nas_share)) },
            placeholder = { Text("music") },
            supportingText = { Text(str(R.string.nas_share_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = user, onValueChange = { user = it },
            label = { Text(str(R.string.nas_user)) },
            supportingText = { Text(str(R.string.nas_user_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text(str(R.string.nas_password)) },
            singleLine = true,
            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = str(if (showPassword) R.string.hide_password else R.string.show_password),
                    )
                }
            },
            supportingText = { Text(str(R.string.nas_password_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        state.formError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { vm.connect(host, share, user, password) }, enabled = !state.connecting) {
                Text(str(R.string.nas_connect))
            }
            if (cfg != null) TextButton(onClick = vm::cancelEdit) { Text(str(R.string.cancel)) }
            if (state.connecting) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (cfg != null) {
            HorizontalDivider()
            TextButton(onClick = vm::disconnect) {
                Icon(Icons.Filled.LinkOff, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(str(R.string.nas_disconnect))
            }
        }
    }
}

@Composable
private fun NasBrowser(state: NasUiState, vm: NasViewModel, currentMediaId: String?, isPlaying: Boolean) {
    val cfg = state.config ?: return
    if (state.path.isNotEmpty()) BackHandler { vm.up() }
    val playingUri = currentMediaId?.takeIf { it.startsWith(NAS_PREFIX) }?.removePrefix(NAS_PREFIX)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.path.isNotEmpty()) {
                IconButton(onClick = { vm.up() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
                }
            } else {
                Icon(
                    Icons.Filled.Storage, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    state.path.substringAfterLast('/').ifEmpty { cfg.share },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    cfg.host + "/" + cfg.share + (if (state.path.isEmpty()) "" else "/" + state.path),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.entries.any { !it.isDir }) {
                IconButton(onClick = vm::playAll) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = str(R.string.play_all))
                }
            }
            IconButton(onClick = vm::edit) {
                Icon(Icons.Filled.Settings, contentDescription = str(R.string.nas_settings))
            }
        }

        when {
            state.loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.error != null -> Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::retry) { Text(str(R.string.retry)) }
                    TextButton(onClick = vm::edit) { Text(str(R.string.nas_settings)) }
                }
            }
            state.entries.isEmpty() -> Text(
                str(R.string.nas_empty),
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(state.entries, key = { it.path }) { entry ->
                    val playing = !entry.isDir && playingUri == NasClient.uriOf(cfg, entry.path).toString()
                    NasRow(entry, playing && isPlaying, playing) {
                        if (entry.isDir) vm.open(entry.path) else vm.play(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun NasRow(entry: NasEntry, playing: Boolean, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when {
                entry.isDir -> Icons.Filled.Folder
                playing -> Icons.Filled.GraphicEq
                else -> Icons.Filled.MusicNote
            },
            contentDescription = null,
            tint = if (entry.isDir || current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (entry.isDir) entry.name else entry.name.substringBeforeLast('.'),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (!entry.isDir) {
                Text(
                    entry.name.substringAfterLast('.').uppercase() + " · " + formatSize(entry.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String =
    if (bytes >= 1_000_000) "%.1f MB".format(bytes / 1_000_000.0) else "${(bytes / 1000).coerceAtLeast(1)} kB"
