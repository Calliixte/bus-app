package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstantsTest {
    @Test
    fun `les durees de cache correspondent aux contrats attendus`() {
        assertEquals(30_000L, Constants.PRIM_CACHE_TTL_MS)
        assertEquals(86_400_000L, Constants.LINE_CACHE_TTL_MS)
        assertEquals(86_400_000L, Constants.ZONE_CACHE_TTL_MS)
        assertEquals(60_000L, Constants.DIRS_CACHE_TTL_MS)
        assertEquals(
            "https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring",
            Constants.PRIM_BASE_URL
        )
        assertEquals(
            "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/",
            Constants.OPEN_DATA_BASE_URL
        )
    }

    @Test
    fun `les arrets par defaut sont valides et exploitables`() {
        val stops = ConfigStore.parseStops(Constants.DEFAULT_STOPS_JSON)
        assertEquals(3, stops.size)
        assertEquals("muts1juy", stops[0].uid)
        assertEquals("C01622", stops[0].line)
        assertEquals("Bus", stops[0].mode)
        assertEquals("muts1z5p", stops[2].uid)
        assertTrue(stops[2].ref.contains("StopArea"))
    }

    @Test
    fun `les actions et extras sont stables pour les intents du widget`() {
        assertEquals("fr.mesarrets.app.ACTION_REFRESH_WIDGET", Constants.ACTION_REFRESH_WIDGET)
        assertEquals("fr.mesarrets.app.ACTION_NEXT_STOP", Constants.ACTION_NEXT_STOP)
        assertEquals("fr.mesarrets.app.ACTION_TOGGLE_STOP_PICKER", Constants.ACTION_TOGGLE_STOP_PICKER)
        assertEquals("fr.mesarrets.app.ACTION_CYCLE_QUAY", Constants.ACTION_CYCLE_QUAY)
        assertEquals("fr.mesarrets.app.ACTION_SELECT_TAB", Constants.ACTION_SELECT_TAB)
        assertEquals("extra_stop_uid", Constants.EXTRA_STOP_UID)
        assertEquals("extra_tab_uid", Constants.EXTRA_TAB_UID)
        assertEquals("extra_passage_position", Constants.EXTRA_PASSAGE_POSITION)
        assertEquals("extra_skip_hero", Constants.EXTRA_SKIP_HERO)
        assertEquals("extra_cover", Constants.EXTRA_COVER)
    }
}
