package fr.mesarrets.app

import android.graphics.Color

/**
 * Apparence de chaque widget. Tous les widgets (accueil et cover) et tous les
 * thèmes partagent exactement le même layout et la même structure : en-tête F1
 * avec badge, compte à rebours animé et trois actions vectorielles, puis
 * timeline et sélecteur identiques. Seuls les éléments esthétiques varient ici :
 * - fond de racine selon le thème (opaque, verre fumé 78 %, verre fin 60 %,
 *   transparent) et selon le host (accueil ou cover) ;
 * - sur l'accueil transparent uniquement, la racine porte la teinte 30 %
 *   (#4D101820) qui active le flou natif One UI 7+ ; le cover reste réellement
 *   transparent ;
 * - le voile dépoli est propre à l'accueil (visibilité posée par le provider).
 * Les textes restent blancs à ombre dans tous les thèmes.
 */
object WidgetAppearance {
    const val CLASSIC = 0
    const val GLASS = 1
    const val GLASS_LIGHT = 2
    const val TRANSPARENT = 3

    /**
     * Teinte de l'accueil transparent : alpha 77 (30 %), dans la plage 1..254
     * exigée par One UI Home pour activer le flou natif. Le fond est assez
     * sombre pour garder le texte blanc lisible sur un wallpaper clair.
     */
    const val TRANSPARENT_HOME_TINT = 0x4D101820

    /** Rayon des coins du voile dépoli, aligné sur le liseré du drawable. */
    const val TRANSPARENT_HOME_RADIUS_DP = 24f

    fun normalize(mode: Int): Int = when (mode) {
        GLASS, GLASS_LIGHT, TRANSPARENT -> mode
        else -> CLASSIC
    }

    /** Toutes les apparences partagent le texte blanc gras à ombre. */
    @Suppress("UNUSED_PARAMETER")
    fun usesWhiteText(mode: Int): Boolean = true

    /** Le flou natif One UI et la racine non teintée restent propres à TRANSPARENT. */
    fun isTransparent(mode: Int): Boolean = normalize(mode) == TRANSPARENT

    /** Un seul layout racine pour les deux formats de widget et tous les thèmes. */
    fun rootLayout(): Int = R.layout.widget_bus_transparent

    /** Un seul layout pour le second passage, partagé par tous les widgets. */
    fun secondaryLayout(): Int = R.layout.widget_secondary_transparent

    /** Un seul layout pour les lignes de passage, partagé par tous les widgets. */
    fun rowLayout(): Int = R.layout.widget_passage_row_transparent

    /** Variante C « verre local » partagée par tous les widgets et thèmes. */
    fun stopPairLayout(): Int = R.layout.widget_stop_pair_cover

    /** Seule la ressource de fond de la racine diffère d'une apparence à l'autre. */
    fun rootBackground(cover: Boolean, mode: Int): Int = when (normalize(mode)) {
        // L'accueil transparent ne passe pas par cette ressource : applyRootChrome
        // pose une couleur semi-transparente pour activer le flou natif One UI.
        TRANSPARENT -> R.drawable.widget_screen_bg_transparent
        GLASS -> if (cover) R.drawable.widget_screen_bg_cover_glass
        else R.drawable.widget_screen_bg_glass
        GLASS_LIGHT -> if (cover) R.drawable.widget_screen_bg_cover_glass_light
        else R.drawable.widget_screen_bg_glass_light
        else -> if (cover) R.drawable.widget_screen_bg_cover else R.drawable.widget_screen_bg
    }

    /** Teinte semi-transparente de l'accueil transparent, lue par One UI Home. */
    fun transparentHomeTint(): Int = TRANSPARENT_HOME_TINT

    @Suppress("UNUSED_PARAMETER")
    fun rowBackground(mode: Int): Int = R.drawable.widget_row_bg_transparent

    @Suppress("UNUSED_PARAMETER")
    fun secondaryBackground(mode: Int): Int = R.drawable.widget_row_bg_transparent

    @Suppress("UNUSED_PARAMETER")
    fun iconButtonBackground(mode: Int): Int = R.drawable.widget_icon_btn_transparent

    fun primaryText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.INK

    fun secondaryText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.MUTE

    fun accentText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.BRAND

    fun urgentText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.SOON
}
