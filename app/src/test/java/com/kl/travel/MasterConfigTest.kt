package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.MasterConfig
import com.kl.travel.data.Prefs
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.net.MasterConfigClient
import com.kl.travel.planner.net.MasterConfigException
import com.kl.travel.planner.net.NetworkException
import com.kl.travel.planner.net.Transport
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.MASTER_CHECK_TAG
import com.kl.travel.ui.MASTER_SIGN_IN_TAG
import com.kl.travel.ui.MASTER_STATUS_TAG
import com.kl.travel.ui.MasterConfigCard
import com.kl.travel.ui.SetupWizard
import com.kl.travel.ui.TravelViewModel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.URLDecoder

/**
 * 5.6.0 (King Louie: "The master sheet should be made for each user saved in their own Google. If the sheet is missing
 * make one" / "This is something the app should do"). A fake Google: Drive search, sheet create, values read/write.
 */
class FakeGoogle(var files: MutableList<String> = mutableListOf(), var failAll: HttpResult? = null, var offline: Boolean = false) : Transport {
    val sheets = mutableMapOf<String, MutableMap<String, MutableList<MutableList<String>>>>()   // id -> tab -> rows
    val requests = mutableListOf<Pair<String, String>>()
    var created = 0
    override fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResult {
        requests += method to URLDecoder.decode(url, "UTF-8")
        if (offline) throw NetworkException("offline")
        failAll?.let { return it }
        val u = URLDecoder.decode(url, "UTF-8")
        if (u.contains("drive/v3/files")) return HttpResult(200, JSONObject().put("files", JSONArray(files.map { JSONObject().put("id", it).put("name", MasterConfig.SHEET_NAME) })).toString())
        if (method == "POST" && u.endsWith("/spreadsheets")) {
            val id = "NEW${++created}"
            val tabs = JSONObject(body!!).getJSONArray("sheets")
            sheets[id] = (0 until tabs.length()).associate { tabs.getJSONObject(it).getJSONObject("properties").getString("title") to mutableListOf<MutableList<String>>() }.toMutableMap()
            return HttpResult(200, """{"spreadsheetId":"$id"}""")
        }
        val id = Regex("spreadsheets/([^/?:]+)").find(u)!!.groupValues[1]
        val sheet = sheets[id] ?: return HttpResult(404, """{"error":{"code":404,"message":"Requested entity was not found."}}""")
        return when {
            u.contains("fields=sheets.properties.title") -> HttpResult(200, JSONObject().put("sheets", JSONArray(sheet.keys.map { JSONObject().put("properties", JSONObject().put("title", it)) })).toString())
            u.contains(":batchUpdate") && !u.contains("values") -> {
                val t = JSONObject(body!!).getJSONArray("requests").getJSONObject(0).getJSONObject("addSheet").getJSONObject("properties").getString("title")
                sheet[t] = mutableListOf(); HttpResult(200, "{}")
            }
            u.contains("values:batchUpdate") -> {
                val data = JSONObject(body!!).getJSONArray("data")
                for (i in 0 until data.length()) {
                    val d = data.getJSONObject(i)
                    val (tab, a1) = d.getString("range").let { r -> r.substringBefore('!').trim('\'').replace("''", "'") to r.substringAfter('!') }
                    val m = Regex("([A-Z])(\\d+)").find(a1)!!
                    val col = m.groupValues[1][0] - 'A'; val row = m.groupValues[2].toInt() - 1
                    val vals = d.getJSONArray("values").getJSONArray(0)
                    val rows = sheet.getValue(tab)
                    while (rows.size <= row) rows += mutableListOf<String>()
                    for (c in 0 until vals.length()) { val r = rows[row]; while (r.size <= col + c) r += ""; r[col + c] = vals.getString(c) }
                }
                HttpResult(200, "{}")
            }
            u.contains("/values/") -> {
                val tab = u.substringAfter("/values/").substringBefore('!').trim('\'').replace("''", "'")
                val rows = sheet[tab] ?: return HttpResult(400, """{"error":{"message":"Unable to parse range"}}""")
                HttpResult(200, JSONObject().put("values", JSONArray(rows.map { JSONArray(it) })).toString())
            }
            else -> HttpResult(500, "unexpected $u")
        }
    }
    fun tab(id: String, t: String) = MasterConfig.parse(sheets.getValue(id).getValue(t))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MasterConfigTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val maps = "AIzaSyMAPSkey00000000000000000000000000a"
    private val email = "traveler@example.com"
    private lateinit var vm: AppViewModel
    private lateinit var g: FakeGoogle

