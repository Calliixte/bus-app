package fr.mesarrets.app

import android.graphics.Color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** Formatage partagé entre le provider du widget et la RemoteViewsFactory de la liste 2 h. */
object WidgetFormat {
    private val PARIS_ZONE = ZoneId.of("Europe/Paris")
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(PARIS_ZONE)

    val SOON: Int = Color.parseColor("#FF6B4A")
    val INK: Int = Color.parseColor("#EEF4F7")
    val MUTE: Int = Color.parseColor("#7E93A1")
    val BRAND: Int = Color.parseColor("#00D4B4")

    fun hm(isoTime: String): String = try {
        TIME_FMT.format(Instant.parse(isoTime))
    } catch (_: Exception) {
        ""
    }

    fun countdown(isoTime: String): Pair<String, Boolean> = try {
        val targetMs = Instant.parse(isoTime).toEpochMilli()
        val diffMin = ((targetMs - System.currentTimeMillis()) / 60_000.0).roundToLong()
        when {
            diffMin <= 0 -> "À quai" to true
            diffMin >= 60 -> "${diffMin / 60}h${(diffMin % 60).toString().padStart(2, '0')}" to false
            else -> "$diffMin min" to (diffMin <= 3)
        }
    } catch (_: Exception) {
        "?" to false
    }

    fun minutes(isoTime: String): Long = try {
        val targetMs = Instant.parse(isoTime).toEpochMilli()
        ((targetMs - System.currentTimeMillis()) / 60_000.0).roundToLong()
    } catch (_: Exception) {
        -1L
    }

    /**
     * Valeur et unité séparées pour l'en-tête du cover. Le changement
     * d'interface remplace « min » par une apostrophe blanche, bascule sur
     * l'heure exacte à partir de 31 min, mais garde « 1 h 05 » au-delà d'une
     * heure. Les autres formats gardent l'ancien `countdown()`.
     */
    fun glanceParts(isoTime: String): Pair<String, String> {
        val value = minutes(isoTime)
        return when {
            value <= 0 -> "À quai" to ""
            value >= 60 -> "${value / 60} h ${(value % 60).toString().padStart(2, '0')}" to ""
            value >= 31 -> hm(isoTime) to ""
            else -> value.toString() to "'"
        }
    }

    /** Format cover des lignes : apostrophe jusqu'à 30 min, heure exacte ensuite. */
    fun coverCountdown(isoTime: String): String {
        val value = minutes(isoTime)
        return when {
            value <= 0 -> "À quai"
            value >= 31 -> hm(isoTime)
            else -> "$value'"
        }
    }

    /**
     * Variante pour le cover transparent : le nombre et le drapeau « motif »
     * remplacent l'apostrophe (Virgule tracée écho). Le motif n'est affiché
     * que de 1 à 30 min ; l'heure exacte et « À quai » restent du texte seul.
     */
    fun coverCountdownParts(isoTime: String): Pair<String, Boolean> {
        val value = minutes(isoTime)
        return when {
            value <= 0 -> "À quai" to false
            value >= 31 -> hm(isoTime) to false
            else -> value.toString() to true
        }
    }

    /** Urgence visuelle : même seuil que la timeline historique (≤ 3 min). */
    fun isSoon(isoTime: String): Boolean = minutes(isoTime) in 0..3

    fun color(hex: String?, fallback: String = "#00A88F"): Int = try {
        if (!hex.isNullOrEmpty() && hex.startsWith("#")) Color.parseColor(hex)
        else Color.parseColor(fallback)
    } catch (_: Exception) {
        Color.parseColor(fallback)
    }
}
