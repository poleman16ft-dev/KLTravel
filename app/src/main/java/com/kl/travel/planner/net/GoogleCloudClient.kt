package com.kl.travel.planner.net

import org.json.JSONArray
import org.json.JSONObject

class GoogleCloudException(message: String) : Exception(message)

data class BillingAccount(val name: String, val displayName: String)

/** Thrown specifically when there is no usable (open) Cloud Billing account on this Google account --
 *  the one step in this whole flow that can never be automated (see the class doc below). Callers check
 *  for this type specifically so they can show a "set up billing first" step instead of a generic error. */
class NoBillingAccountException : Exception("No Google Cloud billing account found")

/** Talks to a handful of Google Cloud APIs (Cloud Resource Manager, Cloud Billing, Service Usage, API
 *  Keys) to auto-provision a Google Places API key restricted to this app -- the same "no copy-paste"
 *  idea as AppsScriptApiClient, extended to the Places lookup key in Settings' "Lookups" section. Needs
 *  an OAuth access token covering GoogleScopes.CLOUD_PLATFORM (requested separately from the sheet
 *  bridge's scopes -- see GoogleAuth.placesAccessToken -- so people who never touch this feature are
 *  never asked to grant it).
 *
 *  One thing this can NEVER automate: Google requires an active Cloud Billing account (a payment method
 *  on file) before the Places API will serve any requests, and Google deliberately blocks adding a
 *  payment method through any API -- that step always needs a human, once, in Google's own billing
 *  console. Everything AFTER that (creating/reusing a project, linking that billing account to it,
 *  turning on the Places API, and creating + restricting a key to this exact app) is what's automated
 *  here. */
