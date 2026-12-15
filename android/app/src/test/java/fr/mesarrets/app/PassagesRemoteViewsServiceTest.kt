package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassagesRemoteViewsServiceTest {
    private fun badges(count: Int): List<WidgetStopBadge> =
        (0 until count).map { WidgetStopBadge("L$it", "id$it", it % 2 == 0) }

    @Test
    fun `badgeSlotsShown garde tous les badges tant qu ils tiennent`() {
        val four = badges(4)
        assertEquals(four, badgeSlotsShown(four, 8))
        val eight = badges(8)
        assertEquals(eight, badgeSlotsShown(eight, 8))
        assertTrue(badgeSlotsShown(emptyList(), 8).isEmpty())
    }

    @Test
    fun `badgeSlotsShown reserve le dernier emplacement au surplus`() {
        val nine = badges(9)
        assertEquals(nine.take(7), badgeSlotsShown(nine, 8))
        assertEquals(nine.take(3), badgeSlotsShown(nine, 4))
        assertEquals(emptyList<WidgetStopBadge>(), badgeSlotsShown(badges(2), 1))
    }
}
