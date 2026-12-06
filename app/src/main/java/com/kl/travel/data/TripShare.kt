package com.kl.travel.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 3.9.0 (King Louie: "make the share work with others using the app ... send all the info so if the other person
 * didn't set up all the way they get my info"): one trip -- its name, its sheet link and every event and lodging row
 * with all their details -- as a small ".kltrip" file. Someone else with KL Travel opens it and gets the whole trip,
 * even with no setup done. Keys, accounts, expenses and settings are never in it.
 */
object TripShare {
    const val FORMAT = 1
    const val APP = "KLTravelTrip"
    const val EXT = "kltrip"
    const val MIME = "application/json"

    /**
     * [from] is the sender's name (3.9.3). [modes] is how the sender gets to each place (row id -> travel mode,
     * e.g. "TRANSIT"), so the receiver's routes, leave-by and "Check out & leave" times start from the same choice.
     */
    class Parsed(
        val name: String, val sheetUrl: String, val events: List<EventEntity>, val hotels: List<HotelEntity>,
        val from: String = "", val modes: Map<String, String> = emptyMap(),
    ) {
        val summary: String get() = listOfNotNull(
            "${events.size} ${if (events.size == 1) "event" else "events"}",
            hotels.size.takeIf { it > 0 }?.let { "$it ${if (it == 1) "stay" else "stays"}" },
        ).joinToString(", ")
    }

    /** The row id without this phone's trip prefix ("t3_e1a2b" -> "e1a2b"), so the other phone can add its own. */
    fun rawId(id: String): String = id.replaceFirst(Regex("^t\\d+_"), "")

    private fun JSONObject.str(k: String) = optString(k, "")
    private fun JSONObject.strOrNull(k: String) = if (isNull(k) || !has(k)) null else optString(k).ifBlank { null }
    private fun JSONObject.dbl(k: String) = if (isNull(k) || !has(k)) null else optDouble(k).takeUnless { it.isNaN() }

    fun encode(
        name: String, sheetUrl: String, events: List<EventEntity>, hotels: List<HotelEntity>, appVersion: String,
        from: String = "", modes: Map<String, String> = emptyMap(),
    ): String {
        val ev = JSONArray()
        events.forEach {
            ev.put(JSONObject().put("id", rawId(it.id)).put("date", it.date).put("start", it.startTime ?: JSONObject.NULL)
                .put("end", it.endTime ?: JSONObject.NULL).put("type", it.type).put("title", it.title).put("location", it.location)
                .put("address", it.address).put("flight", it.flight).put("confirmation", it.confirmation)
                .put("cost", it.cost ?: JSONObject.NULL).put("transport", it.transport).put("notes", it.notes)
                .put("seat", it.seat).put("aircraft", it.aircraft).put("cabin", it.cabin).put("currency", it.currency).put("paid", it.paid).put("status", it.status))
        }
        val ho = JSONArray()
        hotels.forEach {
            ho.put(JSONObject().put("id", rawId(it.id)).put("name", it.name).put("address", it.address)
                .put("checkInDate", it.checkInDate).put("checkInTime", it.checkInTime ?: JSONObject.NULL)
                .put("checkOutDate", it.checkOutDate).put("checkOutTime", it.checkOutTime ?: JSONObject.NULL)
                .put("confirmation", it.confirmation).put("phone", it.phone).put("cost", it.cost ?: JSONObject.NULL)
                .put("notes", it.notes).put("website", it.website).put("currency", it.currency).put("paid", it.paid))
        }
        val md = JSONObject(); modes.forEach { (k, v) -> md.put(rawId(k), v) }
        return JSONObject().put("app", APP).put("format", FORMAT).put("appVersion", appVersion)
            .put("name", name).put("sheetUrl", sheetUrl).put("from", from.trim()).put("modes", md)
            .put("events", ev).put("hotels", ho).toString(1)
    }

    /** Throws IllegalArgumentException with a readable message when it isn't a shared trip. */
    fun decode(text: String): Parsed {
        val bad = "That isn't a shared KL Travel trip."
        val start = text.indexOf('{').takeIf { it >= 0 } ?: throw IllegalArgumentException(bad)
        val root = try { JSONObject(text.substring(start)) } catch (e: Exception) { throw IllegalArgumentException(bad) }
        require(root.optString("app") == APP) { bad }
        require(root.optInt("format", 0) in 1..FORMAT) { "This trip was shared from a newer KL Travel. Update the app first." }
        val events = root.optJSONArray("events") ?: JSONArray()
        val hotels = root.optJSONArray("hotels") ?: JSONArray()
        val ev = (0 until events.length()).map { events.getJSONObject(it) }.mapNotNull { o ->
            val date = o.str("date").takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess } ?: return@mapNotNull null
            EventEntity(
                id = o.str("id").ifBlank { "e" + Integer.toHexString("$date|${o.str("start")}|${o.str("title")}".hashCode()) },
                date = date, startTime = o.strOrNull("start")?.takeIf { validTime(it) }, endTime = o.strOrNull("end")?.takeIf { validTime(it) },
                type = o.str("type"), title = o.str("title"), location = o.str("location"), address = o.str("address"),
                flight = o.str("flight"), confirmation = o.str("confirmation"), cost = o.dbl("cost"), transport = o.str("transport"),
                notes = o.str("notes"), seat = o.str("seat"), aircraft = o.str("aircraft"), cabin = o.str("cabin"),
                currency = o.str("currency").uppercase().takeIf { it.length == 3 }.orEmpty(), paid = o.str("paid").takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }.orEmpty(),
                status = if (o.str("status").equals("Skipped", true)) "Skipped" else "",
            )
        }
        val ho = (0 until hotels.length()).map { hotels.getJSONObject(it) }.mapNotNull { o ->
            val inD = o.str("checkInDate").takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess } ?: return@mapNotNull null
            val outD = o.str("checkOutDate").takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess } ?: inD
            HotelEntity(
                id = o.str("id").ifBlank { "h" + Integer.toHexString("${o.str("name")}|$inD".hashCode()) },
                name = o.str("name"), address = o.str("address"), checkInDate = inD, checkInTime = o.strOrNull("checkInTime")?.takeIf { validTime(it) },
                checkOutDate = outD, checkOutTime = o.strOrNull("checkOutTime")?.takeIf { validTime(it) }, confirmation = o.str("confirmation"),
                phone = o.str("phone"), cost = o.dbl("cost"), notes = o.str("notes"), website = o.str("website"),
                currency = o.str("currency").uppercase().takeIf { it.length == 3 }.orEmpty(), paid = o.str("paid").takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }.orEmpty(),
            )
        }
        require(ev.isNotEmpty() || ho.isNotEmpty()) { "That shared trip is empty." }
        val md = root.optJSONObject("modes")
        val modes = md?.keys()?.asSequence()?.associateWith { md.optString(it) }?.filterValues { it in MODES }.orEmpty()
        return Parsed(root.optString("name").trim().ifBlank { "Shared trip" }, root.optString("sheetUrl").trim(), ev, ho,
            root.optString("from").trim().take(40), modes)
    }

    private val MODES = setOf("DRIVE", "RIDESHARE", "TRANSIT", "WALK")

    private fun validTime(s: String) = runCatching { java.time.LocalTime.parse(s) }.isSuccess

    /** A safe file name for the trip: "Alfredo's Wedding" -> "Alfredos Wedding.kltrip". */
    fun fileName(name: String) = name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Trip" } + ".$EXT"
}
