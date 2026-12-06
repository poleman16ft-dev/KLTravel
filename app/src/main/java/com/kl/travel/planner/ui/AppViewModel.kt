package com.kl.travel.planner.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.Hotels
import com.kl.travel.planner.core.Links
import com.kl.travel.planner.core.LodgingRow
import com.kl.travel.planner.core.Schema
import com.kl.travel.planner.data.Store
import com.kl.travel.planner.data.Trip
import com.kl.travel.planner.net.AppIdentity
import com.kl.travel.planner.net.ClaudeClient
import com.kl.travel.planner.net.DebugLog
import com.kl.travel.planner.net.SearchDepth
import com.kl.travel.planner.net.MailFolder
import com.kl.travel.planner.net.TripMailSearch
import com.kl.travel.planner.net.EmailAccount
import com.kl.travel.planner.net.FlightClient
import com.kl.travel.planner.net.FlightInfo
import com.kl.travel.planner.net.GoogleAuth
import com.kl.travel.planner.net.GoogleCloudClient
import com.kl.travel.planner.net.GoogleSignInFailedException
import com.kl.travel.planner.net.ImapClient
import com.kl.travel.planner.net.MailException
import com.kl.travel.planner.net.MasterConfigClient
import com.kl.travel.planner.net.MasterConfigException
import com.kl.travel.planner.net.MicrosoftAuth
import com.kl.travel.planner.net.MicrosoftAuthException
import com.kl.travel.planner.net.OutlookApiClient
import com.kl.travel.planner.net.Place
import com.kl.travel.planner.net.PlacesClient
import com.kl.travel.planner.net.SheetClient
import com.kl.travel.planner.net.Transport
import com.kl.travel.planner.net.UrlTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** What the Planner screens need from KL Travel to keep one shared trip list. Implemented where the app's
 *  Travel view model is available (see PlannerHost). Ids are Google Sheets ids. */
interface TripHost {
    fun addTrip(name: String, sheetUrl: String)
    fun deleteTrip(sheetId: String)
    fun selectTrip(sheetId: String)
    /** Re-read the trip into Travel after the Planner changed a row in place (Edit). */
    fun syncTravel() {}
}

data class PickOption(val label: String, val detail: String, val apply: () -> Unit)
data class PickList(val title: String, val options: List<PickOption>)

/** What "Fix sheet" (v1.7.62) did to the active trip's sheet, for the report King Louie asked for: "let me
 *  know what was not fixed in a report." [structural] is the header/column repair (SheetClient.fixStructure,
 *  one line per tab that needed it); [filled] is every blank field it found a value for and wrote in;
 *  [unresolved] is everything it could NOT fix, with why -- the part King Louie actually asked to see. */
data class SheetFixReport(val structural: List<String>, val filled: List<String>, val unresolved: List<String>)

data class InboxItem(
    val id: Int,
    val draft: Draft,
    val selected: Boolean,
    val already: Boolean,
    val problems: List<String>,
    /** Set by "Search for one trip": the trip these rows go to, whatever their dates. Null = pick by date as usual. */
    val trip: Trip? = null
)

