package fr.mesarrets.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.RemoteViewsService.RemoteViewsFactory

/**
 * Données de la timeline « 2 prochaines heures » du widget, par appWidgetId.
 *
 * Persistées dans SharedPreferences : Android peut tuer le process de l'appli
 * puis réinflater le widget, la documentation « collection widgets » précise
 * qu'on ne peut pas compter sur une donnée uniquement en mémoire. La factory
 * relit donc ce stockage dans onDataSetChanged(), sans aucun réseau.
 */
object WidgetPassagesStore {
    private const val PREFS = "widget_passages"
    private const val KEY_PREFIX = "rows_"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun set(context: Context, appWidgetId: Int, data: List<Arrival>) {
        val arr = JSONArray()
        data.forEach { arr.put(it.toJson()) }
        // commit() : écriture disque synchrone, petite charge (< 30 lignes),
        // pour que les données survivent à une mort immédiate du process.
        prefs(context).edit().putString(KEY_PREFIX + appWidgetId, arr.toString()).commit()
    }

    fun get(context: Context, appWidgetId: Int): List<Arrival> {
        val raw = prefs(context).getString(KEY_PREFIX + appWidgetId, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { Arrival.fromJson(it) }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun remove(context: Context, appWidgetId: Int) {
        prefs(context).edit().remove(KEY_PREFIX + appWidgetId).commit()
    }
}

/**
 * Collection widget Android : une ListView scrollable verticalement dans le widget
 * de l'écran externe (FlexWindow). Le Code Lab Samsung Flex Window implémente le
 * même principe ; les swipes horizontaux restent gérés par le lanceur de couverture.
 */
class PassagesRemoteViewsService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val id = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        return PassagesFactory(applicationContext, id)
    }

    private class PassagesFactory(
        private val context: Context,
        private val appWidgetId: Int
    ) : RemoteViewsFactory {

        private var items: List<Arrival> = emptyList()

        override fun onCreate() {
            items = WidgetPassagesStore.get(context, appWidgetId)
        }

        override fun onDataSetChanged() {
            items = WidgetPassagesStore.get(context, appWidgetId)
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_passage_row)
            if (position < 0 || position >= items.size) return rv

            val a = items[position]
            val (cd, imminent) = WidgetFormat.countdown(a.t)
            val min = WidgetFormat.minutes(a.t)
            val soon = imminent || (min in 0..4)

            rv.setTextViewText(R.id.row_hm, WidgetFormat.hm(a.t))
            rv.setTextViewText(R.id.row_dest, a.dest.ifEmpty { "—" })
            rv.setTextViewText(R.id.row_cd, cd)
            rv.setTextColor(
                R.id.row_cd,
                when {
                    soon -> WidgetFormat.SOON
                    min > 20 -> WidgetFormat.MUTE
                    else -> WidgetFormat.INK
                }
            )
            rv.setInt(
                R.id.row_cd,
                "setBackgroundResource",
                if (soon) R.drawable.widget_cd_soon_bg else R.drawable.widget_cd_pill_bg
            )

            rv.setTextViewText(R.id.row_badge, a.lineName.ifEmpty { "?" })
            rv.setInt(R.id.row_badge, "setBackgroundColor", WidgetFormat.color(a.lineColor))
            rv.setTextColor(R.id.row_badge, WidgetFormat.color(a.lineText, "#FFFFFF"))
            rv.setTextColor(
                R.id.row_dot,
                if (position == 0) WidgetFormat.SOON
                else WidgetFormat.color(a.lineColor, "#00D4B4")
            )

            // Un seul template de PendingIntent pour toute la collection : chaque ligne
            // n'ajoute que sa position via un fillInIntent (documenté par Android).
            rv.setOnClickFillInIntent(
                R.id.row_root,
                Intent().putExtra(Constants.EXTRA_PASSAGE_POSITION, position)
            )
            return rv
        }

        override fun getLoadingView(): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_passage_row).apply {
                setTextViewText(R.id.row_hm, "")
                setTextViewText(R.id.row_badge, "…")
                setTextViewText(R.id.row_dest, "")
                setTextViewText(R.id.row_cd, "…")
            }

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long = position.toLong()

        override fun hasStableIds(): Boolean = false
    }
}
