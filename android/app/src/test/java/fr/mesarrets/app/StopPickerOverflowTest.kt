package fr.mesarrets.app

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Régression : le badge « +N » du sélecteur remplit un emplacement ImageView.
 * Un setTextViewText sur cette ImageView faisait échouer l'application du
 * RemoteViews côté hôte, laissant la paire d'arrêts bloquée sur « Chargement… ».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
class StopPickerOverflowTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun `badge de surplus du selecteur s applique sur une ImageView`() {
        val rv = RemoteViews(context.packageName, R.layout.widget_stop_pair_cover)
        bindOverflowBadge(rv, context, R.id.stop_left_badge_8, 5)

        val view = rv.apply(context, FrameLayout(context))

        val badge = view.findViewById<ImageView>(R.id.stop_left_badge_8)
        assertEquals(View.VISIBLE, badge.visibility)
        assertNotNull(badge.drawable)
    }
}
