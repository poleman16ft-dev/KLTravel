package com.kl.travel.data

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.round

/** Planned costs from the sheet compared with what was actually spent, by expense category. */
object Budget {
    val CATEGORIES = listOf("Food", "Transport", "Lodging", "Activity", "Shopping", "Other")

    /** Which expense category a sheet row's planned cost belongs to. */
    fun categoryFor(type: String, flight: String = ""): String {
        val t = type.lowercase()
        return when {
            flight.isNotBlank() || Categories.isTransportType(t) -> "Transport"
            t.contains("lodg") || t.contains("hotel") || t.contains("stay") -> "Lodging"
            listOf("meal", "food", "restaurant", "dinner", "lunch", "breakfast", "brunch", "cafe").any { t.contains(it) } -> "Food"
            listOf("activity", "tour", "event", "wedding", "museum", "show", "ticket").any { t.contains(it) } -> "Activity"
            else -> "Other"
        }
    }

    /** [toUsd] converts a cost in its own currency (5.11.0); null = rate not known yet, so it's left out. */
    fun plannedByCategory(events: List<EventEntity>, hotels: List<HotelEntity>,
                          toUsd: (Double, String, String) -> Double? = { a, _, _ -> a }): Map<String, Double> {
        val m = linkedMapOf<String, Double>()
        events.forEach { e -> e.cost?.takeIf { it > 0 }?.let { toUsd(it, e.currency, e.paid) }?.let { m.merge(categoryFor(e.type, e.flight), it, Double::plus) } }
        hotels.forEach { h -> h.cost?.takeIf { it > 0 }?.let { toUsd(it, h.currency, h.paid) }?.let { m.merge("Lodging", it, Double::plus) } }
        return m
    }

    data class Row(val category: String, val planned: Double, val spent: Double) { val left get() = planned - spent }

    fun compare(planned: Map<String, Double>, expenses: List<ExpenseEntity>): List<Row> {
        val spent = expenses.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amount } }
        return (CATEGORIES + planned.keys + spent.keys).distinct()
            .map { Row(it, planned[it] ?: 0.0, spent[it] ?: 0.0) }
            .filter { it.planned > 0 || it.spent > 0 }
    }

    /** Spending per day, newest first. */
    fun byDay(expenses: List<ExpenseEntity>): List<Pair<String, Double>> =
        expenses.groupBy { it.date }.map { (d, l) -> d to l.sumOf { it.amount } }.sortedByDescending { it.first }
}

/** Splitting shared costs: every expense is shared equally by everyone on the trip; "paid by" says who fronted it. */
object Split {
    const val PREFIX = "travellers_"
    fun key(tripId: Long) = "$PREFIX$tripId"

    fun parseNames(s: String): List<String> = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** What each person paid minus their fair share. Positive = is owed money. Blank "paid by" counts as the first person. */
    fun balances(expenses: List<ExpenseEntity>, people: List<String>): Map<String, Double> {
        if (people.isEmpty()) return emptyMap()
        val bal = people.associateWith { 0.0 }.toMutableMap()
        expenses.forEach { e ->
            val payer = people.firstOrNull { it.equals(e.paidBy, ignoreCase = true) } ?: people.first()
            val share = e.amount / people.size
            bal[payer] = bal.getValue(payer) + e.amount
            people.forEach { p -> bal[p] = bal.getValue(p) - share }
        }
        return bal.mapValues { round(it.value * 100) / 100 }
    }

    data class Transfer(val from: String, val to: String, val amount: Double)

    /** The fewest simple payments that settle everyone up (largest debtor pays largest creditor first). */
    fun settle(balances: Map<String, Double>): List<Transfer> {
        val owe = balances.filter { it.value < -0.005 }.map { it.key to -it.value }.sortedByDescending { it.second }.toMutableList()
        val get = balances.filter { it.value > 0.005 }.map { it.key to it.value }.sortedByDescending { it.second }.toMutableList()
        val out = mutableListOf<Transfer>()
        var i = 0; var j = 0
        while (i < owe.size && j < get.size) {
            val amt = min(owe[i].second, get[j].second)
            if (amt >= 0.01) out += Transfer(owe[i].first, get[j].first, round(amt * 100) / 100)
            owe[i] = owe[i].first to owe[i].second - amt
            get[j] = get[j].first to get[j].second - amt
            if (abs(owe[i].second) < 0.005) i++
            if (abs(get[j].second) < 0.005) j++
        }
        return out
    }
}
