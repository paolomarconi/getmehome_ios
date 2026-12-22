package ie.getmehome.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The Android app's teal colours, light and dark.
// Every surface colour is set here: any left out falls back to Material's default lilac.
private val LightColors = lightColorScheme(
    primary = Color(0xFF00796B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2DFDB),
    onPrimaryContainer = Color(0xFF00201C),
    inversePrimary = Color(0xFF4DB6AC),
    secondary = Color(0xFF4A635F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E3),
    onSecondaryContainer = Color(0xFF05201C),
    tertiary = Color(0xFFFFB300),
    onTertiary = Color(0xFF261900),
    tertiaryContainer = Color(0xFFFFDF9E),
    onTertiaryContainer = Color(0xFF261900),
    background = Color(0xFFF5FAF8),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF5FAF8),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDAE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceTint = Color(0xFF00796B),
    inverseSurface = Color(0xFF2B3230),
    inverseOnSurface = Color(0xFFECF2EF),
    outline = Color(0xFF6F7976),
    outlineVariant = Color(0xFFBEC9C5),
    surfaceBright = Color(0xFFF5FAF8),
    surfaceDim = Color(0xFFD5DBD9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF5F2),
    surfaceContainer = Color(0xFFE6EFEC),
    surfaceContainerHigh = Color(0xFFE1EAE7),
    surfaceContainerHighest = Color(0xFFDCE6E2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DB6AC),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFFB2DFDB),
    inversePrimary = Color(0xFF00796B),
    secondary = Color(0xFFB1CCC6),
    onSecondary = Color(0xFF1C3531),
    secondaryContainer = Color(0xFF334B47),
    onSecondaryContainer = Color(0xFFCCE8E3),
    tertiary = Color(0xFFFFCA28),
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5B4300),
    onTertiaryContainer = Color(0xFFFFDF9E),
    background = Color(0xFF0E1513),  // also the dark LaunchBackground colour in iosApp's Assets.xcassets
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0E1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceTint = Color(0xFF4DB6AC),
    inverseSurface = Color(0xFFDEE4E1),
    inverseOnSurface = Color(0xFF2B3230),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4946),
    surfaceBright = Color(0xFF343B39),
    surfaceDim = Color(0xFF0E1513),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B211F),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF303635),
)

/** The app's colours: light or dark, following the phone's setting. */
@Composable
fun GetMeHomeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}

/** Shown in amber: the same minute that [delayText] starts saying "late". */
fun isLate(delaySec: Int?): Boolean = delaySec != null && delaySec >= 60

/** Live departures: amber when late, otherwise green. Both readable as small text in light and dark mode. */
@Composable
fun liveColor(delaySec: Int?): Color {
    val dark = isSystemInDarkTheme()
    return if (isLate(delaySec)) Color(if (dark) 0xFFFFB74D else 0xFF9A5B00) else Color(if (dark) 0xFF81C784 else 0xFF2E7D32)
}

fun delayText(delaySec: Int?): String = when {
    delaySec == null -> "Live"
    delaySec >= 60 -> "${delaySec / 60} min late"
    delaySec <= -60 -> "${-delaySec / 60} min early"
    else -> "On time"
}
