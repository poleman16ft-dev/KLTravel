package com.kl.travel

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.ui.KLRoot
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.SplashGate
import com.kl.travel.ui.TravelViewModel
import com.kl.travel.work.Notifier

class MainActivity : ComponentActivity() {
    private var battery: android.content.BroadcastReceiver? = null
    private val vm: TravelViewModel by viewModels()
    /** The Planner half (trip entry, email import, sheet writing). Its sign-in screens need this activity. */
    private val planner: AppViewModel by viewModels()

    private val googleSignInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        planner.onGoogleSignInResult(result.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 5.3.1: edge-to-edge (Android 15+ forces it at targetSdk 36). Transparent bars; their icons follow light/dark.
        // No deprecated setStatusBarColor/setNavigationBarColor/systemUiVisibility anywhere -- this is the only call.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        planner.googleSignInLauncher = { i -> googleSignInLauncher.launch(i) }
        planner.outlookAuthLauncher = { url -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        handle(intent)
        com.kl.travel.ui.Consent.gather(this)   // ad consent where the law needs it, then start ads
        com.kl.travel.ui.ThemeMode.mode = com.kl.travel.data.Prefs(this).themeMode
        setContent {
            // 5.13.0: status/nav bar icons follow the app's Light/Dark choice, not just the phone's.
            val dark = com.kl.travel.ui.isAppDark()
            androidx.compose.runtime.LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            KLTheme { SplashGate { com.kl.travel.ui.SafeSides { KLRoot(vm, planner) } } }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onAppResumed()
        com.kl.travel.UpdateCheck.run(this)
        // 5.0.0: at 5% battery your spot goes to your group (only while the app is open).
        battery = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, it: Intent) {
                val level = it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1); val scale = it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                if (level >= 0 && scale > 0) vm.group.onBattery(level * 100 / scale)
            }
        }.also { registerReceiver(it, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }        // refresh from the Google Sheet every time the app opens, shared trips too (3.9.3)
    }

    override fun onStop() {
        super.onStop()
        vm.onAppPaused()
        battery?.let { runCatching { unregisterReceiver(it) } }; battery = null
        vm.lockVault()           // documents need the screen lock again after the app has been in the background
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra(Notifier.EXTRA_ITEM)?.let { vm.open(it) }
        // "<trip> was updated" notification for a trip someone shared with you.
        i?.getLongExtra(Notifier.EXTRA_TRIP, 0L)?.takeIf { it > 0 }?.let { vm.selectTrip(it) }
        if (i?.getStringExtra(Notifier.EXTRA_SCREEN) == "group") vm.openGroup = true
        // 5.3.0: the setup link Claude hands back (kltravel://setup?...).
        i?.data?.takeIf { it.scheme == com.kl.travel.data.SetupLink.SCHEME && it.host == com.kl.travel.data.SetupLink.HOST }?.let {
            setIntent(Intent(this, MainActivity::class.java))
            vm.receiveSetup(it.toString())
        }
        // 3.9.0: a .kltrip file someone sent you, opened with KL Travel or shared to it.
        val shared: Uri? = when (i?.action) {
            Intent.ACTION_VIEW -> i.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (shared != null) {
            setIntent(Intent(this, MainActivity::class.java))       // don't ask again after a rotation
            lifecycleScope.launch {
                val text = withContext(Dispatchers.IO) { readSmallText(shared) }
                if (text == null) vm.syncMessage = "Couldn't open that file." else vm.receiveShared(text)
            }
        }
        // The "com.kl.travel://oauth" redirect the browser sends back after "Connect Outlook" in Planner settings.
        val uri = i?.data
        if (uri != null && uri.scheme == "com.kl.travel" && uri.host == "oauth" && i.action != Intent.ACTION_SEND) {
            planner.onOutlookAuthRedirect(uri.getQueryParameter("code"), uri.getQueryParameter("state"), uri.getQueryParameter("error_description"))
        }
    }

    /** A shared trip is a few KB; anything over 2 MB isn't one. */
    private fun readSmallText(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readNBytes(2 * 1024 * 1024 + 1)
            if (bytes.size > 2 * 1024 * 1024) null else String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()
}
