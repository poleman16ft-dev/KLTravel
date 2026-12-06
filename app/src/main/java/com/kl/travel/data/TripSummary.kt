package com.kl.travel.data

import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Timeline > Share: the whole trip as plain text, day by day, for someone who doesn't have the app. */
object TripSummary {
    private val DAY = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.US)
    private val TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun text(tripName: String, items: List<TripItem>, includeNotes: Boolean = true): String = buildString {
        appendLine(tripName.ifBlank { "Trip" })
        if (items.isEmpty()) { append("(nothing planned yet)"); return@buildString }
        items.sortedBy { it.sortKey }.groupBy { it.date }.forEach { (date, dayItems) ->
            appendLine()
            appendLine(date.format(DAY))
            dayItems.forEach { i ->
                val time = i.start?.format(TIME) ?: "All day"
                val end = i.end?.let { " – " + it.format(TIME) }.orEmpty()
                appendLine("  $time$end  ${i.title}")
                val where = listOf(i.location, i.address).filter { it.isNotBlank() }.distinct().joinToString(", ")
                if (where.isNotBlank() && where != i.title) appendLine("      $where")
                val bits = listOfNotNull(
                    i.flight.takeIf { it.isNotBlank() && !i.title.contains(it, ignoreCase = true) }?.let { "Flight $it" },
                    i.seat.takeIf { it.isNotBlank() }?.let { "Seat $it" },
                    i.confirmation.takeIf { it.isNotBlank() }?.let { "Conf. $it" },
                )
                if (bits.isNotEmpty()) appendLine("      " + bits.joinToString(" · "))
                if (includeNotes && i.notes.isNotBlank()) appendLine("      Note: ${i.notes.replace("\n", " ")}")
            }
        }
        appendLine()
        append("Sent from KL Travel")
    }
}

/** The small line under the Timeline title when the trip may be out of date. Null when there's nothing to say. */
object SyncBadge {
    fun text(lastSync: LocalDateTime?, now: LocalDateTime, online: Boolean, staleAfterHours: Long = 12): String? {
        val ago = lastSync?.let { ago(Duration.between(it, now)) }
        return when {
            !online -> if (ago == null) "Offline · not synced yet" else "Offline · showing what was synced $ago"
            lastSync == null -> null
            Duration.between(lastSync, now).toHours() >= staleAfterHours -> "Last synced $ago · tap sync to refresh"
            else -> null
        }
    }

    fun ago(d: Duration): String {
        val m = d.toMinutes().coerceAtLeast(0)
        return when {
            m < 1 -> "just now"
            m < 60 -> "${m}m ago"
            m < 60 * 24 -> "${m / 60}h ago"
            else -> "${m / (60 * 24)}d ago"
        }
    }
}
