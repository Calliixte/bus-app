package fr.mesarrets.app

import android.graphics.Color

/**
 * Per-widget surface choice. Translucent RemoteViews cannot blur the wallpaper
 * themselves. On One UI 7+, the Samsung launcher blurs the wallpaper behind a
 * widget when the root view carries @android:id/background, its background is a
 * semi-transparent ColorDrawable (alpha 1..254), and the provider declares
 * widgetStyle="colorful" + widgetSize. TRANSPARENT uses that native blur on the
 * home screen, with a local frosted overlay (haze, grain, rim) and a dark tint;
 * the cover stays really clear. Other launchers fall back to the same tint and
 * overlay without blur. Glass modes keep a darker tint and high-contrast text.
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

    /** All non-classic appearances currently use opaque white foregrounds. */
    fun usesWhiteText(mode: Int): Boolean = normalize(mode) != CLASSIC

    fun isTransparent(mode: Int): Boolean = normalize(mode) == TRANSPARENT

    /** Separate themed layouts are required because RemoteViews cannot change text shadows. */
    fun rootLayout(cover: Boolean, mode: Int): Int = when {
        isTransparent(mode) && cover -> R.layout.widget_bus_cover_transparent
        isTransparent(mode) -> R.layout.widget_bus_transparent
        cover -> R.layout.widget_bus_cover
        else -> R.layout.widget_bus
    }

    /**
     * Le cover transparent utilise la famille système « sans-serif » : sur One
     * UI 6+ elle correspond à la police par défaut du Cover Screen. Les polices
     * embarquées (@font/) ne sont pas fiables dans les RemoteViews et il n'y a
     * pas de setTypeface, d'où des layouts XML dédiés au cover.
     */
    fun heroLayout(mode: Int, cover: Boolean = false): Int = when {
        isTransparent(mode) && cover -> R.layout.widget_hero_transparent_cover
        isTransparent(mode) -> R.layout.widget_hero_transparent
        else -> R.layout.widget_hero
    }

    fun secondaryLayout(mode: Int, cover: Boolean = false): Int = when {
        isTransparent(mode) && cover -> R.layout.widget_secondary_transparent_cover
        isTransparent(mode) -> R.layout.widget_secondary_transparent
        else -> R.layout.widget_secondary
    }

    fun rowLayout(mode: Int, cover: Boolean = false): Int = when {
        isTransparent(mode) && cover -> R.layout.widget_passage_row_transparent_cover
        isTransparent(mode) -> R.layout.widget_passage_row_transparent
        else -> R.layout.widget_passage_row
    }

    /**
     * Variante C « verre local » pour tous les widgets transparents (cover et
     * accueil) : les carrés ne reprennent plus le fond opaque du thème classique.
     */
    @Suppress("UNUSED_PARAMETER")
    fun stopPairLayout(mode: Int, cover: Boolean = false): Int =
        if (isTransparent(mode)) R.layout.widget_stop_pair_cover else R.layout.widget_stop_pair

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

    fun rowBackground(mode: Int): Int = when (normalize(mode)) {
        TRANSPARENT -> R.drawable.widget_row_bg_transparent
        GLASS -> R.drawable.widget_row_bg_glass
        GLASS_LIGHT -> R.drawable.widget_row_bg_glass_light
        else -> R.drawable.widget_row_bg
    }

    fun secondaryBackground(mode: Int): Int = when (normalize(mode)) {
        TRANSPARENT -> R.drawable.widget_row_bg_transparent
        GLASS -> R.drawable.widget_card_bg_glass
        GLASS_LIGHT -> R.drawable.widget_card_bg_glass_light
        else -> R.drawable.widget_card_bg
    }

    fun heroBackground(mode: Int, urgent: Boolean): Int = when {
        isTransparent(mode) -> R.drawable.widget_row_bg_transparent
        normalize(mode) == CLASSIC && urgent -> R.drawable.widget_hero_bg_hot
        normalize(mode) == CLASSIC -> R.drawable.widget_hero_bg
        urgent && normalize(mode) == GLASS_LIGHT -> R.drawable.widget_hero_bg_hot_glass_light
        urgent -> R.drawable.widget_hero_bg_hot_glass
        normalize(mode) == GLASS_LIGHT -> R.drawable.widget_hero_bg_glass_light
        else -> R.drawable.widget_hero_bg_glass
    }

    fun iconButtonBackground(mode: Int): Int = when (normalize(mode)) {
        TRANSPARENT -> R.drawable.widget_icon_btn_transparent
        GLASS_LIGHT -> R.drawable.widget_icon_btn_glass_light
        GLASS -> R.drawable.widget_icon_btn_glass
        else -> R.drawable.widget_icon_btn_bg
    }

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
