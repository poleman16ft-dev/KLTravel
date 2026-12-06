package com.kl.travel.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Passport, visa and other document expiry warnings. Many countries refuse entry when a passport has less than
 * six months left, so a passport is flagged when it expires within 6 months of today, or within 6 months after
 * the trip ends. Any other dated document is flagged when it expires before the trip ends or within 30 days.
 */
object Expiry {
    enum class Level { EXPIRED, URGENT, WARN }
    data class Warning(val doc: VaultDoc, val level: Level, val message: String)

    fun parse(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    fun check(docs: List<VaultDoc>, today: LocalDate, tripEnd: LocalDate?): List<Warning> = docs.mapNotNull { d ->
        val exp = parse(d.expires) ?: return@mapNotNull null
        val days = ChronoUnit.DAYS.between(today, exp)
        val passport = d.label.equals("Passport", ignoreCase = true)
        val name = d.label
        when {
            days < 0 -> Warning(d, Level.EXPIRED, "$name expired on $exp.")
            tripEnd != null && exp.isBefore(tripEnd) -> Warning(d, Level.URGENT, "$name expires on $exp, before this trip ends ($tripEnd).")
            passport && tripEnd != null && exp.isBefore(tripEnd.plusMonths(6)) ->
                Warning(d, Level.URGENT, "Passport expires on $exp, less than 6 months after this trip ends. Many countries refuse entry.")
            passport && exp.isBefore(today.plusMonths(6)) -> Warning(d, Level.WARN, "Passport expires on $exp, in $days days. Renew before booking travel.")
            !passport && days <= 30 -> Warning(d, Level.WARN, "$name expires on $exp, in $days days.")
            else -> null
        }
    }.sortedBy { it.level.ordinal }
}
