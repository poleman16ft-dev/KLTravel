package com.kl.travel.planner.net

import com.kl.travel.planner.core.Normalize
import org.json.JSONObject

data class Place(val name: String, val address: String, val phone: String, val types: List<String> = emptyList())

/** Google Places API (New) text search. Needs a Places API key in Settings.
 *
 *  v1.7.51: "Find address from name" was failing with "Requests from this Android client application <empty>
 *  are blocked." `GoogleCloudClient.createRestrictedPlacesKey` deliberately locks the auto-created key down
 *  to this one app via an Android application restriction (package name + signing certificate) -- exactly
 *  what King Louie's own doc comment there promises ("even a leaked key is useless anywhere else"). That
 *  restriction is real and correct; the bug is that it only works when Google can SEE which Android app is
 *  calling, and that identification is normally added automatically by Google's own Android HTTP stack --
 *  which this app doesn't use. This app's Transport is a plain hand-rolled HttpURLConnection call (same
 *  pattern as every other client here), so nothing was ever attaching the two headers Google's REST API
 *  actually checks for an Android-restricted key: X-Android-Package (the app's package name) and
 *  X-Android-Cert (the signing certificate's SHA-1, hex-encoded with no colons -- confirmed against Google's
 *  own Maps Platform security docs). With neither header present, Google saw no Android app identity at all,
 *  hence "<empty>". Both values are fixed for this app (one package name, one signing certificate, verified
 *  every release), so they're hardcoded constants rather than something read from Settings. */
class PlacesClient(private val transport: Transport, private val apiKey: String) {
    fun search(query: String, max: Int = 5): List<Place> {
        if (apiKey.isBlank()) throw NetworkException("Add your Google Maps key in Travel settings (More > Settings) first. It also does place lookups here.")
        if (com.kl.travel.net.Geoapify.isKey(apiKey)) {
            val res = transport.send("GET", com.kl.travel.net.Geoapify.searchUrl(apiKey.trim(), query, max), emptyMap(), null)
            if (res.code !in 200..299) throw NetworkException("Places lookup failed: HTTP ${res.code}")
            return com.kl.travel.net.Geoapify.parseSearch(res.body).map { Place(it.name, it.address, "", listOf(it.category)) }
        }
        val body = JSONObject().put("textQuery", query).put("maxResultCount", max).toString()
        val res = transport.send(
            "POST", "https://places.googleapis.com/v1/places:searchText",
            mapOf(
                "Content-Type" to "application/json",
                "X-Goog-Api-Key" to apiKey,
                "X-Goog-FieldMask" to "places.displayName,places.formattedAddress,places.internationalPhoneNumber,places.nationalPhoneNumber,places.types",
                "X-Android-Package" to AppIdentity.packageName,
                "X-Android-Cert" to AppIdentity.sha1Hex
            ), body
        )
        if (res.code !in 200..299) {
            val msg = runCatching { JSONObject(res.body).getJSONObject("error").getString("message") }.getOrDefault("HTTP ${res.code}")
            DebugLog.log("places search \"$query\" -> HTTP ${res.code}, error: $msg")
            throw NetworkException("Places lookup failed: $msg")
        }
        val out = parse(res.body)
        DebugLog.log("places search \"$query\" -> HTTP ${res.code} ok (${out.size} result${if (out.size == 1) "" else "s"})")
        return out
    }

    companion object {
        fun parse(json: String): List<Place> {
            val places = JSONObject(json).optJSONArray("places") ?: return emptyList()
            return (0 until places.length()).map { i ->
                val p = places.getJSONObject(i)
                Place(
                    name = p.optJSONObject("displayName")?.optString("text").orEmpty(),
                    address = p.optString("formattedAddress").removeSuffix(", USA").removeSuffix(", United States"),
                    phone = Normalize.phone(p.optString("internationalPhoneNumber").ifEmpty { p.optString("nationalPhoneNumber") }),
                    types = p.optJSONArray("types")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList()
                )
            }
        }

        /** Maps a Google Places (New) place type to this app's own Lodging Type values (Schema.LODGING_TYPES)
         *  -- used by "Fix sheet" (v1.7.62) to infer a blank Lodging Type from a Places lookup instead of just
         *  defaulting every blank Type to "Hotel". Only recognizes the types Google's own Table A actually
         *  returns for a lodging place; anything else (or no match at all -- common for an Airbnb/Vrbo listing,
         *  which usually isn't in Google's Places index as a business) returns null, since guessing wrong is
         *  worse than leaving it blank for King Louie to fill in himself. */
        private val LODGING_TYPE_MAP = mapOf(
            "resort_hotel" to "Resort", "motel" to "Motel", "hostel" to "Hostel",
            "bed_and_breakfast" to "Bed & Breakfast", "campground" to "Campground", "camping_cabin" to "Cabin",
            "rv_park" to "RV Park", "cottage" to "Cabin", "extended_stay_hotel" to "Hotel",
            "hotel" to "Hotel", "lodging" to "Hotel"
        )
        fun lodgingType(types: List<String>): String? = types.firstNotNullOfOrNull { LODGING_TYPE_MAP[it] }
    }
}
