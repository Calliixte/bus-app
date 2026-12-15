package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetAppearanceTest {
    private val white = 0xFFFFFFFF.toInt()

    @Test
    fun `normalize accepte uniquement les modes connus`() {
        assertEquals(WidgetAppearance.CLASSIC, WidgetAppearance.normalize(0))
        assertEquals(WidgetAppearance.GLASS, WidgetAppearance.normalize(1))
        assertEquals(WidgetAppearance.GLASS_LIGHT, WidgetAppearance.normalize(2))
        assertEquals(WidgetAppearance.TRANSPARENT, WidgetAppearance.normalize(3))
        assertEquals(WidgetAppearance.CLASSIC, WidgetAppearance.normalize(-1))
        assertEquals(WidgetAppearance.CLASSIC, WidgetAppearance.normalize(4))
        assertEquals(WidgetAppearance.CLASSIC, WidgetAppearance.normalize(99))
    }

    @Test
    fun `texte blanc et transparence suivent le mode normalise`() {
        assertFalse(WidgetAppearance.usesWhiteText(WidgetAppearance.CLASSIC))
        assertFalse(WidgetAppearance.usesWhiteText(99))
        assertTrue(WidgetAppearance.usesWhiteText(WidgetAppearance.GLASS))
        assertTrue(WidgetAppearance.usesWhiteText(WidgetAppearance.GLASS_LIGHT))
        assertTrue(WidgetAppearance.usesWhiteText(WidgetAppearance.TRANSPARENT))

        for (mode in listOf(0, 1, 2, 99)) assertFalse(WidgetAppearance.isTransparent(mode))
        assertTrue(WidgetAppearance.isTransparent(WidgetAppearance.TRANSPARENT))
    }

    @Test
    fun `layouts racine, hero, secondaire, ligne et tuiles`() {
        assertEquals(R.layout.widget_bus, WidgetAppearance.rootLayout(false, 0))
        assertEquals(R.layout.widget_bus_cover, WidgetAppearance.rootLayout(true, 0))
        assertEquals(R.layout.widget_bus, WidgetAppearance.rootLayout(false, 1))
        assertEquals(R.layout.widget_bus_cover, WidgetAppearance.rootLayout(true, 1))
        assertEquals(R.layout.widget_bus_transparent, WidgetAppearance.rootLayout(false, 3))
        assertEquals(R.layout.widget_bus_cover_transparent, WidgetAppearance.rootLayout(true, 3))
        assertEquals(R.layout.widget_bus, WidgetAppearance.rootLayout(false, 99))
        assertEquals(R.layout.widget_bus_cover, WidgetAppearance.rootLayout(true, 99))

        for (mode in listOf(0, 1, 2, 99)) {
            assertEquals(R.layout.widget_hero, WidgetAppearance.heroLayout(mode))
            assertEquals(R.layout.widget_hero, WidgetAppearance.heroLayout(mode, cover = true))
            assertEquals(R.layout.widget_secondary, WidgetAppearance.secondaryLayout(mode))
            assertEquals(R.layout.widget_secondary, WidgetAppearance.secondaryLayout(mode, cover = true))
            assertEquals(R.layout.widget_passage_row, WidgetAppearance.rowLayout(mode))
            assertEquals(R.layout.widget_passage_row, WidgetAppearance.rowLayout(mode, cover = true))
            assertEquals(R.layout.widget_stop_pair, WidgetAppearance.stopPairLayout(mode))
            assertEquals(R.layout.widget_stop_pair, WidgetAppearance.stopPairLayout(mode, cover = true))
        }
        assertEquals(R.layout.widget_hero_transparent, WidgetAppearance.heroLayout(3))
        assertEquals(R.layout.widget_hero_transparent_cover, WidgetAppearance.heroLayout(3, cover = true))
        assertEquals(R.layout.widget_secondary_transparent, WidgetAppearance.secondaryLayout(3))
        assertEquals(R.layout.widget_secondary_transparent_cover, WidgetAppearance.secondaryLayout(3, cover = true))
        assertEquals(R.layout.widget_passage_row_transparent, WidgetAppearance.rowLayout(3))
        assertEquals(R.layout.widget_passage_row_transparent_cover, WidgetAppearance.rowLayout(3, cover = true))
        assertEquals(R.layout.widget_stop_pair_cover, WidgetAppearance.stopPairLayout(3))
        assertEquals(R.layout.widget_stop_pair_cover, WidgetAppearance.stopPairLayout(3, cover = true))
    }

    @Test
    fun `fonds de racine, ligne, secondaire, hero et bouton icone`() {
        assertEquals(R.drawable.widget_screen_bg_transparent, WidgetAppearance.rootBackground(false, 3))
        assertEquals(R.drawable.widget_screen_bg_transparent, WidgetAppearance.rootBackground(true, 3))
        assertEquals(R.drawable.widget_screen_bg_glass, WidgetAppearance.rootBackground(false, 1))
        assertEquals(R.drawable.widget_screen_bg_cover_glass, WidgetAppearance.rootBackground(true, 1))
        assertEquals(R.drawable.widget_screen_bg_glass_light, WidgetAppearance.rootBackground(false, 2))
        assertEquals(R.drawable.widget_screen_bg_cover_glass_light, WidgetAppearance.rootBackground(true, 2))
        assertEquals(R.drawable.widget_screen_bg, WidgetAppearance.rootBackground(false, 0))
        assertEquals(R.drawable.widget_screen_bg_cover, WidgetAppearance.rootBackground(true, 0))
        assertEquals(R.drawable.widget_screen_bg, WidgetAppearance.rootBackground(false, 99))
        assertEquals(R.drawable.widget_screen_bg_cover, WidgetAppearance.rootBackground(true, 99))

        assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.rowBackground(3))
        assertEquals(R.drawable.widget_row_bg_glass, WidgetAppearance.rowBackground(1))
        assertEquals(R.drawable.widget_row_bg_glass_light, WidgetAppearance.rowBackground(2))
        assertEquals(R.drawable.widget_row_bg, WidgetAppearance.rowBackground(0))
        assertEquals(R.drawable.widget_row_bg, WidgetAppearance.rowBackground(99))

        assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.secondaryBackground(3))
        assertEquals(R.drawable.widget_card_bg_glass, WidgetAppearance.secondaryBackground(1))
        assertEquals(R.drawable.widget_card_bg_glass_light, WidgetAppearance.secondaryBackground(2))
        assertEquals(R.drawable.widget_card_bg, WidgetAppearance.secondaryBackground(0))
        assertEquals(R.drawable.widget_card_bg, WidgetAppearance.secondaryBackground(99))

        assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.heroBackground(3, true))
        assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.heroBackground(3, false))
        assertEquals(R.drawable.widget_hero_bg_hot, WidgetAppearance.heroBackground(0, true))
        assertEquals(R.drawable.widget_hero_bg, WidgetAppearance.heroBackground(0, false))
        assertEquals(R.drawable.widget_hero_bg_hot_glass_light, WidgetAppearance.heroBackground(2, true))
        assertEquals(R.drawable.widget_hero_bg_glass_light, WidgetAppearance.heroBackground(2, false))
        assertEquals(R.drawable.widget_hero_bg_hot_glass, WidgetAppearance.heroBackground(1, true))
        assertEquals(R.drawable.widget_hero_bg_glass, WidgetAppearance.heroBackground(1, false))
        assertEquals(R.drawable.widget_hero_bg_hot, WidgetAppearance.heroBackground(99, true))
        assertEquals(R.drawable.widget_hero_bg, WidgetAppearance.heroBackground(99, false))

        assertEquals(R.drawable.widget_icon_btn_transparent, WidgetAppearance.iconButtonBackground(3))
        assertEquals(R.drawable.widget_icon_btn_glass_light, WidgetAppearance.iconButtonBackground(2))
        assertEquals(R.drawable.widget_icon_btn_glass, WidgetAppearance.iconButtonBackground(1))
        assertEquals(R.drawable.widget_icon_btn_bg, WidgetAppearance.iconButtonBackground(0))
        assertEquals(R.drawable.widget_icon_btn_bg, WidgetAppearance.iconButtonBackground(99))
    }

    @Test
    fun `couleurs de texte et point live`() {
        assertEquals(WidgetFormat.INK, WidgetAppearance.primaryText(0))
        assertEquals(WidgetFormat.MUTE, WidgetAppearance.secondaryText(0))
        assertEquals(WidgetFormat.BRAND, WidgetAppearance.accentText(0))
        assertEquals(WidgetFormat.SOON, WidgetAppearance.urgentText(0))
        assertEquals(0x123456, WidgetAppearance.liveDot(0, 0x123456))
        assertEquals(0x123456, WidgetAppearance.liveDot(99, 0x123456))
        assertEquals(WidgetFormat.INK, WidgetAppearance.primaryText(99))
        assertEquals(WidgetFormat.MUTE, WidgetAppearance.secondaryText(99))
        assertEquals(WidgetFormat.BRAND, WidgetAppearance.accentText(99))
        assertEquals(WidgetFormat.SOON, WidgetAppearance.urgentText(99))

        for (mode in listOf(1, 2, 3)) {
            assertEquals(white, WidgetAppearance.primaryText(mode))
            assertEquals(white, WidgetAppearance.secondaryText(mode))
            assertEquals(white, WidgetAppearance.accentText(mode))
            assertEquals(white, WidgetAppearance.urgentText(mode))
            assertEquals(white, WidgetAppearance.liveDot(mode, 0x123456))
        }
    }
}
