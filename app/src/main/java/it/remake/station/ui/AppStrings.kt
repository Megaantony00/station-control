package it.remake.station.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import it.remake.station.data.AppLocale
import it.remake.station.data.LanguageMode

/**
 * Traduzioni dell'app. Il default è la lingua di sistema: italiano se il sistema
 * è in italiano, altrimenti inglese. La scelta esplicita si imposta nelle Impostazioni.
 */
class AppStrings(val mode: LanguageMode) {
    val english: Boolean = AppLocale.isEnglish(mode)

    fun t(italian: String, englishText: String): String =
        if (english) englishText else italian
}

val LocalStrings = staticCompositionLocalOf { AppStrings(LanguageMode.SYSTEM) }

@Composable
fun tr(italian: String, englishText: String): String =
    LocalStrings.current.t(italian, englishText)