enum class FormKind { ACTIVITY, TRAVEL, LODGING }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app).also { AppIdentity.init(app) }
    var transport: Transport = UrlTransport
    private val imap = ImapClient()

    // ---- settings state
    var placesKey by mutableStateOf(store.placesKey)
    /** True after "Auto-create Places key" found no usable Google Cloud billing account -- the one step
     *  in that flow that can never be automated (Google blocks adding a payment method through any API).
     *  Settings shows a guided card with a link to Google's billing console and a retry button while
     *  this is true; see autoCreatePlacesKey(). */
    var placesNeedsBilling by mutableStateOf(false)
        private set
    /** Set when a Places-automation step fails because some *other* Google Cloud API it depends on
     *  (Cloud Resource Manager, Service Usage, API Keys -- not Places itself) hasn't been individually
     *  turned on for this app's own Cloud project yet. Google's own error message always includes the
     *  exact "enable this" URL for the specific API that's missing, so rather than making King Louie
     *  click through a guessed-upfront checklist of every API this flow might ever need, this surfaces
     *  the ONE real link only if and when it's actually needed -- see runPlacesAutomation(). */
    var googleCloudApiEnableUrl by mutableStateOf<String?>(null)
        private set
    var flightKey by mutableStateOf(store.flightKey)
    var claudeKey by mutableStateOf(store.claudeKey)
    /** After a backup restore wrote new values into Store: re-read the cached ones. */
    fun reloadFromStore() { placesKey = store.placesKey; claudeKey = store.claudeKey; claudeModel = store.claudeModel; searchDays = store.searchDays; searchMax = store.searchMax; refreshTripsFromTravel() }
    var claudeModel by mutableStateOf(store.claudeModel)
    var searchDays by mutableStateOf(store.searchDays)
    var searchMax by mutableStateOf(store.searchMax)
    fun saveSearchDays(v: Int) { searchDays = v; store.searchDays = v }
    fun saveSearchMax(v: Int) { searchMax = v; store.searchMax = v }
    /** The depth a normal "Scan email" uses; "Search entire account" uses [SearchDepth.ENTIRE] instead. */
    private fun depth(entire: Boolean) = if (entire) SearchDepth.ENTIRE else SearchDepth.of(searchDays, searchMax)
    var accounts by mutableStateOf(store.accounts())

    /** True once this key has actually been used successfully -- a real flight lookup, place search, or
     *  Claude email parse that went through and got a real answer back, not just a key that was typed and
     *  saved. Settings collapses that key's (long, instruction-heavy) setup block down to a compact "key
     *  set" row once this is true, per King Louie's "after keys are inputted and verified to work... just
     *  have something like change keys displayed" (2026-09-24). Persisted, and reset back to false the
     *  moment the key text itself changes (see the save*Key() functions below), since a freshly pasted key
     *  hasn't been proven to work yet even if the old one had been. */
    var placesKeyVerified by mutableStateOf(store.placesKeyVerified)
        private set
    var flightKeyVerified by mutableStateOf(store.flightKeyVerified)
        private set
    var claudeKeyVerified by mutableStateOf(store.claudeKeyVerified)
        private set

    // ---- Google account connect (v1.7.37: reads/writes trip sheets directly via the Sheets/Drive APIs --
    // see net/SheetClient.kt's class doc for why this replaced the old Apps Script bridge and its whole
    // "deploy a script, wait for it to propagate, token mismatch / still finishing" saga)
    var googleAccountEmail by mutableStateOf(store.googleAccountEmail)

    /** Wall-clock time of the last successful connection, persisted so it survives closing the app --
     *  King Louie asked for something that "says it passed and stays so you can see it whenever". */
    var googleLastConnectedAt by mutableStateOf(store.googleLastConnectedAt.takeIf { it > 0 })
        private set

    /** Called whenever a ping to Google actually succeeds (a manual "Test connection" tap, or right after
     *  connecting the account) so "last connected" behaves the same no matter which path found the
     *  success, instead of each call site repeating this bookkeeping. */
    private fun recordConnected(user: String) {
        val now = System.currentTimeMillis()
        store.googleLastConnectedAt = now
        googleLastConnectedAt = now
        snack = "Connected as ${user.ifBlank { googleAccountEmail.ifBlank { "your Google account" } }}"
    }

    private var pendingAccount: GoogleSignInAccount? = null
    /** Test-only seam: SheetClient needs a real OAuth access token, which Robolectric can't mint (no real
     *  Google sign-in in tests) -- setting this makes sheetClient() build a client around this fake token
     *  function instead of a real account, so tests can exercise the Sheets/Drive-calling code paths
     *  against a FakeTransport exactly like every other network client in this app. Real app code never
     *  touches this. */
    var accessTokenForTest: (() -> String)? = null
    /** Wired by MainActivity to an ActivityResultLauncher, since only an Activity can launch the sign-in intent. */
    var googleSignInLauncher: ((Intent) -> Unit)? = null
    /** Set right before launching placesSignInIntent(), so onGoogleSignInResult() knows the result that
     *  comes back belongs to the Places-key automation (GoogleScopes.CLOUD_PLATFORM), not the regular
     *  sheet-bridge connect flow -- both paths return a plain GoogleSignInAccount the same way, so this
     *  flag is the only thing telling them apart. Cleared as soon as it's consumed. */
    private var pendingPlacesSetup = false
    /** Wired by MainActivity to open a URL in the system browser for "Connect Outlook" -- Microsoft has no
     *  Google-Play-Services-style in-app sign-in helper, so this is a plain ACTION_VIEW instead of an
     *  ActivityResultLauncher; the redirect comes back through MainActivity's own intent-filter and
     *  onOutlookAuthRedirect() below, not this launcher. */
    var outlookAuthLauncher: ((String) -> Unit)? = null
    /** The PKCE verifier and state value for the "Connect Outlook" sign-in currently in flight, if any --
     *  needed to complete the token exchange once the browser redirects back, and to make sure that
     *  redirect actually belongs to a sign-in this app started. Cleared as soon as it's consumed. */
    private var pendingOutlookPkce: MicrosoftAuth.PkceChallenge? = null
    private var pendingOutlookState: String? = null

    // ---- trips
    var trips by mutableStateOf(store.trips())
    var activeTripId by mutableStateOf(store.activeTripId.ifEmpty { store.trips().firstOrNull()?.sheetId ?: "" })
    val activeTrip: Trip? get() = trips.firstOrNull { it.sheetId == activeTripId }
    var recentEvents by mutableStateOf<List<List<String>>>(emptyList())
    var recentLodging by mutableStateOf<List<List<String>>>(emptyList())

    // ---- entry form
    var formKind by mutableStateOf(FormKind.ACTIVITY)
    val isLodging: Boolean get() = formKind == FormKind.LODGING
    var event by mutableStateOf(newEvent())
    var lodging by mutableStateOf(LodgingRow())
    var formProblems by mutableStateOf<List<String>>(emptyList())
    private var editingDraftKey: String? = null

    /** Set while the form is editing a row that is already in the sheet ("Edit" on an event in KL Travel).
     *  [rowNum] is the 1-based sheet row; [original] is that row as it was read, so a save can check the row
     *  is still the same entry before overwriting it (rows can move if the sheet was sorted meanwhile). */
    data class EditTarget(val tab: String, val rowNum: Int, val original: List<String>)
    var editing by mutableStateOf<EditTarget?>(null)
        private set

    // ---- inbox
    var inbox by mutableStateOf<List<InboxItem>>(emptyList())
    var scanLog by mutableStateOf<List<String>>(emptyList())

    // ---- ui plumbing
    var busy by mutableStateOf<String?>(null)
    var snack by mutableStateOf<String?>(null)
    var pick by mutableStateOf<PickList?>(null)
    var goToTab by mutableStateOf<Int?>(null)
    var fixReport by mutableStateOf<SheetFixReport?>(null)

    private fun newEvent() = EventRow(date = LocalDate.now().toString(), type = "Activity")
    private fun stamp(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))

    // ------------------------------------------------------------------ helpers
    private fun sheetClient(): SheetClient? {
        accessTokenForTest?.let { return SheetClient(transport, it) }
        val account = pendingAccount ?: GoogleAuth(getApplication()).lastAccount()
        if (account == null) {
            DebugLog.log("sheetClient: no Google account connected yet, refusing")
            snack = "Connect your Google account first (Planner settings, step 1)"
            return null
        }
        pendingAccount = account
        val ctx = getApplication<Application>()
        return SheetClient(transport) { GoogleAuth(ctx).accessToken(account) }
    }

    /** Trips whose date range (inclusive) covers this yyyy-MM-dd date. Only trips with BOTH dates set can match,
     *  so trips without dates never steal an entry from the trip you're actively working on. */
    private fun tripsMatchingDate(date: String): List<Trip> {
        if (date.isBlank()) return emptyList()
        return trips.filter { it.startDate.isNotBlank() && it.endDate.isNotBlank() && date >= it.startDate && date <= it.endDate }
    }

    /** Which trip an entry with this date belongs to: the one trip whose range covers it, if exactly one does;
     *  otherwise the currently active trip (so nothing changes for trips with no dates set, or overlapping ones). */
    private fun tripForDate(date: String): Trip? {
        val matches = tripsMatchingDate(date)
        return if (matches.size == 1) matches[0] else activeTrip
    }

    private fun <T> task(label: String, work: () -> T, onOk: (T) -> Unit, onFail: (String) -> Unit = { snack = it }) {
        busy = label
        // v1.7.31: King Louie asked for "everything in the app" to be on the debug log, not just network
        // calls -- every async action in the app goes through this one function, so logging its start/end
        // here (on top of whatever the underlying work() already logs, e.g. SheetClient's own line) means no
        // future action can be added to the app without automatically getting this same trace for free.
        DebugLog.log("action started: $label")
        viewModelScope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { work() } }
            busy = null
            r.onSuccess {
                DebugLog.log("action finished: $label -> ok")
                onOk(it)
            }.onFailure {
                val err = it.message ?: it.javaClass.simpleName
                DebugLog.log("action finished: $label -> failed: $err")
                onFail(err)
            }
        }
    }

    // ------------------------------------------------------------------ settings
    // A changed key hasn't been proven to work yet, even if the previous one had been -- so editing the
    // text clears that key's "verified" flag (and the compact Settings row it controls) right away, not
    // just whenever the next lookup happens to run. Compares against what's actually stored (not just "did
    // a keystroke happen") so retyping the same value back, or the field's initial load, doesn't spuriously
    // un-verify a key that never really changed.
    /** 5.5.1: KL Travel's own Google Maps key, used for place lookups when no Planner key was typed. */
    fun travelMapsKey(): String = store.travelMapsKey
    fun savePlacesKey(v: String) {
        if (placesKeyVerified && v.trim() != store.placesKey) { placesKeyVerified = false; store.placesKeyVerified = false }
        placesKey = v; store.placesKey = v
    }
    fun saveFlightKey(v: String) {
        if (flightKeyVerified && v.trim() != store.flightKey) { flightKeyVerified = false; store.flightKeyVerified = false }
        flightKey = v; store.flightKey = v
    }
    fun saveClaudeKey(v: String) {
        if (claudeKeyVerified && v.trim() != store.claudeKey) { claudeKeyVerified = false; store.claudeKeyVerified = false }
        claudeKey = v; store.claudeKey = v
    }
    fun saveClaudeModel(v: String) { claudeModel = v; store.claudeModel = v }
    // Called the first time each key actually does its job -- see the placesKeyVerified doc comment above.
    // Idempotent past the first call (the `if` avoids re-logging/re-writing on every single lookup).
    private fun markPlacesKeyVerified() {
        if (!placesKeyVerified) { placesKeyVerified = true; store.placesKeyVerified = true; DebugLog.log("placesKeyVerified: first successful place search") }
    }
    private fun markFlightKeyVerified() {
        if (!flightKeyVerified) { flightKeyVerified = true; store.flightKeyVerified = true; DebugLog.log("flightKeyVerified: first successful flight lookup") }
    }
    private fun markClaudeKeyVerified() {
        if (!claudeKeyVerified) { claudeKeyVerified = true; store.claudeKeyVerified = true; DebugLog.log("claudeKeyVerified: first successful AI email parse") }
    }

    fun testScript() {
        val c = sheetClient() ?: return
        DebugLog.log("testScript: manual test tapped")
        task("Testing…", { c.pingWithRetry() }, { recordConnected(it.user) }, { err -> snack = err })
    }

    // ---- 5.6.0: KL Master Config (the person's own private setup sheet in their Google Drive)
    /** Plain-language result of the last sync, shown in setup and Travel settings. Null = nothing to say yet. */
    var masterConfigStatus by mutableStateOf<String?>(null)
        private set
    /** True while the sign-in that's in flight should be followed by a master-config check. */
    private var pendingMasterConfig = false
    /** Bumped after a sync changed app settings, so open screens (the setup wizard) re-read them. */
    var masterConfigTick by mutableIntStateOf(0)
        private set
    var masterConfigBusy by mutableStateOf(false)
        private set

    private val travelPrefs get() = com.kl.travel.data.Prefs(getApplication())
    /** 5.11.0: KL Travel's "Show costs in" currency (what a blank Currency means). */
    val showCurrency: String get() = travelPrefs.showCurrency

    private fun masterKnown(email: String): Map<String, String> {
        val p = travelPrefs
        return com.kl.travel.data.MasterConfig.known(
            email = email, packageName = AppIdentity.packageName, sha1 = AppIdentity.sha1Colons, mapsKey = p.mapsKey,
            flightProvider = p.flightProvider, flightKey = p.flightKey, version = com.kl.travel.BuildConfig.VERSION_NAME,
            projectId = store.googlePlacesProjectId,
        )
    }

    private fun fingerprint(m: Map<String, String>) = m.entries.joinToString("|") { "${it.key}=${it.value}" }.hashCode().toString(16)

    private fun signedInEmail(): String? = when {
        accessTokenForTest != null -> googleAccountEmail.ifBlank { null }
        else -> (pendingAccount ?: GoogleAuth(getApplication()).lastAccount())?.email
    }

    /** On start: only when already signed in, and only if the sheet hasn't seen what the app knows now. Quiet. */
    fun masterConfigOnStart() {
        val email = signedInEmail() ?: return
        val p = travelPrefs
        if (p.masterConfigSyncedAt > 0 && p.masterConfigFingerprint == fingerprint(masterKnown(email))) return
        syncMasterConfig(overwrite = false)
    }

    /** "Sign in with Google" in setup: signs in (if needed), then reads the sheet before asking for anything. */
    fun signInForMasterConfig() {
        if (signedInEmail() != null) { syncMasterConfig(overwrite = false); return }
        pendingMasterConfig = true
        connectGoogleAccount()
    }

    /** [overwrite] = "Check my setup sheet": the sheet's values replace the app's. Otherwise only blanks are filled. */
    fun syncMasterConfig(overwrite: Boolean) {
        val email = signedInEmail()
        if (email == null) {
            if (overwrite) { pendingMasterConfig = true; connectGoogleAccount() }
            return
        }
        val token: () -> String = accessTokenForTest ?: run {
            val account = pendingAccount ?: GoogleAuth(getApplication()).lastAccount() ?: return
            val ctx = getApplication<Application>(); { GoogleAuth(ctx).accessToken(account) }
        }
        val p = travelPrefs
        val known = masterKnown(email)
        val client = MasterConfigClient(transport, token, email)
        masterConfigBusy = true
        DebugLog.log("masterConfig: sync (overwrite=$overwrite)")
        viewModelScope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    client.sync(p.masterConfigId, known, AppIdentity.packageName, com.kl.travel.BuildConfig.VERSION_NAME, AppIdentity.sha1Colons, store.googlePlacesProjectId)
                }
            }
            masterConfigBusy = false
            r.onSuccess { read ->
                p.masterConfigId = read.sheetId
                val fields = com.kl.travel.data.MasterConfig.fields(p) { com.kl.travel.net.MapsKey.isWellFormed(it) }
                val changed = com.kl.travel.data.MasterConfig.applyToApp(read.values, fields, overwrite)
                if (changed.isNotEmpty()) { com.kl.travel.net.MapsKey.keyChanged(); masterConfigTick++ }
                p.masterConfigSyncedAt = System.currentTimeMillis()
                p.masterConfigFingerprint = fingerprint(masterKnown(email))
                val owner = read.values[com.kl.travel.data.MasterConfig.GOOGLE_ACCOUNT].orEmpty()
                masterConfigStatus = buildString {
                    append(if (read.created) "Made your KL Master Config in your Google Drive (private) and saved this app's setup in it."
                        else "Checked your KL Master Config.")
                    append(if (changed.isEmpty()) " Nothing new for the app." else " Filled in: ${changed.joinToString()}.")
                    if (owner.isNotBlank() && !owner.equals(email, true)) append(" Note: its KL Travel tab is for $owner, but you're signed in as $email.")
                }
                DebugLog.log("masterConfig: ok created=${read.created} tab=${read.tab} filled=$changed")
            }.onFailure { e ->
                masterConfigStatus = (e as? MasterConfigException)?.message
                    ?: "Couldn't check your KL Master Config right now. KL Travel keeps working as it is."
                DebugLog.log("masterConfig: failed: ${e.message}")
            }
        }
    }

    /** "Connect Google Account": one tap instead of copy script / paste into script.google.com / deploy /
     *  paste the URL back. Kicks off Google Sign-In requesting the scopes the automatic setup needs. */
    fun connectGoogleAccount() {
        DebugLog.log("connectGoogleAccount: Connect/Reconnect tapped")
        val ctx = getApplication<Application>()
        val intent = try { GoogleAuth(ctx).signInIntent() } catch (e: Exception) {
            DebugLog.log("connectGoogleAccount: couldn't build sign-in intent: ${e.message}")
            snack = "Couldn't start Google sign-in: ${e.message}"; return
        }
        val launcher = googleSignInLauncher
        if (launcher == null) {
            DebugLog.log("connectGoogleAccount: no sign-in launcher wired up yet")
            snack = "Couldn't start Google sign-in right now"; return
        }
        launcher(intent)
    }

    /** Called from MainActivity's ActivityResultLauncher callback with the sign-in result. */
    fun onGoogleSignInResult(data: Intent?) {
        val auth = GoogleAuth(getApplication())
        val account = try { auth.handleSignInResult(data) } catch (e: Exception) {
            DebugLog.log("onGoogleSignInResult: sign-in failed: ${e.message}")
            snack = e.message ?: "Google sign-in failed"; return
        }
        if (account == null) { DebugLog.log("onGoogleSignInResult: user cancelled sign-in"); return }
        val purpose = when { pendingPlacesSetup -> "Places setup"; else -> "sheet bridge" }
        DebugLog.log("onGoogleSignInResult: signed in as ${account.email} ($purpose)")
        when {
            pendingPlacesSetup -> {
                pendingPlacesSetup = false
                runPlacesAutomation(account)
            }
            else -> {
                pendingAccount = account
                store.googleAccountEmail = account.email ?: ""
                googleAccountEmail = account.email ?: ""
                testScript()
                // 5.6.0: every Google sign-in also finds (or makes) this person's KL Master Config.
                pendingMasterConfig = false
                syncMasterConfig(overwrite = false)
            }
        }
    }

    /** "Connect Outlook": opens Microsoft's sign-in page in the system browser (Microsoft has no Google-
     *  Play-Services-style in-app helper for this) against the one shared app registration baked into
     *  MicrosoftAuth.CLIENT_ID -- no per-user setup, same one tap as "Connect Gmail". */
    fun connectOutlookAccount() {
        DebugLog.log("connectOutlookAccount: Connect Outlook tapped")
        val launcher = outlookAuthLauncher
        if (launcher == null) {
            DebugLog.log("connectOutlookAccount: no auth launcher wired up yet")
            snack = "Couldn't start Outlook sign-in right now"; return
        }
        val pkce = MicrosoftAuth.newPkce()
        val state = MicrosoftAuth.newState()
        pendingOutlookPkce = pkce
        pendingOutlookState = state
        launcher(MicrosoftAuth.authorizeUrl(MicrosoftAuth.CLIENT_ID, pkce, state))
    }

    /** Called by MainActivity when the "com.kl.travel://oauth" redirect comes back from the system
     *  browser after "Connect Outlook". [errorDescription] is Microsoft's own error text when the user
     *  denies consent or something else goes wrong on their side; a null/blank [code] with no error just
     *  means the user backed out of the browser without either. */
    fun onOutlookAuthRedirect(code: String?, state: String?, errorDescription: String?) {
        val pkce = pendingOutlookPkce
        val expectedState = pendingOutlookState
        pendingOutlookPkce = null
        pendingOutlookState = null
        if (pkce == null || expectedState == null) {
            DebugLog.log("onOutlookAuthRedirect: no Outlook sign-in was in progress, ignoring"); return
        }
        if (!errorDescription.isNullOrBlank()) {
            DebugLog.log("onOutlookAuthRedirect: Microsoft returned an error: $errorDescription")
            if (!errorDescription.contains("cancel", ignoreCase = true)) snack = "Outlook sign-in failed: ${errorDescription.take(160)}"
            return
        }
        if (state != expectedState) {
            DebugLog.log("onOutlookAuthRedirect: state didn't match, ignoring")
            snack = "Outlook sign-in didn't complete, please try again"; return
        }
        if (code.isNullOrBlank()) { DebugLog.log("onOutlookAuthRedirect: no code in the redirect, user likely cancelled"); return }
        task("Testing Outlook sign-in…", {
            val result = MicrosoftAuth.exchangeCode(transport, MicrosoftAuth.CLIENT_ID, code, pkce.verifier)
            OutlookApiClient(transport) { result.accessToken }.testConnection(result.email)
            result
        }, { result ->
            val acc = EmailAccount(
                id = "outlook-oauth", label = "Outlook", provider = "outlook", host = "graph.microsoft.com",
                port = 0, user = result.email, password = "", oauth = true, folder = "INBOX", refreshToken = result.refreshToken
            )
            accounts = accounts.filterNot { it.id == acc.id } + acc
            store.saveAccounts(accounts)
            snack = "Connected Outlook as ${result.email.ifBlank { "your Microsoft account" }}"
        }, { err -> snack = "Couldn't connect Outlook: $err" })
    }

    /** Mints a fresh Outlook access token from the account's stored refresh token, and -- since Microsoft
     *  can rotate the refresh token on any call -- saves back whichever one comes out so the next call
     *  keeps working instead of quietly relying on a token Microsoft may have already retired. */
    private fun outlookAccessToken(acc: EmailAccount): String {
        val result = MicrosoftAuth.refreshAccessToken(transport, MicrosoftAuth.CLIENT_ID, acc.refreshToken)
        if (result.refreshToken != acc.refreshToken) {
            accounts = accounts.map { if (it.id == acc.id) it.copy(refreshToken = result.refreshToken) else it }
            store.saveAccounts(accounts)
        }
        return result.accessToken
    }

    /** testAccount()/scanInbox() both need "however this account reads mail" without caring which of the
     *  three providers it is -- this is the one place that decides. Gmail/Outlook accounts mint their own
     *  OAuth token per call (same lambda-per-request pattern SheetClient uses for Google); everything else
     *  is plain IMAP with the stored app password. */
    private fun mailSource(acc: EmailAccount, depth: SearchDepth = SearchDepth.DEFAULT): Pair<() -> String, () -> List<EmailMessage>> {
        if (!acc.oauth) return Pair({ imap.testConnection(acc) }, { imap.fetchCandidates(acc, depth) })
        return when (acc.provider) {
            // One-tap Gmail was removed in 3.3.0 (it only ever worked for Google Cloud test users).
            "gmail" -> throw MailException("One-tap Gmail was removed. Delete this account and add it again as \"Gmail (app password)\".")
            "outlook" -> {
                if (acc.refreshToken.isBlank()) throw MicrosoftAuthException("Reconnect Outlook (Planner settings)")
                val client = OutlookApiClient(transport) { outlookAccessToken(acc) }
                Pair({ client.testConnection(acc.user) }, { client.fetchCandidates(depth) })
            }
            else -> throw MailException("Unknown account type \"${acc.provider}\"")
        }
    }

    /** Test-only seam: forces the three key-verified flags back to false, in memory and in Store. Under
     *  Robolectric, SharedPreferences for a given file name can outlive a "fresh" Application/Store instance
     *  within the same test JVM (a test earlier in the same class run can leave placesKeyVerified/etc.
     *  reading true for every test that follows, even after the usual per-test SharedPreferences.clear()) --
     *  real devices don't have this problem (a fresh install has empty prefs), so this exists purely so tests
     *  that check these flags don't depend on which other tests happened to run first. */
    fun resetKeyVerificationForTest() {
        placesKeyVerified = false; store.placesKeyVerified = false
        flightKeyVerified = false; store.flightKeyVerified = false
        claudeKeyVerified = false; store.claudeKeyVerified = false
    }

    /** Backing text for the "Copy debug log" button in Settings -- see DebugLog for what's captured and why.
     *  Reads DebugLog.revision first so any composable calling this (the Diagnostics preview) recomposes
     *  live as new lines come in, instead of only showing whatever was logged as of the screen's last
     *  unrelated recomposition -- see the comment on DebugLog.revision for the full story. */
    fun debugLogText(): String { DebugLog.revision; return DebugLog.text() }

    fun clearDebugLog() {
        DebugLog.clear()
        snack = "Debug log cleared"
    }

    fun disconnectGoogleAccount() {
        DebugLog.log("disconnectGoogleAccount: was ${googleAccountEmail.ifBlank { "(nothing connected)" }}")
        try { GoogleAuth(getApplication()).disconnect() } catch (e: Exception) { /* best effort */ }
        googleAccountEmail = ""
        store.googleAccountEmail = ""
        store.googleLastConnectedAt = 0L
        googleLastConnectedAt = null
        pendingAccount = null
    }

    /** "Auto-create Places key": the Places-key equivalent of "Connect Google Account" above, minus the
     *  one part Google flatly refuses to let any app automate for anyone -- see GoogleCloudClient's class
     *  doc. Reuses whatever Google account is already connected when it can (most people tapping this
     *  will already have connected one for the sheet bridge); only asks Google to sign in again when that
     *  account hasn't granted the extra permission this needs. */
    fun autoCreatePlacesKey() {
        DebugLog.log("autoCreatePlacesKey: Auto-create Places key tapped")
        placesNeedsBilling = false
        googleCloudApiEnableUrl = null
        val ctx = getApplication<Application>()
        val auth = GoogleAuth(ctx)
        val account = pendingAccount ?: auth.lastAccount()
        if (account == null || !auth.hasCloudPlatformScope(account)) {
            DebugLog.log("autoCreatePlacesKey: no account with the cloud-platform scope yet, asking to sign in")
            val intent = try { auth.placesSignInIntent() } catch (e: Exception) {
                DebugLog.log("autoCreatePlacesKey: couldn't build sign-in intent: ${e.message}")
                snack = "Couldn't start Google sign-in: ${e.message}"; return
            }
            val launcher = googleSignInLauncher
            if (launcher == null) {
                DebugLog.log("autoCreatePlacesKey: no sign-in launcher wired up yet")
                snack = "Couldn't start Google sign-in right now"; return
            }
            pendingPlacesSetup = true
            launcher(intent)
            return
        }
        runPlacesAutomation(account)
    }

    /** Creates (or reuses) a dedicated Google Cloud project, links your Google Cloud billing account to
     *  it, turns on the Places API, and creates + restricts a key to this app -- all via Google Cloud's
     *  own APIs, no console visit needed once billing exists. */
    private fun runPlacesAutomation(account: GoogleSignInAccount) {
        pendingAccount = account
        val ctx = getApplication<Application>()
        val projectId = store.ensurePlacesProjectId()
        DebugLog.log("runPlacesAutomation: account=${account.email} projectId=$projectId")
        task("Setting up your Places key…", {
            val token = GoogleAuth(ctx).placesAccessToken(account)
            val gc = GoogleCloudClient(transport, token)
            val billing = gc.requireOpenBillingAccount()
            gc.ensureProject(projectId, "KL Planner Places")
            gc.linkBilling(projectId, billing.name)
            gc.enablePlacesApi(projectId)
            gc.createRestrictedPlacesKey(projectId, AppIdentity.packageName, AppIdentity.sha1Colons)
        }, { key ->
            savePlacesKey(key)
            snack = "Places key created automatically -- ready to use"
        }, { err ->
            // Google's own error text for "a dependency API isn't turned on for this project yet" always
            // includes the exact URL to fix it (e.g. "...or it is disabled. Enable it by visiting
            // https://console.developers.google.com/apis/api/cloudresourcemanager.googleapis.com/overview
            // ?project=... then retry."). Pulling that straight out of the message means this can point at
            // whichever ONE of several Cloud APIs this flow depends on actually turns out to be missing,
            // instead of sending King Louie through a guessed checklist of every API it might ever need.
            val enableUrl = Regex("""https://\S+""").find(err)?.value?.trimEnd('.', ',')
            when {
                err.contains("No Google Cloud billing account found") -> {
                    DebugLog.log("runPlacesAutomation: no open billing account, showing the guided billing step")
                    placesNeedsBilling = true
                }
                enableUrl != null && (err.contains("it is disabled", ignoreCase = true) || err.contains("has not been used in project", ignoreCase = true)) -> {
                    DebugLog.log("runPlacesAutomation: a dependency API needs enabling ($enableUrl)")
                    googleCloudApiEnableUrl = enableUrl
                    snack = "One more Google Cloud setting to turn on, then tap Retry below"
                }
                else -> snack = "Couldn't create the Places key automatically: $err"
            }
        })
    }

    fun addAccount(acc: EmailAccount) {
        task("Testing sign-in…", { imap.testConnection(acc) }, {
            accounts = accounts.filterNot { a -> a.id == acc.id } + acc
            store.saveAccounts(accounts)
            snack = "Saved. $it"
        }, { snack = "Not saved: $it" })
    }

    fun removeAccount(id: String) {
        DebugLog.log("removeAccount: $id")
        accounts = accounts.filterNot { it.id == id }
        store.saveAccounts(accounts)
    }

    fun testAccount(acc: EmailAccount) = task("Testing…", { mailSource(acc).first() }, { snack = it })

    // ------------------------------------------------------------------ trips
    // One list of trips for the whole merged app: KL Travel's. Membership changes (add / remove / switch)
    // go through [tripHost] so Travel's screens, database and widget stay in step; this class then re-reads
    // the shared list. With no host attached (tests, previews) it falls back to Store, which still reads
    // and writes the same Travel prefs.
    var tripHost: TripHost? = null

    /** Re-reads the shared trip list and active trip. Called when the Planner screens come into view, so a
     *  trip added or switched on the Travel side shows up here too. */
    fun refreshTripsFromTravel() {
        trips = store.trips()
        val active = store.activeTripId
        if (active != activeTripId) { activeTripId = active; recentEvents = emptyList(); recentLodging = emptyList() }
    }

    fun selectTrip(id: String) {
        DebugLog.log("selectTrip: $id")
        val host = tripHost
        if (host != null && id.isNotEmpty() && id != store.activeTripId) host.selectTrip(id) else store.activeTripId = id
        activeTripId = id; recentEvents = emptyList(); recentLodging = emptyList()
    }

    private fun addTrip(t: Trip) {
        store.saveTrips(store.trips().filterNot { it.sheetId == t.sheetId } + t)   // remember its dates
        if (store.trips().none { it.sheetId == t.sheetId }) (tripHost?.addTrip(t.name, t.url) ?: store.addTravelTrip(t.name, t.url))
        refreshTripsFromTravel()
        selectTrip(t.sheetId)
    }

    fun removeTrip(id: String) {
        DebugLog.log("removeTrip: $id")
        (tripHost?.deleteTrip(id) ?: store.removeTravelTrip(id))
        refreshTripsFromTravel()
        if (activeTripId == id) selectTrip(trips.firstOrNull()?.sheetId ?: "")
    }

    fun addTripFromLink(name: String, link: String, startDate: String = "", endDate: String = "") {
        val id = Links.sheetId(link)
        if (id == null) {
            DebugLog.log("addTripFromLink: \"$link\" did not look like a Google Sheets link")
            snack = "That does not look like a Google Sheets link"; return
        }
        val c = sheetClient() ?: return
        val (sd, ed) = normalizedRange(startDate, endDate)
        task("Checking the sheet…", { c.validate(id) }, { info ->
            addTrip(Trip(name.trim().ifEmpty { info.title }, id, Links.sheetUrl(id), sd, ed))
            snack = "Added ${info.title} at ${stamp()}"
        })
    }

    fun createTrip(name: String, startDate: String = "", endDate: String = "") {
        if (name.isBlank()) { DebugLog.log("createTrip: refused, no name given"); snack = "Give the trip a name"; return }
        val c = sheetClient() ?: return
        val (sd, ed) = normalizedRange(startDate, endDate)
        task("Copying the template…", { c.createTrip(name.trim()) }, {
            addTrip(Trip(it.name, it.id, it.url, sd, ed))
            snack = "Created \"${it.name}\" from template v${Schema.TEMPLATE_VERSION} at ${stamp()}. Paste its link into KL Travel."
        })
    }

    /** Updates just the date range shown for a trip already in the list; not written to the sheet itself. */
    fun updateTripDates(sheetId: String, startDate: String, endDate: String) {
        val (sd, ed) = normalizedRange(startDate, endDate)
        DebugLog.log("updateTripDates: $sheetId -> $sd..$ed")
        trips = trips.map { if (it.sheetId == sheetId) it.copy(startDate = sd, endDate = ed) else it }
        store.saveTrips(trips)
        snack = "Dates saved"
    }

    private fun normalizedRange(startDate: String, endDate: String): Pair<String, String> =
        (com.kl.travel.planner.core.Normalize.date(startDate) ?: startDate.trim()) to
            (com.kl.travel.planner.core.Normalize.date(endDate) ?: endDate.trim())

    fun refreshRecent() {
        val t = activeTrip ?: return
        val c = sheetClient() ?: return
        task("Loading rows…", {
            c.recent(t.sheetId, Schema.TAB_EVENTS, 12) to c.recent(t.sheetId, Schema.TAB_LODGING, 8)
        }, { recentEvents = it.first; recentLodging = it.second })
    }

    // ------------------------------------------------------------------ Fix sheet (v1.7.62)
    // King Louie: "Let's add a fix sheet button. I want you to take whatever the sheet is and fix it to fit
    // the template. Also if there are blank areas fill in anything you can. Let me know what was not fixed
    // in a report." Two passes over the active trip's sheet: SheetClient.fixStructure() straightens out the
    // header/column shape first (see its doc comment), then this fills in whatever blank fields it can --
    // Lodging address/phone/type via a Places lookup, a recognized chain's booking URL for a blank Website,
    // Events aircraft via a Flight lookup, Type inferred from a Flight # -- and reports everything it
    // couldn't, with why, instead of guessing.
    private fun List<String>.withSet(i: Int, v: String): List<String> =
        toMutableList().also { while (it.size <= i) it.add(""); it[i] = v }

    /** Testing aid (3.6.0): empties the active trip's Events and Lodging rows (headers stay), forgets which
     *  emails were imported so Email import offers everything again, clears the Inbox list and re-syncs Travel. */
    fun clearSheet() {
        if (!com.kl.travel.BuildConfig.DEBUG) return      // 5.2.1: debug builds only
        val trip = activeTrip ?: run { DebugLog.log("clearSheet: refused, no trip selected"); snack = "Pick or add a trip first (Trips tab)"; return }
        val client = sheetClient() ?: return
        task("Clearing ${trip.name}…", {
            client.clearData(trip.sheetId, Schema.TAB_EVENTS) to client.clearData(trip.sheetId, Schema.TAB_LODGING)
        }, { (events, lodging) ->
            store.clearImported()
            inbox = emptyList()
            scanLog = emptyList()
            lastEmails = emptyList()
            DebugLog.log("clearSheet: ${trip.name} -> cleared $events event row(s), $lodging lodging row(s), imported-emails list reset")
            snack = "Cleared $events event${if (events == 1) "" else "s"} and $lodging lodging from ${trip.name} at ${stamp()}"
            tripHost?.syncTravel()
        })
    }

    /** Fix sheet, 3.5.2: dates that show as a bare day number ("46352") instead of a date. */
    private fun fixDates(client: SheetClient, sheetId: String, tabTitle: String, tab: String, rows: List<List<String>>,
                         structural: MutableList<String>, unresolved: MutableList<String>) {
        val n = runCatching { client.fixDateCells(sheetId, tabTitle, tab, rows) }.getOrElse { e ->
            unresolved += "$tab: couldn't set the date format (${e.message})"; 0
        }
        if (n > 0) structural += "$tab: $n date${if (n == 1) "" else "s"} showed as a number (like 46352) -- now shown as dates"
    }

    fun fixSheet() {
        val trip = activeTrip ?: run { DebugLog.log("fixSheet: refused, no trip selected"); snack = "Pick or add a trip first (Trips tab)"; return }
        val client = sheetClient() ?: return
        val placesKeySnapshot = placesKey.ifBlank { store.travelMapsKey }   // 5.5.1: KL Travel's Maps key when no Planner key
        val flightKeySnapshot = flightKey
        task("Fixing ${trip.name}…", {
            val structural = mutableListOf<String>()
            val filled = mutableListOf<String>()
            val unresolved = mutableListOf<String>()
            var placesUsed = false
            var flightUsed = false
            val blockedTabs = mutableSetOf<String>()

            for (tab in listOf(Schema.TAB_EVENTS, Schema.TAB_LODGING)) {
                val fix = client.fixStructure(trip.sheetId, tab)
                if (fix.blockedByColumns.isNotEmpty()) {
                    blockedTabs += tab
                    unresolved += "$tab: couldn't restructure automatically -- column(s) ${fix.blockedByColumns.joinToString(", ") { "\"$it\"" }} aren't part of the template and still have data in them. Move that data by hand first, then try Fix sheet again."
                } else {
                    if (fix.addedColumns.isNotEmpty()) structural += "$tab: added ${fix.addedColumns.joinToString(", ") { "\"$it\"" }}"
                    if (fix.movedColumns.isNotEmpty()) structural += "$tab: repositioned ${fix.movedColumns.joinToString(", ") { "\"$it\"" }} to match the template"
                }
            }

            // ---- Lodging: fill Address/Phone/Type (Places lookup) and Website (recognized chain)
            if (Schema.TAB_LODGING !in blockedTabs) {
                val (lodgingTab, lodgingRows) = client.rawRows(trip.sheetId, Schema.TAB_LODGING, SheetClient.LODGING_HEADERS.size)
                fixDates(client, trip.sheetId, lodgingTab, Schema.TAB_LODGING, lodgingRows, structural, unresolved)
                lodgingRows.drop(1).forEachIndexed { i, r ->
                    val rowNum = i + 2
                    if (r.all { it.isBlank() }) return@forEachIndexed
                    val name = r.getOrElse(0) { "" }.trim()
                    if (name.isBlank()) { unresolved += "Lodging row $rowNum: no name -- can't identify this entry, needs manual entry"; return@forEachIndexed }
                    val address = r.getOrElse(1) { "" }
                    val phone = r.getOrElse(7) { "" }
                    val website = r.getOrElse(10) { "" }
                    val type = r.getOrElse(11) { "" }
                    var row = r
                    var changed = false
                    val filledNow = mutableListOf<String>()

                    if (address.isBlank() || phone.isBlank() || type.isBlank()) {
                        if (placesKeySnapshot.isBlank()) {
                            unresolved += "Lodging row $rowNum ($name): missing ${listOfNotNull(
                                "address".takeIf { address.isBlank() }, "phone".takeIf { phone.isBlank() }, "type".takeIf { type.isBlank() }
                            ).joinToString("/")} -- add your Google Maps key in Travel settings to auto-fill this"
                        } else {
                            val place = runCatching { PlacesClient(transport, placesKeySnapshot).search(name).firstOrNull() }.getOrNull()
                            if (place == null) {
                                unresolved += "Lodging row $rowNum ($name): couldn't find this place to fill in its missing fields"
                            } else {
                                placesUsed = true
                                if (address.isBlank()) {
                                    if (place.address.isNotBlank()) { row = row.withSet(1, place.address); filledNow += "address"; changed = true }
                                    else unresolved += "Lodging row $rowNum ($name): found the place but it has no address on file"
                                }
                                if (phone.isBlank()) {
                                    if (place.phone.isNotBlank()) { row = row.withSet(7, place.phone); filledNow += "phone"; changed = true }
                                    else unresolved += "Lodging row $rowNum ($name): found the place but it has no phone number on file"
                                }
                                if (type.isBlank()) {
                                    val inferred = PlacesClient.lodgingType(place.types)
                                    if (inferred != null) { row = row.withSet(11, inferred); filledNow += "type ($inferred)"; changed = true }
                                    else unresolved += "Lodging row $rowNum ($name): couldn't tell the lodging type from this place -- set it by hand"
                                }
                            }
                        }
                    }
                    if (website.isBlank()) {
                        Hotels.manageBookingUrl(name)?.let { row = row.withSet(10, it); filledNow += "website (recognized chain)"; changed = true }
                        // No match: left blank on purpose, same as any independent property -- not a problem.
                    }
                    if (filledNow.isNotEmpty()) filled += "Lodging row $rowNum ($name): filled ${filledNow.joinToString(", ")}"
                    if (changed) client.writeRow(trip.sheetId, lodgingTab, Schema.TAB_LODGING, rowNum, row)
                }
            }

            // ---- Events: fill Aircraft (Flight lookup) and Type (inferred from a Flight #)
            if (Schema.TAB_EVENTS !in blockedTabs) {
                val (eventsTab, eventRows) = client.rawRows(trip.sheetId, Schema.TAB_EVENTS, SheetClient.EVENT_HEADERS.size)
                fixDates(client, trip.sheetId, eventsTab, Schema.TAB_EVENTS, eventRows, structural, unresolved)
                eventRows.drop(1).forEachIndexed { i, r ->
                    val rowNum = i + 2
                    if (r.all { it.isBlank() }) return@forEachIndexed
                    val date = r.getOrElse(0) { "" }
                    val type = r.getOrElse(3) { "" }
                    val title = r.getOrElse(4) { "" }
                    val flightNo = r.getOrElse(7) { "" }
                    val aircraft = r.getOrElse(13) { "" }
                    if (title.isBlank()) { unresolved += "Events row $rowNum: no title -- can't identify this entry, needs manual entry"; return@forEachIndexed }
                    if (date.isBlank()) unresolved += "Events row $rowNum ($title): date blank -- can't infer, needs manual entry"
                    var row = r
                    var changed = false
                    val filledNow = mutableListOf<String>()

                    if (type.isBlank()) {
                        if (flightNo.isNotBlank()) { row = row.withSet(3, "Flight"); filledNow += "type (Flight, from the flight #)"; changed = true }
                        else unresolved += "Events row $rowNum ($title): type blank -- can't infer without a flight #, needs manual entry"
                    }
                    if (aircraft.isBlank() && flightNo.isNotBlank() && date.isNotBlank()) {
                        if (flightKeySnapshot.isBlank()) {
                            unresolved += "Events row $rowNum ($title): aircraft blank -- add a Flight API key in Planner settings to auto-fill this"
                        } else {
                            val match = runCatching { FlightClient(transport, flightKeySnapshot).lookup(flightNo, date).firstOrNull() }.getOrNull()
                            if (match != null) flightUsed = true
                            if (match?.aircraft?.isNotBlank() == true) { row = row.withSet(13, match.aircraft); filledNow += "aircraft"; changed = true }
                            else unresolved += "Events row $rowNum ($title): couldn't look up aircraft for $flightNo on $date"
                        }
                    }
                    if (filledNow.isNotEmpty()) filled += "Events row $rowNum ($title): filled ${filledNow.joinToString(", ")}"
                    if (changed) client.writeRow(trip.sheetId, eventsTab, Schema.TAB_EVENTS, rowNum, row)
                }
            }

            Triple(SheetFixReport(structural, filled, unresolved), placesUsed, flightUsed)
        }, { (report, placesUsed, flightUsed) ->
            if (placesUsed) markPlacesKeyVerified()
            if (flightUsed) markFlightKeyVerified()
            fixReport = report
            snack = if (report.unresolved.isEmpty()) "Fixed ${trip.name} at ${stamp()} -- everything matched the template"
                else "Fixed ${trip.name} at ${stamp()} -- ${report.unresolved.size} thing${if (report.unresolved.size == 1) "" else "s"} need your attention"
        })
    }

    // ------------------------------------------------------------------ entry form
    fun updateEvent(e: EventRow) { event = e }

    /** Switches between the Activity, Flight / transport and Lodging forms, keeping the date and fixing the type. */
    fun chooseKind(kind: FormKind) {
        formKind = kind
        when (kind) {
            FormKind.ACTIVITY -> if (Schema.isTravelType(event.type) || event.type.isBlank() || event.type.equals("Lodging", true)) {
                event = event.copy(type = "Activity", flightNo = "", seat = "", aircraft = "", cabin = "")
            }
            FormKind.TRAVEL -> if (!Schema.isTravelType(event.type)) event = event.copy(type = "Flight")
            FormKind.LODGING -> {}
        }
        formProblems = emptyList()
    }

    // Maps ideas (Google/Apple) for an activity was removed from KL Planner -- it belongs in KL Travel
    // (King Louie, 2026-09-24: "I made a mistake the Apple maps was for travel app"). See Links.kt.
    fun updateLodging(l: LodgingRow) { lodging = l }

    fun clearForm() {
        event = newEvent().copy(type = if (formKind == FormKind.TRAVEL) "Flight" else "Activity")
        lodging = LodgingRow(); formProblems = emptyList(); editingDraftKey = null; editing = null
    }

    /** "Edit" on an event or stay in KL Travel: finds its row in the active trip's sheet, loads the row exactly
     *  as the sheet has it into the form (so columns Travel doesn't show, like lodging Type, are kept), and
     *  opens Add to trip in edit mode. Save then rewrites that row instead of adding a new one. */
    fun startEdit(key: com.kl.travel.planner.core.EditMatch.Key) {
        refreshTripsFromTravel()   // the entry belongs to the trip open in Travel right now
        val trip = activeTrip ?: run { snack = "Pick a trip first"; return }
        val client = sheetClient() ?: return
        val width = if (key.tab == Schema.TAB_EVENTS) Schema.EVENT_HEADERS.size else Schema.LODGING_HEADERS.size
        task("Finding it in the sheet…", {
            val (_, rows) = client.rawRows(trip.sheetId, key.tab, width)
            val rowNum = com.kl.travel.planner.core.EditMatch.find(rows, key)
                ?: throw IllegalStateException("Couldn't find this entry in ${trip.name}'s sheet. It may have been changed there; sync and try again.")
            rowNum to rows[rowNum - 1]
        }, { (rowNum, cells) ->
            if (key.tab == Schema.TAB_EVENTS) {
                val e = com.kl.travel.planner.core.EditMatch.eventFromCells(cells)
                formKind = if (Schema.isTravelType(e.type) || e.flightNo.isNotBlank()) FormKind.TRAVEL else FormKind.ACTIVITY
                event = e
            } else {
                formKind = FormKind.LODGING
                lodging = com.kl.travel.planner.core.EditMatch.lodgingFromCells(cells)
            }
            editingDraftKey = null; formProblems = emptyList()
            editing = EditTarget(key.tab, rowNum, cells)
            goToTab = 0
        })
    }

    fun cancelEdit() { clearForm() }

    /** 5.12.0: "Didn't do it" / "Undo" on an event in KL Travel -- writes its Status in the trip sheet so the whole
     *  group sees it, then syncs Travel. [status] is "Skipped" or "". */
    fun setEventStatus(key: com.kl.travel.planner.core.EditMatch.Key, status: String) {
        refreshTripsFromTravel()
        val trip = activeTrip ?: run { snack = "Pick a trip first"; return }
        val client = sheetClient() ?: return
        task(if (status.isBlank()) "Undoing…" else "Marking it as not done…", { client.setEventStatus(trip.sheetId, key, status) }, { found ->
            snack = if (!found) "Couldn't find this entry in ${trip.name}'s sheet. Sync and try again."
                else if (status.isBlank()) "Marked as planned again in ${trip.name}" else "Marked \"Didn't do it\" in ${trip.name} -- your group sees it too"
            tripHost?.syncTravel()
        })
    }

    private fun saveEdit(target: EditTarget, cells: List<String>) {
        val trip = activeTrip ?: run { snack = "Pick a trip first"; return }
        val client = sheetClient() ?: return
        task("Updating…", {
            val (tabTitle, rows) = client.rawRows(trip.sheetId, target.tab, cells.size)
            val key = com.kl.travel.planner.core.EditMatch.keyOf(target.tab, target.original)
            val current = rows.getOrNull(target.rowNum - 1)
            val rowNum = if (current != null && com.kl.travel.planner.core.EditMatch.keyOf(target.tab, current) == key) target.rowNum
                else com.kl.travel.planner.core.EditMatch.find(rows, key)
                    ?: throw IllegalStateException("This entry is no longer in the sheet, so nothing was changed.")
            client.writeRow(trip.sheetId, tabTitle, target.tab, rowNum, cells)
            rowNum
        }, { _ ->
            snack = "Updated in ${trip.name} at ${stamp()}"
            clearForm()
            tripHost?.syncTravel()
        })
    }

    /** v1.7.50: King Louie hit a case where saving a Drive entry silently landed in a different trip's
     *  sheet than the one he had open -- the old logic re-routed any manual save to whichever trip's date
     *  range covered the entry's date, even overriding the trip selected on the Trips tab, whenever exactly
     *  one other trip's range happened to match. Confirmed via code review this was working as originally
     *  written, not a bug -- but King Louie asked for it gone: manual saves from this form now ALWAYS go to
     *  the currently selected trip, full stop, regardless of what date is on the entry. (Date-based
     *  auto-routing is untouched for addSelected() / inbox import, which intentionally splits one batch of
     *  scanned emails across several trips at once -- there's no "selected trip" concept in that flow the
     *  way there is here.) */
    fun saveForm() {
        val tab: String
        val cells: List<String>
        if (isLodging) {
            val row = lodging.normalized()
            lodging = row
            formProblems = row.problems()
            tab = Schema.TAB_LODGING; cells = row.toCells()
        } else {
            val row = event.normalized()
            event = row
            formProblems = row.problems()
            tab = Schema.TAB_EVENTS; cells = row.toCells()
        }
        if (formProblems.isNotEmpty()) { DebugLog.log("saveForm: refused, ${formProblems.size} problem(s): ${formProblems.joinToString("; ")}"); return }
        editing?.let { target -> if (target.tab == tab) { saveEdit(target, cells); return } }
        val trip = activeTrip ?: run { DebugLog.log("saveForm: refused, no trip selected"); snack = "Pick or add a trip first (Trips tab)"; return }
        val client = sheetClient() ?: return
        val draftKey = editingDraftKey
        task("Saving…", { client.append(trip.sheetId, tab, listOf(cells)) }, { r ->
            if (draftKey != null) {
                store.markImported(listOf(draftKey))
                inbox = inbox.map { if (it.draft.key() == draftKey) it.copy(already = true, selected = false) else it }
            }
            snack = if (r.appended > 0) "Saved to ${trip.name} at ${stamp()}" else "Already in the sheet, so nothing was added"
            if (r.appended > 0) {
                val keepDate = event.date
                val keepType = event.type
                clearForm()
                if (!isLodging) event = event.copy(date = keepDate, type = keepType.ifBlank { event.type })
            }
        })
    }

    // ------------------------------------------------------------------ lookups
    fun lookupFlight() {
        val e = event.normalized()
        if (e.flightNo.isBlank() || e.date.isBlank()) { DebugLog.log("lookupFlight: refused, missing date and/or flight #"); snack = "Enter the date and flight # first"; return }
        val c = FlightClient(transport, flightKey)
        task("Looking up ${e.flightNo}…", { c.lookup(e.flightNo, e.date) }, { list ->
            markFlightKeyVerified()
            when {
                list.isEmpty() -> snack = "No flight found for ${e.flightNo} on ${e.date}"
                list.size == 1 -> applyFlight(list[0])
                else -> pick = PickList("Which flight?", list.map { f ->
                    PickOption("${f.flightNo} ${f.depCode} > ${f.arrCode}", "${f.depTime} to ${f.arrTime}  ${f.aircraft}") { applyFlight(f) }
                })
            }
        })
    }

    private fun applyFlight(f: FlightInfo) {
        val airline = com.kl.travel.planner.core.Airlines.name(f.flightNo.take(2))
        event = event.copy(
            type = "Flight",
            flightNo = f.flightNo,
            title = "$airline ${f.flightNo} - ${f.depCode} > ${f.arrCode}",
            startTime = f.depTime.ifEmpty { event.startTime },
            endTime = f.arrTime.ifEmpty { event.endTime },
            location = "${f.depAirport} (${f.depCode})".trim(),
            address = f.depAirport.ifEmpty { event.address },
            aircraft = f.aircraft.ifEmpty { event.aircraft }
        )
        pick = null
        snack = "Filled from ${f.flightNo}. Check the times before saving."
    }

    fun findPlaceForEvent() {
        val q = event.location.ifBlank { event.title }
        if (q.isBlank()) { DebugLog.log("findPlaceForEvent: refused, nothing to search for"); snack = "Type a place name in Location or Title first"; return }
        searchPlaces(q, "Which place?") { p -> event = event.copy(location = p.name, address = p.address); pick = null }
    }

    fun findPlaceForLodging() {
        if (lodging.name.isBlank()) { DebugLog.log("findPlaceForLodging: refused, no name typed"); snack = "Type the name first"; return }
        val hint = lodging.type.ifBlank { "hotel" }
        searchPlaces("${lodging.name} $hint", "Which place?") { p ->
            lodging = lodging.copy(name = p.name, address = p.address, phone = p.phone.ifEmpty { lodging.phone })
            pick = null
        }
    }

    private fun searchPlaces(query: String, title: String, apply: (Place) -> Unit) {
        val c = PlacesClient(transport, placesKey.ifBlank { store.travelMapsKey })   // 5.5.1: KL Travel's Maps key when no Planner key
        task("Searching…", { c.search(query) }, { list ->
            markPlacesKeyVerified()
            when {
                list.isEmpty() -> snack = "No places found for \"$query\""
                list.size == 1 -> apply(list[0])
                else -> pick = PickList(title, list.map { p -> PickOption(p.name, p.address) { apply(p) } })
            }
        })
    }

    fun flightsLink(): String = Links.flightsSearch(event.title, com.kl.travel.planner.core.Normalize.date(event.date) ?: event.date)
    fun hotelsLink(): String {
        val ref = LocalDate.now()
        val place = lodging.address.split(",").let { if (it.size >= 2) it[it.size - 2].trim() else lodging.name }
        return Links.hotelsSearch(
            lodging.type,
            place,
            com.kl.travel.planner.core.Normalize.date(lodging.checkInDate, ref) ?: "",
            com.kl.travel.planner.core.Normalize.date(lodging.checkOutDate, ref) ?: ""
        )
    }

    // ------------------------------------------------------------------ inbox
    /** Turns fetched emails into draft rows (built-in parsers first, Claude for the rest when a key is set),
     *  adding one summary line per mailbox to [log]. Returns the drafts and whether Claude answered at least once. */
    private fun parseEmails(label: String, msgs: List<EmailMessage>, limit: Int, log: MutableList<String>, noun: String = "travel-looking emails", limitHint: String = "",
                            read: MutableList<Pair<EmailMessage, String>>? = null, keepAll: Boolean = false): Pair<List<Draft>, Boolean> {
        val useAi = claudeKey.isNotBlank()
        val claude = ClaudeClient(transport, claudeKey, claudeModel)
        var claudeSucceeded = false
        val found = mutableListOf<Draft>()
        var skipped = 0
        var unknown = 0
        val notRead = mutableListOf<String>()
        for (m in msgs) {
            val res = EmailParsers.parse(m)
            var drafts = res.drafts
            val outcome: String
            if (res.unrecognized) {
                if (useAi) {
                    drafts = try { com.kl.travel.planner.core.CostFill.fill(claude.parse(m), m).also { claudeSucceeded = true } } catch (e: Exception) { log += "  AI parse failed for \"${m.subject.take(40)}\": ${e.message}"; emptyList() }
                    outcome = "Claude: ${drafts.size} row(s)"
                } else if (keepAll) {
                    // 3.6.5, trip folder: "use everything from that folder" -- an email no reader knows still
                    // becomes a row (its subject and date), flagged to check, instead of being dropped.
                    drafts = com.kl.travel.planner.core.CostFill.fill(listOf(com.kl.travel.planner.core.Fallback.draft(m)), m)
                    unknown++; notRead += "${m.subject.take(60).ifBlank { "(no subject)" }} -- ${m.from} (added as-is: check it)"
                    outcome = "not recognized: added from its subject"
                } else { unknown++; notRead += "${m.subject.take(60).ifBlank { "(no subject)" }} -- ${m.from}"; outcome = "not recognized (no Claude key)" }
            } else if (res.skipReason != null) { skipped++; outcome = "skipped: ${res.skipReason}" }
            else outcome = "${res.parser}: ${drafts.size} row(s)"
            // 3.5.2: one line per email, so "it missed some of my bookings" can be traced to the exact email.
            DebugLog.log("email ${m.date} \"${m.subject.take(70)}\" from ${m.from} -> $outcome")
            read?.add(m to outcome)
            found += drafts
        }
        log += "$label: ${msgs.size} $noun" +
            (if (msgs.size >= limit) " (hit the $limit-email limit$limitHint)" else "") +
            ", ${found.size} rows found" +
            (if (skipped > 0) ", $skipped skipped (cancellations/marketing)" else "") +
            (if (unknown > 0) (if (keepAll) ", $unknown not recognized (added from their subject: check them)" else ", $unknown unrecognized (add a Claude key for these)") else "")
        notRead.take(15).forEach { log += "  Not read: $it" }
        if (notRead.size > 15) log += "  …and ${notRead.size - 15} more (see the debug log)"
        return found to claudeSucceeded
    }

    private class ScanOutcome(val log: List<String>, val drafts: List<Draft>, val ai: Boolean, val read: List<Pair<EmailMessage, String>>)

    /** The emails the last scan or trip search read, with what happened to each -- for "Share these emails". */
    var lastEmails by mutableStateOf<List<Pair<EmailMessage, String>>>(emptyList())

    /** Shows scan results in the Inbox list (shared by "Scan email" and "Search for one trip"). */
    private fun showResults(log: List<String>, found: List<Draft>, claudeSucceeded: Boolean, trip: Trip? = null) {
        if (claudeSucceeded) markClaudeKeyVerified()
        val already = store.imported()
        scanLog = log
        val seen = HashSet<String>()
        inbox = com.kl.travel.planner.core.SameShow.merge(found.filter { seen.add(it.key()) }).sortedBy { d ->
            when (d) { is Draft.Event -> d.row.date; is Draft.Lodging -> d.row.checkInDate }
        }.mapIndexed { i, d ->
            val problems = when (d) { is Draft.Event -> d.row.problems(); is Draft.Lodging -> d.row.problems() }
            val done = d.key() in already
            InboxItem(i, d, selected = !done && problems.isEmpty(), already = done, problems = problems, trip = trip)
        }
        snack = if (inbox.isEmpty()) "No new bookings found" else "Found ${inbox.size} rows at ${stamp()}"
    }

    // ------------------------------------------------------------------ search for one trip
    /** Folders of the account picked in "Search for one trip", loaded on request ([loadFolders]). */
    var mailFolders by mutableStateOf<List<MailFolder>>(emptyList())
    var mailFoldersAccount by mutableStateOf("")

    fun savedTripSearch(trip: Trip): TripMailSearch? = store.tripMailSearch(trip.sheetId)

    private fun folderSource(acc: EmailAccount): Pair<() -> List<MailFolder>, (TripMailSearch) -> List<EmailMessage>> {
        // 5.9.0: a dropped connection ("Lost folder connection to server") reconnects and tries again.
        if (!acc.oauth) return Pair({ imapRetry(acc) { imap.listFolders(acc) } }, { s -> imapRetry(acc) { imap.fetchFolder(acc, s.folderId, s.keyword, s.everyEmail) } })
        return when (acc.provider) {
            "gmail" -> throw MailException("One-tap Gmail was removed. Delete this account and add it again as \"Gmail (app password)\".")
            "outlook" -> {
                if (acc.refreshToken.isBlank()) throw MicrosoftAuthException("Reconnect Outlook (Planner settings)")
                val client = OutlookApiClient(transport) { outlookAccessToken(acc) }
                Pair({ client.listFolders() }, { s -> client.fetchFolder(s.folderId, s.keyword, s.everyEmail) })
            }
            else -> throw MailException("Unknown account type \"${acc.provider}\"")
        }
    }

    private fun <T> imapRetry(acc: EmailAccount, block: () -> T): T = try {
        com.kl.travel.planner.net.NetRetry.run("imap ${acc.host}") { block() }
    } catch (e: Exception) {
        if (com.kl.travel.planner.net.NetRetry.isBlip(e)) throw MailException(com.kl.travel.planner.net.NetRetry.explain(e, acc.host), e) else throw e
    }

    fun loadFolders(accountId: String) {
        val acc = accounts.firstOrNull { it.id == accountId } ?: run { snack = "Pick an email account first"; return }
        DebugLog.log("loadFolders: ${acc.provider} account ${acc.user}")
        task("Loading folders…", { folderSource(acc).first() }, { list ->
            mailFolders = list
            mailFoldersAccount = acc.id
            snack = if (list.isEmpty()) "No folders found" else "${list.size} folders in ${acc.label.ifBlank { acc.user }}"
        })
    }

    /** Reads one folder of one mailbox and lists everything in it for [trip] (3.6.5: King Louie -- "if I pick a
     *  specific folder use everything from that folder": no date filter, every email, and emails no reader knows
     *  become a row from their subject); whatever the user approves goes into that trip's sheet. The choice is
     *  remembered for the trip. */
    fun searchTrip(trip: Trip, search: TripMailSearch) {
        val acc = accounts.firstOrNull { it.id == search.accountId } ?: run { snack = "Pick an email account first"; return }
        if (search.folderId.isBlank()) { snack = "Pick a folder first"; return }
        val search = search.copy(everyEmail = true)   // a picked folder is read in full (3.6.5)
        store.setTripMailSearch(trip.sheetId, search)
        task("Searching ${search.folderName} for ${trip.name}…", {
            val log = mutableListOf<String>()
            val read = mutableListOf<Pair<EmailMessage, String>>()
            val msgs = folderSource(acc).second(search)
            val (drafts, ai) = parseEmails("${acc.label.ifBlank { acc.user }} › ${search.folderName}", msgs, TripMailSearch.MAX_EMAILS, log,
                noun = "emails", limitHint = " -- add a keyword to narrow it", read = read, keepAll = true)
            ScanOutcome(log, drafts, ai, read)
        }, { r -> lastEmails = r.read; showResults(r.log, r.drafts, r.ai, trip) })
    }

    fun scanInbox(entire: Boolean = false) {
        if (accounts.isEmpty()) { DebugLog.log("scanInbox: refused, no email accounts added yet"); snack = "Add an email account first (Planner settings, step 2)"; return }
        val accs = accounts
        val depth = depth(entire)
        task(if (entire) "Searching your entire mailbox${if (accs.size == 1) "" else "es"} -- this can take several minutes…" else "Scanning ${accs.size} mailbox${if (accs.size == 1) "" else "es"}…", {
            val log = mutableListOf<String>()
            val found = mutableListOf<Draft>()
            // Tracked here (background thread) and read back in onOk (main thread) so markClaudeKeyVerified()
            // -- which touches Compose state -- only ever runs on the main thread, same as every other
            // key-verified marker in this file.
            var claudeSucceeded = false
            val read = mutableListOf<Pair<EmailMessage, String>>()
            for (acc in accs) {
                try {
                    val msgs = mailSource(acc, depth).second()
                    val (drafts, ai) = parseEmails(acc.label.ifBlank { acc.user }, msgs, depth.maxMessages, log,
                        limitHint = " -- raise it in Planner settings or older ones are left out", read = read)
                    found += drafts
                    if (ai) claudeSucceeded = true
                } catch (e: Exception) {
                    log += "${acc.label.ifBlank { acc.user }}: ${e.message}"
                }
            }
            ScanOutcome(log, found, claudeSucceeded, read)
        }, { r -> lastEmails = r.read; showResults(r.log, r.drafts, r.ai) })
    }

    fun toggleItem(id: Int) { inbox = inbox.map { if (it.id == id) it.copy(selected = !it.selected) else it } }

    fun editItem(item: InboxItem) {
        when (val d = item.draft) {
            is Draft.Event -> {
                formKind = if (Schema.isTravelType(d.row.type) || d.row.flightNo.isNotBlank()) FormKind.TRAVEL else FormKind.ACTIVITY
                event = d.row
            }
            is Draft.Lodging -> { formKind = FormKind.LODGING; lodging = d.row }
        }
        editingDraftKey = item.draft.key()
        formProblems = item.problems
        goToTab = 0
    }

    fun addSelected() {
        val client = sheetClient() ?: return
        val chosen = inbox.filter { it.selected && !it.already }
        if (chosen.isEmpty()) { DebugLog.log("addSelected: refused, nothing selected"); snack = "Nothing selected"; return }
        // Each draft goes to whichever trip's date range covers it, so importing several trips' worth of email at
        // once still lands each booking in the right trip's own spreadsheet instead of all piling into one.
        val targeted = chosen.map { item ->
            val date = when (val d = item.draft) { is Draft.Event -> d.row.date; is Draft.Lodging -> d.row.checkInDate }
            (item.trip ?: tripForDate(date) ?: activeTrip) to item
        }
        if (targeted.any { it.first == null }) { DebugLog.log("addSelected: refused, no trip to import into"); snack = "Pick or add a trip first (Trips tab)"; return }
        val byTrip: Map<Trip, List<InboxItem>> = targeted.groupBy({ it.first!! }, { it.second })
        task("Adding ${chosen.size} rows…", {
            byTrip.mapValues { (trip, items) ->
                val events = items.mapNotNull { (it.draft as? Draft.Event)?.row?.toCells() }
                val lodgings = items.mapNotNull { (it.draft as? Draft.Lodging)?.row?.toCells() }
                var added = 0
                var dup = 0
                if (events.isNotEmpty()) client.append(trip.sheetId, Schema.TAB_EVENTS, events).also { added += it.appended; dup += it.skippedDuplicates }
                if (lodgings.isNotEmpty()) client.append(trip.sheetId, Schema.TAB_LODGING, lodgings).also { added += it.appended; dup += it.skippedDuplicates }
                added to dup
            }
        }, { perTrip: Map<Trip, Pair<Int, Int>> ->
            store.markImported(chosen.map { it.draft.key() })
            val ids = chosen.map { it.id }.toSet()
            inbox = inbox.map { if (it.id in ids) it.copy(already = true, selected = false) else it }
            val totalDup = perTrip.values.sumOf { it.second }
            val summary = perTrip.entries.joinToString(", ") { (t, ad) -> "${ad.first} to ${t.name}" }
            snack = "Added $summary at ${stamp()}" + if (totalDup > 0) " ($totalDup were already there)" else ""
        })
    }

    fun forgetImported() { DebugLog.log("forgetImported: cleared the imported-emails list"); store.clearImported(); snack = "Cleared the list of imported emails" }
}
