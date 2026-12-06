package com.kl.travel.shots

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/**
 * Play Store screenshots of the real app screens with a sample trip, 1080 x 1920 (9:16).
 * Skipped unless -Dshots=DIR (or KL_SHOTS) is given, so the normal test suite never runs it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h640dp-night-xxhdpi")
class StoreScreenshots {
    companion object {
        @JvmStatic @BeforeClass fun onlyWhenCapturing() {
            Assume.assumeTrue((System.getProperty("shots") ?: System.getenv("KL_SHOTS")) != null)
        }
    }

    // Robolectric doesn't always honour an assumption in @BeforeClass, so check before every test as well.
    @org.junit.Before fun onlyWhenCapturingEach() {
        Assume.assumeTrue((System.getProperty("shots") ?: System.getenv("KL_SHOTS")) != null)
    }

    private fun dir() = File(System.getProperty("shots") ?: System.getenv("KL_SHOTS")!!).also { it.mkdirs() }

    private fun seed(): Long {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val p = Prefs(ctx)
        p.setupDone = true
        val trip = p.addTrip("Lisbon & Porto", "https://docs.google.com/spreadsheets/d/SAMPLE/edit")
        p.activeTripId = trip.id
        val d0 = LocalDate.now().plusDays(1)
        fun ev(i: Int, day: Int, start: String?, end: String?, type: String, title: String, loc: String, addr: String,
               flight: String = "", conf: String = "", cost: Double? = null, transport: String = "", notes: String = "", seat: String = "") =
            EventEntity("s$i", d0.plusDays(day.toLong()).toString(), start, end, type, title, loc, addr, flight, conf, cost, transport, notes,
                seat = seat, tripId = trip.id)
        val events = listOf(
            ev(1, 0, "07:40", "11:05", "Flight", "TP208 - EWR > LIS", "Newark Liberty (EWR)", "Newark Liberty International Airport", "TP208", "K7Q2LM", 640.0, seat = "23A"),
            ev(2, 0, "13:30", null, "Transport", "Taxi to Alfama", "Airport taxi rank", "Rua Augusta 100, Lisbon", transport = "Rideshare", cost = 22.0),
            ev(3, 0, "19:30", "21:30", "Meal", "Dinner at Taberna da Rua", "Taberna da Rua das Flores", "Rua das Flores 103, Lisbon", cost = 85.0, notes = "Ask for the window table"),
            ev(4, 1, "10:00", "12:30", "Tour", "Belém walking tour", "Jerónimos Monastery", "Praça do Império, Lisbon", conf = "BT-5521", cost = 60.0),
            ev(5, 1, "15:00", null, "Activity", "Tram 28 ride", "Martim Moniz", "Praça Martim Moniz, Lisbon", cost = 6.0),
            ev(6, 2, "09:39", "12:24", "Train", "Alfa Pendular to Porto", "Santa Apolónia station", "Av. Infante Dom Henrique, Lisbon", conf = "CP 121", cost = 44.0, seat = "Car 3, 41"),
            ev(7, 2, "18:00", null, "Activity", "Port tasting in Gaia", "Graham's Lodge", "Rua do Agro 141, Vila Nova de Gaia", cost = 45.0),
        )
        val hotels = listOf(
            HotelEntity("sh1", "Memmo Alfama", "Travessa das Merceeiras 27, Lisbon", d0.toString(), "15:00", d0.plusDays(2).toString(), "11:00",
                "MA-88231", "+351 21 049 5660", 520.0, "", tripId = trip.id),
            HotelEntity("sh2", "Torel Avantgarde", "Rua da Restauração 336, Porto", d0.plusDays(2).toString(), "15:00", d0.plusDays(4).toString(), "12:00",
                "TA-40917", "+351 220 110 300", 480.0, "", tripId = trip.id),
        )
        val dao = TravelDb.get(ctx).dao()
        runBlocking {
            dao.replaceAll(trip.id, events, hotels)
            listOf(
                ExpenseEntity(date = d0.toString(), category = "Food", amount = 92.40, note = "Taberna da Rua", tripId = trip.id, paidBy = "Ana"),
                ExpenseEntity(date = d0.toString(), category = "Transport", amount = 24.10, note = "Airport taxi", tripId = trip.id, paidBy = "Me"),
                ExpenseEntity(date = d0.plusDays(1).toString(), category = "Activity", amount = 60.0, note = "Belém tour", tripId = trip.id, paidBy = "Me"),
                ExpenseEntity(date = d0.plusDays(1).toString(), category = "Shopping", amount = 38.50, note = "Tiles at Cortiço & Netos", tripId = trip.id, paidBy = "Ben"),
                ExpenseEntity(date = d0.plusDays(1).toString(), category = "Food", amount = 41.75, note = "Time Out Market", tripId = trip.id, paidBy = "Ben"),
            ).forEach { dao.addExpense(it) }
        }
        p.setTravellers(trip.id, listOf("Me", "Ana", "Ben"))
        p.setTripSynced(trip.id, System.currentTimeMillis() - 5 * 60_000)
        // Report a working internet connection, so the Timeline doesn't show the offline badge.
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        p.setChecklist(trip.id, Checklist.withStarter(emptyList()).mapIndexed { i, c -> c.copy(done = i < 5) })
        return trip.id
    }

    private fun capture(name: String, content: @androidx.compose.runtime.Composable (TravelViewModel) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, ComponentActivity::class.java))
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            lateinit var vm: TravelViewModel
            sc.onActivity { a ->
                vm = ViewModelProvider(a, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[TravelViewModel::class.java]
                a.setContent { KLTheme { Surface(Modifier.fillMaxSize()) { content(vm) } } }
            }
            repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(30) }
            sc.onActivity { a ->
                val v = a.window.decorView
                val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
                File(dir(), "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test fun shots() {
        seed()
        val pad = PaddingValues()
        capture("01_timeline") { vm -> TimelineScreen(vm, pad, onOpenSettings = {}) }
        capture("02_expenses") { vm -> ExpensesScreen(vm, pad) }
        capture("03_packing") { vm -> ChecklistScreen(vm, pad) }
    }
}
