package com.kl.travel.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** KL Travel Pro: a single $5 one-time purchase (non-consumable) that removes ads and unlocks
 * Planner access. The product id below must match the in-app product created in Play Console >
 * Monetize > Products > In-app products -- that part has to be done by hand in King Louie's own
 * Play Console account; nothing here can create it. */
object ProProduct {
    const val ID = "kl_travel_pro"
}

/** Wraps Google Play Billing for the one Pro product. Starts disconnected; call [start] once
 * (e.g. from the ViewModel's init) and it connects, restores any existing purchase, and keeps
 * [isPro] current for the rest of the process. */
class ProManager(private val ctx: Context, private val prefs: Prefs) {
    private val _isPro = MutableStateFlow(prefs.isProCached)
    val isPro: StateFlow<Boolean> = _isPro.asStateFlow()

    var lastError: String? = null
        private set

    private var client: BillingClient? = null

    private val updatedListener = PurchasesUpdatedListener { result, purchases ->
        if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases?.forEach(::handle)
    }

    fun start() {
        if (client != null) return
        val c = BillingClient.newBuilder(ctx)
            .setListener(updatedListener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build()
        client = c
        c.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) restore()
                else lastError = "Billing unavailable (${result.debugMessage})"
            }
            override fun onBillingServiceDisconnected() { client = null }
        })
    }

    /** Re-checks what Play Billing actually has on record for this account (covers reinstalls and
     * a purchase made on another device signed into the same Play account). */
    fun restore() {
        val c = client ?: return
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        c.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val owned = purchases.firstOrNull { ProProduct.ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            if (owned != null) { handle(owned); setPro(true, owned.purchaseToken) }
        }
    }

    fun launchPurchase(activity: Activity, onError: (String) -> Unit) {
        val c = client
        if (c == null) { onError("Billing isn't ready yet -- try again in a moment."); return }
        val productParams = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(
                QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(ProProduct.ID).setProductType(BillingClient.ProductType.INAPP).build(),
            )).build()
        c.queryProductDetailsAsync(productParams) { result, detailsResult ->
            val pd = detailsResult.productDetailsList.firstOrNull()
            if (result.responseCode != BillingClient.BillingResponseCode.OK || pd == null) {
                onError("Pro isn't set up in Play Console yet (product \"${ProProduct.ID}\" not found)."); return@queryProductDetailsAsync
            }
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd).build(),
                )).build()
            c.launchBillingFlow(activity, flowParams)
        }
    }

    private fun handle(p: Purchase) {
        if (ProProduct.ID !in p.products || p.purchaseState != Purchase.PurchaseState.PURCHASED) return
        if (!p.isAcknowledged) {
            client?.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) {}
        }
        setPro(true, p.purchaseToken)
    }

    private fun setPro(owned: Boolean, token: String?) {
        prefs.isProCached = owned
        _isPro.value = owned
    }

    /**
     * Redeems a [GiveawayCode] (one of the 50 free codes from the "Travel Pro Codes" sheet). The offline
     * checksum only proves the code is a genuine KL Travel giveaway code, never that it hasn't
     * already been claimed -- so after that local check passes, this calls out to [redeemer] to
     * atomically confirm the sheet still shows it "Available" and mark it "USED". That's a
     * network call, hence suspend. (The old cross-app purchase code was removed in 3.0.1: it only
     * existed to share one purchase between two separate apps, and there is one app now.)
     */
    suspend fun redeemCode(code: String, redeemer: GiveawayRedeemer): RedeemOutcome {
        if (GiveawayCode.isValid(code)) {
            return when (val result = redeemer.redeem(code)) {
                null -> RedeemOutcome.Rejected(
                    "Giveaway codes aren't set up to redeem live yet -- ask King Louie."
                )
                else -> if (result.ok) {
                    setPro(true, null)
                    prefs.proUnlockCode = code
                    RedeemOutcome.Unlocked
                } else {
                    RedeemOutcome.Rejected(redeemRejectionMessage(result.reason))
                }
            }
        }
        return RedeemOutcome.Rejected("That code isn't valid -- check for typos.")
    }
}

/** What happened after [ProManager.redeemCode] ran. [Rejected.message] is already the full
 * user-facing sentence Settings should show. */
sealed class RedeemOutcome {
    object Unlocked : RedeemOutcome()
    data class Rejected(val message: String) : RedeemOutcome()
}

/**
 * Free giveaway codes -- for the 50
 * pre-generated codes in King Louie's "Travel Pro Codes" Google Sheet that he hands out for free.
 * Self-verifying (a checksum against a secret baked into the app), so
 * redeeming one works fully offline.
 *
 * This local check only proves "a genuine KL Travel giveaway code," never "still available" --
 * for that, [ProManager.redeemCode] calls out to [GiveawayRedeemer], which hits a small Google
 * Apps Script Web App bound to the "Travel Pro Codes" sheet to atomically confirm the code is
 * still marked "Available" and flip it to "USED" (see tools/apps-script/Code.gs). That's the part
 * that actually enforces one redemption per code; this object only ever does the fast, offline,
 * no-network half of the check.
 */
object GiveawayCode {
    private const val SECRET = "KLVentures-Giveaway-v1-pQ7xR2"

    /** Builds one valid code from any 12-hex-digit nonce (used by the generator script that
     * filled the "Travel Pro Codes" sheet -- see tools/gen_giveaway_codes.py). */
    fun fromNonce(nonce: String): String {
        val n = nonce.uppercase()
        require(Regex("^[0-9A-F]{12}$").matches(n)) { "nonce must be 12 hex digits" }
        val checksum = sha256Hex(SECRET + n).take(4).uppercase()
        return format(n + checksum)
    }

    /** "XXXX-XXXX-XXXX-XXXX", easier to read aloud or copy correctly than one long run. */
    fun format(c: String): String = c.uppercase().chunked(4).joinToString("-")

    fun isValid(code: String): Boolean {
        val c = code.trim().uppercase().replace("-", "")
        if (!Regex("^[0-9A-F]{16}$").matches(c)) return false
        val nonce = c.take(12)
        val checksum = c.takeLast(4)
        return sha256Hex(SECRET + nonce).take(4).uppercase() == checksum
    }

    private fun sha256Hex(s: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
