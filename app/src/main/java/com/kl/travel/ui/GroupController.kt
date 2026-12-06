package com.kl.travel.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kl.travel.data.Group
import com.kl.travel.data.GroupMember
import com.kl.travel.data.GroupMethod
import com.kl.travel.data.Prefs
import com.kl.travel.net.GroupException
import com.kl.travel.net.GroupStore
import com.kl.travel.net.MyLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * 5.0.0: the Group screen's brain -- who's in the open trip's group, where they are, pinging them, sending your own
 * spot (only while the app is open), and the 5% battery send. Everything it touches is swappable for tests.
 */
class GroupController(
    private val scope: CoroutineScope,
    private val prefs: Prefs,
    internal var store: GroupStore,
    /** Your Google account email and the name to show; null when not signed in. */
    internal var me: () -> Pair<String, String>?,
    internal var locate: suspend () -> MyLocation.Fix?,
    internal var batteryLevel: () -> Int?,
    /** The open trip's sheet id (null when the trip has no sheet). */
    internal var sheetId: () -> String?,
    /** Who shared the trip with you, for "ask Luis to add you". */
    internal var owner: () -> String = { "the trip's owner" },
    /** 5.2.0: the sheet ids of every trip in the app, the open one first ("Share with all my trips"). */
    internal var allSheetIds: () -> List<String> = { listOfNotNull(sheetId()) },
    /** 5.2.0: emails the trip sheet is shared with (Drive); null when that can't be read. */
    internal var peopleWithAccess: suspend (String) -> List<String>? = { null },
    internal var now: () -> Instant = { Instant.now() },
) {
    var members by mutableStateOf<List<GroupMember>>(emptyList()); private set
    /** 5.2.0: people the trip is shared with who aren't on the group map yet (emails). */
    var sharedOnly by mutableStateOf<List<String>>(emptyList()); private set
    private var access: List<String> = emptyList()
    var loading by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    /** Bumped on every change, so screens recompose. */
    var tick by mutableStateOf(0); private set

    /** How you share: Google Maps location sharing is the default ("otherwise default to 5"). */
    var method: GroupMethod
        get() = GroupMethod.parse(prefs.getStr("groupMethod").orEmpty())
        set(v) { prefs.putStr("groupMethod", v.name); tick++ }
    var mapsLink: String
        get() = prefs.getStr("groupMapsLink").orEmpty()
        set(v) { prefs.putStr("groupMapsLink", v.trim()); tick++ }

    /** 5.2.0: the 5% alert's own settings (Group > How you share). */
    var lowAlertOn: Boolean
        get() = LowAlert.isOn(prefs)
        set(v) { prefs.putLong("groupLowOff", if (v) 0L else 1L); tick++ }
    var lowAlertRepeat: LowAlert.Repeat
        get() = LowAlert.repeat(prefs)
        set(v) { prefs.putStr("groupLowRepeat", v.name); tick++ }

    /** "Show me on this trip's group map" -- per trip, off until you turn it on. */
    fun isOn(id: String? = sheetId()) = id != null && groupOn(prefs, id)
    /** On for this trip by its own switch (not counting "all my trips"). */
    fun isOnHere(id: String? = sheetId()) = id != null && prefs.getLong("groupOn_$id") > 0
    private fun setOn(id: String, on: Boolean) = prefs.putLong("groupOn_$id", if (on) 1L else 0L)

    /** 5.2.0: "Share with all my trips" -- you're on the group map of every trip in KL Travel. */
    val allTrips get() = prefs.getLong("groupAllTrips") > 0
    /** The trips you're sharing with right now, the open one first. */
    fun onIds() = allSheetIds().distinct().filter { isOn(it) }

    fun setAllTrips(on: Boolean) {
        prefs.putLong("groupAllTrips", if (on) 1L else 0L); tick++
        val ids = allSheetIds().distinct()
        scope.launch {
            if (on) {
                val ok = ids.count { send(it, low = false) }
                if (ok > 0) message = "You're on the group map of all $ok of your trips."
            } else {
                ids.filter { !isOnHere(it) }.forEach { clear(it, quiet = true) }
                message = "You're off the group maps of your other trips." + if (isOnHere()) " Still on this one." else ""
            }
        }
    }

    val myEmail get() = me()?.first?.trim()?.lowercase()
    fun mine(list: List<GroupMember> = members) = myEmail?.let { e -> list.firstOrNull { it.key == e } }
    fun others(list: List<GroupMember> = members) = list.filter { it.key != myEmail }

    private fun explain(e: Throwable): String =
        if (e.message == GroupException.NO_EDIT) "You can't write to this trip's sheet yet. Ask ${owner()} to add ${myEmail ?: "your Google email"} (Group > Add someone)."
        else e.message ?: "Something went wrong."

    private suspend fun load(id: String): List<GroupMember>? =
        runCatching { store.read(id) }.onSuccess { members = it; updateSharedOnly(); tick++ }.onFailure { message = explain(it) }.getOrNull()

    private fun updateSharedOnly() {
        val inGroup = members.map { it.key }.toSet()
        sharedOnly = access.map { it.trim().lowercase() }.filter { it.isNotBlank() && it !in inGroup && it != myEmail }.distinct().sorted()
    }

    /** Everyone the trip is shared with, from Drive (5.2.0). */
    private suspend fun loadAccess(id: String) {
        runCatching { peopleWithAccess(id) }.getOrNull()?.let { access = it; updateSharedOnly(); tick++ }
    }

    fun refresh() {
        val id = sheetId() ?: return
        scope.launch { loading = true; load(id); loadAccess(id); loading = false }
    }

    // ---- the screen ----
    private var screenJob: Job? = null
    private var lastAutoPing = Instant.EPOCH

    /** Opening the Group screen asks everyone sharing through the trip sheet for their current spot
     *  ("Pings the other person's app for current location when you look at your map"), then keeps the list fresh. */
    fun openScreen(pollMs: Long = 10_000) {
        val id = sheetId() ?: return
        screenJob?.cancel()
        screenJob = scope.launch {
            loading = true
            val list = load(id); loadAccess(id); loading = false
            if (list != null && Duration.between(lastAutoPing, now()) > Duration.ofMinutes(2)) {
                lastAutoPing = now()
                pingAll(list, quiet = true)
            }
            while (true) { delay(pollMs); load(id) }
        }
    }

    fun closeScreen() { screenJob?.cancel(); screenJob = null }

    fun pingEveryone() { scope.launch { sheetId()?.let { load(it) }?.let { pingAll(it, quiet = false) } } }

    private suspend fun pingAll(list: List<GroupMember>, quiet: Boolean) {
        val id = sheetId() ?: return
        val targets = others(list).filter { it.method == GroupMethod.TRIP_SHEET }
        if (targets.isEmpty()) { if (!quiet) message = "No one is sharing through the trip sheet to ping."; return }
        if (me() == null) { if (!quiet) message = "Connect your Google account (More > Planner settings) to ping."; return }
        val from = me()!!.second
        val failed = targets.count { t -> runCatching { store.ping(id, t, from, now()) }.onFailure { if (!quiet) message = explain(it) }.isFailure }
        if (!quiet && failed == 0) message = "Asked ${targets.joinToString { it.name }} for their location."
        tick++
    }

    fun ping(m: GroupMember) {
        val id = sheetId() ?: return
        val from = me()?.second ?: run { message = "Connect your Google account (More > Planner settings) to ping."; return }
        scope.launch {
            runCatching { store.ping(id, m, from, now()) }
                .onSuccess { message = "Asked ${m.name} for their location. You'll see it here when their app answers." }
                .onFailure { message = explain(it) }
        }
    }

    fun addPerson(email: String) {
        val id = sheetId() ?: return
        if (!email.contains('@')) { message = "Enter their Google email."; return }
        scope.launch {
            runCatching { store.addPerson(id, email) }
                .onSuccess { message = "Added $email. Google emails them a link to the trip sheet; in KL Travel they open Group and turn on \"Show me\"." }
                .onFailure { message = explain(it) }
        }
    }

    // ---- your own spot ----
    /** Turns "Show me on this trip's group map" on (sends your spot now) or off (removes your spot from the sheet). */
    fun setSharing(on: Boolean) {
        val id = sheetId() ?: return
        setOn(id, on); tick++
        scope.launch { if (on) send(id, low = false) else clear(id) }
    }

    /** Sends your spot to this trip, or to every trip when "Share with all my trips" is on. */
    fun shareNow() {
        val ids = if (allTrips) onIds() else listOfNotNull(sheetId())
        scope.launch { ids.forEach { send(it, low = false) } }
    }

    /** 5.1.1: while the app is open, remember where you are (on this phone only) so a later 5% alert has a spot to
     *  send, even for Google Maps sharers. Trip-sheet sharers also save it in their row (shareNow). */
    fun rememberSpot() {
        if (!isOn()) return
        scope.launch { locate()?.let { LastFix.save(prefs, it, now()) } }
    }

    /** Saves your row. Trip sheet: your current spot. Google Maps: your sharing link (Google Maps shows where you are). */
    internal suspend fun send(id: String, low: Boolean): Boolean {
        val (email, name) = me() ?: run { message = "Connect your Google account (More > Planner settings) to join the group."; return false }
        val m = method
        if (m == GroupMethod.GOOGLE_MAPS && !Group.isMapsLink(mapsLink)) {
            message = "Paste your Google Maps location-sharing link first (or choose Through the trip sheet)."; return false
        }
        val fix = (if (m == GroupMethod.TRIP_SHEET || low) locate() else null)?.also { LastFix.save(prefs, it, now()) }
        if (m == GroupMethod.TRIP_SHEET && fix == null) { message = "Couldn't get your location. Allow location for KL Travel and try again."; return false }
        val t = now()
        val row = GroupMember(name, email, m, if (m == GroupMethod.GOOGLE_MAPS) mapsLink else "", fix?.lat, fix?.lng, fix?.accuracyM,
            batteryLevel(), t, lowBatteryAt = if (low) t else null, batteryAt = t)
        return runCatching { store.save(id, row) }
            .onSuccess { load(id) }
            .onFailure { message = explain(it) }.isSuccess
    }

    private suspend fun clear(id: String, quiet: Boolean = false) {
        val (email, name) = me() ?: return
        runCatching { store.save(id, GroupMember(name, email, method, "", null, null, null, null, now())) }
            .onSuccess { if (!quiet) message = "You're off this trip's group map. Your spot was removed."; if (id == sheetId()) load(id) }
            .onFailure { if (!quiet) message = explain(it) }
    }

    /** App is open: answer anyone who pinged you (trip-sheet sharing), quietly -- on every trip you share with. */
    fun answerIfAsked() {
        if (me() == null) return
        val ids = onIds()
        if (ids.isEmpty()) return
        scope.launch {
            for (id in ids) {
                val list = runCatching { store.read(id) }.getOrNull() ?: continue
                if (id == sheetId()) { members = list; tick++ }
                if (Group.needsAnswer(mine(list))) send(id, low = false)
            }
        }
    }

    // ---- 5.8.0: keep your battery fresh for the group while the app is open ----
    private var batterySentThisOpen = false
    /** Called when the app comes to the front: the next battery reading goes out (if 10 minutes have passed). */
    fun appOpened() { batterySentThisOpen = false }

    /** Sends just your battery (and its time) to every trip you're on the group map of: when the app opens, then
     *  only after it moved [Group.BATTERY_STEP] points -- never more than every [Group.BATTERY_MIN_GAP_MIN] minutes. */
    internal fun maybeSendBattery(level: Int) {
        val email = me()?.first ?: return
        val ids = onIds()
        if (ids.isEmpty()) return
        val t = now()
        val lastAt = prefs.getLong("groupBatteryAt")
        val lastLevel = prefs.getLong("groupBatteryLevel").toInt()
        if (lastAt > 0 && Duration.between(Instant.ofEpochMilli(lastAt), t) < Duration.ofMinutes(Group.BATTERY_MIN_GAP_MIN)) return
        if (batterySentThisOpen && kotlin.math.abs(level - lastLevel) < Group.BATTERY_STEP) return
        batterySentThisOpen = true
        prefs.putLong("groupBatteryAt", t.toEpochMilli()); prefs.putLong("groupBatteryLevel", level.toLong())
        scope.launch {
            var shown = false
            ids.forEach { id -> if (runCatching { store.saveBattery(id, email, level, t) }.getOrDefault(false) && id == sheetId()) shown = true }
            if (shown) sheetId()?.let { load(it) }
        }
    }

    /** Battery level changed while the app is open: at 5% send your spot once per trip (again only after charging). */
    fun onBattery(level: Int) {
        if (level > Group.LOW_BATTERY || !LowAlert.isOn(prefs)) maybeSendBattery(level)
        if (level > Group.BATTERY_REARM) { allSheetIds().forEach { LowAlert.charged(prefs, it) }; return }
        if (level > Group.LOW_BATTERY || !LowAlert.isOn(prefs)) return
        val t = now()
        val ids = onIds().filter { !LowAlert.alreadySent(prefs, it, t) }
        if (ids.isEmpty()) return
        ids.forEach { LowAlert.markSent(prefs, it, t) }
        scope.launch { ids.forEach { send(it, low = true) } }
    }
}

