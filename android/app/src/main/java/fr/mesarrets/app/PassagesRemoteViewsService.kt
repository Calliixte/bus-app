package fr.mesarrets.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import android.widget.RemoteViewsService.RemoteViewsFactory
import java.util.Locale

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
 * Collection widget Android : une ListView scrollable verticalement dans le
 * widget FlexWindow. Trois types de vues hétérogènes composent la même
 * hiérarchie que l'écran interne : héros (item 0), secondaire (item 1),
 * puis lignes compactes.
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
            if (position < 0 || position >= items.size) {
                return RemoteViews(context.packageName, R.layout.widget_passage_row)
            }
            return when (position) {
                POSITION_HERO -> buildHero(items[position], position)
                POSITION_SECONDARY -> buildSecondary(items[position], position)
                else -> buildRow(items[position], position)
            }
        }

        /** Héros 80 dp : même focus block que B1/B2, Now Bar absorbée. */
        private fun buildHero(a: Arrival, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_hero)
            val minutes = WidgetFormat.minutes(a.t)
            val due = minutes <= 0
            val soon = minutes in 0..3
            val (cd, _) = WidgetFormat.countdown(a.t)
            val badge = a.lineName.ifEmpty { "?" }
            val dest = a.dest.ifEmpty { "—" }
            val label = if (due) {
                context.getString(R.string.widget_hero_dock)
            } else {
                context.getString(R.string.widget_hero_next)
            }.uppercase(Locale.FRANCE)

            rv.setTextViewText(R.id.hero_cd, cd)
            rv.setTextViewText(R.id.hero_hm, WidgetFormat.hm(a.t))
            rv.setTextViewText(R.id.hero_meta, "$label · $badge")
            rv.setTextViewText(
                R.id.hero_dest,
                if (due) {
                    "→ $dest · " + context.getString(R.string.widget_hero_leave_now)
                } else {
                    "→ $dest"
                }
            )
            bindBadge(rv, R.id.hero_badge, badge, a.lineColor, a.lineText)

            if (soon) {
                rv.setInt(R.id.hero_root, "setBackgroundResource", R.drawable.widget_hero_bg_hot)
                rv.setTextColor(R.id.hero_cd, WidgetFormat.SOON)
                rv.setTextColor(R.id.hero_meta, WidgetFormat.SOON)
                rv.setTextColor(R.id.hero_dot, WidgetFormat.SOON)
            } else {
                rv.setInt(R.id.hero_root, "setBackgroundResource", R.drawable.widget_hero_bg)
                rv.setTextColor(R.id.hero_cd, WidgetFormat.INK)
                rv.setTextColor(R.id.hero_meta, WidgetFormat.BRAND)
                rv.setTextColor(R.id.hero_dot, WidgetFormat.BRAND)
            }

            rv.setOnClickFillInIntent(
                R.id.hero_root,
                Intent().putExtra(Constants.EXTRA_PASSAGE_POSITION, position)
            )
            val spoken = context.getString(
                R.string.widget_passage_a11y,
                badge,
                dest,
                cd,
                WidgetFormat.hm(a.t)
            )
            rv.setContentDescription(
                R.id.hero_root,
                if (due) spoken else context.getString(R.string.widget_a11y_next) + ". " + spoken
            )
            return rv
        }

        /** Secondaire 48 dp : le passage suivant, même poids de carte que les lignes. */
        private fun buildSecondary(a: Arrival, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_secondary)
            val minutes = WidgetFormat.minutes(a.t)
            val soon = minutes in 0..3
            val (cd, _) = WidgetFormat.countdown(a.t)
            val badge = a.lineName.ifEmpty { "?" }

            rv.setTextViewText(R.id.sec_cd, cd)
            rv.setTextColor(R.id.sec_cd, if (soon) WidgetFormat.SOON else WidgetFormat.INK)
            rv.setTextViewText(R.id.sec_dest, "→ " + a.dest.ifEmpty { "—" })
            rv.setTextViewText(R.id.sec_hm, WidgetFormat.hm(a.t))
            bindBadge(rv, R.id.sec_badge, badge, a.lineColor, a.lineText)

            rv.setOnClickFillInIntent(
                R.id.sec_root,
                Intent().putExtra(Constants.EXTRA_PASSAGE_POSITION, position)
            )
            rv.setContentDescription(
                R.id.sec_root,
                context.getString(
                    R.string.widget_passage_a11y,
                    badge,
                    a.dest.ifEmpty { "—" },
                    cd,
                    WidgetFormat.hm(a.t)
                )
            )
            return rv
        }

        /** Ligne 48 dp : heure, badge, destination, countdown. */
        private fun buildRow(a: Arrival, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_passage_row)
            val minutes = WidgetFormat.minutes(a.t)
            val soon = minutes in 0..3
            val (cd, _) = WidgetFormat.countdown(a.t)
            val badge = a.lineName.ifEmpty { "?" }

            rv.setTextViewText(R.id.row_hm, WidgetFormat.hm(a.t))
            rv.setTextViewText(R.id.row_dest, "→ " + a.dest.ifEmpty { "—" })
            rv.setTextViewText(R.id.row_cd, cd)
            rv.setTextColor(
                R.id.row_cd,
                when {
                    soon -> WidgetFormat.SOON
                    minutes > 20 -> WidgetFormat.MUTE
                    else -> WidgetFormat.INK
                }
            )
            bindBadge(rv, R.id.row_badge, badge, a.lineColor, a.lineText)

            rv.setOnClickFillInIntent(
                R.id.row_root,
                Intent().putExtra(Constants.EXTRA_PASSAGE_POSITION, position)
            )
            rv.setContentDescription(
                R.id.row_root,
                context.getString(
                    R.string.widget_passage_a11y,
                    badge,
                    a.dest.ifEmpty { "—" },
                    cd,
                    WidgetFormat.hm(a.t)
                )
            )
            return rv
        }

        private fun bindBadge(
            rv: RemoteViews,
            viewId: Int,
            label: String,
            color: String,
            textColor: String
        ) {
            rv.setTextViewText(viewId, label)
            rv.setInt(viewId, "setBackgroundColor", WidgetFormat.color(color))
            rv.setTextColor(viewId, WidgetFormat.color(textColor, "#FFFFFF"))
        }

        override fun getLoadingView(): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget_passage_row).apply {
                setTextViewText(R.id.row_hm, "")
                setTextViewText(R.id.row_badge, "…")
                setInt(R.id.row_badge, "setBackgroundColor", WidgetFormat.MUTE)
                setTextViewText(R.id.row_dest, context.getString(R.string.widget_loading))
                setTextViewText(R.id.row_cd, "")
            }

        override fun getViewTypeCount(): Int = VIEW_TYPE_COUNT

        override fun getItemId(position: Int): Long = position.toLong()

        override fun hasStableIds(): Boolean = false

        companion object {
            // Le RemoteViewsAdapter déduit le type de vue du layoutId de chaque
            // RemoteViews : 3 layouts distincts = 3 types, pas de getItemViewType.
            private const val POSITION_HERO = 0
            private const val POSITION_SECONDARY = 1
            private const val VIEW_TYPE_COUNT = 3
        }
    }
}
