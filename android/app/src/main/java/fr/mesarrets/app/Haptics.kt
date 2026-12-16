package fr.mesarrets.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Retours haptiques courts et cohérents pour les interactions importantes.
 * - TICK : navigation, ouverture de panneau, changement d'onglet ;
 * - CLICK : action confirmée (épingler, enregistrer, rafraîchir, sélectionner) ;
 * - HEAVY : action destructive ou échec.
 *
 * Le réglage système « Retour haptique » est respecté. Toute erreur du moteur
 * vibratoire est ignorée pour ne jamais bloquer l'action demandée.
 */
object Haptics {
    enum class Kind { TICK, CLICK, HEAVY }

    fun tick(context: Context) = perform(context, Kind.TICK)

    fun click(context: Context) = perform(context, Kind.CLICK)

    fun heavy(context: Context) = perform(context, Kind.HEAVY)

    fun perform(context: Context, kind: Kind) {
        if (!isEnabled(context)) return
        val vibrator = vibrator(context) ?: return
        try {
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val predefined = when (kind) {
                    Kind.TICK -> VibrationEffect.EFFECT_TICK
                    Kind.CLICK -> VibrationEffect.EFFECT_CLICK
                    Kind.HEAVY -> VibrationEffect.EFFECT_HEAVY_CLICK
                }
                vibrator.vibrate(VibrationEffect.createPredefined(predefined))
            } else {
                // API 26-28 : pas d'effets prédéfinis, on garde des impulsions
                // courtes et distinctes pour les trois niveaux.
                val duration = when (kind) {
                    Kind.TICK -> 8L
                    Kind.CLICK -> 16L
                    Kind.HEAVY -> 28L
                }
                val amplitude = when (kind) {
                    Kind.TICK -> 60
                    Kind.CLICK -> 140
                    Kind.HEAVY -> 210
                }
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            }
        } catch (_: Throwable) {
            // Moteur absent, restreint par le constructeur ou mode silencieux :
            // l'interaction doit continuer sans vibration.
        }
    }

    private fun isEnabled(context: Context): Boolean = try {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1
        ) != 0
    } catch (_: Throwable) {
        true
    }

    @Suppress("DEPRECATION")
    private fun vibrator(context: Context): Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }
}
