package cz.musicsquare.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.musicsquare.BuildConfig
import cz.musicsquare.R
import cz.musicsquare.str

/** Validates that a URL strictly uses HTTPS with a non-empty host before opening externally. */
fun isValidHttpsUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
}

/** Opens an HTTPS URL safely in the user's browser. Returns true if launched. */
fun openSafeHttpsUrl(context: Context, rawUrl: String): Boolean {
    if (!isValidHttpsUrl(rawUrl)) return false
    return runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl.trim()))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

/** Opens this app's Google Play listing, falling back to HTTPS if no store app is available. */
fun openPlayStoreListing(context: Context): Boolean {
    val pkg = context.packageName
    val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(marketIntent)
        true
    }.getOrElse {
        openSafeHttpsUrl(context, "https://play.google.com/store/apps/details?id=$pkg")
    }
}

/** Settings card allowing users to voluntarily support development, rate, or view privacy policy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupportDeveloperCard() {
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.VolunteerActivism,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    str(R.string.support_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                str(R.string.support_card_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { showDialog = true },
                    modifier = Modifier.testTag("support_developer_button"),
                ) {
                    Icon(Icons.Filled.Favorite, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.support_button))
                }
                // Hodnotit jde jen ve verzi z Google Play (APK z GitHubu v obchodě není)
                if (!BuildConfig.SELF_UPDATE) {
                    OutlinedButton(
                        onClick = { openPlayStoreListing(context) },
                        modifier = Modifier.testTag("rate_app_button"),
                    ) {
                        Icon(Icons.Filled.StarRate, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.support_rate))
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (!openSafeHttpsUrl(context, BuildConfig.PRIVACY_URL)) {
                            Toast.makeText(context, str(R.string.support_open_failed), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("privacy_policy_button"),
                ) {
                    Icon(Icons.Filled.Policy, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.privacy_policy))
                }
            }
        }
    }

    if (showDialog) {
        SupportDialog(onDismiss = { showDialog = false })
    }
}

/** Dialog for optional voluntary financial support (never unlocks or restricts features). */
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val donateUrl = BuildConfig.DONATE_URL
    val hasDonateUrl = remember(donateUrl) { isValidHttpsUrl(donateUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Filled.VolunteerActivism,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(str(R.string.support_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    str(R.string.support_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    str(R.string.support_voluntary_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!hasDonateUrl) {
                    Text(
                        str(R.string.support_url_not_configured),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(2.dp))
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        shareInvite(context)
                    },
                    modifier = Modifier.fillMaxWidth().testTag("support_share_button"),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.invite_friend))
                }
            }
        },
        confirmButton = {
            if (hasDonateUrl) {
                Button(
                    onClick = {
                        if (openSafeHttpsUrl(context, donateUrl)) {
                            onDismiss()
                        } else {
                            Toast.makeText(context, str(R.string.support_open_failed), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("support_open_page_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.support_open_page))
                }
            } else if (!BuildConfig.SELF_UPDATE) {
                TextButton(
                    onClick = {
                        openPlayStoreListing(context)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("support_dialog_rate_button"),
                ) {
                    Text(str(R.string.support_rate))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(str(R.string.close))
            }
        },
    )
}
