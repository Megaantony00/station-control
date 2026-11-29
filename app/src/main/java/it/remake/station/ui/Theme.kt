package it.remake.station.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import it.remake.station.data.ThemeMode

private val VodafoneRed = Color(0xFFE60000)
private val VodafoneInk = Color(0xFF1C1C1C)

private val LightScheme = lightColorScheme(
    primary = VodafoneRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF2F3133),
    onSecondary = Color.White,
    surface = Color(0xFFFDFBFF),
    onSurface = VodafoneInk,
    surfaceVariant = Color(0xFFF2F2F5),
    onSurfaceVariant = Color(0xFF4A4A4F),
    error = Color(0xFFBA1A1A),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFF5449),
    onPrimary = Color(0xFF690005),
    primaryContainer = Color(0xFF93000A),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFC6C6C9),
    onSecondary = Color(0xFF1C1C1C),
    surface = Color(0xFF141416),
    onSurface = Color(0xFFE5E1E6),
    surfaceVariant = Color(0xFF232326),
    onSurfaceVariant = Color(0xFFCAC4CF),
    error = Color(0xFFFFB4AB),
)

@Composable
fun StationTheme(theme: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = Typography(),
        content = content,
    )
}


