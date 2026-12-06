package com.kl.travel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.ConfirmShots
import com.kl.travel.data.HotelEntity
import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import com.kl.travel.ui.ConfirmShotsCard
import com.kl.travel.ui.EntryRow
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.TravelViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** 5.5.0: "have the option to add screen shots of conformations to anything that could have one". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConfirmShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun fresh() {
        File(ctx.filesDir, "confirm_shots").deleteRecursively()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** A fake screenshot on disk, the way the photo picker hands one over. */
    private fun picture(w: Int, h: Int, name: String = "shot_${w}x$h.png"): Uri {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(30, 90, 200))
        val f = File(ctx.cacheDir, name); f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    private fun item(id: String, kind: ItemKind, conf: String, title: String = "x") = TripItem(id, kind, "Lodging", title, "Aria", "",
        LocalDate.of(2027, 1, 1), null, null, "", conf, "", null, "", "")

    @Test fun keyFollowsTheConfirmationNumberSoEditsAndCheckInOutShareIt() {
        val h = HotelEntity(id = "t5_h1a2b", name = "Aria", address = "", checkInDate = "2027-01-01", checkOutDate = "2027-01-03",
            checkInTime = null, checkOutTime = null, confirmation = "HX-55 21", phone = "", cost = null, notes = "", tripId = 5)
        val k = ConfirmShots.key(h)
        assertEquals(k, ConfirmShots.key(item("t5_h1a2b_in", ItemKind.HOTEL_IN, "HX-55 21")))
        assertEquals(k, ConfirmShots.key(item("t5_h1a2b_out", ItemKind.HOTEL_OUT, "HX-55 21")))
        assertEquals("spacing and case don't matter", k, ConfirmShots.key("hx5521", "anything"))
        // The row's id changes when its title or time is edited in the sheet; the confirmation number doesn't.
        assertEquals(ConfirmShots.key("ABC123", "t5_eaaaa"), ConfirmShots.key("ABC123", "t5_ebbbb"))
        // No (or a too-short) confirmation: the row's own id, and check-in/out still share it.
        assertEquals(ConfirmShots.key("", "t5_h9_in"), ConfirmShots.key("", "t5_h9_out"))
        assertNotEquals(ConfirmShots.key("", "t5_e1"), ConfirmShots.key("", "t5_e2"))
        assertNotEquals(ConfirmShots.key("12", "t5_e1"), ConfirmShots.key("12", "t5_e2"))
        assertTrue(Regex("[0-9a-f]{20}").matches(k))
    }

    @Test fun addSavesAnUprightScaledJpegPerTrip() = runBlocking {
        val key = ConfirmShots.key("ABC123", "e1")
        assertEquals(2, ConfirmShots.add(ctx, 1L, key, listOf(picture(3000, 1500), picture(800, 1600))))
        val files = ConfirmShots.list(ctx, 1L, key)
        assertEquals(2, files.size)
        files.forEach { f ->
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, b)
            assertEquals("image/jpeg", b.outMimeType)
            assertTrue("scaled to ${ConfirmShots.MAX_PX}", maxOf(b.outWidth, b.outHeight) <= ConfirmShots.MAX_PX)
        }
        assertTrue(f(files[0]).outWidth in 1281..2560)                      // 3000 wide -> sampled and scaled down
        assertEquals(800, f(files[1]).outWidth)                             // small enough already: kept as is
        assertTrue("kept per trip", ConfirmShots.list(ctx, 2L, key).isEmpty())
        assertEquals(setOf(key), ConfirmShots.keysWithShots(ctx, 1L))
        assertTrue(files.all { it.canonicalPath.startsWith(File(ctx.filesDir, "confirm_shots").canonicalPath) })
    }
    private fun f(file: File) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }

    @Test fun notAPictureIsSkippedAndThereIsALimit() = runBlocking {
        val key = ConfirmShots.key("ABC123", "e1")
        val junk = File(ctx.cacheDir, "notes.txt").apply { writeText("hello") }
        assertEquals(0, ConfirmShots.add(ctx, 1L, key, listOf(Uri.fromFile(junk))))
        val many = (1..12).map { picture(400, 800, "s$it.png") }
        assertEquals(ConfirmShots.MAX_PER_ITEM, ConfirmShots.add(ctx, 1L, key, many))
        assertEquals(ConfirmShots.MAX_PER_ITEM, ConfirmShots.list(ctx, 1L, key).size)
        assertEquals(0, ConfirmShots.add(ctx, 1L, key, listOf(picture(400, 800, "more.png"))))
    }

    @Test fun deleteOnlyTouchesOurOwnFilesAndTripsTakeTheirsWithThem() = runBlocking {
        val key = ConfirmShots.key("ABC123", "e1")
        ConfirmShots.add(ctx, 7L, key, listOf(picture(400, 800)))
        val outside = File(ctx.filesDir, "keep_me.jpg").apply { writeText("x") }
        assertFalse(ConfirmShots.delete(outside, ctx)); assertTrue(outside.exists())
        assertFalse(ConfirmShots.delete(File(ConfirmShots.dir(ctx, 7L, key), "../../../keep_me.jpg"), ctx)); assertTrue(outside.exists())
        val shot = ConfirmShots.list(ctx, 7L, key).single()
        assertTrue(ConfirmShots.delete(shot, ctx)); assertTrue(ConfirmShots.list(ctx, 7L, key).isEmpty())
        ConfirmShots.add(ctx, 7L, key, listOf(picture(400, 800)))
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        // The view model's own app (Android's factory keeps the first test's app across Robolectric tests).
        val app = vm.getApplication<android.app.Application>().applicationContext
        File(app.filesDir, "confirm_shots").deleteRecursively()
        val t = vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit")
        val other = t.id + 100
        ConfirmShots.add(app, t.id, key, listOf(picture(400, 800)))
        ConfirmShots.add(app, other, key, listOf(picture(400, 800)))
        assertEquals(1, ConfirmShots.list(app, t.id, key).size)
        vm.deleteTrip(t.id)
        assertTrue("deleted with the trip", ConfirmShots.list(app, t.id, key).isEmpty())
        assertEquals("other trips untouched", 1, ConfirmShots.list(app, other, key).size)
        assertEquals(1, ConfirmShots.list(ctx, 7L, key).size)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun waitFor(c: () -> Boolean) { repeat(300) { idle(); rule.waitForIdle(); if (c()) return; Thread.sleep(10) } }

    @Test fun addViewAndDeleteFromTheCardAndTheTimelineShowsAMarker() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        File(vm.getApplication<android.app.Application>().filesDir, "confirm_shots").deleteRecursively()
        val t = vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit")
        vm.selectTrip(t.id)
        val flight = TripItem("t${t.id}_e1", ItemKind.FLIGHT, "Flight", "AA 1234 DFW > LAS", "DFW", "", LocalDate.of(2027, 1, 1), null, null,
            "AA1234", "ABC123", "", null, "", "")
        val key = ConfirmShots.key(flight)
        rule.setContent { KLTheme { Column { EntryRow(vm, flight, past = false) {}; ConfirmShotsCard(vm, key, "flight") } } }

        rule.onNodeWithText("Add screenshot").assertExists()
        rule.onNodeWithText("Kept on this phone only", substring = true).assertExists()
        rule.onNodeWithTag("has_confirm_shot", useUnmergedTree = true).assertDoesNotExist()

        vm.addShots(key, listOf(picture(1080, 2340), picture(1080, 2340, "second.png")))
        waitFor { vm.shotsFor(key).size == 2 }
        rule.onNodeWithTag("confirm_shots_count").assertTextEquals("2")
        assertEquals(2, rule.onAllNodesWithTag("confirm_shot_thumb").fetchSemanticsNodes().size)
        rule.onNodeWithText("Add more").assertExists()
        rule.onNodeWithTag("has_confirm_shot", useUnmergedTree = true).assertExists()

        rule.onAllNodesWithTag("confirm_shot_thumb")[1].performClick()
        rule.onNodeWithTag("confirm_shot_viewer").assertExists()
        rule.onNodeWithText("2 of 2").assertExists()
        rule.onNodeWithTag("confirm_shot_delete").performClick()
        rule.onNodeWithText("Delete this screenshot?").assertExists()
        rule.onNodeWithTag("confirm_shot_delete_yes").performClick()
        waitFor { vm.shotsFor(key).size == 1 }
        assertEquals(1, vm.shotsFor(key).size)
        rule.onNodeWithText("1 of 1").assertExists()
        rule.onNodeWithTag("confirm_shot_delete").performClick()
        rule.onNodeWithTag("confirm_shot_delete_yes").performClick()
        waitFor { vm.shotsFor(key).isEmpty() }
        rule.onNodeWithTag("confirm_shot_viewer").assertDoesNotExist()
        rule.onNodeWithText("Add screenshot").assertExists()
        rule.onNodeWithTag("has_confirm_shot", useUnmergedTree = true).assertDoesNotExist()
    }

    /** On every event's detail screen and every Lodging card; never in shares, the web link or backups. */
    @Test fun itIsOfferedEverywhereAndNeverLeavesThePhone() {
        val src = File("src/main/java/com/kl/travel")
        assertTrue(File(src, "ui/DetailScreen.kt").readText().contains("ConfirmShotsCard(vm, com.kl.travel.data.ConfirmShots.key(item)"))
        assertTrue(File(src, "ui/HotelsScreen.kt").readText().contains("ConfirmShotsCard(vm, com.kl.travel.data.ConfirmShots.key(h)"))
        for (f in listOf("data/Backup.kt", "data/TripShare.kt", "data/WebLink.kt", "ui/ShareTripDialog.kt", "ui/TemplateShare.kt"))
            File(src, f).takeIf { it.exists() }?.let { assertFalse(f, it.readText().contains("ConfirmShots") || it.readText().contains("confirm_shots")) }
        assertFalse(File("../web/index.html").readText().contains("confirm_shots"))
        assertTrue(File("src/main/assets/PRIVACY.md").readText().contains("Confirmation screenshots"))
    }
}
