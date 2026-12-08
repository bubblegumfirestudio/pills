package com.daydose.app.ads

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.daydose.app.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One-time "Remove ads" purchase through Google Play Billing.
 * The product must exist in Play Console with id [PRODUCT_ID]; until then the option stays hidden.
 */
class BillingManager(private val context: Context, private val settings: SettingsStore) : PurchasesUpdatedListener {
    companion object {
        const val PRODUCT_ID = "remove_ads"
    }

    private val _product = MutableStateFlow<ProductDetails?>(null)
    /** Null until Play returns the product, which hides the purchase button. */
    val product: StateFlow<ProductDetails?> = _product.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    /** A message about a purchase that the person should see, such as a pending payment. Cleared by [clearNotice]. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    fun clearNotice() { _notice.value = null }

    private val client: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        if (client.isReady) {
            refresh()
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) refresh()
            }

            override fun onBillingServiceDisconnected() {
                // Auto reconnection is enabled; nothing to do.
            }
        })
    }

    private fun refresh(onOwned: ((Boolean?) -> Unit)? = null) {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRODUCT_ID)
                        .setProductType(ProductType.INAPP)
                        .build()
                )
            )
            .build()
        client.queryProductDetailsAsync(params) { result, details ->
            if (result.responseCode == BillingResponseCode.OK) {
                _product.value = details.productDetailsList.firstOrNull()
            }
        }
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()
        ) { result, purchases ->
            if (result.responseCode == BillingResponseCode.OK) {
                val owned = purchases.any { PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
                settings.update { it.copy(adsRemoved = owned) }
                purchases.forEach(::acknowledge)
                onOwned?.invoke(owned)
            } else {
                onOwned?.invoke(null)
            }
        }
    }

    @Suppress("DEPRECATION")
    fun priceText(): String? = _product.value?.oneTimePurchaseOfferDetails?.formattedPrice

    fun buy(activity: Activity) {
        val details = _product.value ?: return
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build())
            )
            .build()
        client.launchBillingFlow(activity, params)
    }

    /** Checks Google Play for an earlier purchase and reports what it found in plain words. */
    fun restore(onResult: (String) -> Unit) {
        fun report(owned: Boolean?) = onResult(
            when (owned) {
                true -> "Purchase found. Ads are removed on this phone."
                false -> "No Remove ads purchase was found for the Google account signed in to the Play Store on this phone."
                null -> "Couldn't reach Google Play. Check your internet connection and that you're signed in to the Play Store, then try again."
            },
        )
        if (client.isReady) {
            refresh(::report)
            return
        }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingResponseCode.OK) refresh(::report) else report(null)
            }

            override fun onBillingServiceDisconnected() = Unit
        })
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when {
            result.responseCode == BillingResponseCode.OK && purchases != null -> {
                purchases.forEach(::acknowledge)
                if (purchases.any { PRODUCT_ID in it.products && it.purchaseState == Purchase.PurchaseState.PENDING }) {
                    _notice.value = "Your payment is pending. Ads will be removed as soon as Google Play confirms it."
                }
            }
            result.responseCode == BillingResponseCode.ITEM_ALREADY_OWNED -> {
                settings.update { it.copy(adsRemoved = true) }
                _notice.value = "You already own Remove ads, so ads are now removed."
            }
            result.responseCode == BillingResponseCode.USER_CANCELED -> Unit
            else -> _notice.value = "The purchase didn't finish. Please try again in a little while."
        }
    }

    private fun acknowledge(purchase: Purchase) {
        if (PRODUCT_ID !in purchase.products || purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        settings.update { it.copy(adsRemoved = true) }
        if (!purchase.isAcknowledged) {
            client.acknowledgePurchase(
                AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            ) { }
        }
    }
}
