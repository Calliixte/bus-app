package fr.mesarrets.app

import android.content.Context
import org.json.JSONObject

/** Dernière réponse utile pour garder les horaires visibles hors ligne. */
object DashboardCache {
    private const val PREFS = "dashboard_cache"
    private const val KEY_DATA = "data_json"
    private const val KEY_SAVED_AT = "saved_at"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun parseDashboardCache(raw: String?, savedAt: Long): JSONObject {
        val data = try {
            JSONObject(raw ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
        return JSONObject().apply {
            put("data", data)
            put("at", savedAt)
        }
    }

    fun get(context: Context): JSONObject {
        val store = prefs(context)
        return parseDashboardCache(
            store.getString(KEY_DATA, "{}"),
            store.getLong(KEY_SAVED_AT, 0L)
        )
    }

    fun set(context: Context, data: JSONObject, savedAt: Long) {
        prefs(context).edit()
            .putString(KEY_DATA, data.toString())
            .putLong(KEY_SAVED_AT, savedAt)
            .apply()
    }
}
