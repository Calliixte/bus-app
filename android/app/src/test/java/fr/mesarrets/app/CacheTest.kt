package fr.mesarrets.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class CacheTest {
    @Before
    fun setUp() {
        Cache.clear()
    }

    @After
    fun tearDown() {
        Cache.clear()
    }

    @Test
    fun `cached calcule une fois puis relit tant que le TTL est valide`() {
        var calls = 0
        val first = Cache.cached("k", 60_000L) { calls++; "valeur" }
        val second = Cache.cached("k", 60_000L) { calls++; "autre" }
        assertEquals("valeur", first)
        assertEquals("valeur", second)
        assertEquals(1, calls)
        assertNull(Cache.cached("autre-cle", 60_000L) { null })
    }

    @Test
    fun `un TTL nul ou expire recalcule la valeur`() {
        var calls = 0
        assertEquals(1, Cache.cached("ttl0", 0L) { ++calls })
        assertEquals(2, Cache.cached("ttl0", 0L) { ++calls })

        assertEquals("a", Cache.cached("court", 5L) { "a" })
        Thread.sleep(25)
        assertEquals("b", Cache.cached("court", 5L) { "b" })
    }

    @Test
    fun `peek lit une entree existante selon son age maximum`() {
        assertNull(Cache.peek<String>("absent"))
        Cache.cached("present", 60_000L) { "valeur" }
        assertEquals("valeur", Cache.peek<String>("present"))
        assertEquals("valeur", Cache.peek<String>("present", 60_000L))
        assertNull(Cache.peek<String>("present", -1L))
    }

    @Test
    fun `clearPrim conserve les entrees de lignes`() {
        Cache.cached("lineC01622", 60_000L) { "ligne" }
        Cache.cached("lineD", 60_000L) { "ligne2" }
        Cache.cached("prim|url", 60_000L) { "passage" }
        Cache.cached("refdirs|ref", 60_000L) { "directions" }
        Cache.cached("widget_dep|uid", 60_000L) { "widget" }

        Cache.clearPrim()

        assertEquals("ligne", Cache.peek<String>("lineC01622"))
        assertEquals("ligne2", Cache.peek<String>("lineD"))
        assertNull(Cache.peek<String>("prim|url"))
        assertNull(Cache.peek<String>("refdirs|ref"))
        assertNull(Cache.peek<String>("widget_dep|uid"))

        Cache.clear()
        assertNull(Cache.peek<String>("lineC01622"))
    }
}
