package com.kl.travel.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kl.travel.data.*
import com.kl.travel.net.*
import com.kl.travel.receipt.ReceiptFiles
import com.kl.travel.receipt.ReceiptOcr
import java.io.File
import com.kl.travel.work.AlertScheduler
import com.kl.travel.work.FlightUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import com.kl.travel.widget.NextUpWidget
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalDateTime

data class RouteState(
    val loading: Boolean = false,
    val route: RouteResult? = null,
    val error: String? = null,
    val originLabel: String? = null,
    val leaveBy: LocalDateTime? = null,
)

data class FlightUi(val loading: Boolean = false, val text: String? = null, val error: String? = null, val checkedAt: Long = 0L)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TravelViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val prefs = Prefs(ctx)
    private val plannerStore = com.kl.travel.planner.data.Store(ctx)
    private val dao = TravelDb.get(ctx).dao()
    private val repo = SheetRepository(ctx)

    /** Free/Pro. Connects to Play Billing immediately; [isPro] starts from the last-known cached
     * value (see Prefs.isProCached) and updates once the real Billing answer comes back. */
    val proManager = ProManager(ctx, prefs).also { it.start() }
    val isPro: StateFlow<Boolean> = proManager.isPro
    private val giveawayRedeemer = GiveawayRedeemer()

    /** Settings' "Unlock" button. A network call for giveaway codes (see [ProManager.redeemCode]),
     * so this runs on viewModelScope and hands the result back through [onResult] rather than
     * returning it directly. */
    fun redeemProCode(code: String, onResult: (RedeemOutcome) -> Unit) {
        viewModelScope.launch { onResult(proManager.redeemCode(code, giveawayRedeemer)) }
    }

    /** Which trip's data every screen shows. */
    private val tripId = MutableStateFlow(prefs.activeTripId)

    /** Bumped when a hotel-to-airport time is looked up or a travel mode changes (3.9.1 "leave the hotel by"). */
    private val travelTick = MutableStateFlow(0)
    val items: StateFlow<List<TripItem>> = tripId.flatMapLatest { id ->
        combine(dao.events(id), dao.hotels(id), travelTick) { e, h, _ ->
            viewModelScope.launch { if (com.kl.travel.net.CheckoutTravel.refresh(ctx, prefs, e, h)) travelTick.value++ }
            com.kl.travel.net.CheckoutTravel.build(prefs, e, h)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hotels: StateFlow<List<HotelEntity>> = tripId.flatMapLatest { dao.hotels(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val expenses: StateFlow<List<ExpenseEntity>> = tripId.flatMapLatest { dao.expenses(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    // ---- 5.11.0: costs in their own currency, shown converted ----
    /** "Show costs in" (Travel settings). A cost with no currency is in this one. */
    var showCurrency by mutableStateOf(prefs.showCurrency); private set
    /** Known rates: "JPY>USD" (today's) and "JPY>USD@2026-11-19" (the day it was paid). */
    var fx by mutableStateOf<Map<String, Double>>(emptyMap()); private set
    private val fxTick = MutableStateFlow(0)
    private val fxFetching = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun fxKey(from: String, to: String, paid: String) = "$from>$to" + if (paid.isNotBlank()) "@$paid" else ""

    /** The rate from a cost's currency to [to]: the paid day's rate if it was paid, else today's. Null while unknown. */
    fun rate(currency: String, to: String, paid: String): Double? {
        val from = currency.ifBlank { showCurrency }
        return if (from == to) 1.0 else fx[fxKey(from, to, paid)]
    }
    /** "¥25,000 (≈ $166.12)", or just "$45.00" when it's already in the "Show costs in" currency. */
    fun costText(amount: Double, currency: String, paid: String): String =
        com.kl.travel.planner.core.Money.display(amount, currency, showCurrency, rate(currency, showCurrency, paid))
    /** 5.11.0 (King Louie: "Expenses too"): an amount kept in US dollars (expenses, the budget), shown in the
     *  "Show costs in" currency: "$166.00" for USD, or "$166.00 (≈ ₱9,628.00)" for another. */
    fun usdText(amount: Double): String = com.kl.travel.planner.core.Money.display(amount, "USD", showCurrency, rate("USD", showCurrency, ""))

    /** In US dollars for the budget (expenses are kept in USD). Null while the rate is unknown. */
    fun costInUsd(amount: Double, currency: String, paid: String): Double? = rate(currency, "USD", paid)?.let { amount * it }

    /** Tests: known rates without the network. */
    internal fun setFxForTest(rates: Map<String, Double>) { fx = rates; fxTick.value++ }

    fun changeShowCurrency(code: String) {
        val c = com.kl.travel.planner.core.Money.code(code)
        if (!com.kl.travel.planner.core.Money.isCode(c) || c == showCurrency) return
        prefs.showCurrency = c; showCurrency = c
        viewModelScope.launch { loadFx(lastCosts) }
    }

    private var lastCosts: List<Triple<Double, String, String>> = emptyList()
    /** Fetches every rate this trip's costs need (to the "Show costs in" currency and to USD), once each. */
    internal suspend fun loadFx(costs: List<Triple<Double, String, String>>) {
        lastCosts = costs
        val targets = setOf(showCurrency, "USD")
        // USD -> the show currency too, for Expenses (kept in USD).
        (costs.filter { it.first > 0 }.map { (_, cur, paid) -> cur.ifBlank { showCurrency } to paid } + ("USD" to "")).distinct().forEach { (from, paid) ->
            targets.filter { it != from }.forEach { to ->
                val key = fxKey(from, to, paid)
                if (key in fx || !fxFetching.add(key)) return@forEach
                val r = if (paid.isBlank()) CurrencyClient.rate(prefs, from, to) else CurrencyClient.rateOn(prefs, from, to, paid)
                r.getOrNull()?.let { fx = fx + (key to it.rate); fxTick.value++ }
                fxFetching.remove(key)
            }
        }
    }

    /** Planned costs in US dollars (the budget's currency). A cost whose rate isn't known yet is left out. */
    val plannedTotal: StateFlow<Double> = tripId.flatMapLatest { id ->
        combine(dao.events(id), dao.hotels(id), fxTick) { e, h, _ ->
            e.sumOf { ev -> ev.cost?.let { costInUsd(it, ev.currency, ev.paid) } ?: 0.0 } +
                h.sumOf { ho -> ho.cost?.let { costInUsd(it, ho.currency, ho.paid) } ?: 0.0 }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0.0)
    /** Planned costs from the sheet grouped by expense category (More > Expenses > Budget vs. actual), in USD. */
    val plannedByCategory: StateFlow<Map<String, Double>> = tripId.flatMapLatest { id ->
        combine(dao.events(id), dao.hotels(id), fxTick) { e, h, _ ->
            com.kl.travel.data.Budget.plannedByCategory(e, h) { amount, cur, paid -> costInUsd(amount, cur, paid) }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        viewModelScope.launch {
            tripId.flatMapLatest { id -> combine(dao.events(id), dao.hotels(id)) { e, h ->
                e.mapNotNull { ev -> ev.cost?.let { Triple(it, ev.currency, ev.paid) } } + h.mapNotNull { ho -> ho.cost?.let { Triple(it, ho.currency, ho.paid) } }
            } }.collect { runCatching { loadFx(it) } }
        }
    }
    /** People sharing this trip's costs; empty = splitting is off. */
    private val travellersTick = kotlinx.coroutines.flow.MutableStateFlow(0)
    val travellers: StateFlow<List<String>> = combine(tripId, travellersTick) { id, _ -> prefs.travellers(id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, prefs.travellers(prefs.activeTripId))
    fun saveTravellers(names: List<String>) { prefs.setTravellers(tripId.value, names); travellersTick.value++ }

    // ---- trips ----
    var trips by mutableStateOf(prefs.trips()); private set
    var activeTrip by mutableStateOf(prefs.activeTrip()); private set
    /** First-run setup (keys and settings). Only a fresh install sees it; it can always be skipped or re-run from Settings. */
    var showSetup by mutableStateOf(prefs.isFreshInstall())
    fun finishSetup() { prefs.setupDone = true; showSetup = false; showTrips = prefs.activeTrip() == null }
    fun startSetup() { showSetup = true }

    /** The "pick your trip" screen; opens by itself when there are no trips yet. */
    var showTrips by mutableStateOf(prefs.activeTrip() == null)
    /** 3.8.0: the step-by-step setup guide with screenshots (SetupGuide.kt), over whatever is showing. */
    var showGuide by mutableStateOf(false)
    var spans by mutableStateOf<Map<Long, TripSpan>>(emptyMap()); private set
    var tripError by mutableStateOf<String?>(null)

    fun refreshTrips() {
        trips = prefs.trips(); activeTrip = prefs.activeTrip()
        viewModelScope.launch { spans = trips.associate { it.id to dao.span(it.id) } }
    }
    fun openTrips() { tripError = null; refreshTrips(); showTrips = true }

    fun selectTrip(id: Long) {
        viewModelScope.launch { kotlinx.coroutines.yield(); refreshShareCount() }
        if (prefs.trips().none { it.id == id }) return
        prefs.activeTripId = id; tripId.value = id
        selectedId = null; routeJob?.cancel(); routeState = RouteState(); flight = FlightUi()
        lastSync = prefs.lastSync; weather = loadCachedWeather(); weatherError = null
        lastAutoSync = 0L; showTrips = false; tripError = null
        refreshTrips(); syncOnOpen(); NextUpWidget.refreshAll(ctx)
        refreshShotKeys()
    }

    // ---- 5.5.0 confirmation screenshots (data/ConfirmShots.kt): on this phone only ----
    /** Bumped whenever screenshots are added or removed, so the cards and timeline markers redraw. */
    var shotsTick by mutableStateOf(0); private set
    /** Keys (see ConfirmShots.key) of the rows on the open trip that have screenshots. */
    var shotKeys by mutableStateOf(emptySet<String>()); private set

    fun refreshShotKeys() { shotKeys = ConfirmShots.keysWithShots(ctx, prefs.activeTripId) }
    fun shotsFor(key: String): List<java.io.File> = ConfirmShots.list(ctx, prefs.activeTripId, key)

    fun addShots(key: String, uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        val trip = prefs.activeTripId
        viewModelScope.launch {
            val before = ConfirmShots.count(ctx, trip, key)
            val n = ConfirmShots.add(ctx, trip, key, uris)
            shotsTick++; refreshShotKeys()
            syncMessage = when {
                n == 0 && before >= ConfirmShots.MAX_PER_ITEM -> "This already has ${ConfirmShots.MAX_PER_ITEM} screenshots. Delete one to add another."
                n == 0 -> "Couldn't read that picture. Try a screenshot or photo from your gallery."
                n < uris.size -> "Added $n. Each item can keep ${ConfirmShots.MAX_PER_ITEM} screenshots."
                else -> null
            }
        }
    }

    fun deleteShot(f: java.io.File) { ConfirmShots.delete(f, ctx); shotsTick++; refreshShotKeys() }

    private fun linkProblem(link: String): String? =
        if (link.isNotBlank() && repo.extractSheetId(link) == null) "That doesn't look like a Google Sheets link." else null

    /** Returns true when added. New trips open right away and sync. */
    fun addTrip(name: String, link: String): Boolean {
        linkProblem(link.trim())?.let { tripError = it; return false }
        val t = prefs.addTrip(name, link)
        selectTrip(t.id); return true
    }

    // ---- 5.3.0: setup link from Claude (kltravel://setup?...) ----
    var pendingSetup by mutableStateOf<com.kl.travel.data.SetupLink.Parsed?>(null)

    /** A setup link was opened, or Claude's message was pasted: ask before saving anything. */
    fun receiveSetup(text: String?): Boolean {
        val p = text?.let { com.kl.travel.data.SetupLink.parse(it) }
        if (p == null || p.isEmpty) {
            syncMessage = "No KL Travel setup link found. Copy Claude's whole message (or the kltravel://setup link) and try again."
            return false
        }
        pendingSetup = p; return true
    }

    /** Saves everything in the setup link, adds (or opens) the trip, and finishes first-run setup. */
    fun applySetup() {
        val p = pendingSetup ?: return
        pendingSetup = null
        p.mapsKey?.let { prefs.mapsKey = it; com.kl.travel.net.MapsKey.keyChanged() }
        p.flightKey?.let { prefs.flightProvider = p.flightProvider ?: "aerodatabox"; prefs.flightKey = it }
        p.currency?.let { prefs.fxDefaultTo = it }
        if (p.lounges.isNotEmpty()) prefs.loungePrograms = prefs.loungePrograms + p.lounges
        p.sheetUrl?.let { url ->
            val existing = existingFor(url)
            if (existing != null) selectTrip(existing.id) else addTrip(p.tripName ?: "My trip", url)
        }
        prefs.setupDone = true; prefs.setupIntroSeen = true; showSetup = false; showGuide = false
        showTrips = prefs.activeTrip() == null
        syncMessage = "Set up from Claude: " + listOfNotNull(
            p.mapsKey?.let { "Maps key" }, p.flightKey?.let { "flight updates" }, p.currency?.let { "currency $it" },
            p.lounges.takeIf { it.isNotEmpty() }?.let { "${it.size} lounge ${if (it.size == 1) "membership" else "memberships"}" },
            p.sheetUrl?.let { "trip ${p.tripName ?: "My trip"}" },
        ).joinToString(", ") + "."
    }

    // ---- 3.9.0: sharing a trip with someone else who has KL Travel ----
    /** A trip someone sent you, waiting for you to tap Add. */
    var pendingShare by mutableStateOf<TripShare.Parsed?>(null)
    /** The trip you already have from the same sheet, if any (then Add updates it instead of making a second copy). */
    val pendingShareExisting: Trip? get() = pendingShare?.let { p -> existingFor(p.sheetUrl) }

    private fun existingFor(sheetUrl: String): Trip? {
        val sid = repo.extractSheetId(sheetUrl) ?: return null
        return prefs.trips().firstOrNull { repo.extractSheetId(it.sheetUrl) == sid }
    }

    /** The open trip as a .kltrip file's text: every event and stay, with the sheet link so the copy keeps updating. */
    suspend fun sharedTripText(from: String = prefs.shareName): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val id = tripId.value
        val modes = items.value.mapNotNull { i -> prefs.savedMode(i.id)?.let { i.id to it } }.toMap()
        TripShare.encode(activeTrip?.name.orEmpty(), activeTrip?.sheetUrl.orEmpty(), dao.eventsOnce(id), dao.hotelsOnce(id),
            com.kl.travel.BuildConfig.VERSION_NAME, from, modes)
    }

    // ---- 3.9.3: before sharing, make sure the people you share with can keep getting your updates ----
    var shareDialog by mutableStateOf(false)
    /** null while checking. */
    var shareState by mutableStateOf<LinkAccess.State?>(null); private set
    var shareSignedIn by mutableStateOf(false); private set
    var shareFixing by mutableStateOf(false); private set
    var shareError by mutableStateOf<String?>(null); private set
    internal var linkDrive: () -> LinkAccess.Drive? = { LinkAccess.signedInDrive(ctx) }
    internal var linkRead: (String) -> Boolean? = { LinkAccess.publicRead(it) }

    /** 5.4.0: the share screen is for a web link (anyone, in a browser) instead of the app-to-app trip file. */
    var shareWeb by mutableStateOf(false)

    fun openShareDialog(web: Boolean = false) { shareWeb = web; shareDialog = true; shareError = null; checkShare() }

    /** 5.4.0: the browser link for the open trip, or null when it has no sheet. */
    fun webLink(from: String): String? =
        com.kl.travel.data.WebLink.url(repo.extractSheetId(activeTrip?.sheetUrl.orEmpty()), activeTrip?.name.orEmpty(), from)

    fun checkShare() {
        shareState = null
        viewModelScope.launch {
            val drive = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { linkDrive() }.getOrNull() }
            shareSignedIn = drive != null
            shareState = LinkAccess.check(repo.extractSheetId(activeTrip?.sheetUrl.orEmpty()), drive, linkRead)
        }
    }

    /** "Make it viewable by link": gives the sheet an Anyone-with-the-link Viewer permission, then checks again. */
    fun makeViewableByLink() {
        val id = repo.extractSheetId(activeTrip?.sheetUrl.orEmpty()) ?: return
        shareFixing = true; shareError = null
        viewModelScope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { (linkDrive() ?: error("Connect your Google account first (Planner settings)")).share(id) }
            }
            shareFixing = false
            ok.onFailure { shareError = "Couldn't change the sharing (${it.message}). Do it in Google Sheets instead (steps below)." }
            checkShare()
        }
    }

    /** Opened a .kltrip file (or it was shared to the app): ask before adding. */
    fun receiveShared(text: String) {
        runCatching { TripShare.decode(text) }.fold({ pendingShare = it }, { syncMessage = it.message ?: "Couldn't open that shared trip." })
    }

    /** Adds the trip that was sent (or updates the one you already have from the same sheet), opens it and starts
     *  getting updates from the sender's sheet. Works with no setup at all: reading a shared sheet needs no keys. */
    fun acceptShared() {
        val p = pendingShare ?: return
        pendingShare = null
        val existing = existingFor(p.sheetUrl)
        val link = p.sheetUrl.takeIf { repo.extractSheetId(it) != null }.orEmpty()
        val t = existing ?: prefs.addTrip(p.name, link)
        prefs.setShared(t.id, existing == null || prefs.isShared(t.id))
        if (prefs.isShared(t.id) && p.from.isNotBlank()) SharedStatus.setFrom(prefs, t.id, p.from)
        // How the sender gets to each place, unless you've already picked your own way.
        p.modes.forEach { (raw, m) -> val id = Trips.scopedId(t.id, raw); if (prefs.savedMode(id) == null) prefs.setMode(id, m) }
        viewModelScope.launch {
            dao.replaceAll(t.id,
                p.events.map { it.copy(tripId = t.id, id = Trips.scopedId(t.id, TripShare.rawId(it.id))) },
                p.hotels.map { it.copy(tripId = t.id, id = Trips.scopedId(t.id, TripShare.rawId(it.id))) })
            if (showSetup) { prefs.setupDone = true; prefs.setupIntroSeen = true; showSetup = false }
            showGuide = false
            selectTrip(t.id)
            syncMessage = "Added ${p.name}: ${p.summary}." + if (link.isNotBlank()) " It updates when ${p.from.ifBlank { "theirs" }.let { if (it == "theirs") it else "$it's" }} changes." else ""
        }
    }

    fun renameTrip(id: Long, name: String) {
        prefs.trips().firstOrNull { it.id == id }?.let { prefs.updateTrip(it.copy(name = Trips.cleanName(name, prefs.trips().filter { o -> o.id != id }))) }
        refreshTrips()
    }

    fun setTripLink(id: Long, link: String): Boolean {
        linkProblem(link.trim())?.let { tripError = it; return false }
        prefs.trips().firstOrNull { it.id == id }?.let { prefs.updateTrip(it.copy(sheetUrl = link.trim())) }
        tripError = null; refreshTrips()
        if (id == prefs.activeTripId) sync()
        return true
    }

    fun deleteTrip(id: Long) {
        val wasActive = id == prefs.activeTripId
        prefs.deleteTrip(id)
        ConfirmShots.deleteTrip(ctx, id)   // 5.5.0: a trip's confirmation screenshots go with it
        viewModelScope.launch { dao.deleteTrip(id); refreshTrips() }
        if (wasActive) {
            val next = prefs.trips().firstOrNull()
            prefs.activeTripId = next?.id ?: 0L; tripId.value = prefs.activeTripId
            selectedId = null; routeState = RouteState(); flight = FlightUi()
            lastSync = prefs.lastSync; weather = loadCachedWeather()
        }
        refreshTrips()
    }

    // ---- backup / restore ----
    /** Bumped after a restore so Settings rebuilds its fields from the restored values. */
    var restoreTick by mutableStateOf(0); private set

    suspend fun backupText(): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        Backup.encode(prefs.exportAll() + plannerStore.exportBackup(), dao.allExpenses(), com.kl.travel.BuildConfig.VERSION_NAME)
    }

    fun restoreBackup(text: String) {
        viewModelScope.launch {
            val r = runCatching {
                val b = Backup.decode(text)
                val (fromPlanner, own) = b.prefs.entries.partition { it.key.startsWith(Backup.PLANNER_PREFIX) }
                prefs.importAll(own.associate { it.key to it.value })
                plannerStore.importBackup(fromPlanner.associate { it.key to it.value })
                // Photos aren't in the backup; keep the ones already on this phone attached to the same expenses.
                val have = dao.allExpenses()
                dao.replaceExpenses(b.expenses.map { n ->
                    n.copy(receiptPath = have.firstOrNull { o -> o.receiptPath.isNotBlank() && o.date == n.date && o.amount == n.amount && o.note == n.note && o.tripId == n.tripId }?.receiptPath ?: "")
                })
                b
            }
            r.fold({ b ->
                val id = prefs.activeTripId
                tripId.value = id; selectedId = null; routeState = RouteState(); flight = FlightUi()
                lastSync = prefs.lastSync; weather = loadCachedWeather(); weatherError = null
                lastAutoSync = 0L; showTrips = prefs.activeTrip() == null
                refreshTrips(); restoreTick++
                syncMessage = "Restored ${b.prefs.size} settings and ${b.expenses.size} expenses."
                if (prefs.sheetUrl.isNotBlank()) sync(silent = true)
                NextUpWidget.refreshAll(ctx)
            }, { syncMessage = "Couldn't restore: ${it.message ?: "unreadable file"}" })
        }
    }

    // ---- sync ----
    var syncing by mutableStateOf(false); private set
    var syncMessage by mutableStateOf<String?>(null)
    var lastSync by mutableLongStateOf(prefs.lastSync); private set

    private var lastAutoSync = 0L

    /** Called every time the app comes to the foreground. Quiet unless something is actually wrong. */
    fun syncOnOpen() {
        if (prefs.sheetUrl.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastAutoSync < 20_000) return        // avoid double-syncing on quick app switches
        lastAutoSync = now
        sync(silent = true)
    }

    /** How a trip is downloaded; swapped in tests. */
    internal var syncer: suspend (Long) -> Result<SyncResult> = { repo.sync(it) }
    /** Bumped after any sync, so the shared-trip banner refreshes. */
    var sharedTick by mutableIntStateOf(0); private set

    fun sync(silent: Boolean = false) {
        if (syncing) return
        viewModelScope.launch {
            syncing = true
            val syncedTrip = tripId.value
            val r = syncer(syncedTrip)
            if (syncedTrip == tripId.value) lastSync = prefs.lastSync
            val shared = prefs.isShared(syncedTrip)
            r.fold(
                { s ->
                    if (!silent) syncMessage = "Synced ${s.events} events, ${s.hotels} lodging" +
                        if (s.warnings.isNotEmpty()) " (${s.warnings.size} warnings: ${s.warnings.first()})" else ""
                    else if (s.changed && shared) syncMessage = updatedMessage(syncedTrip)
                },
                { e ->
                    val offline = SharedStatus.isOffline(e)
                    // Offline on open is normal while travelling: keep showing the saved trip without nagging.
                    // A shared trip whose sheet can't be read says so in its banner (3.9.3), not in a pop-up each time.
                    if (!silent || (!offline && !shared)) syncMessage =
                        if (shared && !offline) "Not getting updates: ask ${SharedStatus.sender(prefs, syncedTrip)} to share the sheet by link (\"Anyone with the link: Viewer\"). You still have everything they sent."
                        else e.message ?: "Sync failed"
                },
            )
            syncing = false
            sharedTick++
            NextUpWidget.refreshAll(ctx)
            refreshWeather()
        }
    }

    private fun updatedMessage(id: Long): String =
        "${prefs.trips().firstOrNull { it.id == id }?.name ?: "This trip"} was updated by ${SharedStatus.sender(prefs, id)}."

    // ---- 3.9.3: shared trips update near-live ----
    /** Shared trips are re-read this often while the app is open (Travel settings > Shared trips).
     *  The background worker covers the rest, about every 15 min. Tests can set it directly. */
    private var pollMsOverride: Long? = null
    internal var pollMs: Long
        get() = pollMsOverride ?: prefs.sharedCheckMin * 60_000L
        set(v) { pollMsOverride = v }

    /** 4.1.0: Travel settings > Shared trips. Takes effect right away if the app is checking. */
    fun setSharedCheck(min: Int) {
        prefs.sharedCheckMin = min
        if (pollJob != null) startPolling()
    }
    private var pollJob: Job? = null
    private var lastSharedSync = 0L

    /** Banner info for the open trip when it's one someone shared with you. */
    fun sharedInfo(): SharedStatus.Info? = activeTrip?.id?.let { SharedStatus.info(prefs, it) }

    /** The app came to the front: refresh the open trip and every shared trip, and keep checking while it's open. */
    fun onAppResumed() {
        group.appOpened()   // 5.8.0: the next battery reading goes to the group
        syncOnOpen()
        syncSharedTrips()
        startPolling()
        startGroupWatch()
        refreshShareCount()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (true) {
                val ms = pollMs
                if (ms <= 0) break
                kotlinx.coroutines.delay(ms)
                if (prefs.sharedTripIds().isNotEmpty()) syncSharedTrips(force = true)
            }
        }
    }

    fun onAppPaused() { pollJob?.cancel(); pollJob = null; groupJob?.cancel(); groupJob = null }

    // ---- 5.0.0: Group (everyone on the trip, where they are) ----
    val group: GroupController = GroupController(
        viewModelScope, prefs, com.kl.travel.net.SheetsGroupStore(ctx),
        me = {
            com.kl.travel.planner.net.GoogleAuth(ctx).lastAccount()?.let { a ->
                val email = a.email ?: return@let null
                email to prefs.shareName.ifBlank { a.displayName.orEmpty() }.ifBlank { email.substringBefore('@') }
            }
        },
        locate = { com.kl.travel.net.MyLocation.current(ctx) },
        batteryLevel = { com.kl.travel.net.MyLocation.battery(ctx) },
        sheetId = { repo.extractSheetId(activeTrip?.sheetUrl.orEmpty()) },
        owner = { activeTrip?.id?.takeIf { prefs.isShared(it) }?.let { SharedStatus.sender(prefs, it) } ?: "the trip's owner" },
        peopleWithAccess = { id -> LinkAccess.peopleWithAccess(ctx, id) },
        allSheetIds = {
            val active = repo.extractSheetId(activeTrip?.sheetUrl.orEmpty())
            (listOfNotNull(active) + prefs.trips().mapNotNull { repo.extractSheetId(it.sheetUrl) }).distinct()
        },
    )
    // ---- 5.2.0: the number on the Share button ----
    /** How many people the open trip is shared with (0 = none we can see). */
    var shareCount by mutableIntStateOf(0); private set
    /** 5.14.0 test seam: replaces how a Timeline / Transport / Activities row loads its picture. */
    internal var rowPhotoLoader: (suspend (android.content.Context, com.kl.travel.data.TripItem) -> androidx.compose.ui.graphics.ImageBitmap?)? = null

    internal var shareCounter: suspend (String) -> Int? = { id ->
        val group = runCatching { group.store.read(id) }.getOrNull().orEmpty().map { it.email }
        LinkAccess.sharedCount(ctx, id, group)
    }
    private var shareCountJob: Job? = null

    /** Re-counts for the open trip (on open, when switching trips, after sharing). Saved per trip so it shows at once. */
    fun refreshShareCount() {
        val id = repo.extractSheetId(activeTrip?.sheetUrl.orEmpty()) ?: run { shareCount = 0; return }
        shareCount = prefs.getLong("shareCount_$id").toInt()
        shareCountJob?.cancel()
        shareCountJob = viewModelScope.launch {
            shareCounter(id)?.let { n -> prefs.putLong("shareCount_$id", n.toLong()); if (id == repo.extractSheetId(activeTrip?.sheetUrl.orEmpty())) shareCount = n }
        }
    }

    /** A notification asked to open the Group screen. */
    var openGroup by mutableStateOf(false)
    private var groupJob: Job? = null
    /** While the app is open (and you're on the group map): answer pings and keep your spot fresh. */
    internal var groupPollMs = 30_000L

    private fun startGroupWatch() {
        groupJob?.cancel()
        group.answerIfAsked()
        val id = group.sheetId()
        if (id != null && (group.isOn(id) || group.allTrips) && group.method == com.kl.travel.data.GroupMethod.TRIP_SHEET &&
            System.currentTimeMillis() - prefs.getLong("groupLastSend") > 2 * 60_000) {
            prefs.putLong("groupLastSend", System.currentTimeMillis()); group.shareNow()
        } else if (id != null && group.isOn(id) && System.currentTimeMillis() - prefs.getLong("groupLastSend") > 2 * 60_000) {
            prefs.putLong("groupLastSend", System.currentTimeMillis()); group.rememberSpot()
        }
        groupJob = viewModelScope.launch { while (true) { kotlinx.coroutines.delay(groupPollMs); group.answerIfAsked() } }
    }

    /** Pull to refresh: the open trip plus every shared trip. */
    fun refreshAll() { sync(); syncSharedTrips(force = true) }

    /** Re-reads every shared trip from its sender's sheet. The open one goes through [sync] (quietly). */
    fun syncSharedTrips(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSharedSync < 30_000) return
        lastSharedSync = now
        val ids = prefs.sharedTripIds().filter { id -> prefs.trips().any { it.id == id && it.sheetUrl.isNotBlank() } }
        if (ids.isEmpty()) return
        if (tripId.value in ids && force) sync(silent = true)
        viewModelScope.launch {
            for (id in ids) {
                if (id == tripId.value) continue
                val r = syncer(id)
                if (r.getOrNull()?.changed == true) syncMessage = updatedMessage(id)
            }
            sharedTick++
        }
    }

    // ---- navigation ----
    var selectedId by mutableStateOf<String?>(null); private set
    fun open(id: String) { selectedId = id }
    /** Saved live-status text for a flight row (used to move layover times when a flight runs late). */
    fun flightCache(id: String): String? = FlightUpdater.cached(prefs, id)
    fun close() { selectedId = null; routeJob?.cancel() }

    // ---- route for the open item ----
    var mode by mutableStateOf(TravelMode.DRIVE); private set
    var useMyLocation by mutableStateOf(prefs.useMyLocation); private set
    var routeState by mutableStateOf(RouteState()); private set
    private var routeJob: Job? = null

    fun effectiveMode(item: TripItem): TravelMode =
        TravelMode.from(prefs.savedMode(item.id) ?: TravelMode.hint(item.transport)?.name ?: prefs.defaultMode)

    fun onDetailShown(item: TripItem) {
        mode = effectiveMode(item)
        loadRoute(item)
        flight = FlightUi(text = FlightUpdater.cached(prefs, item.id), checkedAt = FlightUpdater.cachedAt(prefs, item.id))
    }

    fun setMode(item: TripItem, m: TravelMode) {
        mode = m; prefs.setMode(item.id, m.name); loadRoute(item)
        if (item.isFlight) travelTick.value++      // a new way to the airport changes "leave the hotel by"
    }

    fun setUseMyLocation(item: TripItem, v: Boolean) {
        useMyLocation = v; prefs.useMyLocation = v; loadRoute(item)
    }

    fun loadRoute(item: TripItem) {
        routeJob?.cancel()
        if (!item.needsTravel) { routeState = RouteState(); return }
        routeState = RouteState(loading = true)
        routeJob = viewModelScope.launch {
            val origin = OriginResolver.resolve(ctx, item, items.value, useMyLocation)
            if (origin == null) {
                routeState = RouteState(error = "No starting point yet. Allow location in Travel settings, or add an earlier stop or lodging to the sheet.")
                return@launch
            }
            RoutesClient.compute(ctx, origin.place, Place.Address(item.address), mode, item.start).fold(
                { r ->
                    val leave = LeaveBy.compute(item, r.durationSec, prefs.leaveBufferMin, prefs.airportBufferMin)
                    routeState = RouteState(route = r, originLabel = origin.label, leaveBy = leave)
                },
                { routeState = RouteState(error = it.message ?: "Route failed", originLabel = origin.label) },
            )
        }
    }

    // ---- flight ----
    var flight by mutableStateOf(FlightUi()); private set

    fun refreshFlight(item: TripItem) {
        if (item.flight.isBlank() || flight.loading) return
        flight = flight.copy(loading = true, error = null)
        viewModelScope.launch {
            val r = FlightUpdater.refresh(ctx, prefs, item, notify = false)
            flight = r.fold(
                { FlightUi(text = FlightUpdater.cached(prefs, item.id), checkedAt = FlightUpdater.cachedAt(prefs, item.id)) },
                { FlightUi(text = FlightUpdater.cached(prefs, item.id), error = it.message ?: "Lookup failed", checkedAt = FlightUpdater.cachedAt(prefs, item.id)) },
            )
        }
    }

    // ---- expenses ----
    fun addExpense(category: String, amount: Double, note: String, date: LocalDate = LocalDate.now(),
                   receiptPath: String = "", currency: String = "USD", originalAmount: Double = 0.0, paidBy: String = "") {
        val trip = tripId.value
        viewModelScope.launch {
            dao.addExpense(ExpenseEntity(date = date.toString(), category = category, amount = amount, note = note, tripId = trip,
                receiptPath = receiptPath, currency = currency, originalAmount = originalAmount, paidBy = paidBy))
        }
    }
    fun deleteExpense(e: ExpenseEntity) {
        ReceiptFiles.delete(e.receiptPath)
        viewModelScope.launch { dao.deleteExpense(e.id) }
    }

    // ---- receipt scanning ----
    /** A photographed receipt waiting for you to check what was read from it. */
    class ReceiptDraft(val path: String, val parsed: ParsedReceipt, val readOk: Boolean)

    var scanning by mutableStateOf(false); private set
    var receiptDraft by mutableStateOf<ReceiptDraft?>(null); private set

    fun scanReceipt(file: File) {
        scanning = true
        viewModelScope.launch {
            val text = ReceiptOcr.recognize(ctx, file).getOrNull().orEmpty()
            val parsed = if (text.isBlank()) ParsedReceipt("", null, null, "", "Other") else ReceiptParser.parse(text)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ReceiptFiles.shrink(file) }
            receiptDraft = ReceiptDraft(file.absolutePath, parsed, readOk = text.isNotBlank())
            scanning = false
        }
    }

    fun scanFromGallery(uri: android.net.Uri) {
        scanning = true
        viewModelScope.launch {
            val f = ReceiptFiles.newFile(ctx)
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ReceiptFiles.copyFrom(ctx, uri, f) }
            if (ok) scanReceipt(f) else { scanning = false; syncMessage = "Couldn't open that photo." }
        }
    }

    fun discardReceipt() { receiptDraft?.let { ReceiptFiles.delete(it.path) }; receiptDraft = null }

    fun saveReceipt(category: String, usd: Double, note: String, date: LocalDate, currency: String, original: Double, paidBy: String = "") {
        val d = receiptDraft ?: return
        addExpense(category, usd, note, date, receiptPath = d.path, currency = currency, originalAmount = original, paidBy = paidBy)
        receiptDraft = null
    }

    /** Receipt amount converted to USD (rate cached for offline use). */
    suspend fun toUsd(amount: Double, currency: String): Result<Double> =
        CurrencyClient.rate(prefs, currency, "USD").map { amount * it.rate }


    // ---- weather (Open-Meteo) ----
    var weather by mutableStateOf<Map<LocalDate, DayWeather>>(loadCachedWeather()); private set
    var weatherLoading by mutableStateOf(false); private set
    var weatherError by mutableStateOf<String?>(null); private set

    private fun loadCachedWeather(): Map<LocalDate, DayWeather> = runCatching {
        val a = JSONArray(prefs.getStr(prefs.tripKey("weather_json")) ?: return emptyMap())
        (0 until a.length()).map { DayWeather.fromJson(a.getJSONObject(it)) }.associateBy { it.date }
    }.getOrDefault(emptyMap())

    /** Refreshes at most every 3 hours, or when the trip's days/places change. */
    fun refreshWeather(force: Boolean = false) {
        val days = WeatherClient.planDays(items.value)
        if (days.isEmpty() || weatherLoading) return
        val key = days.joinToString("|") { "${it.first}@${it.second}" }
        val fresh = System.currentTimeMillis() - prefs.getLong(prefs.tripKey("weather_at")) < 3 * 60 * 60 * 1000L
        if (!force && fresh && key == prefs.getStr(prefs.tripKey("weather_key"))) return
        viewModelScope.launch {
            weatherLoading = true; weatherError = null
            runCatching { WeatherClient.load(prefs, days, null) }.fold(
                { list ->
                    if (list.isNotEmpty()) {
                        weather = list.associateBy { it.date }
                        prefs.putStr(prefs.tripKey("weather_json"), JSONArray(list.map { it.toJson() }).toString())
                        prefs.putStr(prefs.tripKey("weather_key"), key); prefs.putLong(prefs.tripKey("weather_at"), System.currentTimeMillis())
                    }
                },
                { weatherError = if (weather.isEmpty()) "Weather unavailable offline" else null },
            )
            weatherLoading = false
        }
    }

    // ---- currency ----
    var fxFrom by mutableStateOf(prefs.getStr("fx_pair_from") ?: "USD"); private set
    var fxTo by mutableStateOf(prefs.getStr("fx_pair_to") ?: prefs.fxDefaultTo); private set
    var fxRate by mutableStateOf<FxRate?>(null); private set
    var fxError by mutableStateOf<String?>(null); private set
    var fxLoading by mutableStateOf(false); private set
    var fxDefaultTo by mutableStateOf(prefs.fxDefaultTo); private set

    fun setFxPair(from: String, to: String) {
        fxFrom = from.uppercase().take(3); fxTo = to.uppercase().take(3)
        prefs.putStr("fx_pair_from", fxFrom); prefs.putStr("fx_pair_to", fxTo)
        loadRate()
    }
    fun swapFx() = setFxPair(fxTo, fxFrom)

    /** Settings > Currency converter: changing the default takes effect right away, same as the other Settings fields. */
    fun setFxDefault(code: String) {
        val c = code.uppercase().take(3)
        fxDefaultTo = c; prefs.fxDefaultTo = c
        setFxPair(fxFrom, c)
    }

    fun loadRate() {
        if (!CurrencyClient.valid(fxFrom) || !CurrencyClient.valid(fxTo)) {
            fxRate = null; fxError = "Use 3-letter currency codes like USD or PHP."; return
        }
        viewModelScope.launch {
            fxLoading = true
            CurrencyClient.rate(prefs, fxFrom, fxTo).fold({ fxRate = it; fxError = null }, { fxRate = null; fxError = it.message })
            fxLoading = false
        }
    }

    // ---- document vault ----
    val vault = DocStore(ctx)
    var vaultUnlocked by mutableStateOf(false); private set
    var vaultDocs by mutableStateOf(vault.list()); private set
    fun unlockVault() { vaultUnlocked = true; vaultDocs = vault.list() }
    fun lockVault() { vaultUnlocked = false }
    fun importDoc(uri: android.net.Uri, label: String) {
        viewModelScope.launch { vault.import(uri, label).onFailure { syncMessage = it.message ?: "Couldn't add that file" }; vaultDocs = vault.list() }
    }
    fun deleteDoc(id: String) { vault.delete(id); vaultDocs = vault.list() }
    fun setDocExpiry(id: String, isoDate: String) { vault.setExpiry(id, isoDate); vaultDocs = vault.list(); expiryTick++ }
    /** Bumped when an expiry date changes, so the Timeline's expiry banner recomputes. */
    var expiryTick by mutableIntStateOf(0); private set
    /** Expiry warnings for the Timeline banner. Reads only dates and labels, so it works while the vault is locked. */
    fun expiryWarnings(items: List<com.kl.travel.data.TripItem>): List<com.kl.travel.data.Expiry.Warning> {
        val today = java.time.LocalDate.now()
        val end = items.maxOfOrNull { it.date }?.takeIf { !it.isBefore(today) }
        return com.kl.travel.data.Expiry.check(vault.list(), today, end)
    }

    fun checkAlertsNow() = AlertScheduler.runNow(ctx)

    init {
        viewModelScope.launch { items.first { it.isNotEmpty() }; refreshWeather(); loadRate() }
        refreshShotKeys()
    }
}
