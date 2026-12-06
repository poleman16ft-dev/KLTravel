package com.kl.travel.planner.core

/** 3.6.1: the emails a scan just read, as one plain-text file the user can share (Email import > "Share these
 *  emails"), so a booking the app missed can be traced to its email and a reader written for that sender.
 *  Only ever leaves the phone through Android's share menu, where the user picks the destination. */
object EmailExport {
    fun text(read: List<Pair<EmailMessage, String>>, appVersion: String): String = buildString {
        append("KL Travel $appVersion -- ${read.size} email(s) from Email import\n")
        append("Each email shows what the app made of it (\"Read as\"), then its text as the app sees it.\n\n")
        read.forEachIndexed { i, (m, outcome) ->
            append("===== EMAIL ${i + 1} of ${read.size} =====\n")
            append("From: ${m.from}\n")
            append("Subject: ${m.subject}\n")
            append("Date: ${m.date}\n")
            append("Read as: $outcome\n")
            append("-----\n")
            append(m.body.trim()).append("\n\n")
        }
    }
}
