package com.kl.travel.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey val id: String,
    val date: String,            // ISO yyyy-MM-dd
    val startTime: String?,      // ISO HH:mm or null
    val endTime: String?,
    val type: String,
    val title: String,
    val location: String,
    val address: String,
    val flight: String,
    val confirmation: String,
    val cost: Double?,
    val transport: String,
    val notes: String,
    @ColumnInfo(defaultValue = "") val seat: String = "",
    @ColumnInfo(defaultValue = "") val aircraft: String = "",
    @ColumnInfo(defaultValue = "") val cabin: String = "",
    @ColumnInfo(defaultValue = "1") val tripId: Long = 1L,
    /** 5.11.0: the cost's currency ("JPY"); "" = the "Show costs in" currency. */
    @ColumnInfo(defaultValue = "") val currency: String = "",
    /** 5.11.0: the day it was paid (ISO); "" = not paid yet, so it's converted at today's rate. */
    @ColumnInfo(defaultValue = "") val paid: String = "",
    /** 5.12.0: "Skipped" = the group didn't do it. */
    @ColumnInfo(defaultValue = "") val status: String = "",
)

@Entity(tableName = "hotels")
data class HotelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val address: String,
    val checkInDate: String,
    val checkInTime: String?,
    val checkOutDate: String,
    val checkOutTime: String?,
    val confirmation: String,
    val phone: String,
    val cost: Double?,
    val notes: String,
    @ColumnInfo(defaultValue = "1") val tripId: Long = 1L,
    @ColumnInfo(defaultValue = "") val website: String = "",
    @ColumnInfo(defaultValue = "") val currency: String = "",
    @ColumnInfo(defaultValue = "") val paid: String = "",
)

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val category: String,
    val amount: Double,
    val note: String,
    @ColumnInfo(defaultValue = "1") val tripId: Long = 1L,
    /** Receipt photo kept inside the app, or "". */
    @ColumnInfo(defaultValue = "") val receiptPath: String = "",
    /** What the receipt was actually in (amount above is always USD). */
    @ColumnInfo(defaultValue = "'USD'") val currency: String = "USD",
    /** Amount in [currency]; 0 when the expense was typed in as USD. */
    @ColumnInfo(defaultValue = "0") val originalAmount: Double = 0.0,
    /** Who paid, for splitting costs (one of the trip's travellers); "" = the first traveller. */
    @ColumnInfo(defaultValue = "") val paidBy: String = "",
)

enum class ItemKind { EVENT, FLIGHT, HOTEL_IN, HOTEL_OUT }

/** One row on the timeline: a sheet event, or a hotel check-in / check-out. */
data class TripItem(
    val id: String,
    val kind: ItemKind,
    val type: String,
    val title: String,
    val location: String,
    val address: String,
    val date: LocalDate,
    val start: LocalDateTime?,
    val end: LocalDateTime?,
    val flight: String,
    val confirmation: String,
    val phone: String,
    val cost: Double?,
    val transport: String,
    val notes: String,
    val seat: String = "",
    val aircraft: String = "",
    val cabin: String = "",
    val website: String = "",
    val currency: String = "",
    val paid: String = "",
    /** 5.12.0: "Skipped" = "Didn't do it". */
    val status: String = "",
) {
    val skipped get() = status.equals("Skipped", true)
    /** 5.12.0: when it's over -- its end, else an hour after it starts, else the end of its day. */
    val endKey: LocalDateTime get() = end?.takeIf { s -> start == null || !s.isBefore(start) } ?: start?.plusHours(1) ?: date.atTime(23, 59)
    val sortKey: LocalDateTime get() = start ?: date.atTime(LocalTime.MIN)
    val isFlight get() = kind == ItemKind.FLIGHT
    val needsTravel get() = kind != ItemKind.HOTEL_OUT && address.isNotBlank()

    /**
     * True when this row skips the full "getting there" route card (no [needsTravel]) but still has
     * somewhere to point to. A hotel checkout is the main case: you're already there, so no route/leave-by
     * countdown makes sense, but its address is exactly what you'd need directions BACK to from wherever
     * you end up later (dinner, an activity...), so it still gets a plain Directions button rather than nothing.
     */
    val wantsDirectionsButton get() = !needsTravel && address.isNotBlank()
}

object TripBuilder {
    private fun mentions(events: List<EventEntity>, vararg words: String): Set<String> =
        events.filter { e -> words.any { e.title.contains(it, ignoreCase = true) } }.map { it.date }.toSet()

