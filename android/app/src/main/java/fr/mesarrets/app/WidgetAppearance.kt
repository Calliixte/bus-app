package fr.mesarrets.app

import android.graphics.Color

/**
 * Per-widget surface choice. Translucent RemoteViews cannot blur the wallpaper.
 * TRANSPARENT removes the global surface and uses white text with a static XML
 * shadow; glass modes keep a dark tint, a thin rim and high-contrast foregrounds.
 */
object WidgetAppearance {
    const val CLASSIC = 0
    const val GLASS = 1
    const val GLASS_LIGHT = 2
    const val TRANSPARENT = 3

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
        TRANSPARENT -> R.drawable.widget_screen_bg_transparent
        GLASS -> if (cover) R.drawable.widget_screen_bg_cover_glass
        else R.drawable.widget_screen_bg_glass
        GLASS_LIGHT -> if (cover) R.drawable.widget_screen_bg_cover_glass_light
        else R.drawable.widget_screen_bg_glass_light
        else -> if (cover) R.drawable.widget_screen_bg_cover else R.drawable.widget_screen_bg
    }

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
