package com.kl.travel.data

import org.json.JSONArray
import org.json.JSONObject

/** One line of a trip's packing / to-do list. */
data class CheckItem(val text: String, val done: Boolean = false)

/** Per-trip packing and to-do list, stored on the phone (key "checklist_<tripId>") and included in Backup. */
object Checklist {
    const val PREFIX = "checklist_"
    fun key(tripId: Long) = "$PREFIX$tripId"

    val STARTER = listOf(
        "Passport / ID", "Visa or entry forms", "Travel insurance", "Phone charger", "Power adapter",
        "Medications", "Toiletries", "Clothes for each day", "Cash in local currency", "Download offline maps",
        "Tell the bank you're travelling", "Check in online",
    )

    fun encode(items: List<CheckItem>): String =
        JSONArray().also { a -> items.forEach { a.put(JSONObject().put("t", it.text).put("d", it.done)) } }.toString()

    fun decode(s: String?): List<CheckItem> = runCatching {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> CheckItem(o.optString("t"), o.optBoolean("d")) } }
            .filter { it.text.isNotBlank() }
    }.getOrDefault(emptyList())

    /** Adds the starter items that aren't already on the list (case-insensitive). */
    fun withStarter(items: List<CheckItem>): List<CheckItem> {
        val have = items.map { it.text.lowercase() }.toSet()
        return items + STARTER.filter { it.lowercase() !in have }.map { CheckItem(it) }
    }
}