    /**
     * 5.14.1 (King Louie: "The hotel is out of order from the flight" -- Caesar Park Taipei showed check-in 3:00 PM above
     * the Manila flight that lands in Taipei at 9:20 PM). With no check-in time on the sheet, check-in is 3:00 PM unless a
     * flight lands that day later than that: then it's an hour after landing (rounded up to the quarter hour, by 11:59 PM).
     */
    fun lateCheckIn(items: List<TripItem>, day: LocalDate): LocalDateTime {
        val default = day.atTime(15, 0)
        val landing = items.filter { it.isFlight && it.start != null }.mapNotNull { f ->
            f.end?.let { e -> if (e.toLocalDate() == day && e > f.start!!) e else null }
                ?: Layovers.arrivalFromNotes(f.notes, f.date)?.let { (t, d) ->
                    val at = (d ?: f.date).atTime(t)
                    at.takeIf { at.toLocalDate() == day && (d != null || at > f.start!!) }
                }
        }.maxOrNull() ?: return default
        if (landing <= default) return default
        val plus = landing.plusHours(1)
        val rounded = plus.withMinute(0).plusMinutes(((plus.minute + 14) / 15) * 15L)
        return if (rounded.toLocalDate() == day) rounded else day.atTime(23, 59)
    }

    fun build(
        events: List<EventEntity>, hotels: List<HotelEntity>,
        airportBufferMin: Int = MIN_AIRPORT_MIN, travel: (TripItem, TripItem) -> Travel? = { _, _ -> null },
        adjustCheckouts: Boolean = true,
    ): List<TripItem> {
        val out = mutableListOf<TripItem>()
        for (e in events) {
            val d = LocalDate.parse(e.date)
            val st = e.startTime?.let { d.atTime(LocalTime.parse(it)) }
            val en = e.endTime?.let { d.atTime(LocalTime.parse(it)) }
            val isFlight = e.type.equals("Flight", true) || e.flight.isNotBlank()
            out += TripItem(
                id = e.id,
                kind = if (isFlight) ItemKind.FLIGHT else ItemKind.EVENT,
                type = if (isFlight) "Flight" else e.type.ifBlank { "Event" },
                title = e.title, location = e.location, address = e.address,
                date = d, start = st, end = en, flight = e.flight,
                confirmation = e.confirmation, phone = "", cost = e.cost,
                transport = e.transport, notes = e.notes,
                seat = e.seat, aircraft = e.aircraft, cabin = e.cabin, currency = e.currency, paid = e.paid, status = e.status,
            )
        }
        // Lodging check-in / check-out become timeline items unless an Events row that day already covers them.
        val inDays = mentions(events, "check-in", "check in")
        val outDays = mentions(events, "check-out", "check out")
        for (h in hotels) {
            val inD = LocalDate.parse(h.checkInDate)
            val outD = LocalDate.parse(h.checkOutDate)
            if (h.checkInDate !in inDays) out += TripItem(
                id = h.id + "_in", kind = ItemKind.HOTEL_IN, type = "Lodging",
                title = "Check in: ${h.name}", location = h.name, address = h.address,
                date = inD, start = h.checkInTime?.let { inD.atTime(LocalTime.parse(it)) } ?: lateCheckIn(out, inD), end = null,
                flight = "", confirmation = h.confirmation, phone = h.phone, cost = null,
                transport = "", notes = h.notes, website = h.website,
            )
            if (h.checkOutDate !in outDays) out += TripItem(
                id = h.id + "_out", kind = ItemKind.HOTEL_OUT, type = "Lodging",
                title = "Check out: ${h.name}", location = h.name, address = h.address,
                date = outD, start = outD.atTime(LocalTime.parse(h.checkOutTime ?: "12:00")), end = null,
                flight = "", confirmation = h.confirmation, phone = h.phone, cost = null,
                transport = "", notes = h.notes, website = h.website,
            )
        }
        val sorted = out.sortedBy { it.sortKey }
        return if (!adjustCheckouts) sorted else checkOutBeforeFlights(sorted, airportBufferMin, travel).sortedBy { it.sortKey }
    }

