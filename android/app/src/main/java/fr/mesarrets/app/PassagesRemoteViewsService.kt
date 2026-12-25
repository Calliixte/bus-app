package fr.mesarrets.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import android.view.View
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

/** Nombre de badges réellement dessinés avant le badge de dépassement « +N ». */
internal fun badgeSlotsShown(badges: List<WidgetStopBadge>, maxSlots: Int): List<WidgetStopBadge> =
    if (badges.size > maxSlots) badges.take(maxSlots - 1) else badges

/**
 * Badge « +N » du sélecteur : les emplacements sont des ImageView, donc le
 * surplus est dessiné en Bitmap comme les autres badges. Un setTextViewText
 * sur l'ImageView levait une ActionException côté hôte : la paire entière
 * était rejetée et restait bloquée sur la vue de chargement « Chargement… ».
 */
internal fun bindOverflowBadge(rv: RemoteViews, context: Context, viewId: Int, overflow: Int) {
    rv.setViewVisibility(viewId, View.VISIBLE)
    rv.setImageViewBitmap(
        viewId,
        BadgeRenderer.selectorPillBitmap(context, "+$overflow", "#2A3B45", "#FFFFFF")
    )
}

/**
 * Collection widget Android : une ListView scrollable verticalement, partagée
 * par tous les widgets et thèmes. Le prochain départ est toujours affiché
 * dans l'en-tête F1 : la liste commence au second passage (secondaire) puis
 * enchaîne les lignes 50 dp avec le compte à rebours à droite. En mode
 * sélection, chaque item contient deux grands carrés d'arrêts (variante C :
 * nom d'arrêt en titre, toutes les lignes en badges, direction seulement en
 * sous-ligne facultative) avec leurs propres fill-in intents.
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
        private var pickerOpen = false
        private var stopOptions: List<WidgetStopOption> = emptyList()
        private var selectedStopUid: String? = null
        private var glassMode = WidgetAppearance.TRANSPARENT

        private fun loadData() {
            pickerOpen = ConfigStore.isWidgetStopPickerOpen(context, appWidgetId)
            glassMode = ConfigStore.getWidgetGlassMode(context, appWidgetId)
            selectedStopUid = ConfigStore.getWidgetStopUid(context, appWidgetId)
            stopOptions = if (pickerOpen) {
                ConfigStore.getStopOptionsForWidget(context)
            } else {
                emptyList()
            }
            items = if (pickerOpen) emptyList() else WidgetPassagesStore.get(context, appWidgetId)
        }

        override fun onCreate() {
            loadData()
        }

        override fun onDataSetChanged() {
            loadData()
        }

        override fun onDestroy() {
            items = emptyList()
            stopOptions = emptyList()
        }

        override fun getCount(): Int = if (pickerOpen) {
            (stopOptions.size + 1) / 2
        } else {
            // Le prochain départ est déjà dans l'en-tête F1 : la liste commence
            // au second passage, pour tous les widgets.
            maxOf(0, items.size - 1)
        }

        override fun getViewAt(position: Int): RemoteViews {
            if (pickerOpen) {
                if (position < 0 || position >= getCount()) {
                    return RemoteViews(context.packageName, WidgetAppearance.stopPairLayout())
                }
                return buildStopPair(position)
            }
            val source = position + 1
            if (source < 1 || source >= items.size) {
                return RemoteViews(context.packageName, WidgetAppearance.rowLayout())
            }
            return if (source == 1) {
                buildSecondary(items[source], source)
            } else {
                buildRow(items[source], source)
            }
        }

        /** Secondaire 50 dp : le passage suivant, même poids de carte que les lignes. */
        private fun buildSecondary(a: Arrival, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, WidgetAppearance.secondaryLayout())
            val minutes = WidgetFormat.minutes(a.t)
            val soon = minutes in 0..3
            val (cd, showMotif) = WidgetFormat.coverCountdownParts(a.t)
            val badge = a.lineName.ifEmpty { "?" }

            rv.setInt(
                R.id.sec_root,
                "setBackgroundResource",
                WidgetAppearance.secondaryBackground(glassMode)
            )
            rv.setTextViewText(R.id.sec_cd, cd)
            rv.setViewVisibility(R.id.sec_cd_motif, if (showMotif) View.VISIBLE else View.GONE)
            rv.setTextColor(
                R.id.sec_cd,
                if (soon) WidgetAppearance.urgentText(glassMode)
                else WidgetAppearance.primaryText(glassMode)
            )
            rv.setTextViewText(R.id.sec_dest, "→ " + a.dest.ifEmpty { "—" })
            rv.setTextColor(R.id.sec_dest, WidgetAppearance.primaryText(glassMode))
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

        /** Ligne 50 dp : badge, destination, compte à rebours animé à droite. */
        private fun buildRow(a: Arrival, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, WidgetAppearance.rowLayout())
            val minutes = WidgetFormat.minutes(a.t)
            val soon = minutes in 0..3
            val (cd, showMotif) = WidgetFormat.coverCountdownParts(a.t)
            val badge = a.lineName.ifEmpty { "?" }

            rv.setInt(
                R.id.row_root,
                "setBackgroundResource",
                WidgetAppearance.rowBackground(glassMode)
            )
            rv.setTextViewText(R.id.row_dest, "→ " + a.dest.ifEmpty { "—" })
            rv.setTextColor(R.id.row_dest, WidgetAppearance.primaryText(glassMode))
            rv.setTextViewText(R.id.row_cd, cd)
            rv.setViewVisibility(R.id.row_cd_motif, if (showMotif) View.VISIBLE else View.GONE)
            rv.setTextColor(
                R.id.row_cd,
                when {
                    soon -> WidgetAppearance.urgentText(glassMode)
                    minutes > 20 -> WidgetAppearance.secondaryText(glassMode)
                    else -> WidgetAppearance.primaryText(glassMode)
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

        private data class StopTileIds(
            val root: Int,
            val direction: Int,
            val check: Int,
            val name: Int,
            val meta: Int,
            val badges: List<Int>,
            val badgeRows: List<Int>
        )

        /** Variante C : deux grands carrés par item de la ListView. */
        private fun buildStopPair(position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, WidgetAppearance.stopPairLayout())
            val left = stopOptions[position * 2]
            val right = stopOptions.getOrNull(position * 2 + 1)
            bindStopTile(
                rv,
                StopTileIds(
                    R.id.stop_left_root,
                    R.id.stop_left_direction,
                    R.id.stop_left_check,
                    R.id.stop_left_name,
                    R.id.stop_left_meta,
                    listOf(
                        R.id.stop_left_badge_1, R.id.stop_left_badge_2,
                        R.id.stop_left_badge_3, R.id.stop_left_badge_4,
                        R.id.stop_left_badge_5, R.id.stop_left_badge_6,
                        R.id.stop_left_badge_7, R.id.stop_left_badge_8
                    ),
                    listOf(R.id.stop_left_badges_row_1, R.id.stop_left_badges_row_2)
                ),
                left
            )
            bindStopTile(
                rv,
                StopTileIds(
                    R.id.stop_right_root,
                    R.id.stop_right_direction,
                    R.id.stop_right_check,
                    R.id.stop_right_name,
                    R.id.stop_right_meta,
                    listOf(
                        R.id.stop_right_badge_1, R.id.stop_right_badge_2,
                        R.id.stop_right_badge_3, R.id.stop_right_badge_4,
                        R.id.stop_right_badge_5, R.id.stop_right_badge_6,
                        R.id.stop_right_badge_7, R.id.stop_right_badge_8
                    ),
                    listOf(R.id.stop_right_badges_row_1, R.id.stop_right_badges_row_2)
                ),
                right
            )
            return rv
        }

        private fun bindStopTile(rv: RemoteViews, ids: StopTileIds, option: WidgetStopOption?) {
            if (option == null) {
                // INVISIBLE conserve la largeur de la seconde colonne sur une ligne impaire.
                rv.setViewVisibility(ids.root, View.INVISIBLE)
                return
            }

            val active = option.uid == selectedStopUid
            rv.setViewVisibility(ids.root, View.VISIBLE)
            rv.setInt(
                ids.root,
                "setBackgroundResource",
                if (active) R.drawable.widget_stop_tile_transparent_active_bg
                else R.drawable.widget_stop_tile_transparent_bg
            )
            rv.setViewVisibility(ids.check, if (active) View.VISIBLE else View.INVISIBLE)
            rv.setTextViewText(ids.name, option.name)
            rv.setTextViewText(ids.meta, option.meta)
            if (option.direction.isBlank()) {
                rv.setViewVisibility(ids.direction, View.GONE)
            } else {
                rv.setViewVisibility(ids.direction, View.VISIBLE)
                rv.setTextViewText(ids.direction, "→ ${option.direction}")
            }

            // Toutes les lignes tiennent sur deux rangées de 4 badges ; au-delà
            // de 8, le dernier emplacement affiche le surplus « +N ».
            val maxSlots = ids.badges.size
            val shown = if (option.badges.size > maxSlots) {
                badgeSlotsShown(option.badges, maxSlots)
            } else {
                option.badges
            }
            val overflow = option.badges.size - shown.size
            val rowHasBadge = BooleanArray(ids.badgeRows.size)
            ids.badges.forEachIndexed { index, badgeId ->
                when {
                    index < shown.size -> {
                        bindStopBadge(rv, badgeId, shown[index])
                        rowHasBadge[index / 4] = true
                    }
                    overflow > 0 && index == shown.size -> {
                        bindOverflowBadge(rv, context, badgeId, overflow)
                        rowHasBadge[index / 4] = true
                    }
                    else -> rv.setViewVisibility(badgeId, View.GONE)
                }
            }
            ids.badgeRows.forEachIndexed { rowIndex, rowId ->
                rv.setViewVisibility(rowId, if (rowHasBadge[rowIndex]) View.VISIBLE else View.GONE)
            }

            rv.setOnClickFillInIntent(
                ids.root,
                Intent().putExtra(Constants.EXTRA_TAB_UID, option.uid)
            )
            val linesText = option.badges.joinToString(", ") { it.label }
            val spokenParts = buildList {
                add(option.name)
                if (option.meta.isNotBlank()) add(option.meta)
                if (option.direction.isNotBlank()) add("direction ${option.direction}")
                if (linesText.isNotBlank()) add("lignes $linesText")
            }
            val spoken = spokenParts.joinToString(", ") +
                if (active) {
                    ", " + context.getString(R.string.widget_stop_option_active)
                } else {
                    ""
                }
            rv.setContentDescription(ids.root, spoken)
        }

        /** Badge de ligne du sélecteur : capsule F compacte (Bitmap). */
        private fun bindStopBadge(rv: RemoteViews, viewId: Int, badge: WidgetStopBadge) {
            val info = if (badge.lineId.isEmpty()) {
                null
            } else {
                Cache.peek<LineInfo>("line${badge.lineId}")
            }
            rv.setViewVisibility(viewId, View.VISIBLE)
            val bitmap = if (info == null) {
                BadgeRenderer.selectorPillBitmap(context, badge.label, "#2A3B45", "#FFFFFF")
            } else {
                BadgeRenderer.selectorPillBitmap(context, badge.label, info.color, info.text)
            }
            rv.setImageViewBitmap(viewId, bitmap)
        }

        /** Badge de ligne Bitmap : capsule F pour les départs suivants. */
        private fun bindBadge(
            rv: RemoteViews,
            viewId: Int,
            label: String,
            color: String,
            textColor: String
        ) {
            rv.setImageViewBitmap(viewId, BadgeRenderer.pillBitmap(context, label, color, textColor))
            rv.setContentDescription(viewId, context.getString(R.string.widget_line_badge_a11y, label))
        }

        override fun getLoadingView(): RemoteViews {
            if (ConfigStore.isWidgetStopPickerOpen(context, appWidgetId)) {
                return RemoteViews(context.packageName, WidgetAppearance.stopPairLayout())
            }
            return RemoteViews(context.packageName, WidgetAppearance.rowLayout()).apply {
                setInt(
                    R.id.row_root,
                    "setBackgroundResource",
                    WidgetAppearance.rowBackground(glassMode)
                )
                setImageViewBitmap(
                    R.id.row_badge,
                    BadgeRenderer.pillBitmap(context, "…", "#7E93A1", "#FFFFFF")
                )
                setTextViewText(R.id.row_dest, context.getString(R.string.widget_loading))
                setTextColor(R.id.row_dest, WidgetAppearance.secondaryText(glassMode))
                setTextViewText(R.id.row_cd, "")
                setViewVisibility(R.id.row_cd_motif, View.GONE)
            }
        }

        override fun getViewTypeCount(): Int = VIEW_TYPE_COUNT

        override fun getItemId(position: Int): Long =
            (if (pickerOpen) position else position + 1).toLong()

        override fun hasStableIds(): Boolean = false

        companion object {
            // Le RemoteViewsAdapter déduit le type de vue du layoutId de chaque
            // RemoteViews : secondaire, passage et paire d'arrêts.
            private const val VIEW_TYPE_COUNT = 3
        }
    }
}
