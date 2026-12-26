package cz.musicsquare.ui.settings

import cz.musicsquare.R
import cz.musicsquare.str

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import cz.musicsquare.MusicSquareApp
import cz.musicsquare.alarm.AlarmScheduler
import cz.musicsquare.alarm.AlarmSettings
import cz.musicsquare.alarm.AlarmSource
import cz.musicsquare.alarm.nextTrigger
import cz.musicsquare.data.db.TrackEntity
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Krátký popis budíku pro kartu v Nastavení. */
@Composable
fun alarmSummary(): String {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as MusicSquareApp).container.alarmStore }
    val s by store.state.collectAsState()
    return describeNext(s) ?: str(R.string.alarm_off)
}

private fun describeNext(s: AlarmSettings): String? {
    val at = s.nextTrigger() ?: return null
    val day = SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(at))
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
    return str(R.string.alarm_next, day, time)
}

/** Nastavení budíku: čas, dny, čím vzbudit, postupné zesilování. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmScreen(tracks: List<TrackEntity>, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as MusicSquareApp).container }
    val store = container.alarmStore
    val s by store.state.collectAsState()
    val favorites by container.radioRepository.favorites.collectAsState()
    var pickTrack by remember { mutableStateOf(false) }
    var exactOk by remember { mutableStateOf(AlarmScheduler.canScheduleExact(context)) }
    // Po návratu z nastavení telefonu upozornění zmizí samo
    LifecycleResumeEffect(Unit) {
        exactOk = AlarmScheduler.canScheduleExact(context)
        onPauseOrDispose { }
    }

    fun save(transform: (AlarmSettings) -> AlarmSettings) {
        val n = store.update(transform)
        AlarmScheduler.reschedule(context, n)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(str(R.string.alarm), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Switch(checked = s.enabled, onCheckedChange = { on -> save { it.copy(enabled = on) } },
                modifier = Modifier.padding(end = 12.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Čas
            Text(
                "%d:%02d".format(s.hour, s.minute),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable {
                        android.app.TimePickerDialog(
                            context,
                            { _, h, m -> save { it.copy(hour = h, minute = m, enabled = true) } },
                            s.hour, s.minute, true,
                        ).show()
                    }
                    .padding(vertical = 4.dp),
            )
            Text(
                describeNext(s) ?: str(R.string.alarm_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!exactOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(str(R.string.alarm_exact_missing), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }) { Text(str(R.string.open_settings_short)) }
                    }
                }
            }

            // Dny
            Text(str(R.string.alarm_days), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val week = listOf(
                Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY,
                Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY,
            )
            val dayNames = remember {
                val f = SimpleDateFormat("EE", Locale.getDefault())
                week.associateWith { d ->
                    val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, d) }
                    f.format(c.time)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { d ->
                    FilterChip(
                        selected = d in s.days,
                        onClick = { save { it.copy(days = if (d in it.days) it.days - d else it.days + d) } },
                        label = { Text(dayNames[d] ?: "") },
                    )
                }
            }
            Text(
                str(if (s.days.isEmpty()) R.string.alarm_once else R.string.alarm_repeat),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Čím vzbudit
            Text(str(R.string.alarm_wake_with), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            SourceOption(s.source == AlarmSource.RESUME, str(R.string.alarm_src_resume), str(R.string.alarm_src_resume_d)) {
                save { it.copy(source = AlarmSource.RESUME) }
            }
            SourceOption(
                s.source == AlarmSource.RADIO, str(R.string.alarm_src_radio),
                if (favorites.isEmpty()) str(R.string.alarm_radio_none) else s.radioName.ifBlank { str(R.string.alarm_pick_radio) },
            ) {
                favorites.firstOrNull()?.let { first ->
                    save { st ->
                        val keep = favorites.firstOrNull { it.uuid == st.radioUuid } ?: first
                        st.copy(source = AlarmSource.RADIO, radioUuid = keep.uuid, radioName = keep.name)
                    }
                }
            }
            if (s.source == AlarmSource.RADIO && favorites.isNotEmpty()) {
                FlowRow(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    favorites.forEach { st ->
                        FilterChip(
                            selected = st.uuid == s.radioUuid,
                            onClick = { save { it.copy(radioUuid = st.uuid, radioName = st.name) } },
                            label = { Text(st.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            SourceOption(
                s.source == AlarmSource.TRACK, str(R.string.alarm_src_track),
                s.trackTitle.ifBlank { str(R.string.alarm_pick_track) },
            ) {
                if (s.trackId == 0L) pickTrack = true else save { it.copy(source = AlarmSource.TRACK) }
            }
            if (s.source == AlarmSource.TRACK) {
                OutlinedButton(onClick = { pickTrack = true }, modifier = Modifier.padding(start = 48.dp)) {
                    Text(str(R.string.alarm_pick_track))
                }
            }

            // Postupné zesilování
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.alarm_fade), style = MaterialTheme.typography.bodyLarge)
                    Text(str(R.string.alarm_fade_d), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = s.fadeIn, onCheckedChange = { on -> save { it.copy(fadeIn = on) } })
            }
            Text(str(R.string.alarm_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (pickTrack) {
        TrackPicker(tracks, onDismiss = { pickTrack = false }) { t ->
            pickTrack = false
            save { it.copy(source = AlarmSource.TRACK, trackId = t.id, trackTitle = "${t.artist} – ${t.title}") }
        }
    }
}

@Composable
private fun SourceOption(selected: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TrackPicker(tracks: List<TrackEntity>, onDismiss: () -> Unit, onPick: (TrackEntity) -> Unit) {
    var q by remember { mutableStateOf("") }
    val found = remember(q, tracks) {
        val n = q.trim().lowercase()
        (if (n.isEmpty()) tracks else tracks.filter {
            it.title.lowercase().contains(n) || it.artist.lowercase().contains(n) || it.album.lowercase().contains(n)
        }).take(100)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.alarm_pick_track)) },
        text = {
            Column {
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text(str(R.string.search_library)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(found, key = { it.id }) { t ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(t) }.padding(vertical = 8.dp)) {
                            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}
