package it.remake.station.data

import java.util.Locale

/** Lingua corrente per i messaggi generati fuori da Compose. */
object AppLocale {
    @Volatile
    var mode: LanguageMode = LanguageMode.SYSTEM

    fun isEnglish(mode: LanguageMode = this.mode): Boolean = when (mode) {
        LanguageMode.ENGLISH -> true
        LanguageMode.ITALIAN -> false
        LanguageMode.SYSTEM -> !Locale.getDefault().language.equals("it", ignoreCase = true)
    }

    fun t(italian: String, english: String): String =
        if (isEnglish()) english else italian
}
