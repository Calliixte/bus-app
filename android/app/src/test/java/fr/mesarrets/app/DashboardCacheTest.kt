package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardCacheTest {
    @Test
    fun `parseDashboardCache relit les donnees et l horodatage`() {
        val result = DashboardCache.parseDashboardCache(
            """{"stops":{"a":{"arrivals":[]}},"version":2}""",
            1_700_000_000_000L
        )
        val data = result.getJSONObject("data")
        assertEquals(2, data.getInt("version"))
        assertTrue(data.has("stops"))
        assertEquals(1_700_000_000_000L, result.getLong("at"))
    }

    @Test
    fun `parseDashboardCache retombe sur un objet vide si le stockage est invalide`() {
        for (raw in listOf(null, "", "{invalide", "[]")) {
            val result = DashboardCache.parseDashboardCache(raw, 0L)
            assertEquals(0, result.getJSONObject("data").length())
            assertEquals(0L, result.getLong("at"))
        }
        val withDate = DashboardCache.parseDashboardCache("{}", 42L)
        assertEquals(42L, withDate.getLong("at"))
    }
}
