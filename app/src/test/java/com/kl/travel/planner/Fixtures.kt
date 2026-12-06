package com.kl.travel.planner

import com.kl.travel.planner.core.EmailMessage
import java.time.LocalDate

object Fixtures {
    fun load(name: String): EmailMessage {
        val text = Fixtures::class.java.getResourceAsStream("/fixtures/$name")!!.bufferedReader().readText()
        val (head, body) = text.split("\n\n", limit = 2)
        val h = head.lines().associate { it.substringBefore(":").trim() to it.substringAfter(":").trim() }
        return EmailMessage(name, h["From"]!!, h["Subject"]!!, LocalDate.parse(h["Date"]!!), body)
    }
}
