package it.remake.station

/** Stato condiviso minimo tra activity: evita che il polling rubi la sessione alla WebView. */
object AppState {
    @Volatile
    var webUiOpen: Boolean = false
}

