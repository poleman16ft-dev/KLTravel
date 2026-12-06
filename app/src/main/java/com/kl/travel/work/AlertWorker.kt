package com.kl.travel.work

import android.content.Context
import androidx.work.*
import com.kl.travel.data.*
import com.kl.travel.net.*
import com.kl.travel.widget.NextUpWidget
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object AlertScheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AlertWorker>(15, TimeUnit.MINUTES).setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("kl_alerts", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun runNow(ctx: Context) {
        WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<AlertWorker>().setConstraints(net).build())
    }
}

/** Runs about every 15 minutes: refreshes the sheet, checks flights near departure, and sends leave-by / traffic alerts. */
class AlertWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    override suspend fun doWork(): Result {
        val prefs = Prefs(ctx)
        // Pick up sheet edits for the open trip and for every trip someone shared with you; failures are fine (offline).
        val repo = SheetRepository(ctx)
        // 4.1.0: shared trips (the open one too) only as often as Travel settings > Shared trips says.
        val sharedDue = SharedCheck.backgroundDue(prefs)
        if (sharedDue) SharedCheck.markBackground(prefs)
        val toSync = (listOf(prefs.activeTripId) + prefs.sharedTripIds()).distinct()
            .filter { id -> prefs.trips().any { it.id == id && it.sheetUrl.isNotBlank() } }
            .filter { id -> !prefs.isShared(id) || sharedDue }
        syncAndNotify(ctx, prefs, toSync) { repo.sync(it) }
        // 5.0.0: Group -- someone wants your location, or someone's phone hit 5%.
        runCatching {
            val active = prefs.trips().firstOrNull { it.id == prefs.activeTripId }?.sheetUrl?.let { repo.extractSheetId(it) }
            // 5.2.0: the open trip, plus every trip you share with ("Share with all my trips", or its own switch).
            val sheets = (listOfNotNull(active) + prefs.trips().mapNotNull { repo.extractSheetId(it.sheetUrl) }
                .filter { com.kl.travel.ui.groupOn(prefs, it) }).distinct()
            val acct = com.kl.travel.planner.net.GoogleAuth(ctx).lastAccount()
            val email = acct?.email
            val me = email?.let { it to prefs.shareName.ifBlank { acct.displayName.orEmpty() }.ifBlank { it.substringBefore('@') } }
            val level = com.kl.travel.net.MyLocation.battery(ctx)
            val store = com.kl.travel.net.SheetsGroupStore(ctx)
            for (sheet in sheets) runCatching {
                // 5% battery -> your last spot from when the app was open goes to the group, even with the app closed (5.1.1).
                val did = com.kl.travel.ui.lowBatteryInBackground(prefs, store, sheet, me, level)
                com.kl.travel.planner.net.DebugLog.log("group low battery check ($sheet): $did")
                checkGroup(ctx, prefs, store, sheet, email)
            }
        }
        if (!prefs.alertsEnabled) { NextUpWidget.refreshAll(ctx); return Result.success() }

        val dao = TravelDb.get(ctx).dao()
        val ev = dao.eventsOnce(prefs.activeTripId); val ho = dao.hotelsOnce(prefs.activeTripId)
        CheckoutTravel.refresh(ctx, prefs, ev, ho)
        val items = CheckoutTravel.build(prefs, ev, ho)
        val now = LocalDateTime.now()
        checkExpiry(prefs, items)
        checkFlights(prefs, items, now)
        checkLeaveBy(prefs, items, now)
        NextUpWidget.refreshAll(ctx)      // keep the home-screen widget current
        return Result.success()
    }

    /** Once a day at most per document and level: passport/visa expiry warnings (see data/Expiry.kt). */
    private fun checkExpiry(prefs: Prefs, items: List<TripItem>) {
        val today = java.time.LocalDate.now()
        val tripEnd = items.maxOfOrNull { it.date }?.takeIf { !it.isBefore(today) }
        com.kl.travel.data.Expiry.check(com.kl.travel.data.DocStore(ctx).list(), today, tripEnd).forEach { w ->
            val key = "expn_${w.doc.id}_${w.level}_${w.doc.expires}"
            if (prefs.getLong(key) > 0) return@forEach
            prefs.putLong(key, System.currentTimeMillis())
            Notifier.post(ctx, ("exp" + w.doc.id).hashCode(), Notifier.CH_DOCS, "Check your ${w.doc.label.lowercase()}", w.message, null)
        }
    }

    private suspend fun checkFlights(prefs: Prefs, items: List<TripItem>, now: LocalDateTime) {
        if (prefs.flightKey.isBlank()) return
        for (item in items) {
            val start = item.start ?: continue
            if (!item.isFlight || item.flight.isBlank()) continue
            val mins = ChronoUnit.MINUTES.between(now, start)
            if (mins < -240 || mins > 24 * 60) continue
            // Poll less often when the flight is far away: saves your free API quota.
            val everyMin = when { abs(mins) <= 180 -> 15; mins <= 720 -> 60; else -> 180 }
            val last = FlightUpdater.cachedAt(prefs, item.id)
            if (System.currentTimeMillis() - last < everyMin * 60_000L) continue
            FlightUpdater.refresh(ctx, prefs, item, notify = true)
        }
    }

    private suspend fun checkLeaveBy(prefs: Prefs, items: List<TripItem>, now: LocalDateTime) {
        for (item in items) {
            val start = item.start ?: continue
            if (!item.needsTravel) continue
            val minsToStart = ChronoUnit.MINUTES.between(now, start)
            if (minsToStart < -15 || minsToStart > 240) continue

            // Saves Google calls: far-off events are only re-checked every 30 to 60 minutes.
            val nowMs = System.currentTimeMillis()
            if (!com.kl.travel.data.RouteThrottle.due(minsToStart, prefs.getLong("rcheck_${item.id}"), nowMs)) continue

            val mode = TravelMode.from(prefs.savedMode(item.id) ?: TravelMode.hint(item.transport)?.name ?: prefs.defaultMode)
            val origin = OriginResolver.resolve(ctx, item, items, prefs.useMyLocation) ?: continue
            val route = RoutesClient.compute(ctx, origin.place, Place.Address(item.address), mode, start).getOrNull() ?: continue
            prefs.putLong("rcheck_${item.id}", nowMs)

            val leave = LeaveBy.compute(item, route.durationSec, prefs.leaveBufferMin, prefs.airportBufferMin) ?: continue
            val durMin = (route.durationSec / 60).toInt()
            prefs.putStr("leave_${item.id}", leave.toString())
            prefs.putInt("dur_${item.id}", durMin)

            val minsToLeave = ChronoUnit.MINUTES.between(now, leave)
            val stage = when { minsToLeave <= 5 -> 2; minsToLeave <= prefs.alertLeadMin -> 1; else -> 0 }
            val sent = prefs.getInt("stage_${item.id}", 0)
            val traffic = if (route.trafficDelayMin >= 5) ", +${route.trafficDelayMin} min traffic" else ""
            val body = "${item.title}: ${durMin} min ${mode.label.lowercase()}$traffic from ${origin.label}."

            if (stage > sent) {
                val title = if (stage == 2) "Leave now for ${item.title}" else "Leave by ${leave.format(timeFmt)}"
                Notifier.post(ctx, ("leave_" + item.id).hashCode(), Notifier.CH_LEAVE, title, body, item.id)
                prefs.putInt("stage_${item.id}", stage)
                prefs.putInt("durn_${item.id}", durMin)
            } else if (sent >= 1 && minsToLeave > 0) {
                val lastDur = prefs.getInt("durn_${item.id}", durMin)
                if (abs(durMin - lastDur) >= 10) {
                    val dir = if (durMin > lastDur) "longer" else "shorter"
                    Notifier.post(ctx, ("traffic_" + item.id).hashCode(), Notifier.CH_LEAVE,
                        "Trip now $dir: leave by ${leave.format(timeFmt)}", body, item.id)
                    prefs.putInt("durn_${item.id}", durMin)
                }
            }
        }
    }
}

