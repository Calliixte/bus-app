package fr.mesarrets.app

import android.graphics.Color

/**
 * Per-widget surface choice. Toutes les apparences partagent désormais le même
 * design que « Transparent » : accueil dépoli (teinte/voile, brume, grain,
 * liseré), texte blanc gras à ombre, actions 48 dp sans contour, lignes sans
 * carte et, sur le cover, en-tête F1 + actions vectorielles One UI. Seul
 * l'arrière-plan de la racine change :
 * - CLASSIC : fond opaque sombre ;
 * - GLASS : verre fumé à 78 % ;
 * - GLASS_LIGHT : verre fin à 60 % ;
 * - TRANSPARENT : cover réellement transparent ; accueil teinté (#4D101820)
 *   pour activer le flou natif One UI 7+ (racine @android:id/background avec
 *   ColorDrawable semi-transparent, widgetStyle="colorful" + widgetSize).
 * Sur un autre lanceur, l'accueil transparent garde la teinte et l'overlay
 * sans flou. Le flou natif reste réservé à TRANSPARENT.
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

    /** Toutes les apparences partagent le texte blanc gras à ombre du design transparent. */
    @Suppress("UNUSED_PARAMETER")
    fun usesWhiteText(mode: Int): Boolean = true

    /** Le flou natif One UI et la racine non teintée restent propres à TRANSPARENT. */
    fun isTransparent(mode: Int): Boolean = normalize(mode) == TRANSPARENT

    /** Un seul layout d'accueil et un seul layout cover : seul le fond diffère. */
    @Suppress("UNUSED_PARAMETER")
    fun rootLayout(cover: Boolean, mode: Int): Int =
        if (cover) R.layout.widget_bus_cover_transparent else R.layout.widget_bus_transparent

    /**
     * Le cover utilise la famille système « sans-serif » : sur One UI 6+ elle
     * correspond à la police par défaut du Cover Screen. Les polices embarquées
     * (@font/) ne sont pas fiables dans les RemoteViews et il n'y a pas de
     * setTypeface, d'où les variantes XML dédiées au cover.
     */
    @Suppress("UNUSED_PARAMETER")
    fun heroLayout(mode: Int, cover: Boolean = false): Int =
        if (cover) R.layout.widget_hero_transparent_cover else R.layout.widget_hero_transparent

    @Suppress("UNUSED_PARAMETER")
    fun secondaryLayout(mode: Int, cover: Boolean = false): Int =
        if (cover) R.layout.widget_secondary_transparent_cover else R.layout.widget_secondary_transparent

    @Suppress("UNUSED_PARAMETER")
    fun rowLayout(mode: Int, cover: Boolean = false): Int =
        if (cover) R.layout.widget_passage_row_transparent_cover else R.layout.widget_passage_row_transparent

    /** Variante C « verre local » partagée par tous les thèmes (cover et accueil). */
    @Suppress("UNUSED_PARAMETER")
    fun stopPairLayout(mode: Int, cover: Boolean = false): Int =
        R.layout.widget_stop_pair_cover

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
    fun heroBackground(mode: Int, urgent: Boolean): Int = R.drawable.widget_row_bg_transparent

    @Suppress("UNUSED_PARAMETER")
    fun iconButtonBackground(mode: Int): Int = R.drawable.widget_icon_btn_transparent

    fun primaryText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.INK

    fun secondaryText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.MUTE

    /** Brand and urgency remain encoded by badges and dots in non-classic modes. */
    fun accentText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.BRAND

    fun urgentText(mode: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else WidgetFormat.SOON

    fun liveDot(mode: Int, classicColor: Int): Int =
        if (usesWhiteText(mode)) Color.WHITE else classicColor
}