class GoogleCloudClient(
    private val transport: Transport,
    private val accessToken: String
) {
    private fun urlTail(url: String): String = url.substringAfter("googleapis.com/")

    private fun call(method: String, url: String, body: JSONObject? = null): JSONObject {
        val res = transport.send(
            method, url,
            mapOf("Authorization" to "Bearer $accessToken", "Content-Type" to "application/json; charset=utf-8"),
            body?.toString()
        )
        val text = res.body.trim()
        val json = try {
            if (text.isEmpty()) JSONObject() else JSONObject(text)
        } catch (e: Exception) {
            DebugLog.log("gcloud $method ${urlTail(url)} -> HTTP ${res.code}, unreadable body")
            throw GoogleCloudException("Google Cloud returned something unreadable (HTTP ${res.code})")
        }
        if (res.code !in 200..299) {
            val msg = json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "Google Cloud API error (HTTP ${res.code})"
            DebugLog.log("gcloud $method ${urlTail(url)} -> HTTP ${res.code}, error: $msg")
            throw GoogleCloudException(msg)
        }
        DebugLog.log("gcloud $method ${urlTail(url)} -> HTTP ${res.code} ok")
        return json
    }

    /** Polls a long-running operation until it finishes and returns its "response" object -- Cloud
     *  Resource Manager, Service Usage and API Keys all use the identical {name, done, error, response}
     *  operation shape, so one poller covers all three. */
    private fun pollOperation(getUrl: String, attempts: Int, initialDelayMs: Long): JSONObject {
        var wait = initialDelayMs
        repeat(attempts) { i ->
            val op = call("GET", getUrl)
            if (op.optBoolean("done", false)) {
                op.optJSONObject("error")?.let { err ->
                    throw GoogleCloudException(err.optString("message", "Google Cloud operation failed"))
                }
                return op.optJSONObject("response") ?: JSONObject()
            }
            DebugLog.log("gcloud pollOperation: attempt ${i + 1}/$attempts not done yet")
            Thread.sleep(wait)
            wait = (wait * 2).coerceAtMost(8000)
        }
        throw GoogleCloudException("Google Cloud is taking longer than expected finishing this step. Try again in a minute.")
    }

    /** Open (chargeable) billing accounts visible to this Google account -- empty means none exist yet.
     *  Throws NoBillingAccountException in that case rather than returning an empty list, since every
     *  caller needs to treat "no billing account" as its own guided step, not a silent no-op. */
    fun requireOpenBillingAccount(): BillingAccount {
        val j = call("GET", "https://cloudbilling.googleapis.com/v1/billingAccounts")
        val arr = j.optJSONArray("billingAccounts") ?: JSONArray()
        val open = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optBoolean("open", false) }
            ?: throw NoBillingAccountException()
        return BillingAccount(open.getString("name"), open.optString("displayName", open.getString("name")))
    }

    /** Creates a Google Cloud project with this exact ID, or does nothing if it already exists and is
     *  usable. Callers pass the same ID every time (persisted in Store) so retries reuse the one project
     *  instead of leaving orphaned ones behind every tap -- the same reuse pattern AppViewModel already
     *  uses for the Apps Script bridge project. */
    fun ensureProject(projectId: String, displayName: String, attempts: Int = 20, initialDelayMs: Long = 1000) {
        val existing = try {
            call("GET", "https://cloudresourcemanager.googleapis.com/v3/projects/$projectId")
        } catch (e: Exception) {
            null
        }
        if (existing != null && existing.optString("state") == "ACTIVE") {
            DebugLog.log("gcloud ensureProject: $projectId already exists and is active, reusing")
            return
        }
        val op = call(
            "POST", "https://cloudresourcemanager.googleapis.com/v3/projects",
            JSONObject().put("projectId", projectId).put("displayName", displayName)
        )
        if (!op.optBoolean("done", false)) {
            pollOperation("https://cloudresourcemanager.googleapis.com/v3/${op.getString("name")}", attempts, initialDelayMs)
        }
        DebugLog.log("gcloud ensureProject: created $projectId")
    }

    /** Not a long-running operation -- Cloud Billing links a project synchronously. */
    fun linkBilling(projectId: String, billingAccountName: String) {
        call(
            "PUT", "https://cloudbilling.googleapis.com/v1/projects/$projectId/billingInfo",
            JSONObject().put("billingAccountName", billingAccountName)
        )
    }

    /** v1.7.52: King Louie's screenshot showed "Places API (New) has not been used in project ... or it is
     *  disabled" even AFTER the v1.7.51 header fix let a request actually reach Google. Confirmed against
     *  Google Cloud's own console listing (its "Places API (New)" entry and its "Places API (Legacy)" entry
     *  are two different console pages with two different service IDs): `places-backend.googleapis.com` is
     *  the LEGACY Places API, and `places.googleapis.com` is the separate "New" one that `PlacesClient`
     *  actually calls (`places.googleapis.com/v1/places:searchText`). This method was enabling the legacy
     *  service the whole time -- a completely different API, as far as Google Cloud is concerned, from the
     *  one this app has always used -- so the New API was never turned on no matter how many times "Auto-
     *  create Places key" ran. */
    fun enablePlacesApi(projectId: String, attempts: Int = 20, initialDelayMs: Long = 1000) {
        val op = call(
            "POST",
            "https://serviceusage.googleapis.com/v1/projects/$projectId/services/places.googleapis.com:enable"
        )
        if (!op.optBoolean("done", false)) {
            pollOperation("https://serviceusage.googleapis.com/v1/${op.getString("name")}", attempts, initialDelayMs)
        }
    }

    /** Creates a Places-only API key restricted to this exact app (package name + the app's one and only
     *  signing certificate -- see MainActivity/CHANGELOG for that fingerprint), so even a leaked key is
     *  useless anywhere else, then reads back and returns the actual key string. That's a separate call
     *  by design: Google never returns the key string from the create call itself.
     *
     *  v1.7.52: apiTargets restricted the key to `places-backend.googleapis.com` (the Places API Legacy) --
     *  same wrong-service mistake as enablePlacesApi above, and on its own enough to keep breaking this even
     *  once the API is actually enabled on the correct service. Restricted to `places.googleapis.com` now,
     *  matching the endpoint this app actually calls. */
    fun createRestrictedPlacesKey(
        projectId: String, packageName: String, sha1Fingerprint: String,
        attempts: Int = 20, initialDelayMs: Long = 1000
    ): String {
        val body = JSONObject()
            .put("displayName", "KL Planner (auto-created)")
            .put(
                "restrictions", JSONObject()
                    .put(
                        "androidKeyRestrictions", JSONObject().put(
                            "allowedApplications", JSONArray().put(
                                JSONObject().put("packageName", packageName).put("sha1Fingerprint", sha1Fingerprint)
                            )
                        )
                    )
                    .put("apiTargets", JSONArray().put(JSONObject().put("service", "places.googleapis.com")))
            )
        val op = call("POST", "https://apikeys.googleapis.com/v2/projects/$projectId/locations/global/keys", body)
        val key = if (op.optBoolean("done", false)) op.optJSONObject("response") ?: JSONObject()
            else pollOperation("https://apikeys.googleapis.com/v2/${op.getString("name")}", attempts, initialDelayMs)
        val keyName = key.getString("name")
        val stringResult = call("GET", "https://apikeys.googleapis.com/v2/$keyName/keyString")
        return stringResult.getString("keyString")
    }
}
