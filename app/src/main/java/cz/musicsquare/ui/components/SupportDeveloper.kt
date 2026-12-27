package cz.musicsquare.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.musicsquare.BuildConfig
import cz.musicsquare.R
import cz.musicsquare.billing.BillingEvent
import cz.musicsquare.billing.BillingUiState
import cz.musicsquare.billing.PlayBillingManager
import cz.musicsquare.billing.TIP_OPTIONS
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Settings card allowing users to voluntarily support development via Google Play, rate, or view privacy policy. */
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

/**
 * Dialog for optional voluntary financial support exclusively through Google Play Billing
 * (no external payment links, no locked or restricted features).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val billingManager = remember(context) { PlayBillingManager(context) }
    val billingState by billingManager.state.collectAsStateWithLifecycle()
    var selectedProductId by remember { mutableStateOf(TIP_OPTIONS[1].productId) }

    DisposableEffect(billingManager) {
        billingManager.start()
        onDispose { billingManager.release() }
    }

    LaunchedEffect(billingManager) {
        billingManager.events.collect { event ->
            when (event) {
                BillingEvent.ThankYou -> {
                    Toast.makeText(context, str(R.string.support_billing_thanks), Toast.LENGTH_LONG).show()
                    onDismiss()
                }
                BillingEvent.Pending -> {
                    Toast.makeText(context, str(R.string.support_billing_pending), Toast.LENGTH_LONG).show()
                    onDismiss()
                }
                BillingEvent.Cancelled -> Unit
                BillingEvent.Error -> {
                    Toast.makeText(context, str(R.string.support_billing_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val readyProducts = (billingState as? BillingUiState.Ready)?.products.orEmpty()
    val selectedOption = TIP_OPTIONS.firstOrNull { it.productId == selectedProductId } ?: TIP_OPTIONS[1]
    val selectedProduct = readyProducts[selectedOption.productId]
    val selectedPriceLabel = selectedProduct?.oneTimePurchaseOfferDetails?.formattedPrice
        ?: str(R.string.support_amount_czk, selectedOption.amountCzk)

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
                    str(R.string.support_amount_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TIP_OPTIONS.forEach { option ->
                        val formatted = readyProducts[option.productId]
                            ?.oneTimePurchaseOfferDetails?.formattedPrice
                            ?: str(R.string.support_amount_czk, option.amountCzk)
                        FilterChip(
                            selected = selectedProductId == option.productId,
                            onClick = { selectedProductId = option.productId },
                            label = { Text(formatted) },
                            modifier = Modifier.testTag("support_amount_${option.amountCzk}"),
                        )
                    }
                }
                Text(
                    str(R.string.support_voluntary_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when (billingState) {
                    BillingUiState.Connecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                str(R.string.support_billing_connecting),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    BillingUiState.Unavailable -> {
                        Text(
                            str(R.string.support_billing_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    is BillingUiState.Ready -> Unit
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
            if (selectedProduct != null) {
                Button(
                    onClick = {
                        val activity = context.findActivity()
                        if (activity != null) {
                            billingManager.launchSupportFlow(activity, selectedProduct)
                        } else {
                            Toast.makeText(context, str(R.string.support_billing_error), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.testTag("support_google_play_button"),
                ) {
                    Icon(Icons.Filled.Favorite, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.support_billing_pay_amount, selectedPriceLabel))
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
