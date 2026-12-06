package com.kl.travel.data

import com.kl.travel.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** result.ok true means the sheet confirmed the code was still "Available" and has now marked
 * it "USED" (atomically, server-side -- see tools/apps-script/Code.gs). result == null means
 * the redeem endpoint isn't configured (BuildConfig.GIVEAWAY_REDEEM_URL is blank). */
data class RedeemResult(val ok: Boolean, val reason: String)

/**
 * Calls the Apps Script Web App bound to the "Travel Pro Codes" Google Sheet to atomically check
 * a giveaway code is still available and mark it used -- the live, server-side half of
 * [GiveawayCode] redemption (the offline checksum check only proves a code is genuine, never that
 * it's still unclaimed; this is what actually enforces one redemption per code). Anonymous HTTP,
 * no Google sign-in in this app: the Web App is deployed with "Anyone" access.
 */
class GiveawayRedeemer(private val redeemUrl: String = BuildConfig.GIVEAWAY_REDEEM_URL) {
    suspend fun redeem(code: String): RedeemResult? = withContext(Dispatchers.IO) {
        val url = redeemUrl
        if (url.isBlank()) return@withContext null
        runCatching {
            val full = "$url?code=${URLEncoder.encode(code, "UTF-8")}"
            val conn = (URL(full).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000; readTimeout = 15000; instanceFollowRedirects = true
            }
            try {
                val code2 = conn.responseCode
                if (code2 !in 200..299) return@withContext RedeemResult(false, "server error ($code2)")
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(text)
                RedeemResult(json.optBoolean("ok", false), json.optString("reason", ""))
            } finally {
                conn.disconnect()
            }
        }.getOrElse { RedeemResult(false, "couldn't reach the code-tracking sheet") }
    }
}

/** Turns a [RedeemResult]'s machine reason into the sentence Settings shows. Pure/testable on its
 * own, separate from the actual network call. */
fun redeemRejectionMessage(reason: String): String = when (reason) {
    "already used" -> "That code has already been used."
    "not found" -> "That code isn't on the list -- check for typos."
    "" -> "Couldn't verify that code right now. Try again in a moment."
    else -> "Couldn't verify that code right now ($reason). Try again in a moment."
}
