package com.kl.travel.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kl.travel.data.Group
import com.kl.travel.data.GroupMember
import com.kl.travel.data.GroupMethod
import java.util.Locale

internal const val GROUP_TAG = "groupScreen"

/** How to get your Google Maps sharing link. 5.2.0 (King Louie): with "Until you turn this off", Google Maps doesn't
 *  offer Copy, so you text the link to yourself and copy it from that message. */
internal const val MAPS_LINK_STEPS =
    "1. In Google Maps, tap your profile picture > Location sharing > New share.\n" +
    "2. Choose how long. For a set time (like 1 hour), tap Copy to clipboard.\n" +
    "3. For \"Until you turn this off\", Google Maps won't let you copy the link. Pick Messages and text it to yourself " +
    "(your own number), then open that text and copy it (the whole message is fine).\n" +
    "4. Paste it here and tap Save link. Your group sees you live in Google Maps, with your battery."

/**
 * 5.0.0: Group -- everyone on the open trip in one place: a map of everyone sharing a spot, then each person with
 * Route (directions to them), Ping (ask their app for its current spot) or See in Google Maps. Opening it pings
 * everyone who shares through the trip sheet. Below: how you share, and adding people.
 */
@Composable
fun GroupScreen(vm: TravelViewModel, pad: PaddingValues, onPlannerSettings: () -> Unit) {
    val g = vm.group
    val ctx = LocalContext.current
    DisposableEffect(vm.activeTrip?.id) { g.openScreen(); onDispose { g.closeScreen() } }
    LaunchedEffect(g.message) { g.message?.let { vm.syncMessage = it; g.message = null } }
    @Suppress("UNUSED_VARIABLE") val t = g.tick
    val members = g.members
    val signedIn = g.me() != null
    val hasSheet = g.sheetId() != null
    val wantAllRef = remember { mutableStateOf(false) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) { if (wantAllRef.value) g.setAllTrips(true) else g.setSharing(true) }
        else vm.syncMessage = "KL Travel needs location to share your spot."
    }
    Column(Modifier.padding(pad).safeTop().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag(GROUP_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Group", style = MaterialTheme.typography.headlineSmall)
                Text(vm.activeTrip?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (g.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            IconButton(onClick = { g.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh the group") }
        }
        if (!hasSheet) { Text("This trip has no Google Sheet, so it has no group."); return@Column }
        if (!signedIn) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Connect your Google account to join the group and ping people. You can still see who's sharing.")
                OutlinedButton(onClick = onPlannerSettings) { Text("Open Planner settings") }
            }
        }

        // Everyone with a spot, on one map.
        val spots = members.filter { it.hasSpot }
        val key = vm.prefs.mapsKey
        if (spots.isNotEmpty() && key.isNotBlank()) {
            val geo = com.kl.travel.net.Geoapify.isKey(key)
            val html = if (geo) com.kl.travel.net.Geoapify.mapHtml(key.trim(), emptyList(), spots.map { it.name to com.google.android.gms.maps.model.LatLng(it.lat!!, it.lng!!) })
                else groupMapHtml(key, spots, g.myEmail)
            if (geo || rememberMapLoadAllowed(html)) Card(Modifier.fillMaxWidth().height(260.dp)) { GroupWebMap(html) } else MapLimitNote()
        }

        Text("Everyone in this group", style = MaterialTheme.typography.titleMedium)
        if (members.isEmpty() && g.sharedOnly.isEmpty()) Text(if (g.loading) "Loading…" else "No one yet. Turn on \"Show me\" below, and add people with their Google email.",
            style = MaterialTheme.typography.bodyMedium)
        members.sortedWith(compareByDescending<GroupMember> { it.key == g.myEmail }.thenBy { it.name.lowercase() }).forEach { m ->
            MemberCard(m, isMe = m.key == g.myEmail, canPing = signedIn,
                onRoute = { ctx.navigateTo(Group.dest(m)) }, onPing = { g.ping(m) }, onMaps = { ctx.openUrl(m.mapsLink) })
        }
        // 5.2.0: everyone the trip is shared with shows here, even before they join the group map.
        g.sharedOnly.forEach { email -> SharedOnlyCard(email) }
        if (members.any { it.key != g.myEmail && it.method == GroupMethod.TRIP_SHEET })
            OutlinedButton(onClick = { g.pingEveryone() }, enabled = signedIn, modifier = Modifier.testTag("ping_all")) {
                Icon(Icons.Filled.NotificationsActive, null); Spacer(Modifier.width(6.dp)); Text("Ping everyone")
            }

        HorizontalDivider()
        var wantAll by wantAllRef
        fun withLocation(then: () -> Unit) {
            if (com.kl.travel.net.OriginResolver.hasLocationPermission(ctx)) then()
            else askLocation.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        MySharing(vm, g, signedIn, turnOn = { wantAll = false; withLocation { g.setSharing(true) } },
            turnOnAll = { wantAll = true; withLocation { g.setAllTrips(true) } })

        if (signedIn) {
            HorizontalDivider()
            var email by remember { mutableStateOf("") }
            Text("Add someone", style = MaterialTheme.typography.titleMedium)
            Text("Lets them edit this trip's sheet so their app can join the group. Google emails them.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(email, { email = it.trim() }, label = { Text("Their Google email") }, singleLine = true,
                    modifier = Modifier.weight(1f).testTag("add_email"))
                Button(onClick = { g.addPerson(email); email = "" }, enabled = email.contains('@'), modifier = Modifier.testTag("add_person")) { Text("Add") }
            }
        }
        Text("Location is only taken while KL Travel is open, and only each person's latest spot is kept. At 5% battery, " +
            "even with the app closed, your group gets the last spot your app saved while it was open. Anyone with this " +
            "trip sheet's link can see its Group tab.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Someone the trip sheet is shared with who hasn't turned on "Show me" yet. */
@Composable
private fun SharedOnlyCard(email: String) {
    Card(Modifier.fillMaxWidth().testTag("shared_$email"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PersonOutline, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(email.substringBefore('@'), style = MaterialTheme.typography.titleMedium)
                Text("Shared with · not on the group map yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MemberCard(m: GroupMember, isMe: Boolean, canPing: Boolean, onRoute: () -> Unit, onPing: () -> Unit, onMaps: () -> Unit) {
    val low = m.battery != null && m.battery <= Group.LOW_BATTERY
    Card(Modifier.fillMaxWidth().testTag("member_${m.key}")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(m.name + if (isMe) " (you)" else "", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                m.battery?.let {
                    // 5.8.0 (King Louie: "Icon"): a battery icon, the level, and how old it is.
                    val tint = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    Icon(batteryIcon(it), "Battery", Modifier.size(18.dp).testTag("battery_icon_${m.key}"), tint = tint)
                    Spacer(Modifier.width(2.dp))
                    Text(Group.batteryText(m).orEmpty(), style = MaterialTheme.typography.labelLarge, color = tint,
                        modifier = Modifier.testTag("battery_${m.key}"))
                }
            }
            val status = when {
                m.method == GroupMethod.GOOGLE_MAPS && m.mapsLink.isNotBlank() && !m.hasSpot -> "Shares with Google Maps"
                m.hasSpot -> "Here ${Group.ageText(m.updated)}" + (m.accuracyM?.let { " · within $it m" } ?: "")
                else -> "Not sharing a spot right now"
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
            if (low && m.lowBatteryAt != null) Text("Phone almost dead · " + (if (m.hasSpot) "last seen ${Group.clock(m.updated)}" else "no recent spot"),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            if (!isMe) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (m.hasSpot) Button(onClick = onRoute, modifier = Modifier.testTag("route_${m.key}")) {
                    Icon(Icons.Filled.Directions, null); Spacer(Modifier.width(4.dp)); Text("Route")
                }
                if (m.method == GroupMethod.GOOGLE_MAPS && m.mapsLink.isNotBlank())
                    OutlinedButton(onClick = onMaps, modifier = Modifier.testTag("maps_${m.key}")) { Text("See in Google Maps") }
                if (m.method == GroupMethod.TRIP_SHEET && canPing)
                    OutlinedButton(onClick = onPing, modifier = Modifier.testTag("ping_${m.key}")) { Text("Ping") }
            }
        }
    }
}

@Composable
private fun MySharing(vm: TravelViewModel, g: GroupController, signedIn: Boolean, turnOn: () -> Unit, turnOnAll: () -> Unit) {
    // These settings live in prefs; reading tick makes this section redraw when any of them changes.
    @Suppress("UNUSED_VARIABLE") val changed = g.tick
    val ctx = LocalContext.current
    val on = g.isOn()
    Text("How you share", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Show me on this trip's group map", Modifier.weight(1f))
        Switch(on, { if (it) turnOn() else g.setSharing(false) }, enabled = signedIn && !g.allTrips, modifier = Modifier.testTag("group_on"))
    }
    // 5.2.0: one switch for every trip.
    val tripCount = g.allSheetIds().distinct().size
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Share with all my trips")
            Text(if (g.allTrips) "You're on the group map of all $tripCount ${if (tripCount == 1) "trip" else "trips"}, including new ones."
                else "Turn on to be on every trip's group map at once, instead of one trip at a time.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(g.allTrips, { want -> if (want) turnOnAll() else g.setAllTrips(false) }, enabled = signedIn, modifier = Modifier.testTag("group_all"))
    }
    // 5.2.0: the 5% alert -- on/off, and when it can go out again.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Tell my group when my battery hits 5%")
            Text("Sends your last spot, even with the app closed, so they can route to you.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(g.lowAlertOn, { g.lowAlertOn = it }, modifier = Modifier.testTag("low_alert"))
    }
    if (g.lowAlertOn) com.kl.travel.ui.LowAlert.Repeat.entries.forEach { r ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp)) {
            RadioButton(g.lowAlertRepeat == r, { g.lowAlertRepeat = r }, modifier = Modifier.testTag("low_${r.name}"))
            Text(r.label)
        }
    }
    GroupMethod.entries.forEach { m ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(g.method == m, { g.method = m; if (on) g.shareNow() }, modifier = Modifier.testTag("method_${m.name}"))
            Text(m.label + if (m == GroupMethod.GOOGLE_MAPS) " (default)" else "")
        }
    }
    if (g.method == GroupMethod.GOOGLE_MAPS) {
        var link by remember { mutableStateOf(g.mapsLink) }
        Text(MAPS_LINK_STEPS, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("maps_steps"))
        OutlinedButton(onClick = { ctx.openUrl("https://www.google.com/maps") }) { Text("Open Google Maps") }
        // 5.3.3: paste the whole message if you like; the link is taken out of it. The button says why it can't save yet.
        val found = Group.findMapsLink(link)
        OutlinedTextField(link, { link = it }, label = { Text("Your Google Maps sharing link") }, singleLine = true,
            isError = link.isNotBlank() && found == null,
            supportingText = when {
                link.isBlank() -> null
                found == null -> { { Text("No Google Maps link found. It starts with https://maps.app.goo.gl/") } }
                found != link.trim() -> { { Text("Found the link: $found", modifier = Modifier.testTag("maps_link_found")) } }
                else -> null
            },
            modifier = Modifier.fillMaxWidth().testTag("maps_link"))
        Button(onClick = { g.mapsLink = found!!; link = found; if (on) g.shareNow() else turnOn() }, enabled = found != null && signedIn,
            modifier = Modifier.testTag("save_link")) { Text("Save link") }
        if (!signedIn) Text("To save it, connect your Google account first (Planner settings, at the top of this screen).",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("save_link_why"))
        Text("Not using Google Maps location sharing? Choose Through the trip sheet.", style = MaterialTheme.typography.labelSmall)
    } else {
        Text("While KL Travel is open, your spot is saved in the trip sheet's Group tab, and your app answers pings. " +
            "At 5% battery it sends your spot once.", style = MaterialTheme.typography.bodySmall)
        if (on) OutlinedButton(onClick = { g.shareNow() }, modifier = Modifier.testTag("share_now")) { Text("Send my spot now") }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GroupWebMap(html: String) {
    AndroidView(factory = { c -> WebView(c).apply { settings.javaScriptEnabled = true } }, update = { w ->
        if (w.tag != html) { w.tag = html; w.loadDataWithBaseURL("https://maps.googleapis.com/", html, "text/html", "utf-8", null) }
    }, modifier = Modifier.fillMaxSize())
}

/** A Maps JavaScript page with a labeled pin for each person (yours in a different color), fitted to everyone. */
internal fun groupMapHtml(key: String, spots: List<GroupMember>, myEmail: String?): String {
    fun js(s: String) = s.replace("\\", "\\\\").replace("'", "\\'").replace("<", "")
    val pts = spots.joinToString(",") { m ->
        String.format(Locale.US, "['%s',%.6f,%.6f,%b]", js(m.name), m.lat, m.lng, m.key == myEmail)
    }
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body,#m{height:100%;margin:0;font-family:sans-serif}</style></head><body><div id="m"></div><script>
function init(){var p=[$pts];var m=new google.maps.Map(document.getElementById('m'),{disableDefaultUI:true,zoomControl:true});
var b=new google.maps.LatLngBounds();p.forEach(function(x){var pos={lat:x[1],lng:x[2]};b.extend(pos);
new google.maps.Marker({position:pos,map:m,label:{text:x[0].charAt(0),color:'white'},title:x[0],
icon:x[3]?{path:google.maps.SymbolPath.CIRCLE,scale:11,fillColor:'#1a73e8',fillOpacity:1,strokeColor:'white',strokeWeight:2}:undefined});});
if(p.length==1){m.setCenter(b.getCenter());m.setZoom(15);}else{m.fitBounds(b,40);}}
</script><script async src="https://maps.googleapis.com/maps/api/js?key=$key&callback=init"></script></body></html>"""
}

/** 5.8.0: the battery icon for a level (like the status bar's). */
internal fun batteryIcon(level: Int): androidx.compose.ui.graphics.vector.ImageVector = when {
    level <= Group.LOW_BATTERY -> Icons.Filled.BatteryAlert
    level < 15 -> Icons.Filled.Battery0Bar
    level < 30 -> Icons.Filled.Battery1Bar
    level < 45 -> Icons.Filled.Battery2Bar
    level < 60 -> Icons.Filled.Battery3Bar
    level < 75 -> Icons.Filled.Battery4Bar
    level < 90 -> Icons.Filled.Battery5Bar
    level < 98 -> Icons.Filled.Battery6Bar
    else -> Icons.Filled.BatteryFull
}
