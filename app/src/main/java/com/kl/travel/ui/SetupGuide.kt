package com.kl.travel.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** One page of the setup guide: a screenshot of the app (assets/setup_guide/[image].webp), a title and what to do. */
internal data class GuidePage(val image: String, val title: String, val steps: List<String>)

/**
 * 3.8.0: the whole setup, step by step, with a screenshot of each screen (King Louie: "an option for step by step
 * screenshots on how to do the full set up"). Opened from the first-run pop-up, the Welcome step, and Travel settings
 * > About. The screenshots are made from the real screens by test/.../SetupGuideShots.kt, so they match the app.
 */
internal val GUIDE_PAGES = listOf(
    GuidePage("01_welcome", "Start the setup", listOf(
        "After the KL Travel logo, choose Start setup.",
        "Tap Set up manually instead to go step by step, or Set up with Claude to have Claude do it for you and hand back one setup link (tap it, or copy it and tap Paste setup from Claude).",
        "Moving from another phone? Tap I have a backup file to restore and you're done.",
    )),
    GuidePage("02_maps_make", "Google Maps key, part 1: make it", listOf(
        "On a computer or your phone's browser, open console.cloud.google.com and sign in with your personal Google account (Gmail, not a work or school one).",
        "First time? Pick your country, tick the box to agree to the Terms of Service, and tap Agree and continue.",
        "Make a project: Create project, name it KL Travel, leave Organization on No organization (personal accounts don't need one), Create. Check KL Travel shows at the top.",
        "Turn on billing: Menu > Billing > Link a billing account > Create billing account. Pick Individual, add a card, finish.",
        "Why a card when it's free? Google only runs Maps on projects with a billing account, even inside the free amount. The card proves you're a real person and says who pays if use ever goes over it. A trip app stays far under, and Keep Google free sets daily caps so it can't cost anything. A small temporary card hold may show and drops off.",
        "Turn on three APIs: Routes API, Maps JavaScript API and Places API (New). The buttons on this screen open each one; tap Enable.",
        "Google's \"Welcome\" questions (first time only, any answers work): industry Student or hobbyist; services Get directions & trip planning and Add place details on a map; approach Full code; platforms Android and Web; framework Compose. Tap Submit. If a bar says Use the app, tap Not now.",
    )),
    GuidePage("03_maps_paste", "Google Maps key, part 2: copy and paste it", listOf(
        "In Google Cloud: Credentials > Create credentials > API key. Copy the key (it starts with AIza).",
        "Open the key. Under API restrictions choose Restrict key and tick the three APIs. Leave application restrictions off. Save.",
        "Back in KL Travel, paste it in the Maps API key box and tap Save key.",
        "Recommended: open Keep Google free and set the daily caps, so you're never charged.",
    )),
    GuidePage("04_flight", "Live flight updates (optional)", listOf(
        "Pick a provider: AeroDataBox (through RapidAPI) or aviationstack. Both have a free plan.",
        "Use the links on this screen to sign up and subscribe to the free plan.",
        "Copy your API key from their dashboard and paste it in Flight API key.",
        "Don't need gates, delays and plane details? Tap Skip this step.",
    )),
    GuidePage("05_lounges", "Lounge access (optional)", listOf(
        "Tick the lounge memberships and cards you have, like Priority Pass or Amex Platinum.",
        "Flight screens then show the airport lounges you can likely get into.",
    )),
    GuidePage("06_alerts", "Alerts and permissions", listOf(
        "Turn on leave-by, traffic and flight alerts.",
        "Tap Allow notifications so the alerts can reach you.",
        "Tap Allow location so routes start from where you are (otherwise from your last stop or hotel).",
    )),
    GuidePage("07_sheet", "Your trip sheet", listOf(
        "Each trip lives in a Google Sheet with Events and Lodging tabs.",
        "No sheet yet? Tap Get a blank sheet, then Make a copy in Google Sheets.",
        "In the sheet: Share > General access > Anyone with the link: Viewer, then Copy link.",
        "Paste the link here and tap Next.",
    )),
    GuidePage("08_done", "All set", listOf(
        "Check what's done and what was skipped, then tap Finish.",
        "Anything skipped can be added any time in More > Settings > Travel settings.",
    )),
    GuidePage("09_planner", "Connect Google and your email", listOf(
        "Needed for Email import and Add to trip. Open More > Settings > Planner settings.",
        "Step 1: tap Connect Google account and approve, so the app can add rows to your trip sheet.",
        "Step 2: add your email. Outlook or Hotmail: Connect Outlook. Gmail: Gmail (app password).",
        "Optional: a Places key and a flight key make looking up places and flights faster when adding.",
    )),
    GuidePage("10_import", "Bring in bookings from your email", listOf(
        "Open More > Plan & import > Email import.",
        "Tap Scan email, or open Search for one trip and pick the folder where you keep that trip's emails.",
        "Check the list, untick anything you don't want, and tap Add selected.",
        "Your flights, hotels, dinners and shows now show on the Timeline.",
    )),
)

internal const val GUIDE_TAG = "setupGuide"

@Composable
fun SetupGuide(onClose: () -> Unit, onStartSetup: () -> Unit) {
    val pager = rememberPagerState { GUIDE_PAGES.size }
    val scope = rememberCoroutineScope()
    val last = GUIDE_PAGES.lastIndex
    Surface(Modifier.fillMaxSize().testTag(GUIDE_TAG)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("How to set up KL Travel", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close the guide") }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { i -> GuidePageView(i, GUIDE_PAGES[i]) }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) { Text("Back") }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                    GUIDE_PAGES.indices.forEach { i ->
                        Box(Modifier.padding(3.dp).size(if (i == pager.currentPage) 9.dp else 7.dp).clip(CircleShape)
                            .background(if (i == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                    }
                }
                if (pager.currentPage < last) Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text("Next") }
                else Button(onClick = onStartSetup) { Text("Start setup") }
            }
        }
    }
}

@Composable
private fun GuidePageView(index: Int, page: GuidePage) {
    val ctx = LocalContext.current
    val bitmap = remember(page.image) {
        runCatching { ctx.assets.open("setup_guide/${page.image}.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Step ${index + 1} of ${GUIDE_PAGES.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(page.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (bitmap != null) {
            OutlinedCard(Modifier.align(Alignment.CenterHorizontally), shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Image(bitmap, contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.heightIn(max = 420.dp).semantics { contentDescription = "Screenshot: ${page.title}" })
            }
        }
        page.steps.forEachIndexed { n, s ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text("${n + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(s, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
