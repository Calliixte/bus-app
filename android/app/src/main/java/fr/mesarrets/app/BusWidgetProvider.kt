package fr.mesarrets.app

import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Cible unique si l'intent désigne un widget, sinon tous les widgets du provider. */
internal fun resolveTargetWidgetIds(targetId: Int, allIds: IntArray): IntArray =
    if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) intArrayOf(targetId) else allIds

/**
 * Widget Android « Mes arrêts » v3 : miroir de l'interface interne (B1/B2)
 * recomposé pour le FlexWindow du Galaxy Z Flip 7.
 *
 * Le layout ne suppose aucune taille fixe : la racine est en match_parent et la
 * liste en weight 1, donc il remplit toute la surface que le host Samsung
 * alloue à l'emplacement 4 × 4 (demandé via targetCell dans le provider cover).
 * En-tête 48 dp (arrêt + ⇄/↻) puis collection scrollable : passages sur 2 h
 * (héros 80 dp, secondaire 48 dp, lignes 48 dp) ou sélecteur confort d'arrêts
 * (deux carrés de 158 dp par ligne). Le host Samsung encadre déjà la carte du
 * widget au-dessus de l'horloge et des caméras : la racine cover reste sans
 * padding, tandis que sa liste garde ses propres retraits pour les départs.
 */
