package fr.mesarrets.app

import android.appwidget.AppWidgetManager
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class BusWidgetProviderTest {
    @Test
    fun `resolveTargetWidgetIds cible un widget precis ou tous les widgets`() {
        val all = intArrayOf(3, 7)
        assertArrayEquals(intArrayOf(7), resolveTargetWidgetIds(7, all))
        assertArrayEquals(all, resolveTargetWidgetIds(AppWidgetManager.INVALID_APPWIDGET_ID, all))
        assertArrayEquals(intArrayOf(7), resolveTargetWidgetIds(7, intArrayOf()))
        assertArrayEquals(
            intArrayOf(),
            resolveTargetWidgetIds(AppWidgetManager.INVALID_APPWIDGET_ID, intArrayOf())
        )
    }
}
