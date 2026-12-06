package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Group
import com.kl.travel.data.GroupMethod
import com.kl.travel.ui.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 5.3.3 (King Louie: "Tried to share my location with this link and it won't save. Button stays grayed out"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MapsLinkSaveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val link = "https://maps.app.goo.gl/bGxwtPsjCJi1M1dq7?g_st=a"   // the link King Louie pasted

    @Before fun fresh() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun theLinkIsFoundInWhateverWasPasted() {
        assertEquals(link, Group.findMapsLink(link))
        assertEquals(link, Group.findMapsLink("  $link \n"))
        assertEquals(link, Group.findMapsLink("See my real-time location on Maps: $link"))
        assertEquals(link, Group.findMapsLink("Luis is sharing their location with you.\n$link."))
        assertEquals(link, Group.findMapsLink("(${link})"))
        assertEquals("https://maps.app.goo.gl/AbC", Group.findMapsLink("http://maps.app.goo.gl/AbC"))
        assertEquals("https://www.google.com/maps/@36.1,-115.1,15z", Group.findMapsLink("https://www.google.com/maps/@36.1,-115.1,15z"))
        assertNull(Group.findMapsLink("https://evil.example/maps.app.goo.gl/x"))
        assertNull(Group.findMapsLink("no link here"))
    }

    private fun groupScreen(signedIn: Boolean): TravelViewModel {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        vm.group.store = SheetsFake(); vm.group.me = { if (signedIn) "luis@gmail.com" to "Luis" else null }
        vm.group.method = GroupMethod.GOOGLE_MAPS
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle() }
        return vm
    }

    @Test fun pastingTheWholeTextMessageSavesTheLink() {
        val vm = groupScreen(signedIn = true)
        rule.onNodeWithTag("save_link").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("maps_link").performScrollTo().performTextInput("See my real-time location on Maps: $link")
        rule.onNodeWithTag("maps_link_found", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("save_link").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(link, vm.group.mapsLink)
        rule.onNodeWithTag("save_link_why").assertDoesNotExist()
        vm.group.closeScreen()
    }

    @Test fun justTheLinkSavesToo() {
        val vm = groupScreen(signedIn = true)
        rule.onNodeWithTag("maps_link").performScrollTo().performTextInput(link)
        rule.onNodeWithTag("save_link").assertIsEnabled()
        vm.group.closeScreen()
    }

    @Test fun whenTheButtonIsGrayItSaysWhy() {
        val vm = groupScreen(signedIn = false)
        rule.onNodeWithTag("maps_link").performScrollTo().performTextInput(link)
        rule.onNodeWithTag("save_link").assertIsNotEnabled()
        rule.onNodeWithTag("save_link_why").performScrollTo().assertExists()
        rule.onNodeWithTag("maps_link").performTextClearance()
        rule.onNodeWithTag("maps_link").performTextInput("not a link")
        rule.onNodeWithText("No Google Maps link found", substring = true, useUnmergedTree = true).assertExists()
        vm.group.closeScreen()
    }
}
