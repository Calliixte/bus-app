package fr.mesarrets.app

import kotlin.math.abs
import kotlin.math.max

/**
 * Géométrie en L du FlexWindow : contenu principal au-dessus de la cutout et
 * petite zone exploitable en bas à gauche. Toutes les valeurs de sortie sont
 * exprimées en pixels CSS (équivalents aux dp avec une WebView à l'échelle 1).
 */
data class CoverGeometry(
    val enabled: Boolean,
    val windowWidth: Float = 0f,
    val windowHeight: Float = 0f,
    val dockWidth: Float = 0f,
    val cameraWidth: Float = 0f,
    val cameraHeight: Float = 0f,
    val cameraLeft: Float = 0f,
    val cameraTop: Float = 0f,
    val mainContentBottom: Float = 0f
) {
    companion object {
        @JvmStatic
        fun disabled(): CoverGeometry = CoverGeometry(enabled = false)
    }
}

object CoverWindowGeometry {
    private const val CAMERA_GAP_DP = 4f
    private const val EDGE_TOLERANCE_PX = 1

    /**
     * Le mode cover n'est activé que pour une cutout touchant les bords bas et
     * droit d'une activité plein écran sur un display secondaire. Toute autre
     * configuration retourne un layout standard, jamais une géométrie inventée.
     */
    @JvmStatic
    fun compute(
        isSecondaryDisplay: Boolean,
        isFullScreen: Boolean,
        windowLeft: Int,
        windowTop: Int,
        windowRight: Int,
        windowBottom: Int,
        cutoutLeft: Int?,
        cutoutTop: Int?,
        cutoutRight: Int?,
        cutoutBottom: Int?,
        density: Float
    ): CoverGeometry {
        if (!isSecondaryDisplay || !isFullScreen || density <= 0f) {
            return CoverGeometry.disabled()
        }
        if (cutoutLeft == null || cutoutTop == null || cutoutRight == null || cutoutBottom == null) {
            return CoverGeometry.disabled()
        }

        val windowWidthPx = windowRight - windowLeft
        val windowHeightPx = windowBottom - windowTop
        if (windowWidthPx <= 0 || windowHeightPx <= 0) return CoverGeometry.disabled()
        if (cutoutLeft < windowLeft || cutoutTop < windowTop ||
            cutoutRight > windowRight || cutoutBottom > windowBottom) {
            return CoverGeometry.disabled()
        }
        if (abs(cutoutRight - windowRight) > EDGE_TOLERANCE_PX ||
            abs(cutoutBottom - windowBottom) > EDGE_TOLERANCE_PX) {
            return CoverGeometry.disabled()
        }

        val dockWidthPx = cutoutLeft - windowLeft
        val cameraWidthPx = windowRight - cutoutLeft
        val cameraHeightPx = windowBottom - cutoutTop
        if (dockWidthPx <= 0 || cameraWidthPx <= 0 || cameraHeightPx <= 0) {
            return CoverGeometry.disabled()
        }

        val cameraTopDp = (cutoutTop - windowTop) / density
        return CoverGeometry(
            enabled = true,
            windowWidth = windowWidthPx / density,
            windowHeight = windowHeightPx / density,
            dockWidth = dockWidthPx / density,
            cameraWidth = cameraWidthPx / density,
            cameraHeight = cameraHeightPx / density,
            cameraLeft = (cutoutLeft - windowLeft) / density,
            cameraTop = cameraTopDp,
            mainContentBottom = max(0f, cameraTopDp - CAMERA_GAP_DP)
        )
    }
}
