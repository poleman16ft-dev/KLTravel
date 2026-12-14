package com.kl.travel.net

import com.google.android.gms.maps.model.LatLng
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Free alternative to Google (5.17.0). A Geoapify key is pasted into the same "Maps key" field:
 * Geoapify keys are 32 hex characters and Google keys start with AIza, so the app can tell them apart.
 * Free plan: 3,000 credits a day, no card. https://www.geoapify.com/pricing
 */
object Geoapify {
    private val KEY = Regex("^[0-9a-fA-F]{32}$")
    fun isKey(k: String?) = k != null && KEY.matches(k.trim())

    const val SIGNUP_URL = "https://myprojects.geoapify.com/"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun searchUrl(key: String, text: String, limit: Int) =
        "https://api.geoapify.com/v1/geocode/search?text=${enc(text)}&limit=$limit&format=json&apiKey=$key"

    fun routeUrl(key: String, from: LatLng, to: LatLng, mode: TravelMode): String {
        val m = when (mode.api) { "WALK" -> "walk"; "TRANSIT" -> "approximated_transit"; else -> "drive" }
        val w = String.format(Locale.US, "%.6f,%.6f|%.6f,%.6f", from.latitude, from.longitude, to.latitude, to.longitude)
        return "https://api.geoapify.com/v1/routing?waypoints=${enc(w)}&mode=$m&apiKey=$key"
    }

    data class Hit(val name: String, val address: String, val lat: Double, val lng: Double, val id: String, val category: String)

    fun parseSearch(json: String): List<Hit> {
        val a = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.has("lat") && it.has("lon") }.map {
            Hit(
                name = it.optString("name").ifBlank { it.optString("address_line1") },
                address = it.optString("formatted").removeSuffix(", United States of America"),
                lat = it.getDouble("lat"), lng = it.getDouble("lon"),
                id = it.optString("place_id"), category = it.optString("category"),
            )
        }
    }

    /** Routing answers GeoJSON: one feature, a MultiLineString of [lon, lat] points. */
    fun parseRoute(json: String): RouteResult {
        val f = JSONObject(json).optJSONArray("features")?.optJSONObject(0) ?: error("No route found for this mode.")
        val p = f.getJSONObject("properties")
        val lines = f.getJSONObject("geometry").getJSONArray("coordinates")
        val path = ArrayList<LatLng>()
        for (i in 0 until lines.length()) {
            val line = lines.getJSONArray(i)
            for (j in 0 until line.length()) line.getJSONArray(j).let { path += LatLng(it.getDouble(1), it.getDouble(0)) }
        }
        return RouteResult(
            durationSec = p.getDouble("time").toLong(), staticDurationSec = null,
            distanceMeters = p.getDouble("distance").toInt(), path = path,
            start = path.firstOrNull(), end = path.lastOrNull(),
        )
    }

    fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; setRequestProperty("User-Agent", "KLTravel (Android)")
        }
        try {
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error(runCatching { JSONObject(text).getString("message") }.getOrNull() ?: "Geoapify error (HTTP $code)")
            return text
        } finally { c.disconnect() }
    }

    fun search(key: String, text: String, limit: Int = 5) = parseSearch(get(searchUrl(key, text, limit)))

    private val AIRPORT = Regex("airport|机场|機場|空港", RegexOption.IGNORE_CASE)

    /** A bare "XXX airport" can match a town or a street, so airports are looked up as places and picked by name. */
    fun pickAirport(hits: List<Hit>): Hit? = hits.firstOrNull { AIRPORT.containsMatchIn(it.name) || AIRPORT.containsMatchIn(it.address) } ?: hits.firstOrNull()

    fun locate(key: String, text: String): Hit? =
        Airports.inText(text)?.let { Hit(it.name, listOf(it.city, it.country).filter { s -> s.isNotBlank() }.joinToString(", "), it.lat, it.lng, "iata:${it.code}", "airport") }
        ?: (if (AIRPORT.containsMatchIn(text)) pickAirport(parseSearch(get(searchUrl(key, text, 8) + "&type=amenity"))) ?: search(key, text, 1).firstOrNull()
            else search(key, text, 1).firstOrNull())

    fun route(key: String, origin: Place, dest: Place, mode: TravelMode): RouteResult {
        fun point(p: Place) = when (p) {
            is Place.Coord -> LatLng(p.lat, p.lng)
            is Place.Address -> locate(key, p.text)?.let { LatLng(it.lat, it.lng) }
                ?: error("Couldn't find \"${p.text}\" on the map.")
        }
        return parseRoute(get(routeUrl(key, point(origin), point(dest), mode)))
    }

    /** Map page (Leaflet) with the route line and/or pins. Points are [lat, lng]. */
    fun mapHtml(key: String, path: List<LatLng>, pins: List<Pair<String, LatLng>>): String {
        require(isKey(key)) { "bad key" }
        fun pt(p: LatLng) = String.format(Locale.US, "[%.5f,%.5f]", p.latitude, p.longitude)
        val line = path.joinToString(",", "[", "]") { pt(it) }
        val marks = pins.joinToString(",", "[", "]") { (n, p) -> "[${JSONObject.quote(n).replace("<", "\\u003c")},${pt(p)}]" }
        return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"><script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#m{height:100%;margin:0}</style></head><body><div id="m"></div><script>
var P=$line,M=$marks,map=L.map('m').setView([20,0],2),all=P.slice();
L.tileLayer('https://maps.geoapify.com/v1/tile/osm-bright/{z}/{x}/{y}.png?apiKey=$key',{attribution:'Powered by <a href="https://www.geoapify.com/">Geoapify</a> | &copy; OpenStreetMap contributors',maxZoom:20}).addTo(map);
if(P.length) L.polyline(P,{color:'#1a73e8',weight:5}).addTo(map);
M.forEach(function(m){var t=document.createElement('span');t.textContent=m[0];L.circleMarker(m[1],{radius:8,color:'#1a73e8',fillOpacity:.9}).bindPopup(t).addTo(map);all.push(m[1])});
if(all.length) map.fitBounds(all,{padding:[30,30],maxZoom:16});
</script></body></html>"""
    }
}
