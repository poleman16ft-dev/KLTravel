package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.PlannerPage
import com.kl.travel.planner.ui.PlannerPageContent
import com.kl.travel.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * 5.3.1 (Play Console: edge-to-edge on Android 15+, and no deprecated edge-to-edge APIs). The app draws behind the
 * system bars; these give the screen a status bar, a gesture/3-button navigation bar and a camera cutout on the left
 * (as in landscape) and check nothing important lands under them, and that no deprecated window calls come back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class EdgeToEdgeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    // xhdpi: 2 px per dp.
    private val statusPx = 96; private val navPx = 96; private val cutoutPx = 80

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        rule.setContent { KLTheme { SafeSides { content() } } }
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(cutoutPx, 0, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets)
        }
        repeat(10) { shadowOf(Looper.getMainLooper()).idle() }
        rule.waitForIdle()
    }

    private fun px(d: Dp) = d.value * 2

    private fun assertClear(node: androidx.compose.ui.test.SemanticsNodeInteraction, what: String) {
        val b = node.getBoundsInRoot()
        assertTrue("$what is under the status bar (top ${px(b.top)} px)", px(b.top) >= statusPx)
        assertTrue("$what is under the cutout (left ${px(b.left)} px)", px(b.left) >= cutoutPx)
    }

    private fun travelVm(): TravelViewModel {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        return ViewModelProvider(rule.activity)[TravelViewModel::class.java]
    }

    @Test fun moreMenuClearsStatusBarAndCutout() {
        show { MoreMenu(PaddingValues()) {} }
        assertClear(rule.onNodeWithText("More"), "More title")
    }

    @Test fun groupScreenClearsStatusBarAndCutout() {
        val vm = travelVm()
        show { GroupScreen(vm, PaddingValues()) {} }
        assertClear(rule.onNodeWithTag("groupScreen"), "Group screen")
    }

    @Test fun plannerPagesClearStatusBarAndCutout() {
        val planner = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        show { PlannerPageContent(planner, PlannerPage.SETTINGS, PaddingValues()) {} }
        assertClear(rule.onNodeWithTag("planner_page"), "Planner page")
    }

    @Test fun screensWithATopBarClearItOnceNotTwice() {
        val vm = travelVm()
        show { ChecklistScreen(vm, PaddingValues()) }
        val b = rule.onNodeWithText("Packing list").getBoundsInRoot()
        assertTrue("title under the status bar", px(b.top) >= statusPx)
        assertTrue("title under the cutout", px(b.left) >= cutoutPx)
        assertTrue("side inset added twice (left ${px(b.left)} px)", px(b.left) < cutoutPx * 2)
    }

    @Test fun setupClearsAllBars() {
        val vm = travelVm()
        show { SetupWizard(vm) }
        assertClear(rule.onNodeWithText("Welcome"), "Setup title")
        val root = rule.onNodeWithTag(SAFE_SIDES_TAG).getBoundsInRoot()
        val skip = rule.onNodeWithText("Skip setup").getBoundsInRoot()
        assertTrue(px(skip.top) >= statusPx && px(root.bottom) > 0)
    }

    // ---- no deprecated edge-to-edge APIs in our code or themes ----
    private val src = File("src/main")
    private val banned = Regex("""setStatusBarColor|setNavigationBarColor|setNavigationBarDividerColor|\.statusBarColor\s*=|\.navigationBarColor\s*=|setDecorFitsSystemWindows|SYSTEM_UI_FLAG_|systemUiVisibility|LAYOUT_IN_DISPLAY_CUTOUT_MODE_(SHORT_EDGES|DEFAULT)|android:statusBarColor|android:navigationBarColor|android:navigationBarDividerColor|windowLayoutInDisplayCutoutMode|windowOptOutEdgeToEdgeEnforcement""")

    @Test fun noDeprecatedEdgeToEdgeCalls() {
        val hits = src.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (banned.containsMatchIn(l) && !l.trimStart().startsWith("//") && !l.trimStart().startsWith("*")) "${f.name}:${i + 1}: ${l.trim()}" else null } }
            .toList()
        assertTrue("Deprecated edge-to-edge APIs:\n" + hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun edgeToEdgeIsSwitchedOnBeforeTheScreenIsDrawn() {
        val main = File(src, "java/com/kl/travel/MainActivity.kt").readText()
        val onCreate = main.substringAfter("override fun onCreate").substringBefore("override fun onStart")
        assertTrue(onCreate.contains("enableEdgeToEdge(") && onCreate.indexOf("enableEdgeToEdge(") < onCreate.indexOf("setContent"))
        assertTrue(onCreate.contains("SafeSides"))
        // It's the only Activity of ours; any new one must do the same.
        val activities = Regex("""<activity\s+[^>]*android:name="([^"]+)"""").findAll(File(src, "AndroidManifest.xml").readText()).map { it.groupValues[1] }.toList()
        assertEquals(listOf(".MainActivity"), activities)
    }

    @Test fun releaseBuildsUseOptimizedR8WithNoBlanketKeeps() {
        val gradle = File("build.gradle.kts").readText()
        for (type in listOf("release {", "create(\"small\")")) {
            val block = gradle.substringAfter(type).substringBefore("\n        }")
            assertTrue(type, block.contains("isMinifyEnabled = true") && block.contains("isShrinkResources = true"))
            assertTrue(type, block.contains("getDefaultProguardFile(\"proguard-android-optimize.txt\")"))
        }
        assertFalse(gradle.contains("\"proguard-android.txt\""))
        val rules = File("proguard-rules.pro").readLines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")
        assertFalse("-dontoptimize", rules.contains("-dontoptimize"))
        assertFalse("-dontobfuscate", rules.contains("-dontobfuscate"))
        assertFalse("whole-package keep", Regex("""-keep[a-z,]*\s+class\s+[\w.]*\*\*\s*\{\s*\*;\s*\}""").containsMatchIn(rules))
        assertFalse("keep everything", Regex("""-keep[a-z,]*\s+class\s+\*\*""").containsMatchIn(rules))
    }
}
