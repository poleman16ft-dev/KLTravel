package com.kl.travel

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import com.kl.travel.ui.EntryRow
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.RowPhotos
import com.kl.travel.ui.TravelViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/** 5.14.0 (King Louie: "If the activity or transportation or lodging has a picture make sure the picture is displayed in the
 *  timeline section as well as the other tabs"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h900dp")
class RowPhotoTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun item(id: String, kind: ItemKind, type: String, title: String, location: String = "", flight: String = "", transport: String = "") = TripItem(
        id = id, kind = kind, type = type, title = title, location = location, address = "", date = LocalDate.of(2027, 2, 23),
        start = LocalDateTime.of(2027, 2, 23, 15, 0), end = null, flight = flight, confirmation = "", phone = "", cost = null,
        transport = transport, notes = "")

    private val hotel = item("h_in", ItemKind.HOTEL_IN, "Lodging", "Check in: The Strings by InterContinental Tokyo", "The Strings by InterContinental Tokyo")
    private val dinner = item("e1", ItemKind.EVENT, "Meal", "Dinner — Ginza Steak Shibuya", "Ginza Steak Shibuya")
    private val flight = item("f1", ItemKind.FLIGHT, "Flight", "EVA BR184 — TPE → NRT", "Taipei Taoyuan (TPE)", flight = "BR184")
    private val note = item("n1", ItemKind.EVENT, "Note", "Pack chargers")

    private fun pic(): ImageBitmap = android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()

    @Test fun eachKindGetsTheSamePictureSourceAsItsDetailScreen() {
        assertEquals(RowPhotos.Kind.PLACE, RowPhotos.kindOf(hotel))
        assertEquals(RowPhotos.Kind.PLACE, RowPhotos.kindOf(dinner))
        assertEquals(RowPhotos.Kind.TRANSPORT, RowPhotos.kindOf(flight))
        assertEquals(RowPhotos.Kind.NONE, RowPhotos.kindOf(note))
    }

    @Test fun rowsShowTheirPictureAndOnlyWhenThereIsOne() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        val asked = mutableListOf<String>()
        vm.rowPhotoLoader = { _, i -> asked += i.id; if (i.id == "e1") null else pic() }
        rule.setContent { KLTheme { Column {
            EntryRow(vm, hotel, past = false) {}; EntryRow(vm, flight, past = false) {}
            EntryRow(vm, dinner, past = false) {}; EntryRow(vm, note, past = false) {}
        } } }
        rule.waitForIdle()
        rule.onNodeWithTag("row_photo_h_in", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("row_photo_f1", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("row_photo_e1", useUnmergedTree = true).assertDoesNotExist()   // no picture found: nothing, no message
        rule.onNodeWithTag("row_photo_n1", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("a note never looks for a picture", false, "n1" in asked)
    }

    @Test fun aFinishedRowShowsItsPictureWhenOpened() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.rowPhotoLoader = { _, _ -> pic() }
        rule.setContent { KLTheme { Column { EntryRow(vm, dinner, past = true) {} } } }
        rule.waitForIdle()
        rule.onNodeWithTag("row_photo_e1", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("finished_e1").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("row_photo_e1", useUnmergedTree = true).assertExists()
    }
}