/** 5.1.0: the last spot the app saw while open, for a 5% send when it can't get a fresh one in the background. */
object LastFix {
    fun save(prefs: Prefs, f: MyLocation.Fix, at: Instant) = prefs.putStr("groupLastFix", "${f.lat},${f.lng},${f.accuracyM ?: ""},${at.toEpochMilli()}")
    fun get(prefs: Prefs): Pair<MyLocation.Fix, Instant>? {
        val p = prefs.getStr("groupLastFix")?.split(',') ?: return null
        if (p.size < 4) return null
        val lat = p[0].toDoubleOrNull() ?: return null; val lng = p[1].toDoubleOrNull() ?: return null
        return MyLocation.Fix(lat, lng, p[2].toIntOrNull()) to Instant.ofEpochMilli(p[3].toLongOrNull() ?: return null)
    }
}

/**
 * The background check (about every 15 min, app open or closed). At 5% or below, once per discharge, it saves "Low
 * battery at" in your Group row together with the last spot the app saved while it was open, and that spot's time
 * (5.1.1: no location is taken in the background; Google Play blocked background location in 5.1.0). Everyone
 * else's app then notifies "<name>'s phone is almost dead · last seen 4:12 PM" with Route. Returns what it did.
 */
/** On a trip's group map: its own switch, or "Share with all my trips" (5.2.0). */
fun groupOn(prefs: Prefs, sheetId: String) = prefs.getLong("groupAllTrips") > 0 || prefs.getLong("groupOn_$sheetId") > 0
/** "Sent at 5%" is kept per trip, so with "all my trips" each trip's group hears once. */
fun lowSentKey(sheetId: String) = "groupLowSent_$sheetId"