    @Before fun fresh() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        listOf("kl_trip_entry", "kl_trip_entry_secure", "kl_trip_entry_secure_fallback", "kltravel").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        vm.getApplication<android.app.Application>().getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        g = FakeGoogle()
        vm.transport = g
        vm.accessTokenForTest = { "token" }
        vm.googleAccountEmail = email
    }

    private fun prefs() = Prefs(vm.getApplication())
    private fun idle() { repeat(60) { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle(); Thread.sleep(5) } }
    private fun client() = MasterConfigClient(g, { "token" }, email)
    private fun known(key: String = maps) = MasterConfig.known(email, "com.kl.travel", "AA:BB", key, "aerodatabox", "", "5.6.0")

    // ---------------------------------------------------------------- the sheet itself
    @Test fun noSheetInDriveMakesOnePrivateWithEveryTabAndFillsIt() {
        val r = client().sync("", known(), "com.kl.travel", "5.6.0", "AA:BB", "")
        assertTrue(r.created)
        assertEquals("NEW1", r.sheetId)
        assertEquals(listOf("Projects", "Keys", "Accounts", "KL Travel"), g.sheets.getValue("NEW1").keys.toList())
        val t = g.tab("NEW1", "KL Travel")
        assertEquals(email, t["google_account"]); assertEquals("com.kl.travel", t["package_name"]); assertEquals("AA:BB", t["sha1"])
        assertEquals(maps, t["api_key"]); assertEquals("5.6.0", t["version"])
        val projects = g.sheets.getValue("NEW1").getValue("Projects")
        assertEquals(MasterConfig.PROJECTS_HEADERS, projects[0])
        assertEquals(listOf("KL Travel", "com.kl.travel", "5.6.0", "AA:BB"), projects[1].take(4))
        // Keys and Projects never hold a key.
        listOf("Projects", "Keys", "Accounts").forEach { tab -> g.sheets.getValue("NEW1").getValue(tab).flatten().forEach { assertNotEquals(tab, maps, it) } }
        // Nothing about sharing is ever sent (a new Drive file is private).
        assertTrue(g.requests.none { it.second.contains("permissions") })
    }

    @Test fun anExistingSheetIsFoundAndUsedNotDuplicated() {
        g.sheets["MINE"] = mutableMapOf("Projects" to mutableListOf(MasterConfig.PROJECTS_HEADERS.toMutableList()), "KL Travel" to mutableListOf(
            mutableListOf("Setting", "Value"), mutableListOf("api_key", "AIzaSyFROMSHEET000000000000000000000000x"), mutableListOf("sha1", "")))
        g.files = mutableListOf("MINE")
        val r = client().sync("", known(key = ""), "com.kl.travel", "5.6.0", "AA:BB", "")
        assertFalse(r.created); assertEquals(0, g.created); assertEquals("MINE", r.sheetId)
        assertEquals("AIzaSyFROMSHEET000000000000000000000000x", r.values["api_key"])
        assertEquals("blank sha1 gets the app's", "AA:BB", g.tab("MINE", "KL Travel")["sha1"])
    }

    @Test fun sheetValuesAreNeverOverwrittenButVersionMovesForward() {
        g.sheets["MINE"] = mutableMapOf(
            "Projects" to mutableListOf(MasterConfig.PROJECTS_HEADERS.toMutableList(), mutableListOf("KL Travel", "com.kl.travel", "5.5.3", "05:96", "", "kl-planner", "Production", "my notes")),
            "KL Travel" to mutableListOf(mutableListOf("Setting", "Value"), mutableListOf("api_key", "AIzaSyTYPEDBYME00000000000000000000000z"), mutableListOf("sha1", "05:96")))
        client().sync("MINE", known(), "com.kl.travel", "5.6.0", "AA:BB", "")
        val t = g.tab("MINE", "KL Travel")
        assertEquals("AIzaSyTYPEDBYME00000000000000000000000z", t["api_key"]); assertEquals("05:96", t["sha1"])
        val row = g.sheets.getValue("MINE").getValue("Projects")[1]
        assertEquals("5.6.0", row[2]); assertEquals("05:96", row[3]); assertEquals("Production", row[6]); assertEquals("my notes", row[7])
        assertEquals("https://poleman16ft-dev.github.io/KLTravel/", row[4])
    }

    @Test fun missingAppTabFallsBackToFirstTabOnlyWhenItIsNotAnotherApps() {
        g.sheets["A"] = linkedMapOf("Setup" to mutableListOf(mutableListOf("api_key", "AIzaSyFIRSTTAB0000000000000000000000000q")))
        val r = client().sync("A", known(key = ""), "com.kl.travel", "5.6.0", "AA:BB", "")
        assertEquals("Setup", r.tab); assertEquals("AIzaSyFIRSTTAB0000000000000000000000000q", r.values["api_key"])
        g.sheets["B"] = linkedMapOf("KL Cooking" to mutableListOf(mutableListOf("package_name", "com.klventures.klcooking"), mutableListOf("api_key", "AIzaSyCOOKING00000000000000000000000000w")))
        val r2 = client().sync("B", known(key = ""), "com.kl.travel", "5.6.0", "AA:BB", "")
        assertEquals("KL Travel", r2.tab); assertTrue(r2.values.isEmpty())
        assertTrue("its own tab was added", "KL Travel" in g.sheets.getValue("B").keys)
        assertEquals("com.klventures.klcooking", g.tab("B", "KL Cooking")["package_name"])
    }

    @Test fun plainLanguageErrors() {
        fun err(code: Int, body: String) = runCatching { MasterConfigClient(FakeGoogle(failAll = HttpResult(code, body)), { "t" }, email).sync("", known(), "p", "1", "s", "") }
            .exceptionOrNull() as MasterConfigException
        assertTrue(err(403, """{"error":{"status":"PERMISSION_DENIED","details":[{"reason":"SERVICE_DISABLED"}]}}""").message!!.contains("Google Drive API isn't turned on"))
        assertTrue(err(403, """{"error":{"status":"PERMISSION_DENIED","message":"The caller does not have permission"}}""").message!!.contains("isn't shared with $email"))
        assertTrue(err(403, """{"error":{"message":"Request had insufficient authentication scopes."}}""").message!!.contains("permission to see your sheets"))
        assertTrue(err(401, "{}").message!!.contains("sign-in has expired"))
        val off = runCatching { MasterConfigClient(FakeGoogle(offline = true), { "t" }, email).sync("", known(), "p", "1", "s", "") }.exceptionOrNull()!!
        assertTrue(off.message!!.contains("keeps working"))
        assertTrue(MasterConfig.explain(403, """{"error":{"message":"Google Sheets API has not been used in project 123 before or it is disabled."}}""", "Sheets", email).contains("Google Sheets API isn't turned on"))
    }

    @Test fun mergeRules() {
        val p = prefs(); p.mapsKey = ""; p.flightKey = ""
        val sheet = mapOf("api_key" to maps, "flight_key" to "rapid-key-123", "flight_provider" to "aviationstack")
        val changed = MasterConfig.applyToApp(sheet, MasterConfig.fields(p) { it.startsWith("AIza") }, overwrite = false)
        assertEquals(listOf("Google Maps key", "Flight updates key", "Flight data provider"), changed)
        assertEquals(maps, p.mapsKey); assertEquals("aviationstack", p.flightProvider)
        p.mapsKey = "AIzaSyTYPEDHERE0000000000000000000000000"
        assertTrue("typed values stay", MasterConfig.applyToApp(sheet, MasterConfig.fields(p) { it.startsWith("AIza") }, false).isEmpty())
        assertEquals("AIzaSyTYPEDHERE0000000000000000000000000", p.mapsKey)
        assertEquals("Check my setup sheet overwrites", listOf("Google Maps key"), MasterConfig.applyToApp(sheet, MasterConfig.fields(p) { it.startsWith("AIza") }, true))
        assertEquals(maps, p.mapsKey)
        p.mapsKey = ""
        assertTrue("a broken key in the sheet is never used", MasterConfig.applyToApp(mapOf("api_key" to "nope"), MasterConfig.fields(p) { it.startsWith("AIza") }, false).isEmpty())
        assertTrue(MasterConfig.newer("5.6.0", "5.5.3")); assertFalse(MasterConfig.newer("5.5.3", "5.6.0")); assertFalse(MasterConfig.newer("5.6", "5.6.0"))
    }

    // ---------------------------------------------------------------- the app
    @Test fun appFillsOnlyBlankSettingsAndRemembersTheSheet() {
        g.sheets["MINE"] = mutableMapOf("Projects" to mutableListOf(), "KL Travel" to mutableListOf(mutableListOf("api_key", maps)))
        g.files = mutableListOf("MINE")
        prefs().mapsKey = ""
        vm.syncMasterConfig(overwrite = false); idle()
        assertEquals(maps, prefs().mapsKey)
        assertEquals("MINE", prefs().masterConfigId)
        assertTrue(vm.masterConfigStatus!!, vm.masterConfigStatus!!.contains("Filled in: Google Maps key"))
        assertEquals(1, vm.masterConfigTick)
        // Start-up check doesn't run again when nothing new is known.
        val before = g.requests.size
        vm.masterConfigOnStart(); idle()
        assertEquals(before, g.requests.size)
    }

    @Test fun appMakesTheSheetAndSaysSo() {
        prefs().mapsKey = maps
        vm.syncMasterConfig(overwrite = false); idle()
        assertTrue(vm.masterConfigStatus!!, vm.masterConfigStatus!!.startsWith("Made your KL Master Config in your Google Drive (private)"))
        assertEquals(maps, g.tab("NEW1", "KL Travel")["api_key"])
        assertEquals(maps, prefs().mapsKey)
    }

    @Test fun whenGoogleFailsTheAppKeepsWorking() {
        g.failAll = HttpResult(403, """{"error":{"message":"The caller does not have permission"}}""")
        prefs().mapsKey = maps
        vm.syncMasterConfig(overwrite = true); idle()
        assertTrue(vm.masterConfigStatus!!.contains("isn't shared with $email"))
        assertEquals(maps, prefs().mapsKey); assertEquals("", prefs().masterConfigId)
    }

    @Test fun setupStartsWithSignInAndSkipsStepsAlreadyFilled() {
        val tvm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.googleAccountEmail = ""
        rule.setContent { KLTheme { SetupWizard(tvm, planner = vm) } }
        idle()
        rule.onNodeWithText("Setup is optional").assertExists()
        rule.onNodeWithText("Start setup").performClick(); idle()
        rule.onNodeWithTag(MASTER_SIGN_IN_TAG).assertExists()
        rule.onNodeWithText("Set up before? Load it from Google").assertExists()
        // Signed in and the sheet had the Maps key: the Maps step says it's done instead of asking.
        g.sheets["MINE"] = mutableMapOf("KL Travel" to mutableListOf(mutableListOf("api_key", maps))); g.files = mutableListOf("MINE")
        vm.googleAccountEmail = email
        Prefs(tvm.getApplication()).mapsKey = ""
        rule.onNodeWithTag(MASTER_CHECK_TAG).performScrollTo().performClick(); idle()
        rule.onNodeWithTag(MASTER_STATUS_TAG).performScrollTo().assertTextContains("Filled in: Google Maps key", substring = true)
        rule.onNodeWithText("Set up manually instead").performClick(); idle()
        rule.onNodeWithText("Your Google Maps key is already set. Nothing to do here.", substring = true).assertExists()
        rule.onNodeWithText("Maps API key (starts with AIza)").assertDoesNotExist()
        rule.onNodeWithText("Change it").performClick(); idle()
        rule.onNodeWithText("Maps API key (starts with AIza)").assertExists()
    }

    @Test fun settingsCheckButtonUsesTheSheetsValues() {
        g.sheets["MINE"] = mutableMapOf("KL Travel" to mutableListOf(mutableListOf("api_key", maps))); g.files = mutableListOf("MINE")
        prefs().mapsKey = "AIzaSyOLDKEY000000000000000000000000000k"
        rule.setContent { KLTheme { MasterConfigCard(vm, prefs(), inSetup = false) } }
        idle()
        rule.onNodeWithText("Signed in as $email").assertExists()
        rule.onNodeWithTag(MASTER_CHECK_TAG).performClick(); idle()
        assertEquals(maps, prefs().mapsKey)
        rule.onNodeWithText("Open my KL Master Config").assertExists()
    }
}
