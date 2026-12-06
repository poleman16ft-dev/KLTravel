package com.kl.travel.planner.core

import java.time.LocalDate

private val TIME_OK = Regex("""^\d{1,2}:\d{2} [AP]M$""")
private val DATE_OK = Regex("""^\d{4}-\d{2}-\d{2}$""")
private val NUMBER_OK = Regex("""^-?\d+(\.\d+)?$""")

/** One row of the Events tab, in template column order. */
data class EventRow(
    val date: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val type: String = "Activity",
    val title: String = "",
    val location: String = "",
    val address: String = "",
    val flightNo: String = "",
    val confirmation: String = "",
    val cost: String = "",
    val transport: String = "",
    val notes: String = "",
    val seat: String = "",
    val aircraft: String = "",
    val cabin: String = "",
    /** 5.11.0: the cost's currency ("JPY"); blank = your "Show costs in" currency. */
    val currency: String = "",
    /** 5.11.0: the day it was paid (yyyy-MM-dd); blank = not paid yet (pay at the event). */
    val paid: String = "",
    /** 5.12.0: "Skipped" when the group didn't do it ("Didn't do it" in KL Travel); blank otherwise. */
    val status: String = "",
) {
    fun toCells(): List<String> = listOf(
        date, startTime, endTime, type, title, location, address, flightNo,
        confirmation, cost, transport, notes, seat, aircraft, cabin, currency, paid, status
    )

    fun normalized(ref: LocalDate = LocalDate.now()): EventRow {
        val t = if (type.isBlank() && flightNo.isNotBlank()) "Flight" else type
        return copy(
            date = Normalize.date(date, ref) ?: date.trim(),
            startTime = Normalize.time(startTime) ?: startTime.trim(),
            endTime = Normalize.time(endTime) ?: endTime.trim(),
            type = Normalize.canonical(t, Schema.TYPES).ifEmpty { "Other" },
            title = title.trim(),
            location = location.trim(),
            address = address.trim(),
            flightNo = Normalize.flightNo(flightNo) ?: flightNo.trim().uppercase(),
            confirmation = confirmation.trim(),
            cost = if (cost.isBlank()) "" else (Normalize.cost(cost) ?: cost.trim()),
            transport = Normalize.canonical(transport, Schema.TRANSPORTS),
            notes = notes.trim(),
            seat = Normalize.seat(seat),
            aircraft = aircraft.trim(),
            cabin = Normalize.canonical(cabin, Schema.CABINS),
            currency = Money.code(currency),
            paid = if (paid.isBlank()) "" else (Normalize.date(paid, ref) ?: paid.trim()),
        )
    }

    /** Problems that should block saving. Call on a normalized row. */
    fun problems(): List<String> {
        val out = mutableListOf<String>()
        if (date.isBlank()) out += "Date is required" else if (!DATE_OK.matches(date)) out += "Date not recognized: \"$date\""
        if (title.isBlank()) out += "Title is required"
        if (startTime.isNotBlank() && !TIME_OK.matches(startTime)) out += "Start time not recognized: \"$startTime\""
        if (endTime.isNotBlank() && !TIME_OK.matches(endTime)) out += "End time not recognized: \"$endTime\""
        if (cost.isNotBlank() && !NUMBER_OK.matches(cost)) out += "Cost must be a number"
        Money.problems(currency, paid).forEach { out += it }
        if (flightNo.isNotBlank() && Normalize.flightNo(flightNo) == null) out += "Flight # looks wrong (example: WN1934)"
        return out
    }
}

/** One row of the Lodging tab, in template column order. "Website" (col 11) was added to the shared sheet
 *  template at v3.0 (2026-10) for KL Travel's own "Manage booking" button; "Type" (col 12) is KL Planner's
 *  own extra column, unknown to the template itself -- see SheetClient.LODGING_HEADERS' doc comment for
 *  the two-step upgrade this ordering requires on an older trip sheet. */