/**
 * 5.2.0 (King Louie: "5% should have an option to turn off in app and also have once per day or if it gets above
 * 10% it can re trigger"): the 5% alert can be turned off, and you choose when it can go out again.
 */
object LowAlert {
    enum class Repeat(val label: String) {
        AFTER_CHARGE("Again after charging past 10%"), ONCE_A_DAY("At most once a day");
    }
    fun isOn(prefs: Prefs) = prefs.getLong("groupLowOff") <= 0
    fun repeat(prefs: Prefs) = Repeat.entries.firstOrNull { it.name == prefs.getStr("groupLowRepeat") } ?: Repeat.AFTER_CHARGE

    /** Stored as the time it went out (older builds stored 1 = sent). */
    fun alreadySent(prefs: Prefs, sheetId: String, now: Instant, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
        val at = prefs.getLong(lowSentKey(sheetId))
        if (at <= 0) return false
        return when (repeat(prefs)) {
            Repeat.AFTER_CHARGE -> true
            Repeat.ONCE_A_DAY -> at > 1 && Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()
        }
    }
    fun markSent(prefs: Prefs, sheetId: String, now: Instant) = prefs.putLong(lowSentKey(sheetId), now.toEpochMilli())
    /** Charged past 10%: "Again after charging" can go out again; "once a day" keeps counting the day. */
    fun charged(prefs: Prefs, sheetId: String) { if (repeat(prefs) == Repeat.AFTER_CHARGE) prefs.putLong(lowSentKey(sheetId), 0L) }
}

