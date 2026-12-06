package com.kl.travel.data

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 5.0.0 (King Louie: "Add a location for everyone in your group on a map with a button to route to them ... Pings
 * the other person's app for current location when you look at your map. If battery is low on your phone (5%) a
 * location is sent to the other apps in the group ... 3 if 5 is not being used, otherwise default to 5"):
 *
 * The group is everyone on a trip. Each person is one row of the trip sheet's "Group" tab. A person shares their
 * location one of two ways:
 *  - [Method.GOOGLE_MAPS] (the default): Google Maps location sharing; their row holds their Google Maps sharing link.
 *  - [Method.TRIP_SHEET]: KL Travel writes their location into their row while the app is open, and answers pings.
 * Pings and the 5% battery send are written into the same rows. Only each person's latest spot is kept.
 */
enum class GroupMethod(val label: String) {
    GOOGLE_MAPS("Google Maps location sharing"), TRIP_SHEET("Through the trip sheet");
    companion object { fun parse(s: String) = if (s.trim().equals(TRIP_SHEET.label, true) || s.trim().equals("TRIP_SHEET", true)) TRIP_SHEET else GOOGLE_MAPS }
}

data class GroupMember(
    val name: String,
    val email: String,
    val method: GroupMethod = GroupMethod.GOOGLE_MAPS,
    val mapsLink: String = "",
    val lat: Double? = null,
    val lng: Double? = null,
    val accuracyM: Int? = null,
    val battery: Int? = null,
    val updated: Instant? = null,
    val pingFrom: String = "",
    val pingAt: Instant? = null,
    val lowBatteryAt: Instant? = null,
    /** 5.8.0: when [battery] was read on their phone (older sheets: blank, then [updated] is used). */
    val batteryAt: Instant? = null,
    /** Sheet row number (2 = first member); 0 when not in the sheet yet. */
    val row: Int = 0,
) {
    val hasSpot get() = lat != null && lng != null
    val key get() = email.trim().lowercase()
}

object Group {
    const val TAB = "Group"
    val HEADER = listOf("Name", "Email", "Method", "Google Maps link", "Latitude", "Longitude", "Accuracy (m)", "Battery %",
        "Updated", "Ping from", "Ping at", "Low battery at", "Battery at")
    /** 1-based columns written on their own. */
    const val COL_BATTERY = 8
    const val COL_BATTERY_AT = 13
    /** 5.8.0: your battery goes to the group at most this often while the app is open... */
    const val BATTERY_MIN_GAP_MIN = 10L
    /** ...and, once already sent since the app opened, only after it moved this many points. */
    const val BATTERY_STEP = 5
    /** "If battery is low on your phone (5%)". */
    const val LOW_BATTERY = 5
    /** Charged back above this, the next low-battery send is armed again. */
    const val BATTERY_REARM = 10

    private fun time(s: String): Instant? = s.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Instant.parse(it) }.getOrNull() }
    private fun str(i: Instant?) = i?.toString().orEmpty()
    private fun num(d: Double?) = d?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()

    /** The Group tab's rows (header first) as members. Columns are found by their header, so reordering is fine. */
    fun parse(rows: List<List<String>>): List<GroupMember> {
        if (rows.isEmpty()) return emptyList()
        val h = rows[0].map { it.trim().lowercase() }
        fun col(name: String) = h.indexOf(name.lowercase())
        val c = HEADER.associateWith { col(it) }
        return rows.drop(1).mapIndexedNotNull { i, r ->
            fun v(name: String) = c[name]?.takeIf { it >= 0 }?.let { r.getOrNull(it) }.orEmpty().trim()
            val email = v("Email")
            if (email.isBlank() && v("Name").isBlank()) return@mapIndexedNotNull null
            GroupMember(
                name = v("Name").ifBlank { email.substringBefore('@') }, email = email, method = GroupMethod.parse(v("Method")),
                mapsLink = v("Google Maps link"), lat = v("Latitude").toDoubleOrNull(), lng = v("Longitude").toDoubleOrNull(),
                accuracyM = v("Accuracy (m)").toDoubleOrNull()?.toInt(), battery = v("Battery %").toDoubleOrNull()?.toInt(),
                updated = time(v("Updated")), pingFrom = v("Ping from"), pingAt = time(v("Ping at")), lowBatteryAt = time(v("Low battery at")),
                batteryAt = time(v("Battery at")), row = i + 2,
            )
        }
    }

    fun row(m: GroupMember): List<String> = listOf(
        m.name, m.email, m.method.label, m.mapsLink, num(m.lat), num(m.lng), m.accuracyM?.toString().orEmpty(),
        m.battery?.toString().orEmpty(), str(m.updated), m.pingFrom, str(m.pingAt), str(m.lowBatteryAt), str(m.batteryAt),
    )

    /** When the battery number was read: its own time, else (older rows) the row's Updated time. */
    fun batteryTime(m: GroupMember): Instant? = m.batteryAt ?: m.updated

    /** "36% · 3 h ago" (5.8.0: King Louie saw 36% when his phone was much higher). */
    fun batteryText(m: GroupMember, now: Instant = Instant.now()): String? = m.battery?.let { b ->
        "$b%" + (batteryTime(m)?.let { " · " + ageText(it, now) } ?: "")
    }

    /** Someone asked for my location since I last sent it. */
    fun needsAnswer(me: GroupMember?): Boolean {
        val p = me?.pingAt ?: return false
        return me.method == GroupMethod.TRIP_SHEET && (me.updated == null || p.isAfter(me.updated))
    }

    /** Others whose phone hit 5% since we last told you (by email -> the time we told you). */
    fun newLowBattery(others: List<GroupMember>, told: Map<String, Instant>): List<GroupMember> =
        others.filter { m -> m.lowBatteryAt != null && told[m.key]?.let { m.lowBatteryAt.isAfter(it) } != false }

    fun ageText(t: Instant?, now: Instant = Instant.now()): String {
        if (t == null) return "no location yet"
        val d = Duration.between(t, now).coerceAtLeast(Duration.ZERO)
        return when {
            d.toMinutes() < 1 -> "just now"
            d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
            d.toHours() < 24 -> "${d.toHours()} h ago"
            else -> DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US).format(t.atZone(ZoneId.systemDefault()))
        }
    }

    /** "4:12 PM" today, "Feb 24, 4:12 PM" another day (5.1.1: "last seen 4:12 PM"). */
    fun clock(t: Instant?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        if (t == null) return "unknown time"
        val z = t.atZone(zone)
        val p = if (z.toLocalDate() == now.atZone(zone).toLocalDate()) "h:mm a" else "MMM d, h:mm a"
        return DateTimeFormatter.ofPattern(p, Locale.US).format(z)
    }

    /** "lat,lng" for routing. */
    fun dest(m: GroupMember) = if (m.hasSpot) String.format(Locale.US, "%.6f,%.6f", m.lat, m.lng) else ""

    /** A Google Maps share link looks like https://maps.app.goo.gl/... or https://www.google.com/maps/... */
    fun isMapsLink(s: String) = Regex("""^https://(maps\.app\.goo\.gl|goo\.gl/maps|(www\.)?google\.[a-z.]+/maps|maps\.google\.[a-z.]+)/\S*$""").matches(s.trim())

    private val MAPS_LINK_IN_TEXT = Regex("""https?://(maps\.app\.goo\.gl|goo\.gl/maps|(www\.)?google\.[a-z.]+/maps|maps\.google\.[a-z.]+)/[^\s<>"'()\[\]]*""", RegexOption.IGNORE_CASE)

    /**
     * 5.3.3 (King Louie: "Tried to share my location with this link and it won't save. Button stays grayed out"):
     * the Maps link from whatever was pasted. Texting it to yourself (the only way to get a "Until you turn this off"
     * link) adds words like "See my real-time location on Maps:", so the whole message is accepted and the link is
     * taken out of it. Trailing punctuation is dropped; http becomes https. Null when there's no Maps link in it.
     */
    fun findMapsLink(text: String): String? = MAPS_LINK_IN_TEXT.find(text)?.value
        ?.trimEnd('.', ',', ';', ':', '!', '?')
        ?.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        ?.takeIf { isMapsLink(it) }
}
