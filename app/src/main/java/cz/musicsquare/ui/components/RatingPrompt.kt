package cz.musicsquare.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import cz.musicsquare.R
import cz.musicsquare.str

/** Non-intrusive Play Store rating prompt shown only after real listening milestones. */
@Composable
fun RatingPromptHost() {
    val c = rememberContainer()
    val context = LocalContext.current
    val stats by c.statsStore.state.collectAsState()
    val onboardingDone by c.appPrefs.onboardingDone.collectAsState()
    val forever by c.appPrefs.ratingDismissedForever.collectAsState()
    val snoozedAt by c.appPrefs.ratingSnoozedAtPlays.collectAsState()

    // Re-evaluate whenever state changes
    val shouldShow = onboardingDone && !forever && c.appPrefs.shouldShowRatingPrompt(stats.totalPlays)
    if (!shouldShow || snoozedAt > stats.totalPlays) return

    AlertDialog(
        onDismissRequest = { c.appPrefs.snoozeRatingPrompt(stats.totalPlays) },
        icon = {
            Icon(
                Icons.Filled.StarRate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(str(R.string.rate_prompt_title)) },
        text = { Text(str(R.string.rate_prompt_body)) },
        confirmButton = {
            Button(
                onClick = {
                    c.appPrefs.dismissRatingForever()
                    openPlayStoreListing(context)
                },
                modifier = Modifier.testTag("rating_prompt_rate_button"),
            ) {
                Text(str(R.string.support_rate))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { c.appPrefs.snoozeRatingPrompt(stats.totalPlays) },
                modifier = Modifier.testTag("rating_prompt_later_button"),
            ) {
                Text(str(R.string.rate_prompt_later))
            }
        },
    )
}
