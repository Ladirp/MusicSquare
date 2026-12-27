package cz.musicsquare.ui.help

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.musicsquare.BuildConfig
import cz.musicsquare.R
import cz.musicsquare.str

/** Kapitola nápovědy. [key] slouží k otevření konkrétní kapitoly odjinud (např. „nas“). */
enum class HelpTopic(val key: String, val titleRes: Int, val bodyRes: Int) {
    Start("start", R.string.help_start_title, R.string.help_start_body),
    Square("square", R.string.help_square_title, R.string.help_square_body),
    Library("library", R.string.help_library_title, R.string.help_library_body),
    Player("player", R.string.help_player_title, R.string.help_player_body),
    Playlists("playlists", R.string.help_playlists_title, R.string.help_playlists_body),
    Lyrics("lyrics", R.string.help_lyrics_title, R.string.help_lyrics_body),
    Playback("playback", R.string.help_playback_title, R.string.help_playback_body),
    Widget("widget", R.string.help_widget_title, R.string.help_widget_body),
    Auto("auto", R.string.help_auto_title, R.string.help_auto_body),
    Send("send", R.string.help_send_title, R.string.help_send_body),
    Radio("radio", R.string.help_radio_title, R.string.help_radio_body),
    Alarm("alarm", R.string.help_alarm_title, R.string.help_alarm_body),
    Equalizer("eq", R.string.help_eq_title, R.string.help_eq_body),
    Nas("nas", R.string.help_nas_title, R.string.help_nas_body),
    HomeAssistant("ha", R.string.help_ha_title, R.string.help_ha_body),
    Update("update", R.string.help_update_title, R.string.help_update_body),
    Trouble("trouble", R.string.help_trouble_title, R.string.help_trouble_body),
}

/** Nápověda v jazyce telefonu (texty jsou v values / values-cs). */
@Composable
fun HelpScreen(initialTopic: String?, onBack: () -> Unit) {
    val topics = HelpTopic.entries.filter { BuildConfig.SELF_UPDATE || it != HelpTopic.Update }
    var open by rememberSaveable { mutableStateOf(setOfNotNull(initialTopic ?: HelpTopic.Start.key)) }
    val listState = rememberLazyListState()
    LaunchedEffect(initialTopic) {
        val idx = topics.indexOfFirst { it.key == initialTopic }
        if (idx > 0) listState.scrollToItem(idx)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(str(R.string.help), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(topics, key = { it.key }) { topic ->
                val expanded = topic.key in open
                Card(Modifier.fillMaxWidth().animateContentSize()) {
                    Column(
                        Modifier
                            .clickable { open = if (expanded) open - topic.key else open + topic.key }
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                str(topic.titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
                        }
                        if (expanded) {
                            Text(
                                str(topic.bodyRes),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
