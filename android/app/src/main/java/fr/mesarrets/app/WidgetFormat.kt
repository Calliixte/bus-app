package fr.mesarrets.app

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** Formatage partagé entre le provider du widget et la RemoteViewsFactory de la liste 2 h. */
object WidgetFormat {
    private val PARIS_ZONE = ZoneId.of("Europe/Paris")
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(PARIS_ZONE)

    // Constantes ARGB littérales : identiques à Color.parseColor mais utilisables
    // telles quelles par les tests JVM sans framework Android.
    val SOON: Int = 0xFFFF6B4A.toInt()
    val INK: Int = 0xFFEEF4F7.toInt()
    val MUTE: Int = 0xFF7E93A1.toInt()
    val BRAND: Int = 0xFF00D4B4.toInt()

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

    private val HEX_COLOR = Regex("^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

    private fun parseHexColor(value: String): Int {
        require(HEX_COLOR.matches(value)) { "Couleur invalide: $value" }
        val digits = value.substring(1)
        val expanded = when (digits.length) {
            3 -> digits.map { "$it$it" }.joinToString("")
            4 -> {
                val a = digits[0]
                val rgb = digits.substring(1).map { "$it$it" }.joinToString("")
                "$a$a$rgb"
            }
            else -> digits
        }
        val parsed = expanded.toLong(16)
        return if (expanded.length == 6) (0xFF000000L or parsed).toInt() else parsed.toInt()
    }

    fun color(hex: String?, fallback: String = "#00A88F"): Int = try {
        if (!hex.isNullOrEmpty() && hex.startsWith("#")) parseHexColor(hex)
        else parseHexColor(fallback)
    } catch (_: Exception) {
        parseHexColor(fallback)
    }
}