    /** Travel time used when the real one isn't known yet (no Maps key, offline, or not looked up yet). */
    const val ESTIMATE_TRAVEL_MIN = 60L
    /** "At least 2 hours at the airport before departure." */
    const val MIN_AIRPORT_MIN = 120
    private val CLOCK = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)

    /** Travel from the hotel to the airport: how long it takes and the way you're going ("Transit", "Drive"...). */
    data class Travel(val seconds: Long, val mode: String)

    /** The check-outs that need moving: (check-out, the first flight that day leaving before check-out time). */
    fun checkoutFlightPairs(items: List<TripItem>): List<Pair<TripItem, TripItem>> = items.mapNotNull { i ->
        val out = i.start
        if (i.kind != ItemKind.HOTEL_OUT || out == null) return@mapNotNull null
        val f = items.filter { it.isFlight && it.date == i.date && it.start != null && it.start < out }.minByOrNull { it.start!! }
        f?.let { i to it }
    }

    fun minutesText(min: Long): String = when {
        min < 60 -> "$min min"
        min % 60 == 0L -> "${min / 60} h"
        else -> "${min / 60} h ${min % 60} min"
    }

    /**
     * 3.9.1 (King Louie: "If there is a flight before a hotel check out. Move the check out before the flight ...
     * calculate the time we would need to leave the hotel to get to the airport in time with at least 2 hrs before
     * flight departure. Factor in the time transportation takes for the method chosen"): when a flight leaves on
     * check-out day before the hotel's check-out time, the check-out becomes "leave the hotel by": departure minus
     * your airport time (at least 2 hours) minus the travel time from the hotel to the airport by the way you're
     * going ([travel]; about 1 hour when it isn't known yet). Never before midnight. Only the timeline changes; the
     * sheet is left alone.
     */
    fun checkOutBeforeFlights(
        items: List<TripItem>,
        airportBufferMin: Int = MIN_AIRPORT_MIN,
        travel: (out: TripItem, flight: TripItem) -> Travel? = { _, _ -> null },
    ): List<TripItem> {
        val pairs = checkoutFlightPairs(items).associate { it.first.id to it.second }
        if (pairs.isEmpty()) return items
        val airport = maxOf(airportBufferMin, MIN_AIRPORT_MIN).toLong()
        return items.map { i ->
            val flight = pairs[i.id] ?: return@map i
            val fs = flight.start!!
            val t = travel(i, flight)
            val travelMin = t?.let { (it.seconds + 59) / 60 } ?: ESTIMATE_TRAVEL_MIN
            val leave = maxOf(fs.minusMinutes(airport + travelMin), i.date.atStartOfDay())
            val how = if (t != null) "${minutesText(travelMin)} by ${t.mode.lowercase()}" else "about ${minutesText(travelMin)} to the airport (estimate)"
            val why = "Leave the hotel by ${leave.format(CLOCK)} for your ${fs.format(CLOCK)} flight" +
                flight.flight.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty() +
                ": $how + ${minutesText(airport)} at the airport. The hotel's check-out time is ${i.start!!.format(CLOCK)}."
            i.copy(title = i.title.replaceFirst("Check out:", "Check out & leave:"), start = leave,
                notes = if (i.notes.isBlank()) why else "$why\n${i.notes}")
        }
    }
}

/** Which tab a timeline item belongs on: Transportation (flights, boats, drives, trains...) or Activities. */
object Categories {
    private val TRANSPORT = setOf(
        "flight", "transport", "transportation", "travel", "boat", "ferry", "train", "bus", "drive", "driving", "car", "taxi",
        "ride", "rideshare", "grab", "uber", "shuttle", "transfer", "van", "tricycle", "cruise", "metro", "subway", "rail", "jeepney",
    )
    private val NOT_ACTIVITY = setOf("hotel", "lodging", "stay")
    private val MEAL = setOf("meal", "food", "restaurant", "dinner", "lunch", "breakfast", "brunch", "cafe")

    private fun words(type: String): List<String> = type.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }

    /** True when a sheet Type (e.g. "Ferry", "Rideshare") is a way of getting somewhere. */
    fun isTransportType(type: String): Boolean = words(type).any { it in TRANSPORT }

    fun isTransport(i: TripItem): Boolean =
        i.kind == ItemKind.FLIGHT || (i.kind == ItemKind.EVENT && words(i.type).any { it in TRANSPORT })

    /** Sheet events that are neither transport nor lodging: activities, meals, tours, wedding events, meetings, etc. */
    fun isActivity(i: TripItem): Boolean =
        i.kind == ItemKind.EVENT && !isTransport(i) && words(i.type).none { it in NOT_ACTIVITY }

    /** True for an activity worth trying a Places photo for: it has a name or address Google might have a picture of. */
    fun wantsPlacePhoto(i: TripItem): Boolean = isActivity(i) && (i.location.isNotBlank() || i.address.isNotBlank())

    /** A short word for what kind of place this activity's photo would be, used in "couldn't load the ___ photo" messages. */
    fun placeNoun(type: String): String = if (words(type).any { it in MEAL }) "restaurant" else "place"
}
