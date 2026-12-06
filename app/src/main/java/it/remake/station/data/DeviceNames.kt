package it.remake.station.data

/** MAC normalizzato per confronti: solo 12 cifre esadecimali maiuscole. */
internal fun normalizeMac(raw: String?): String? {
    val value = raw?.trim()?.replace(":", "")?.replace("-", "")?.replace(".", "")
        ?.uppercase() ?: return null
    return value.takeIf { it.length == 12 && it.all { c -> c in '0'..'9' || c in 'A'..'F' } }
}

/**
 * Il firmware della seconda Station mette il MAC nel campo nome per i dispositivi
 * visti attraverso l'uplink. Un nome che è un MAC non è un nome: va trattato come vuoto.
 */
internal fun cleanDeviceName(raw: String?): String? {
    val name = raw?.trim()?.ifBlank { null } ?: return null
    return name.takeUnless { normalizeMac(it) != null }
}
