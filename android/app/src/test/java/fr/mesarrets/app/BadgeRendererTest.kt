package fr.mesarrets.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeRendererTest {
    @Test
    fun `le cache des badges est vide apres 240 entrees`() {
        assertFalse(BadgeRenderer.shouldClearBadgeCache(0))
        assertFalse(BadgeRenderer.shouldClearBadgeCache(240))
        assertTrue(BadgeRenderer.shouldClearBadgeCache(241))
        assertTrue(BadgeRenderer.shouldClearBadgeCache(1000))
    }
}
