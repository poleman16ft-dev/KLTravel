package com.kl.travel.planner.net

import com.kl.travel.planner.core.Airlines
import com.kl.travel.planner.core.Normalize
import org.json.JSONArray
import org.json.JSONObject

data class FlightInfo(
    val flightNo: String,
    val airline: String,
    val depCode: String,
    val depAirport: String,
    val depTime: String,
    val arrCode: String,
    val arrAirport: String,
    val arrTime: String,
    val aircraft: String
)

/** AeroDataBox (via RapidAPI) flight-by-number lookup. Needs a RapidAPI key in Settings. */
class FlightClient(private val transport: Transport, private val apiKey: String) {
    fun lookup(flightNo: String, date: String): List<FlightInfo> {
        if (apiKey.isBlank()) throw NetworkException("Add a flight-lookup (RapidAPI / AeroDataBox) key in Planner settings first")
        val no = Normalize.flightNo(flightNo) ?: throw NetworkException("Flight # looks wrong (example: WN1934)")
        val res = transport.send(
            "GET", "https://aerodatabox.p.rapidapi.com/flights/number/$no/$date?withAircraftImage=false&withLocation=false",
            mapOf("X-RapidAPI-Key" to apiKey, "X-RapidAPI-Host" to "aerodatabox.p.rapidapi.com", "Accept" to "application/json")
        )
        if (res.code == 404) { DebugLog.log("flight lookup $no/$date -> HTTP 404, no match"); return emptyList() }
        if (res.code !in 200..299) {
            DebugLog.log("flight lookup $no/$date -> HTTP ${res.code}, failed")
            throw NetworkException("Flight lookup failed (HTTP ${res.code})")
        }
        val out = parse(res.body)
        DebugLog.log("flight lookup $no/$date -> HTTP ${res.code} ok (${out.size} result${if (out.size == 1) "" else "s"})")
        return out
    }

    companion object {
        private fun localTime(o: JSONObject?): String {
            val raw = o?.optJSONObject("scheduledTime")?.optString("local")?.ifEmpty { null }
                ?: o?.optString("scheduledTimeLocal")?.ifEmpty { null } ?: return ""
            val m = Regex("""[ T](\d{2}:\d{2})""").find(raw) ?: return ""
            return Normalize.time(m.groupValues[1]) ?: ""
        }

        fun parse(json: String): List<FlightInfo> {
            val trimmed = json.trim()
            val arr: JSONArray = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONArray().put(JSONObject(trimmed))
            return (0 until arr.length()).map { i ->
                val f = arr.getJSONObject(i)
                val dep = f.optJSONObject("departure")
                val arr2 = f.optJSONObject("arrival")
                val no = Normalize.flightNo(f.optString("number")) ?: f.optString("number").replace(" ", "")
                FlightInfo(
                    flightNo = no,
                    airline = f.optJSONObject("airline")?.optString("name")?.ifEmpty { null } ?: Airlines.name(no.take(2)),
                    depCode = dep?.optJSONObject("airport")?.optString("iata").orEmpty(),
                    depAirport = dep?.optJSONObject("airport")?.optString("name").orEmpty(),
                    depTime = localTime(dep),
                    arrCode = arr2?.optJSONObject("airport")?.optString("iata").orEmpty(),
                    arrAirport = arr2?.optJSONObject("airport")?.optString("name").orEmpty(),
                    arrTime = localTime(arr2),
                    aircraft = f.optJSONObject("aircraft")?.optString("model").orEmpty()
                )
            }
        }
    }
}
