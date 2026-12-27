package cz.musicsquare.ui.equalizer

import cz.musicsquare.R
import cz.musicsquare.str

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cz.musicsquare.audio.EqEngine
import cz.musicsquare.data.settings.BuiltInPresets
import cz.musicsquare.data.settings.EQ_BAND_FREQUENCIES
import cz.musicsquare.data.settings.EqPreset
import cz.musicsquare.data.settings.formatFrequency
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.widget.Toast
import cz.musicsquare.data.settings.AutoEqParser
import cz.musicsquare.ui.EqualizerViewModel
import cz.musicsquare.ui.theme.MonoFontFamily
import cz.musicsquare.ui.theme.MoodColors

@Composable
fun EqualizerScreen(vm: EqualizerViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsState()
    val status by vm.status.collectAsState()
    val liveGains by vm.liveGains.collectAsState()
    val liveBass by vm.liveBass.collectAsState()
    val liveVirt by vm.liveVirt.collectAsState()
    val liveTreble by vm.liveTreble.collectAsState()

    val gains = liveGains ?: state.gains
    val bass = liveBass ?: state.bassBoost
    val virt = liveVirt ?: state.virtualizer
    val treble = liveTreble ?: state.treble

    var showSaveDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<EqPreset?>(null) }
    val context = LocalContext.current

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str(R.string.tab_equalizer), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    when (status.engine) {
                        EqEngine.DYNAMICS_PROCESSING -> str(R.string.eq_engine_dp)
                        EqEngine.SYSTEM_EQUALIZER -> str(R.string.eq_engine_sys)
                        EqEngine.NONE -> str(R.string.eq_engine_none)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = state.enabled, onCheckedChange = { vm.setEnabled(it) })
        }

        // Předvolby
        Text(str(R.string.eq_presets), style = MaterialTheme.typography.titleMedium)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.presetId == BuiltInPresets.CUSTOM_ID,
                onClick = { },
                label = { Text(str(R.string.eq_custom)) },
                enabled = state.enabled,
            )
            state.allPresets.forEach { preset ->
                PresetChip(
                    preset = preset,
                    selected = state.presetId == preset.id,
                    enabled = state.enabled,
                    onClick = { vm.applyPreset(preset) },
                    onRename = { renameTarget = preset },
                    onDelete = { vm.deletePreset(preset.id) },
                )
            }
        }

        // Křivka
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            FrequencyResponseCurve(
                gains = gains,
                bassBoost = bass,
                enabled = state.enabled,
                treble = treble,
                modifier = Modifier.fillMaxWidth().height(150.dp).padding(12.dp),
            )
        }

        // Posuvníky
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 12.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                EQ_BAND_FREQUENCIES.forEachIndexed { i, f ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(34.dp)) {
                        val g = gains.getOrElse(i) { 0f }
                        Text(
                            (if (g > 0) "+" else "") + (if (g % 1f == 0f) g.toInt().toString() else "%.1f".format(g)),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        VerticalEqSlider(
                            valueDb = g,
                            onValueChange = { vm.setBand(i, it) },
                            onDragEnd = { vm.endBandDrag() },
                            enabled = state.enabled,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            formatFrequency(f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                }
            }
        }
        Text(
            str(R.string.eq_values_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Knoflíky (dvě řady: basy + výšky, prostor + hlasitost)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
          Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                RotaryKnob(
                    label = str(R.string.eq_bass),
                    value = bass,
                    onValueChange = { vm.setBass(it) },
                    onDragEnd = { vm.endKnobDrag() },
                    enabled = state.enabled,
                    accent = MoodColors.Exciting,
                    knobSize = 96.dp,
                )
                RotaryKnob(
                    label = str(R.string.eq_treble),
                    value = treble,
                    onValueChange = { vm.setTreble(it) },
                    onDragEnd = { vm.endKnobDrag() },
                    enabled = state.enabled,
                    accent = MoodColors.Joyful,
                    knobSize = 96.dp,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                RotaryKnob(
                    label = str(R.string.eq_virtualizer),
                    value = virt,
                    onValueChange = { vm.setVirtualizer(it) },
                    onDragEnd = { vm.endKnobDrag() },
                    enabled = state.enabled,
                    accent = MoodColors.Calm,
                    knobSize = 96.dp,
                )
                VolumeKnob()
            }
          }
        }
        if (status.engine != EqEngine.NONE && (!status.bassBoostSupported || !status.virtualizerSupported)) {
            Text(
                str(
                    R.string.eq_unsupported,
                    listOfNotNull(
                        str(R.string.eq_bass_l).takeIf { !status.bassBoostSupported },
                        str(R.string.eq_virt_l).takeIf { !status.virtualizerSupported },
                    ).joinToString(str(R.string.eq_nor)),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedButton(
            onClick = { showSaveDialog = true },
            enabled = state.enabled,
            modifier = Modifier.fillMaxWidth().testTag("eq_save_custom_button"),
        ) {
            Icon(Icons.Filled.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(str(R.string.eq_save_custom))
        }
        OutlinedButton(
            onClick = { showImportDialog = true },
            enabled = state.enabled,
            modifier = Modifier.fillMaxWidth().testTag("eq_import_autoeq_button"),
        ) {
            Icon(Icons.Filled.ContentPaste, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(str(R.string.eq_import_autoeq))
        }
        Text(
            str(R.string.eq_tip),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
    }

    if (showSaveDialog) {
        NameDialog(
            title = str(R.string.eq_new),
            initial = "",
            confirmLabel = str(R.string.save),
            onConfirm = { vm.savePreset(it); showSaveDialog = false },
            onDismiss = { showSaveDialog = false },
        )
    }
    if (showImportDialog) {
        ImportAutoEqDialog(
            onImport = { name, gains ->
                val finalName = name.trim().ifBlank { str(R.string.eq_import_name) }
                vm.importPreset(finalName, gains)
                Toast.makeText(context, str(R.string.eq_import_done, finalName), Toast.LENGTH_SHORT).show()
                showImportDialog = false
            },
            onDismiss = { showImportDialog = false },
        )
    }
    renameTarget?.let { target ->
        NameDialog(
            title = str(R.string.eq_rename_title),
            initial = target.name,
            confirmLabel = str(R.string.rename),
            onConfirm = { vm.renamePreset(target.id, it); renameTarget = null },
            onDismiss = { renameTarget = null },
        )
    }
}

@Composable
private fun ImportAutoEqDialog(
    onImport: (name: String, gains: List<Float>) -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var name by remember { mutableStateOf("") }
    var raw by remember {
        val clipText = clipboard.getText()?.text.orEmpty()
        mutableStateOf(if (clipText.contains("GraphicEQ", ignoreCase = true)) clipText else "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.eq_import_autoeq_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text(str(R.string.name)) },
                    placeholder = { Text(str(R.string.eq_import_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("eq_import_name_input"),
                )
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it; error = null },
                    label = { Text(str(R.string.eq_import_autoeq)) },
                    supportingText = { Text(error ?: str(R.string.eq_import_autoeq_hint)) },
                    isError = error != null,
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("eq_import_text_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = AutoEqParser.parse(raw)
                    if (parsed != null) onImport(name, parsed)
                    else error = str(R.string.eq_import_autoeq_error)
                },
                enabled = raw.isNotBlank(),
                modifier = Modifier.testTag("eq_import_confirm_button"),
            ) {
                Text(str(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetChip(
    preset: EqPreset,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
            label = { Text(preset.name) },
            trailingIcon = if (!preset.builtIn) {
                {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = str(R.string.eq_edit),
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
            } else null,
        )
        if (!preset.builtIn) {
            // Neviditelná vrstva pro dlouhý stisk přes čip
            Box(
                Modifier
                    .matchParentSize()
                    .combinedClickable(onClick = onClick, onLongClick = { menu = true })
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(str(R.string.rename)) },
                    leadingIcon = { Icon(Icons.Filled.Edit, null) },
                    onClick = { menu = false; onRename() },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.delete)) },
                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(30) },
                singleLine = true,
                label = { Text(str(R.string.name)) },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}

/** Knoflík hlasitosti médií (stejná hlasitost jako tlačítka telefonu). */
@Composable
private fun VolumeKnob() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val am = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val max = remember { am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    fun read() = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 1000 / max
    var value by remember { mutableStateOf(read()) }
    var dragging by remember { mutableStateOf(false) }
    // Změny tlačítky telefonu se promítnou do knoflíku
    LaunchedEffect(Unit) {
        while (true) {
            if (!dragging) value = read()
            kotlinx.coroutines.delay(400)
        }
    }
    RotaryKnob(
        label = str(R.string.volume),
        value = value,
        onValueChange = { v ->
            dragging = true
            value = v
            val index = Math.round(v / 1000f * max)
            if (index != am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) {
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, index, 0)
            }
        },
        onDragEnd = { dragging = false },
        enabled = true,
        accent = MoodColors.Joyful,
        knobSize = 96.dp,
    )
}
