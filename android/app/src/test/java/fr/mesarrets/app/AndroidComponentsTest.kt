package fr.mesarrets.app

import android.content.Context
import android.content.ContextWrapper
import android.os.Vibrator
import android.provider.Settings
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Intégrations Android testées avec Robolectric (SDK 28, densité mdpi). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
class AndroidComponentsTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    @Test
    fun `BadgeRenderer hero utilise une largeur minimale de 26 dp`() {
        val bitmap = BadgeRenderer.heroBitmap(context, "", "#112233", "#ffffff")
        assertEquals(26, bitmap.width)
        assertEquals(18, bitmap.height)
    }

    @Test
    fun `updateFromJson enregistre la cle API fournie`() {
        ConfigStore.updateFromJson(context, JSONObject().put("apiKey", "secret-123"))
        assertEquals("secret-123", ConfigStore.getApiKey(context))
    }

    @Test
    fun `DashboardCache relit les donnees stockees sous la cle data_json`() {
        context.getSharedPreferences("dashboard_cache", Context.MODE_PRIVATE)
            .edit()
            .putString("data_json", """{"stops":{"x":1}}""")
            .putLong("saved_at", 1_234L)
            .commit()

        val cached = DashboardCache.get(context)
        assertEquals(1_234L, cached.getLong("at"))
        assertEquals(1, cached.getJSONObject("data").getJSONObject("stops").getInt("x"))
    }

    @Test
    fun `Haptics ne vibre pas si le moteur n a pas de vibrateur`() {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        Settings.System.putInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        shadowOf(vibrator).setHasVibrator(false)

        Haptics.perform(context, Haptics.Kind.CLICK)

        assertFalse(shadowOf(vibrator).isVibrating)
    }

    @Test
    fun `Haptics reste actif si le reglage systeme est illisible`() {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val unreadableSettings = object : ContextWrapper(context) {
            override fun getContentResolver() = throw SecurityException("reglage indisponible")
        }

        Haptics.perform(unreadableSettings, Haptics.Kind.CLICK)

        assertTrue(shadowOf(vibrator).isVibrating)
    }
}
