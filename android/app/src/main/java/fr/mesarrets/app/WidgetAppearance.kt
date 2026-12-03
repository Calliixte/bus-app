package fr.mesarrets.app

import android.graphics.Color

/**
 * Per-widget surface choice. Translucent RemoteViews cannot blur the wallpaper,
 * so glass modes use a dark tint, a thin rim and high-contrast foregrounds.
 */
object WidgetAppearance {
    const val CLASSIC = 0
    const val GLASS = 1
    const val GLASS_LIGHT = 2

    fun normalize(mode: Int): Int = when (mode) {
        GLASS, GLASS_LIGHT -> mode
        else -> CLASSIC
    }

    fun isGlass(mode: Int): Boolean = normalize(mode) != CLASSIC

    fun rootBackground(cover: Boolean, mode: Int): Int = when (normalize(mode)) {
        GLASS -> if (cover) R.drawable.widget_screen_bg_cover_glass
        else R.drawable.widget_screen_bg_glass
        GLASS_LIGHT -> if (cover) R.drawable.widget_screen_bg_cover_glass_light
        else R.drawable.widget_screen_bg_glass_light
        else -> if (cover) R.drawable.widget_screen_bg_cover else R.drawable.widget_screen_bg
    }

    fun rowBackground(mode: Int): Int = when (normalize(mode)) {
        GLASS -> R.drawable.widget_row_bg_glass
        GLASS_LIGHT -> R.drawable.widget_row_bg_glass_light
        else -> R.drawable.widget_row_bg
    }

    fun secondaryBackground(mode: Int): Int = when (normalize(mode)) {
        GLASS -> R.drawable.widget_card_bg_glass
        GLASS_LIGHT -> R.drawable.widget_card_bg_glass_light
        else -> R.drawable.widget_card_bg
    }

    fun heroBackground(mode: Int, urgent: Boolean): Int = when {
        normalize(mode) == CLASSIC && urgent -> R.drawable.widget_hero_bg_hot
        normalize(mode) == CLASSIC -> R.drawable.widget_hero_bg
        urgent && normalize(mode) == GLASS_LIGHT -> R.drawable.widget_hero_bg_hot_glass_light
        urgent -> R.drawable.widget_hero_bg_hot_glass
        normalize(mode) == GLASS_LIGHT -> R.drawable.widget_hero_bg_glass_light
        else -> R.drawable.widget_hero_bg_glass
    }

    fun iconButtonBackground(mode: Int): Int = when (normalize(mode)) {
        GLASS_LIGHT -> R.drawable.widget_icon_btn_glass_light
        GLASS -> R.drawable.widget_icon_btn_glass
        else -> R.drawable.widget_icon_btn_bg
    }

    fun primaryText(mode: Int): Int =
        if (isGlass(mode)) Color.WHITE else WidgetFormat.INK

    fun secondaryText(mode: Int): Int =
        if (isGlass(mode)) Color.WHITE else WidgetFormat.MUTE

    /** Brand and urgency remain encoded by badges, dots and card rims in glass mode. */
    fun accentText(mode: Int): Int =
        if (isGlass(mode)) Color.WHITE else WidgetFormat.BRAND

    fun urgentText(mode: Int): Int =
        if (isGlass(mode)) Color.WHITE else WidgetFormat.SOON

    fun liveDot(mode: Int, classicColor: Int): Int =
        if (isGlass(mode)) Color.WHITE else classicColor
}
