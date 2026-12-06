package com.kl.travel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.kl.travel.R

private val Light = lightColorScheme(
    primary = Color(0xFF1F3864), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF), onPrimaryContainer = Color(0xFF0B1F44),
    secondary = Color(0xFF0277BD), tertiary = Color(0xFF00897B),
    background = Color(0xFFF7F8FA), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE9EDF4),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9DBDFF), onPrimary = Color(0xFF0B1F44),
    primaryContainer = Color(0xFF243B6B), onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFF4FC3F7), tertiary = Color(0xFF4DB6AC),
    background = Color(0xFF10141B), surface = Color(0xFF171C25),
    surfaceVariant = Color(0xFF232A36),
)

/**
 * 5.12.0 (King Louie: "force whatever font my phone currently is using to make the app always show that for
 * everyone"): Samsung's own font can't be shipped in an app, so he picked DM Sans (free, SIL Open Font License --
 * assets/DM_SANS_LICENSE.txt) from samples of his timeline. Every phone now shows the same font. Characters DM Sans
 * doesn't have (Japanese, ₱, arrows) fall back to the phone's own font automatically.
 */
val DmSans = FontFamily(
    Font(R.font.dm_sans_regular, FontWeight.Normal),
    Font(R.font.dm_sans_medium, FontWeight.Medium),
    Font(R.font.dm_sans_semibold, FontWeight.SemiBold),
    Font(R.font.dm_sans_bold, FontWeight.Bold),
)

private val KLType = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = DmSans), displayMedium = t.displayMedium.copy(fontFamily = DmSans),
        displaySmall = t.displaySmall.copy(fontFamily = DmSans), headlineLarge = t.headlineLarge.copy(fontFamily = DmSans),
        headlineMedium = t.headlineMedium.copy(fontFamily = DmSans), headlineSmall = t.headlineSmall.copy(fontFamily = DmSans),
        titleLarge = t.titleLarge.copy(fontFamily = DmSans), titleMedium = t.titleMedium.copy(fontFamily = DmSans),
        titleSmall = t.titleSmall.copy(fontFamily = DmSans), bodyLarge = t.bodyLarge.copy(fontFamily = DmSans),
        bodyMedium = t.bodyMedium.copy(fontFamily = DmSans), bodySmall = t.bodySmall.copy(fontFamily = DmSans),
        labelLarge = t.labelLarge.copy(fontFamily = DmSans), labelMedium = t.labelMedium.copy(fontFamily = DmSans),
        labelSmall = t.labelSmall.copy(fontFamily = DmSans),
    )
}

/**
 * 5.13.0 (King Louie: "Have an option to show the app in dark mode" -- picked Match phone / Light / Dark, at the top
 * of More). Saved in Prefs.themeMode; MainActivity loads it at start. "phone" (the default) follows the phone.
 */
object ThemeMode {
    const val PHONE = "phone"; const val LIGHT = "light"; const val DARK = "dark"
    val ALL = listOf(PHONE to "Match phone", LIGHT to "Light", DARK to "Dark")
    var mode by androidx.compose.runtime.mutableStateOf(PHONE)
    fun of(raw: String?) = if (raw == LIGHT || raw == DARK) raw else PHONE
}

@Composable
fun isAppDark(): Boolean = when (ThemeMode.mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun KLTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isAppDark()) Dark else Light, typography = KLType, content = content)
}
