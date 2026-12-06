package com.kl.travel.data

/** The details that can appear under an event's title on Timeline / Transportation / Activities cards. */
enum class CardField(val label: String) {
    LOCATION("Location"),
    TRANSPORT("Planned transport"),
    DETAILS("Flight, seat and booking details"),
    ADDRESS("Address"),
    PHONE("Phone"),
    NOTE("Note");
}

/** One configured field: [enabled] decides whether it shows, its position in [CardLayout.fields] decides the order. */
data class CardSlot(val field: CardField, val enabled: Boolean)

/** One line actually drawn on a card. */
data class CardLine(val field: CardField, val text: String)

/**
 * Which details each event card lists and in what order (More > Settings > Card details).
 * The defaults reproduce the card as it looked before this setting existed:
 * location and planned transport on one line, then flight/booking details. Address, phone and note are off.
 * The cost badge on the right is a separate on/off ([showCost]).
 */
object CardLayout {
    val DEFAULT: List<CardSlot> = listOf(
        CardSlot(CardField.LOCATION, true), CardSlot(CardField.TRANSPORT, true), CardSlot(CardField.DETAILS, true),
        CardSlot(CardField.ADDRESS, false), CardSlot(CardField.PHONE, false), CardSlot(CardField.NOTE, false),
    )

    fun encode(slots: List<CardSlot>): String = slots.joinToString(",") { "${it.field.name}:${if (it.enabled) 1 else 0}" }

    /** Tolerant: unknown or repeated names are dropped, and any field missing from [s] is appended with its default. */
    fun decode(s: String?): List<CardSlot> {
        if (s.isNullOrBlank()) return DEFAULT
        val seen = linkedSetOf<CardField>()
        val out = mutableListOf<CardSlot>()
        for (part in s.split(",")) {
            val (n, v) = part.split(":").let { it.getOrNull(0).orEmpty() to it.getOrNull(1).orEmpty() }
            val f = CardField.entries.firstOrNull { it.name == n.trim() } ?: continue
            if (!seen.add(f)) continue
            out += CardSlot(f, v.trim() != "0")
        }
        DEFAULT.filter { it.field !in seen }.forEach { out += it }
        return out
    }

    /** Move the slot at [index] one place earlier (-1) or later (+1); out-of-range moves return the list unchanged. */
    fun move(slots: List<CardSlot>, index: Int, delta: Int): List<CardSlot> {
        val to = index + delta
        if (index !in slots.indices || to !in slots.indices) return slots
        return slots.toMutableList().also { val x = it.removeAt(index); it.add(to, x) }
    }

    fun toggle(slots: List<CardSlot>, index: Int): List<CardSlot> =
        slots.mapIndexed { i, s -> if (i == index) s.copy(enabled = !s.enabled) else s }

    /** The lines to draw for [item], in the configured order. Blank values are skipped; location and planned transport
     *  sit on one line ("Hotel Lobby · Drive") when they are next to each other, as they always have. */
    fun lines(item: TripItem, details: String, slots: List<CardSlot>): List<CardLine> {
        fun text(f: CardField) = when (f) {
            CardField.LOCATION -> item.location
            CardField.TRANSPORT -> item.transport
            CardField.DETAILS -> details
            CardField.ADDRESS -> item.address
            CardField.PHONE -> item.phone
            CardField.NOTE -> item.notes
        }.trim()
        val on = slots.filter { it.enabled }
        val out = mutableListOf<CardLine>()
        var i = 0
        while (i < on.size) {
            val f = on[i].field
            val t = text(f)
            val next = on.getOrNull(i + 1)?.field
            if (f == CardField.LOCATION && next == CardField.TRANSPORT) {
                val joined = listOf(t, text(CardField.TRANSPORT)).filter { it.isNotBlank() }.joinToString(" · ")
                if (joined.isNotBlank()) out += CardLine(CardField.LOCATION, joined)
                i += 2; continue
            }
            if (t.isNotBlank()) out += CardLine(f, t)
            i++
        }
        return out
    }
}