suspend fun lowBatteryInBackground(
    prefs: Prefs, store: GroupStore, sheetId: String, me: Pair<String, String>?, level: Int?, now: Instant = Instant.now(),
): String {
    if (level == null) return "no battery level"
    if (level > Group.BATTERY_REARM) { LowAlert.charged(prefs, sheetId); return "battery ok" }
    if (level > Group.LOW_BATTERY) return "battery ok"
    if (!LowAlert.isOn(prefs)) return "5% alert off"
    if (!groupOn(prefs, sheetId)) return "not on the group map"
    if (LowAlert.alreadySent(prefs, sheetId, now)) return "already sent"
    val (email, name) = me ?: return "not signed in"
    val method = GroupMethod.parse(prefs.getStr("groupMethod").orEmpty())
    val spot = LastFix.get(prefs)
    val row = GroupMember(name, email, method, if (method == GroupMethod.GOOGLE_MAPS) prefs.getStr("groupMapsLink").orEmpty() else "",
        spot?.first?.lat, spot?.first?.lng, spot?.first?.accuracyM, level, spot?.second, lowBatteryAt = now, batteryAt = now)
    store.save(sheetId, row)
    LowAlert.markSent(prefs, sheetId, now)
    return if (spot != null) "sent last spot" else "sent without a spot"
}
