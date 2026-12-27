package cz.musicsquare.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Consumable Google Play in-app products for voluntary developer support (no features locked). */
data class TipOption(val productId: String, val amountCzk: Int)

val TIP_OPTIONS: List<TipOption> = listOf(
    TipOption(productId = "support_tip_150", amountCzk = 150),
    TipOption(productId = "support_tip_250", amountCzk = 250),
    TipOption(productId = "support_tip_500", amountCzk = 500),
)

sealed interface BillingUiState {
    data object Connecting : BillingUiState
    data class Ready(val products: Map<String, ProductDetails>) : BillingUiState
    data object Unavailable : BillingUiState
}

sealed interface BillingEvent {
    data object ThankYou : BillingEvent
    data object Pending : BillingEvent
    data object Cancelled : BillingEvent
    data object Error : BillingEvent
}

/**
 * Manages voluntary consumable support contributions exclusively via Google Play Billing Library 8.
 * Complies with Google Play's Payments policy: no external payment links are used in the app.
 * One instance per process (see AppContainer): a purchase must be consumed even if the dialog is already closed.
 */
class PlayBillingManager(context: Context) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow<BillingUiState>(BillingUiState.Connecting)
    val state: StateFlow<BillingUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<BillingEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<BillingEvent> = _events.asSharedFlow()

    @Volatile
    private var connecting = false

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    fun start() {
        if (billingClient.isReady) {
            queryProductsAndPendingPurchases()
            return
        }
        if (connecting) return
        connecting = true
        _state.value = BillingUiState.Connecting
        runCatching {
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    connecting = false
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        queryProductsAndPendingPurchases()
                    } else {
                        _state.value = BillingUiState.Unavailable
                    }
                }

                override fun onBillingServiceDisconnected() {
                    connecting = false
                    _state.value = BillingUiState.Unavailable
                }
            })
        }.onFailure {
            connecting = false
            _state.value = BillingUiState.Unavailable
        }
    }

    private fun queryProductsAndPendingPurchases() {
        val productList = TIP_OPTIONS.map { option ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(option.productId)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val mapped = queryProductDetailsResult.productDetailsList
                    .associateBy { it.productId }
                _state.value = if (mapped.isNotEmpty()) {
                    BillingUiState.Ready(mapped)
                } else {
                    BillingUiState.Unavailable
                }
            } else {
                _state.value = BillingUiState.Unavailable
            }
        }

        consumeCompletedPurchases()
    }

    /** Consume tips completed earlier (e.g. a pending payment); Google refunds unconsumed ones after three days. */
    private fun consumeCompletedPurchases() {
        val purchasesParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(purchasesParams) { billingResult, purchases ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val tipIds = TIP_OPTIONS.map { it.productId }.toSet()
            purchases
                .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED && it.products.any(tipIds::contains) }
                .forEach { consumePurchase(it, emitThankYou = false) }
        }
    }

    fun launchSupportFlow(activity: Activity, productDetails: ProductDetails): Boolean {
        if (!billingClient.isReady) {
            _events.tryEmit(BillingEvent.Error)
            return false
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _events.tryEmit(BillingEvent.Error)
            return false
        }
        return true
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val list = purchases.orEmpty()
                if (list.isEmpty()) return
                for (purchase in list) {
                    when (purchase.purchaseState) {
                        Purchase.PurchaseState.PURCHASED -> consumePurchase(purchase, emitThankYou = true)
                        Purchase.PurchaseState.PENDING -> _events.tryEmit(BillingEvent.Pending)
                        else -> Unit
                    }
                }
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                // An earlier tip was not consumed yet; release it so the next attempt works
                consumeCompletedPurchases()
                _events.tryEmit(BillingEvent.Error)
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> _events.tryEmit(BillingEvent.Cancelled)
            else -> _events.tryEmit(BillingEvent.Error)
        }
    }

    private fun consumePurchase(purchase: Purchase, emitThankYou: Boolean) {
        val consumeParams = ConsumeParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.consumeAsync(consumeParams) { billingResult, _ ->
            if (!emitThankYou) return@consumeAsync
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                _events.tryEmit(BillingEvent.ThankYou)
            } else {
                _events.tryEmit(BillingEvent.Error)
            }
        }
    }
}