data class LodgingRow(
    val name: String = "",
    val address: String = "",
    val checkInDate: String = "",
    val checkInTime: String = "",
    val checkOutDate: String = "",
    val checkOutTime: String = "",
    val confirmation: String = "",
    val phone: String = "",
    val cost: String = "",
    val notes: String = "",
    val website: String = "",
    val type: String = "Hotel",
    /** 5.11.0: see [EventRow.currency] / [EventRow.paid]. */
    val currency: String = "",
    val paid: String = "",
) {
    fun toCells(): List<String> = listOf(
        name, address, checkInDate, checkInTime, checkOutDate, checkOutTime, confirmation, phone, cost, notes, website, type, currency, paid
    )

    fun normalized(ref: LocalDate = LocalDate.now()): LodgingRow = copy(
        name = name.trim(),
        address = address.trim(),
        checkInDate = Normalize.date(checkInDate, ref) ?: checkInDate.trim(),
        checkInTime = Normalize.time(checkInTime) ?: checkInTime.trim(),
        checkOutDate = Normalize.date(checkOutDate, ref) ?: checkOutDate.trim(),
        checkOutTime = Normalize.time(checkOutTime) ?: checkOutTime.trim(),
        confirmation = confirmation.trim(),
        phone = Normalize.phone(phone),
        cost = if (cost.isBlank()) "" else (Normalize.cost(cost) ?: cost.trim()),
        notes = notes.trim(),
        website = website.trim(),
        type = Normalize.canonical(type, Schema.LODGING_TYPES).ifEmpty { "Hotel" },
        currency = Money.code(currency),
        paid = if (paid.isBlank()) "" else (Normalize.date(paid, ref) ?: paid.trim()),
    )

    fun problems(): List<String> {
        val out = mutableListOf<String>()
        if (name.isBlank()) out += "Lodging name is required"
        if (checkInDate.isBlank()) out += "Check-in date is required" else if (!DATE_OK.matches(checkInDate)) out += "Check-in date not recognized: \"$checkInDate\""
        if (checkOutDate.isBlank()) out += "Check-out date is required" else if (!DATE_OK.matches(checkOutDate)) out += "Check-out date not recognized: \"$checkOutDate\""
        if (DATE_OK.matches(checkInDate) && DATE_OK.matches(checkOutDate) && checkOutDate < checkInDate) out += "Check-out is before check-in"
        if (checkInTime.isNotBlank() && !TIME_OK.matches(checkInTime)) out += "Check-in time not recognized: \"$checkInTime\""
        if (checkOutTime.isNotBlank() && !TIME_OK.matches(checkOutTime)) out += "Check-out time not recognized: \"$checkOutTime\""
        Money.problems(currency, paid).forEach { out += it }
        if (cost.isNotBlank() && !NUMBER_OK.matches(cost)) out += "Cost must be a number"
        return out
    }
}

/** A row proposed from an email, waiting for the user's approval. */
sealed class Draft {
    abstract val emailId: String
    abstract val source: String
    abstract val notes: List<String>

    /** Stable key used to hide emails that were already imported. */
    abstract fun key(): String

    data class Event(
        val row: EventRow,
        override val emailId: String,
        override val source: String,
        override val notes: List<String> = emptyList()
    ) : Draft() {
        override fun key() = "E|${row.confirmation}|${row.date}|${row.flightNo}|${row.title}".lowercase()
    }

    data class Lodging(
        val row: LodgingRow,
        override val emailId: String,
        override val source: String,
        override val notes: List<String> = emptyList()
    ) : Draft() {
        override fun key() = "L|${row.confirmation}|${row.checkInDate}|${row.name}".lowercase()
    }
}

data class EmailMessage(
    val id: String,
    val from: String,
    val subject: String,
    val date: LocalDate,
    val body: String
)

data class ParseResult(
    val drafts: List<Draft>,
    val parser: String,
    /** Set when the email was recognized but intentionally produced nothing (cancellation, marketing...). */
    val skipReason: String? = null,
    /** True when no rule recognized the email at all, so an AI fallback may help. */
    val unrecognized: Boolean = false
) {
    companion object {
        fun skipped(parser: String, reason: String) = ParseResult(emptyList(), parser, skipReason = reason)
        fun unknown() = ParseResult(emptyList(), "none", unrecognized = true)
    }
}
