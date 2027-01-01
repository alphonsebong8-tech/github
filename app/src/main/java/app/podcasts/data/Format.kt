package app.podcasts.data

import java.util.Locale

/** 3 725 000 ms → « 1:02:05 ». */
fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = s % 3600 / 60
    return if (h > 0) String.format(Locale.FRENCH, "%d:%02d:%02d", h, m, s % 60)
    else String.format(Locale.FRENCH, "%d:%02d", m, s % 60)
}

/** Durée en toutes lettres courtes : « 1 h 02 », « 48 min ». */
fun span(ms: Long): String {
    val minutes = (ms + 30_000) / 60_000
    return when {
        ms <= 0 -> "0 min"
        minutes == 0L -> "moins d’une minute"
        minutes < 60 -> "$minutes min"
        else -> String.format(Locale.FRENCH, "%d h %02d", minutes / 60, minutes % 60)
    }
}

fun fileSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.FRENCH, "%.1f Go", bytes / 1e9)
    bytes >= 1_000_000 -> String.format(Locale.FRENCH, "%.0f Mo", bytes / 1e6)
    else -> String.format(Locale.FRENCH, "%.0f ko", bytes / 1e3)
}

fun count(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n < 2) one else many}"

/** Durée d'un fichier entier : zéro veut dire qu'Android n'a pas su la lire. */
fun length(ms: Long): String = if (ms <= 0) "durée inconnue" else span(ms)
