package com.kl.travel.data

/**
 * 3.9.3: how a trip someone shared with you is doing -- who sent it, when it last updated from their sheet, and
 * whether their sheet can't be read (then the Timeline shows "Not getting updates").
 */
object SharedStatus {
    fun isOffline(e: Throwable) = e is java.net.UnknownHostException || e is java.net.SocketTimeoutException ||
        e is java.net.ConnectException || e is java.net.NoRouteToHostException

    /** Called after every sync of a shared trip (app or background). */
    fun record(prefs: Prefs, tripId: Long, r: Result<SyncResult>, now: Long = System.currentTimeMillis()) {
        r.onSuccess { s ->
            prefs.putLong("sharedErr_$tripId", 0L)
            if (s.changed) prefs.putLong("sharedChanged_$tripId", now)
        }.onFailure { e -> if (!isOffline(e)) prefs.putLong("sharedErr_$tripId", now) }
    }

    fun cantRead(prefs: Prefs, tripId: Long) = prefs.getLong("sharedErr_$tripId") > 0
    fun from(prefs: Prefs, tripId: Long): String = prefs.getStr("sharedFrom_$tripId").orEmpty()
    fun setFrom(prefs: Prefs, tripId: Long, name: String) = prefs.putStr("sharedFrom_$tripId", name.trim())
    /** Who to name in messages: the sender's name, or "the person who shared it". */
    fun sender(prefs: Prefs, tripId: Long) = from(prefs, tripId).ifBlank { "the person who shared it" }

    data class Info(val from: String, val lastUpdated: Long, val cantRead: Boolean)
    fun info(prefs: Prefs, tripId: Long): Info? {
        if (!prefs.isShared(tripId)) return null
        val t = prefs.trips().firstOrNull { it.id == tripId } ?: return null
        return Info(from(prefs, tripId), t.lastSync, cantRead(prefs, tripId) || t.sheetUrl.isBlank())
    }
}