open class BusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderWidgetImmediate(context, appWidgetManager, id)
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        executor.execute {
            try {
                for (id in appWidgetIds) {
                    updateWidgetInternal(appContext, appWidgetManager, id)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        // Un tap sur un contrôle du widget porte une URI mesarrets:// ; les
        // broadcasts internes (callback d'épinglage) n'ont pas de data.
        if (intent.data?.scheme == "mesarrets") {
            when (action) {
                Constants.ACTION_REFRESH_WIDGET,
                Constants.ACTION_CYCLE_QUAY,
                Constants.ACTION_SELECT_TAB -> Haptics.click(context)
                Constants.ACTION_TOGGLE_STOP_PICKER,
                Constants.ACTION_NEXT_STOP -> Haptics.tick(context)
            }
        }
        val mgr = AppWidgetManager.getInstance(context)
        val targetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )

        if (action == Constants.ACTION_CYCLE_QUAY) {
            // La découverte du quai opposé peut interroger le référentiel et
            // PRIM : tout le cycle se fait hors du thread principal.
            val allIds = getAllWidgetIds(context, mgr)
            val ids = resolveTargetWidgetIds(targetId, allIds)
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            executor.execute {
                try {
                    for (id in ids) {
                        ConfigStore.cycleNextQuayForWidget(appContext, id)
                    }
                    for (id in ids) {
                        renderWidgetImmediate(appContext, mgr, id, resetCollectionScroll = true)
                        updateWidgetInternal(appContext, mgr, id)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        if (
            action == Constants.ACTION_REFRESH_WIDGET ||
            action == Constants.ACTION_NEXT_STOP ||
            action == Constants.ACTION_TOGGLE_STOP_PICKER ||
            action == Constants.ACTION_SELECT_TAB
        ) {
            val allIds = getAllWidgetIds(context, mgr)
            val ids = resolveTargetWidgetIds(targetId, allIds)

            when (action) {
                Constants.ACTION_TOGGLE_STOP_PICKER -> {
                    for (id in ids) {
                        ConfigStore.setWidgetStopPickerOpen(
                            context,
                            id,
                            !ConfigStore.isWidgetStopPickerOpen(context, id)
                        )
                    }
                }
                Constants.ACTION_NEXT_STOP -> {
                    // Ancien PendingIntent éventuellement encore présent sur un host.
                    for (id in ids) {
                        ConfigStore.cycleNextStopForWidget(context, id)
                    }
                }
                Constants.ACTION_SELECT_TAB -> {
                    // Compatibilité avec les anciens widgets encore configurés
                    // avec les onglets ; la v3 passe par ⇄ et l'écran de config.
                    val tabUid = intent.getStringExtra(Constants.EXTRA_TAB_UID)
                    if (!tabUid.isNullOrEmpty()) {
                        for (id in ids) {
                            ConfigStore.selectTabForWidget(context, id, tabUid)
                        }
                    }
                }
                Constants.ACTION_REFRESH_WIDGET -> {
                    Cache.clearPrim()
                }
            }

            for (id in ids) {
                renderWidgetImmediate(
                    context,
                    mgr,
                    id,
                    resetCollectionScroll = action != Constants.ACTION_REFRESH_WIDGET
                )
            }

            val pendingResult = goAsync()
            val appContext = context.applicationContext
            executor.execute {
                try {
                    for (id in ids) {
                        updateWidgetInternal(appContext, mgr, id)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        renderWidgetImmediate(context, appWidgetManager, appWidgetId)
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        executor.execute {
            try {
                updateWidgetInternal(appContext, appWidgetManager, appWidgetId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            ConfigStore.removeWidgetStopUid(context, id)
            WidgetPassagesStore.remove(context, id)
        }
    }

    companion object {
        private const val TAG = "BusWidget"
        private val executor = Executors.newSingleThreadExecutor()
        private val PARIS_ZONE = ZoneId.of("Europe/Paris")
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(PARIS_ZONE)
        private const val HORIZON_SECONDS = 7200L

        // La racine cover n'a aucune marge : son layout place le titre et les
        // actions en haut, loin de l'horloge en bas, et applique les retraits
        // de la liste directement sur widget_list_box. L'accueil garde 12/8 dp.
        private const val PAD_SIDE_DP = 12
        private const val PAD_TOP_DP = 8
        private const val PAD_BOTTOM_COVER_DP = 0
        private const val PAD_BOTTOM_HOME_DP = 8
        private const val COVER_FULL_HEIGHT_MIN_DP = 300

        /** Hauteur réellement allouée par le host, en dp (0 si inconnue). */
        private fun allocatedHeightDp(mgr: AppWidgetManager, appWidgetId: Int): Int {
            val options = try {
                mgr.getAppWidgetOptions(appWidgetId)
            } catch (_: Throwable) {
                null
            } ?: return 0
            val min = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val max = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            return maxOf(min, max)
        }

        private fun logAllocatedSize(
            mgr: AppWidgetManager,
            appWidgetId: Int,
            cover: Boolean
        ) {
            try {
                val options = mgr.getAppWidgetOptions(appWidgetId)
                Log.i(
                    TAG,
                    "widget $appWidgetId cover=$cover " +
                        "host=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, -1)} " +
                        "min=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)}" +
                        "x${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)} " +
                        "max=${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)}" +
                        "x${options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)}"
                )
            } catch (_: Throwable) {
                // Le host ne fournit pas toujours les options.
            }
        }

        fun getAllWidgetIds(context: Context, mgr: AppWidgetManager): IntArray {
            val innerIds = mgr.getAppWidgetIds(ComponentName(context, BusWidgetProvider::class.java))
            val coverIds = mgr.getAppWidgetIds(ComponentName(context, CoverBusWidgetProvider::class.java))
            return (innerIds + coverIds).distinct().toIntArray()
        }

        fun getCoverWidgetIds(context: Context, mgr: AppWidgetManager): IntArray {
            return mgr.getAppWidgetIds(ComponentName(context, CoverBusWidgetProvider::class.java))
        }

        fun updateAllWidgets(context: Context, forceRefresh: Boolean = false) {
            val appContext = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appContext)
            val ids = getAllWidgetIds(appContext, mgr)
            if (forceRefresh) Cache.clearPrim()
            for (id in ids) {
                renderWidgetImmediate(appContext, mgr, id)
            }
            executor.execute {
                for (id in ids) {
                    updateWidgetInternal(appContext, mgr, id)
                }
            }
        }

        fun updateSingleWidget(context: Context, appWidgetId: Int, forceRefresh: Boolean = false) {
            val appContext = context.applicationContext
            val mgr = AppWidgetManager.getInstance(appContext)
            if (forceRefresh) Cache.clearPrim()
            renderWidgetImmediate(appContext, mgr, appWidgetId)
            executor.execute {
                updateWidgetInternal(appContext, mgr, appWidgetId)
            }
        }

        private fun buildActivityPendingIntent(
            context: Context,
            requestCode: Int,
            intent: Intent
        ): PendingIntent {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    val options = ActivityOptions.makeBasic()
                    try {
                        val m = ActivityOptions::class.java.getMethod(
                            "setPendingIntentCreatorBackgroundActivityStartMode",
                            Int::class.javaPrimitiveType
                        )
                        m.invoke(options, 1)
                    } catch (_: Throwable) {
                        // Ignoré
                    }
                    return PendingIntent.getActivity(context, requestCode, intent, flags, options.toBundle())
                } catch (_: Throwable) {
                    // Repli standard
                }
            }
            return PendingIntent.getActivity(context, requestCode, intent, flags)
        }

        private fun buildBroadcastPendingIntent(
            context: Context,
            targetProviderClass: Class<*>,
            appWidgetId: Int,
            action: String,
            extraTabUid: String? = null
        ): PendingIntent {
            val uriSuffix = extraTabUid ?: "main"
            val intent = Intent(context, targetProviderClass).apply {
                this.action = action
                data = Uri.parse("mesarrets://widget/$appWidgetId/$action/$uriSuffix")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                if (extraTabUid != null) {
                    putExtra(Constants.EXTRA_TAB_UID, extraTabUid)
                }
            }
            val reqCode = (appWidgetId.toString() + "|" + action + "|" + uriSuffix).hashCode()
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /**
         * Template mutable des carrés : chaque item ajoute son EXTRA_TAB_UID au
         * broadcast ACTION_SELECT_TAB, sans ouvrir d'activité sur le FlexWindow.
         */
        private fun buildStopPickerPendingIntent(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ): PendingIntent {
            val intent = Intent(context, providerClassFor(appWidgetManager, appWidgetId)).apply {
                action = Constants.ACTION_SELECT_TAB
                data = Uri.parse("mesarrets://widget/$appWidgetId/select-stop")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            return PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 7,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
        }

        /** Le widget de couverture a son propre receiver : les broadcasts doivent le cibler. */
        private fun providerClassFor(mgr: AppWidgetManager, appWidgetId: Int): Class<*> {
            val className = mgr.getAppWidgetInfo(appWidgetId)?.provider?.className
            return if (className == CoverBusWidgetProvider::class.java.name) {
                CoverBusWidgetProvider::class.java
            } else {
                BusWidgetProvider::class.java
            }
        }

        /**
         * Détecte le FlexWindow : le receiver cover dédié est la source fiable.
         * Les signaux secondaires servent au widget d'accueil que l'utilisateur
         * aurait ajouté sur le cover : un grand emplacement, ou un host qui
         * s'annonce keyguard (le cover Samsung rapporte cette catégorie) avec
         * une hauteur d'au moins 300 dp. Un widget 4 × 2 sur l'écran de
         * verrouillage interne reste trop court pour être confondu.
         */
        private fun isCoverWidget(
            mgr: AppWidgetManager,
            appWidgetId: Int
        ): Boolean {
            val providerName = try {
                mgr.getAppWidgetInfo(appWidgetId)?.provider?.className
            } catch (_: Throwable) {
                null
            }
            if (providerName == CoverBusWidgetProvider::class.java.name) return true
            val options = try {
                mgr.getAppWidgetOptions(appWidgetId)
            } catch (_: Throwable) {
                null
            } ?: return false
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val keyguardHost = options.getInt(
                AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, -1
            ) == AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
            return (minWidth >= 300 && minHeight >= 300) ||
                (keyguardHost && minHeight >= COVER_FULL_HEIGHT_MIN_DP)
        }

        /** Plein cadre sur le cover ; marges de carte conservées sur l'accueil. */
        private fun applyRootChrome(
            context: Context,
            views: RemoteViews,
            cover: Boolean,
            appWidgetId: Int,
            heightDp: Int
        ) {
            val density = context.resources.displayMetrics.density
            fun dp(value: Int) = (value * density).roundToInt()
            val fullCover = cover && heightDp !in 1 until COVER_FULL_HEIGHT_MIN_DP
            val appearance = ConfigStore.getWidgetGlassMode(context, appWidgetId)
            val sideDp = if (fullCover) 0 else PAD_SIDE_DP
            val topDp = if (fullCover) 0 else PAD_TOP_DP
            val bottomDp = if (fullCover) PAD_BOTTOM_COVER_DP else PAD_BOTTOM_HOME_DP
            val transparentHome = !cover && WidgetAppearance.isTransparent(appearance)
            if (cover) {
                // Le cover n'a pas de conteneur widget_content : son layout
                // porte les retraits de l'en-tête et de la liste. Le padding
                // racine ne sert qu'au repli d'une hauteur réduite.
                views.setViewPadding(
                    android.R.id.background,
                    dp(sideDp),
                    dp(topDp),
                    dp(sideDp),
                    dp(bottomDp)
                )
                // Toujours reposer le fond, y compris pour TRANSPARENT : depuis
                // que tous les thèmes partagent le même layout, le host peut
                // réutiliser la vue et conserver l'ancien fond opaque/verre.
                views.setInt(
                    android.R.id.background,
                    "setBackgroundResource",
                    WidgetAppearance.rootBackground(cover, appearance)
                )
            } else {
                // Padding porté par widget_content pour que l'overlay dépoli
                // couvre toute la surface, y compris sous les marges de la carte.
                views.setViewPadding(
                    R.id.widget_content,
                    dp(sideDp),
                    dp(topDp),
                    dp(sideDp),
                    dp(bottomDp)
                )
                if (transparentHome) {
                    // One UI 7+ floute le wallpaper derrière le widget lorsque la
                    // racine @android:id/background porte une couleur semi-transparente
                    // (alpha 1..254) et que le provider déclare widgetStyle/widgetSize.
                    views.setInt(
                        android.R.id.background,
                        "setBackgroundColor",
                        WidgetAppearance.transparentHomeTint()
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        // La teinte est une couleur plate pour le flou One UI : on
                        // demande au lanceur Android 12+ d'arrondir la surface du
                        // widget sur le rayon du liseré.
                        views.setViewOutlinePreferredRadius(
                            android.R.id.background,
                            WidgetAppearance.TRANSPARENT_HOME_RADIUS_DP,
                            TypedValue.COMPLEX_UNIT_DIP
                        )
                    }
                } else {
                    // Classique, verre fumé et verre fin ne changent que le fond
                    // de la racine : le design et l'overlay restent identiques.
                    views.setInt(
                        android.R.id.background,
                        "setBackgroundResource",
                        WidgetAppearance.rootBackground(cover, appearance)
                    )
                }
            }
            views.setTextColor(R.id.widget_empty, WidgetAppearance.secondaryText(appearance))
        }

        /** Titre compact : « Ratisbonne · Q3952 » pour distinguer deux quais au même arrêt. */
        private fun widgetTitle(stop: StopConfig): String {
            val base = ConfigStore.baseStopName(stop.name)
            val hint = stop.name.substringAfter(" (", "").removeSuffix(")").trim()
            val hintParts = hint.split(" ", limit = 2)
            val shortHint = when {
                hintParts.size == 2 && hintParts[0].equals("Quai", ignoreCase = true) ->
                    "Q" + hintParts[1].trim()
                hintParts.size == 2 && hintParts[0].equals("Voie", ignoreCase = true) ->
                    "V" + hintParts[1].trim()
                else -> ""
            }
            return if (shortHint.isNotEmpty() && base.isNotEmpty()) "$base · $shortHint" else base
        }

        /** Titre d'arrêt et actions : en-tête sur les deux layouts. */
        private fun bindHeader(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            views: RemoteViews,
            stop: StopConfig?,
            subtitle: String,
            liveDotColor: Int,
            nextArrival: Arrival? = null,
            cover: Boolean = false
        ) {
            val providerClass = providerClassFor(appWidgetManager, appWidgetId)

            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_REFRESH_WIDGET)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_switch,
                buildBroadcastPendingIntent(
                    context,
                    providerClass,
                    appWidgetId,
                    Constants.ACTION_TOGGLE_STOP_PICKER
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_quay,
                buildBroadcastPendingIntent(
                    context,
                    providerClass,
                    appWidgetId,
                    Constants.ACTION_CYCLE_QUAY
                )
            )

            val configWidgetIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                data = Uri.parse("mesarrets://config/$appWidgetId")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val configWidgetPending = buildActivityPendingIntent(
                context,
                appWidgetId * 10 + 4,
                configWidgetIntent
            )

            views.setOnClickPendingIntent(R.id.widget_title_box, configWidgetPending)

            val currentTitle = stop?.let { widgetTitle(it) } ?: context.getString(R.string.app_name)
            val pickerOpen = ConfigStore.isWidgetStopPickerOpen(context, appWidgetId)
            val optionCount = if (pickerOpen) ConfigStore.getStopOptionsForWidget(context).size else 0
            views.setTextViewText(
                R.id.widget_stop_name,
                if (pickerOpen) context.getString(R.string.widget_picker_title) else currentTitle
            )
            views.setTextViewText(
                R.id.widget_subtitle,
                if (pickerOpen) {
                    context.getString(R.string.widget_picker_subtitle, optionCount, currentTitle)
                } else {
                    subtitle
                }
            )
            val appearance = ConfigStore.getWidgetGlassMode(context, appWidgetId)
            views.setTextColor(R.id.widget_stop_name, WidgetAppearance.primaryText(appearance))
            views.setTextColor(
                R.id.widget_live_dot,
                if (pickerOpen) WidgetAppearance.liveDot(appearance, WidgetFormat.BRAND)
                else WidgetAppearance.liveDot(appearance, liveDotColor)
            )
            views.setTextColor(R.id.widget_subtitle, WidgetAppearance.secondaryText(appearance))
            // Tous les thèmes partagent le design du cover transparent : les
            // actions sont des ImageView vectorielles One UI (RemoteViews ne
            // pose pas de compound drawable sur un TextView).
            val oneuiCover = cover
            if (oneuiCover) {
                // Le cover transparent utilise des icônes vectorielles One UI :
                // RemoteViews ne peut pas poser de compound drawable sur un TextView.
                views.setImageViewResource(
                    R.id.widget_btn_switch,
                    if (pickerOpen) R.drawable.ic_oneui_close else R.drawable.ic_oneui_swap
                )
                views.setImageViewResource(R.id.widget_btn_quay, R.drawable.ic_oneui_direction)
                views.setImageViewResource(R.id.widget_btn_refresh, R.drawable.ic_oneui_refresh)
            } else {
                views.setTextViewText(R.id.widget_btn_switch, if (pickerOpen) "×" else "⇄")
                views.setTextColor(
                    R.id.widget_btn_switch,
                    if (pickerOpen) WidgetFormat.color("#04110E") else WidgetAppearance.primaryText(appearance)
                )
                views.setTextColor(R.id.widget_btn_refresh, WidgetAppearance.primaryText(appearance))
            }
            views.setInt(
                R.id.widget_btn_switch,
                "setBackgroundResource",
                if (pickerOpen) R.drawable.widget_icon_btn_active_bg
                else WidgetAppearance.iconButtonBackground(appearance)
            )
            views.setInt(
                R.id.widget_btn_refresh,
                "setBackgroundResource",
                WidgetAppearance.iconButtonBackground(appearance)
            )
            views.setInt(
                R.id.widget_btn_quay,
                "setBackgroundResource",
                WidgetAppearance.iconButtonBackground(appearance)
            )
            views.setContentDescription(
                R.id.widget_btn_quay,
                context.getString(R.string.widget_cycle_quay)
            )
            views.setContentDescription(
                R.id.widget_btn_switch,
                context.getString(
                    if (pickerOpen) R.string.widget_close_stop_picker else R.string.widget_switch_stop
                )
            )
            views.setContentDescription(
                R.id.widget_title_box,
                context.getString(R.string.widget_title_action) + " — " + currentTitle
            )

            // Cover F1 (tous thèmes) : le prochain passage devient l'en-tête.
            if (cover) {
                views.setViewVisibility(R.id.widget_live_dot, View.GONE)
                views.setTextViewTextSize(
                    R.id.widget_stop_name,
                    TypedValue.COMPLEX_UNIT_SP,
                    10f
                )
                views.setTextViewTextSize(
                    R.id.widget_subtitle,
                    TypedValue.COMPLEX_UNIT_SP,
                    11f
                )
                views.setTextColor(R.id.widget_glance_value, WidgetAppearance.primaryText(appearance))
                if (nextArrival == null) {
                    views.setViewVisibility(R.id.widget_glance_badge, View.GONE)
                    views.setTextViewText(R.id.widget_glance_value, "—")
                    views.setViewVisibility(R.id.widget_glance_unit, View.GONE)
                    views.setTextViewTextSize(
                        R.id.widget_glance_value,
                        TypedValue.COMPLEX_UNIT_SP,
                        22f
                    )
                } else {
                    val (value, unit) = WidgetFormat.glanceParts(nextArrival.t)
                    views.setViewVisibility(R.id.widget_glance_badge, View.VISIBLE)
                    views.setTextViewText(R.id.widget_glance_value, value)
                    // L'apostrophe est remplacée par la Virgule tracée écho animée.
                    // Le ProgressBar porte déjà l'indeterminateDrawable dans le
                    // layout : sa visibilité suffit à lancer / arrêter la boucle.
                    views.setViewVisibility(
                        R.id.widget_glance_unit,
                        if (unit == "'") View.VISIBLE else View.GONE
                    )
                    views.setTextViewTextSize(
                        R.id.widget_glance_value,
                        TypedValue.COMPLEX_UNIT_SP,
                        if (value == "À quai") 22f else if (unit == "'") 48f else 36f
                    )
                    val lineLabel = nextArrival.lineName.ifEmpty {
                        nextArrival.line.ifEmpty { "?" }
                    }
                    // Prochain départ : badge « B · Arrondi » (carré 40 dp, rayon 12 dp).
                    views.setImageViewBitmap(
                        R.id.widget_glance_badge,
                        BadgeRenderer.headerBitmap(
                            context,
                            lineLabel,
                            nextArrival.lineColor,
                            nextArrival.lineText
                        )
                    )
                    views.setContentDescription(
                        R.id.widget_glance_badge,
                        context.getString(R.string.widget_line_badge_a11y, lineLabel)
                    )
                    if (!pickerOpen && nextArrival.dest.isNotEmpty()) {
                        views.setTextViewText(R.id.widget_subtitle, "→ ${nextArrival.dest}")
                    }
                }
            }
        }

        /**
         * Alimente la collection ListView : données persistées, adapter
         * RemoteViewsService, empty view et template de clic.
         * Le provider a déjà fait le réseau sur son executor avant d'appeler ceci.
         */
        private fun bindCollection(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            views: RemoteViews,
            rows: List<Arrival>,
            message: String?,
            rowPending: PendingIntent,
            emptyPending: PendingIntent,
            resetScroll: Boolean = false
        ) {
            val pickerOpen = ConfigStore.isWidgetStopPickerOpen(context, appWidgetId)
            if (!pickerOpen) {
                // Ouvrir le sélecteur ne doit jamais écraser la dernière timeline
                // persistée avec un cache mémoire vide ou une erreur réseau.
                WidgetPassagesStore.set(context, appWidgetId, rows)
            }
            views.setTextViewText(
                R.id.widget_empty,
                if (pickerOpen && ConfigStore.getStopOptionsForWidget(context).isEmpty()) {
                    context.getString(R.string.widget_empty_no_stop)
                } else {
                    message ?: context.getString(R.string.widget_empty_no_passage)
                }
            )
            views.setOnClickPendingIntent(R.id.widget_empty, emptyPending)

            val cover = isCoverWidget(appWidgetManager, appWidgetId)
            // Tous les thèmes du cover affichent le prochain passage dans
            // l'en-tête F1 : le héros n'est plus répété dans la liste.
            val skipHero = !pickerOpen && cover
            val adapterIntent = Intent(context, PassagesRemoteViewsService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(Constants.EXTRA_SKIP_HERO, skipHero)
                putExtra(Constants.EXTRA_COVER, cover)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.widget_passages_list, adapterIntent)
            views.setEmptyView(R.id.widget_passages_list, R.id.widget_empty)
            views.setPendingIntentTemplate(
                R.id.widget_passages_list,
                if (pickerOpen) {
                    buildStopPickerPendingIntent(context, appWidgetManager, appWidgetId)
                } else {
                    rowPending
                }
            )
            if (resetScroll) {
                // Seul un changement de mode ou d'arrêt revient en haut ; un refresh
                // ne déplace jamais la liste pendant que l'utilisateur la parcourt.
                views.setScrollPosition(R.id.widget_passages_list, 0)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_passages_list)
        }

        /** Template de clic des lignes : OBLIGATOIREMENT mutable pour les fillInIntent. */
        private fun buildRowPendingIntent(context: Context, appWidgetId: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 9,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )

        private fun liveDotColor(rows: List<Arrival>): Int = when {
            rows.isEmpty() -> WidgetFormat.MUTE
            WidgetFormat.isSoon(rows.first().t) -> WidgetFormat.SOON
            else -> WidgetFormat.BRAND
        }

        private fun subtitleWithCount(context: Context, rows: List<Arrival>, nowHm: String, endHm: String) =
            if (rows.isEmpty()) {
                context.getString(R.string.widget_subtitle_horizon, nowHm, endHm)
            } else {
                context.getString(R.string.widget_subtitle_count, rows.size, nowHm, endHm)
            }

        private fun renderWidgetImmediate(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            resetCollectionScroll: Boolean = false
        ) {
            try {
                val cover = isCoverWidget(appWidgetManager, appWidgetId)
                val appearance = ConfigStore.getWidgetGlassMode(context, appWidgetId)
                val views = RemoteViews(
                    context.packageName,
                    WidgetAppearance.rootLayout(cover, appearance)
                )
                val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
                val apiKey = ConfigStore.getApiKey(context)
                val now = Instant.now()
                val nowHm = TIME_FMT.format(now)
                val endHm = TIME_FMT.format(now.plusSeconds(HORIZON_SECONDS))

                logAllocatedSize(appWidgetManager, appWidgetId, cover)
                applyRootChrome(
                    context,
                    views,
                    cover,
                    appWidgetId,
                    allocatedHeightDp(appWidgetManager, appWidgetId)
                )

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    data = Uri.parse("mesarrets://open/$appWidgetId")
                }
                val openAppPending = buildActivityPendingIntent(context, appWidgetId * 10 + 3, openAppIntent)
                val refreshPending = buildBroadcastPendingIntent(
                    context,
                    providerClassFor(appWidgetManager, appWidgetId),
                    appWidgetId,
                    Constants.ACTION_REFRESH_WIDGET
                )

                val rows: List<Arrival>
                val message: String?
                val subtitle: String
                when {
                    stop == null -> {
                        rows = emptyList()
                        message = context.getString(R.string.widget_empty_no_stop)
                        subtitle = context.getString(R.string.widget_subtitle_no_stop)
                    }
                    apiKey.isEmpty() -> {
                        rows = emptyList()
                        message = context.getString(R.string.widget_empty_no_key)
                        subtitle = context.getString(R.string.widget_subtitle_no_key)
                    }
                    else -> {
                        val cached = StopsService.peekDeparturesForWidget(stop.uid)
                        rows = if (
                            cached == null || (cached.error != null && cached.arrivals.isEmpty())
                        ) {
                            // Le cache PRIM vit en mémoire : après une mort du process
                            // ou hors ligne, la dernière timeline persistée reste le repli.
                            WidgetPassagesStore.get(context, appWidgetId)
                        } else {
                            cached.arrivals
                        }
                        message = when {
                            cached == null -> context.getString(R.string.widget_empty_loading)
                            cached.error != null -> cached.error
                            rows.isEmpty() -> context.getString(R.string.widget_empty_no_passage)
                            else -> null
                        }
                        subtitle = when {
                            cached == null -> context.getString(
                                R.string.widget_subtitle_loading,
                                nowHm,
                                endHm
                            )
                            cached.error != null -> context.getString(R.string.widget_subtitle_error)
                            else -> subtitleWithCount(context, rows, nowHm, endHm)
                        }
                    }
                }

                bindHeader(
                    context = context,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = appWidgetId,
                    views = views,
                    stop = stop,
                    subtitle = subtitle,
                    liveDotColor = liveDotColor(rows),
                    nextArrival = rows.firstOrNull(),
                    cover = cover
                )

                bindCollection(
                    context = context,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = appWidgetId,
                    views = views,
                    rows = rows,
                    message = message,
                    rowPending = buildRowPendingIntent(context, appWidgetId, openAppIntent),
                    emptyPending = if (stop == null || apiKey.isEmpty()) openAppPending else refreshPending,
                    resetScroll = resetCollectionScroll
                )
            } catch (_: Throwable) {
                // Ignore
            }
        }

        private fun updateWidgetInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            try {
                updateWidgetInternalBody(context, appWidgetManager, appWidgetId)
            } catch (_: Throwable) {
                // Ne jamais laisser tomber le worker de l'executor : repli sur le rendu immédiat.
                try {
                    renderWidgetImmediate(context, appWidgetManager, appWidgetId)
                } catch (_: Throwable) {
                    // Ignore
                }
            }
        }

        private fun updateWidgetInternalBody(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val cover = isCoverWidget(appWidgetManager, appWidgetId)
            val appearance = ConfigStore.getWidgetGlassMode(context, appWidgetId)
            // Précharge les lignes de tous les arrêts (cache 24 h, 2 requêtes
            // Open Data au total) pour que le sélecteur affiche « nom + toutes
            // les lignes » sans réseau dans la factory RemoteViews.
            ConfigStore.prefetchStopOptionLines(context)
            val views = RemoteViews(
                context.packageName,
                WidgetAppearance.rootLayout(cover, appearance)
            )
            val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
            val apiKey = ConfigStore.getApiKey(context)

            if (stop == null || apiKey.isEmpty()) {
                renderWidgetImmediate(context, appWidgetManager, appWidgetId)
                return
            }

            val result = try {
                StopsService.departuresForWidget(context, stop, apiKey)
            } catch (e: Exception) {
                StopDepartureResult(error = e.message ?: "Erreur réseau")
            }

            val latestStop = ConfigStore.resolveStopForWidget(context, appWidgetId)
            if (latestStop != null && latestStop.uid != stop.uid) {
                return
            }

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                data = Uri.parse("mesarrets://open/$appWidgetId")
            }
            val refreshPending = buildBroadcastPendingIntent(
                context,
                providerClassFor(appWidgetManager, appWidgetId),
                appWidgetId,
                Constants.ACTION_REFRESH_WIDGET
            )

            val now = Instant.now()
            val nowHm = TIME_FMT.format(now)
            val endHm = TIME_FMT.format(now.plusSeconds(HORIZON_SECONDS))
            logAllocatedSize(appWidgetManager, appWidgetId, cover)
            applyRootChrome(
                context,
                views,
                cover,
                appWidgetId,
                allocatedHeightDp(appWidgetManager, appWidgetId)
            )

            val subtitle = when {
                result.error != null -> context.getString(R.string.widget_subtitle_error)
                else -> subtitleWithCount(context, result.arrivals, nowHm, endHm)
            }
            val rows = if (result.error != null && result.arrivals.isEmpty()) {
                // Une fermeture du sélecteur peut finir avant cette réponse réseau.
                // Ne jamais remplacer la dernière timeline valide par une erreur vide.
                WidgetPassagesStore.get(context, appWidgetId)
            } else {
                result.arrivals
            }
            bindHeader(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                views = views,
                stop = stop,
                subtitle = subtitle,
                liveDotColor = liveDotColor(rows),
                nextArrival = rows.firstOrNull(),
                cover = cover
            )
            bindCollection(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                views = views,
                rows = rows,
                message = result.error
                    ?: if (result.arrivals.isEmpty()) {
                        context.getString(R.string.widget_empty_no_passage)
                    } else {
                        null
                    },
                rowPending = buildRowPendingIntent(context, appWidgetId, openAppIntent),
                emptyPending = refreshPending
            )
        }
    }
}
