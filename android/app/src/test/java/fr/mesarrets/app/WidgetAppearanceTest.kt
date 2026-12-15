package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetAppearanceTest {
    private val white = 0xFFFFFFFF.toInt()
    private val allModes = listOf(
        WidgetAppearance.CLASSIC,
        WidgetAppearance.GLASS,
        WidgetAppearance.GLASS_LIGHT,
        WidgetAppearance.TRANSPARENT,
        99
    )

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
    fun `tous les themes partagent le texte blanc et seul TRANSPARENT active le flou`() {
        for (mode in allModes) {
            assertTrue(WidgetAppearance.usesWhiteText(mode))
        }
        for (mode in listOf(0, 1, 2, 99, -1)) {
            assertFalse(WidgetAppearance.isTransparent(mode))
        }
        assertTrue(WidgetAppearance.isTransparent(WidgetAppearance.TRANSPARENT))
    }

    @Test
    fun `layouts identiques pour tous les themes avec seule difference cover`() {
        for (mode in allModes) {
            assertEquals(R.layout.widget_bus_transparent, WidgetAppearance.rootLayout(false, mode))
            assertEquals(R.layout.widget_bus_cover_transparent, WidgetAppearance.rootLayout(true, mode))

            assertEquals(R.layout.widget_hero_transparent, WidgetAppearance.heroLayout(mode))
            assertEquals(
                R.layout.widget_hero_transparent_cover,
                WidgetAppearance.heroLayout(mode, cover = true)
            )
            assertEquals(R.layout.widget_secondary_transparent, WidgetAppearance.secondaryLayout(mode))
            assertEquals(
                R.layout.widget_secondary_transparent_cover,
                WidgetAppearance.secondaryLayout(mode, cover = true)
            )
            assertEquals(R.layout.widget_passage_row_transparent, WidgetAppearance.rowLayout(mode))
            assertEquals(
                R.layout.widget_passage_row_transparent_cover,
                WidgetAppearance.rowLayout(mode, cover = true)
            )
            assertEquals(R.layout.widget_stop_pair_cover, WidgetAppearance.stopPairLayout(mode))
            assertEquals(
                R.layout.widget_stop_pair_cover,
                WidgetAppearance.stopPairLayout(mode, cover = true)
            )
        }
    }

    @Test
    fun `seul le fond de racine differe selon le theme`() {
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

        for (mode in allModes) {
            assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.rowBackground(mode))
            assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.secondaryBackground(mode))
            assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.heroBackground(mode, true))
            assertEquals(R.drawable.widget_row_bg_transparent, WidgetAppearance.heroBackground(mode, false))
            assertEquals(R.drawable.widget_icon_btn_transparent, WidgetAppearance.iconButtonBackground(mode))
        }
    }

    @Test
    fun `couleurs de texte et point live blancs pour tous les themes`() {
        for (mode in allModes) {
            assertEquals(white, WidgetAppearance.primaryText(mode))
            assertEquals(white, WidgetAppearance.secondaryText(mode))
            assertEquals(white, WidgetAppearance.accentText(mode))
            assertEquals(white, WidgetAppearance.urgentText(mode))
            assertEquals(white, WidgetAppearance.liveDot(mode, 0x123456))
        }
    }
}
