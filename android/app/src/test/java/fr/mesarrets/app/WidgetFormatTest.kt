package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WidgetFormatTest {
    private fun inSeconds(seconds: Long): String =
        Instant.now().plusSeconds(seconds).toString()

    @Test
    fun `hm convertit en heure de Paris et tolere les dates invalides`() {
        assertEquals("12:30", WidgetFormat.hm("2026-01-15T11:30:00Z"))
        assertEquals("13:05", WidgetFormat.hm("2026-01-15T12:05:00Z"))
        assertEquals("12:05", WidgetFormat.hm("2026-07-15T10:05:00Z"))
        assertEquals("", WidgetFormat.hm("pas-une-date"))
    }

    @Test
    fun `countdown couvre a quai, minutes, seuil urgent et heures`() {
        assertEquals("À quai" to true, WidgetFormat.countdown(inSeconds(-30)))
        assertEquals("À quai" to true, WidgetFormat.countdown(inSeconds(-180)))
        assertEquals("2 min" to true, WidgetFormat.countdown(inSeconds(2 * 60 + 20)))
        assertEquals("3 min" to true, WidgetFormat.countdown(inSeconds(3 * 60 + 20)))
        assertEquals("4 min" to false, WidgetFormat.countdown(inSeconds(4 * 60 + 20)))
        assertEquals("59 min" to false, WidgetFormat.countdown(inSeconds(59 * 60 + 20)))
        assertEquals("1h00" to false, WidgetFormat.countdown(inSeconds(60 * 60 + 20)))
        assertEquals("1h05" to false, WidgetFormat.countdown(inSeconds(65 * 60 + 20)))
        assertEquals("?" to false, WidgetFormat.countdown("invalide"))
    }

    @Test
    fun `minutes arrondit et renvoie moins un en cas d erreur`() {
        assertEquals(2L, WidgetFormat.minutes(inSeconds(2 * 60 + 20)))
        assertEquals(0L, WidgetFormat.minutes(inSeconds(10)))
        assertEquals(-1L, WidgetFormat.minutes("invalide"))
    }

    @Test
    fun `glanceParts bascule apostrophe, heure puis format heures minutes`() {
        assertEquals("À quai" to "", WidgetFormat.glanceParts(inSeconds(-30)))
        assertEquals("5" to "'", WidgetFormat.glanceParts(inSeconds(5 * 60 + 20)))
        assertEquals("30" to "'", WidgetFormat.glanceParts(inSeconds(30 * 60 + 20)))
        val at31 = inSeconds(31 * 60 + 20)
        assertEquals(WidgetFormat.hm(at31) to "", WidgetFormat.glanceParts(at31))
        assertEquals("1 h 00" to "", WidgetFormat.glanceParts(inSeconds(60 * 60 + 20)))
        assertEquals("1 h 05" to "", WidgetFormat.glanceParts(inSeconds(65 * 60 + 20)))
        assertEquals("À quai" to "", WidgetFormat.glanceParts("invalide"))
    }

    @Test
    fun `coverCountdown et coverCountdownParts respectent le seuil de 30 minutes`() {
        assertEquals("À quai", WidgetFormat.coverCountdown(inSeconds(-30)))
        assertEquals("30'", WidgetFormat.coverCountdown(inSeconds(30 * 60 + 20)))
        val at31 = inSeconds(31 * 60 + 20)
        assertEquals(WidgetFormat.hm(at31), WidgetFormat.coverCountdown(at31))
        assertEquals("À quai", WidgetFormat.coverCountdown("invalide"))

        assertEquals("À quai" to false, WidgetFormat.coverCountdownParts(inSeconds(-30)))
        assertEquals("1" to true, WidgetFormat.coverCountdownParts(inSeconds(60 + 20)))
        assertEquals("30" to true, WidgetFormat.coverCountdownParts(inSeconds(30 * 60 + 20)))
        assertEquals(WidgetFormat.hm(at31) to false, WidgetFormat.coverCountdownParts(at31))
        assertEquals("À quai" to false, WidgetFormat.coverCountdownParts("invalide"))
    }

    @Test
    fun `isSoon est vrai uniquement de zero a trois minutes`() {
        assertTrue(WidgetFormat.isSoon(inSeconds(10)))
        assertTrue(WidgetFormat.isSoon(inSeconds(3 * 60 + 20)))
        assertFalse(WidgetFormat.isSoon(inSeconds(4 * 60 + 20)))
        assertFalse(WidgetFormat.isSoon(inSeconds(-120)))
        assertFalse(WidgetFormat.isSoon("invalide"))
    }

    @Test
    fun `couleurs ARGB et repli sont parses sans Android`() {
        assertEquals(0xFFFF6B4A.toInt(), WidgetFormat.SOON)
        assertEquals(0xFFEEF4F7.toInt(), WidgetFormat.INK)
        assertEquals(0xFF7E93A1.toInt(), WidgetFormat.MUTE)
        assertEquals(0xFF00D4B4.toInt(), WidgetFormat.BRAND)

        assertEquals(0xFFFF00AA.toInt(), WidgetFormat.color("#FF00AA"))
        assertEquals(0x80112233.toInt(), WidgetFormat.color("#80112233"))
        assertEquals(0xFFFF00AA.toInt(), WidgetFormat.color("#F0A"))
        assertEquals(0x88FF00AA.toInt(), WidgetFormat.color("#8F0A"))
        assertEquals(0xFF00A88F.toInt(), WidgetFormat.color(null))
        assertEquals(0xFF00A88F.toInt(), WidgetFormat.color(""))
        assertEquals(0xFF00A88F.toInt(), WidgetFormat.color("FF00AA"))
        assertEquals(0xFF00A88F.toInt(), WidgetFormat.color("#12"))
        assertEquals(0xFF00A88F.toInt(), WidgetFormat.color("#GGGGGG"))
        assertEquals(0xFF112233.toInt(), WidgetFormat.color("mauvais", "#112233"))
        assertEquals(0xFF445566.toInt(), WidgetFormat.color("#1234567", "#445566"))
    }
}