/** Background sync of [ids]; a shared trip that changed gets a notification. Returns the ids that were notified. */
suspend fun syncAndNotify(ctx: Context, prefs: Prefs, ids: List<Long>, syncer: suspend (Long) -> Result<SyncResult>): List<Long> =
    ids.filter { id -> syncer(id).getOrNull()?.changed == true && prefs.isShared(id) && notifySharedUpdate(ctx, prefs, id) }

/** 3.9.0: the person who shared a trip with you changed it (their sheet changed); tapping opens that trip. */
fun notifySharedUpdate(ctx: Context, prefs: Prefs, tripId: Long): Boolean {
    val name = prefs.trips().firstOrNull { it.id == tripId }?.name ?: return false
    Notifier.post(ctx, ("shared$tripId").hashCode(), Notifier.CH_SHARED, "$name was updated",
        "${SharedStatus.sender(prefs, tripId).replaceFirstChar { it.uppercase() }} changed the trip. Tap to see what's new.", null, tripId)
    return true
}

/**
 * 5.0.0: background Group check for the open trip (about every 15 min, app closed). Notifies once per ping ("Luis
 * wants your location", if you're on the group map) and once per 5% battery send from someone else. Tapping opens
 * Group, where your app answers the ping. Returns the notification titles posted.
 */
suspend fun checkGroup(ctx: Context, prefs: Prefs, store: com.kl.travel.net.GroupStore, sheetId: String, myEmail: String?): List<String> {
    val members = store.read(sheetId)
    if (members.isEmpty()) return emptyList()
    val me = myEmail?.trim()?.lowercase()
    val posted = mutableListOf<String>()
    val mine = members.firstOrNull { it.key == me }
    if (mine != null && com.kl.travel.ui.groupOn(prefs, sheetId) && Group.needsAnswer(mine) &&
        prefs.getStr("groupPingTold_$sheetId").orEmpty() != mine.pingAt.toString()) {
        prefs.putStr("groupPingTold_$sheetId", mine.pingAt.toString())
        val who = mine.pingFrom.ifBlank { "Someone in your group" }
        val title = "$who wants your location"
        Notifier.post(ctx, "groupPing$sheetId".hashCode(), Notifier.CH_GROUP, title, "Tap to share where you are with your group.", null, screen = "group")
        posted += title
    }
    val others = members.filter { it.key != me }
    val told = others.associate { m -> m.key to (prefs.getStr("groupLowTold_${m.key}")?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } ?: java.time.Instant.EPOCH) }
    for (m in Group.newLowBattery(others, told)) {
        prefs.putStr("groupLowTold_${m.key}", m.lowBatteryAt.toString())
        val title = "${m.name}'s phone is almost dead"
        val where = if (m.hasSpot) "Last seen ${Group.clock(m.updated)}. Tap to see the spot and route there."
            else if (m.mapsLink.isNotBlank()) "Tap to see them in Google Maps from Group." else "No recent spot. Tap to see them in Group."
        Notifier.post(ctx, "groupLow${m.key}".hashCode(), Notifier.CH_GROUP, title, where, null, screen = "group")
        posted += title
    }
    return posted
}
