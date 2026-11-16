package fr.mesarrets.app

import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Widget Android « Mes arrêts — Glance timeline » : liste scrollable sur les 2
 * prochaines heures (collection widget ListView), compatible avec l'écran externe
 * FlexWindow du Galaxy Z Flip 7 (zone des caméras préservée, gestures One UI).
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
        val mgr = AppWidgetManager.getInstance(context)
        val targetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )

        // Repli sans geste : boutons ↑ / ⌄ de la timeline 2 h (pas de re-fetch réseau).
        if (action == Constants.ACTION_SCROLL_TOP || action == Constants.ACTION_SCROLL_NEXT) {
            if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                val rv = RemoteViews(context.packageName, R.layout.widget_bus)
                if (action == Constants.ACTION_SCROLL_TOP) {
                    rv.setScrollPosition(R.id.widget_passages_list, 0)
                } else {
                    rv.setRelativeScrollPosition(R.id.widget_passages_list, 3)
                }
                mgr.partiallyUpdateAppWidget(targetId, rv)
            }
            return
        }

        if (
            action == Constants.ACTION_REFRESH_WIDGET ||
            action == Constants.ACTION_NEXT_STOP ||
            action == Constants.ACTION_SELECT_TAB
        ) {
            val allIds = getAllWidgetIds(context, mgr)
            val ids = if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                intArrayOf(targetId)
            } else {
                allIds
            }

            when (action) {
                Constants.ACTION_NEXT_STOP -> {
                    for (id in ids) {
                        ConfigStore.cycleNextStopForWidget(context, id)
                    }
                }
                Constants.ACTION_SELECT_TAB -> {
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
                renderWidgetImmediate(context, mgr, id)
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
        private val executor = Executors.newSingleThreadExecutor()
        private val PARIS_ZONE = ZoneId.of("Europe/Paris")
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(PARIS_ZONE)

        private val COLOR_BG_DARK = android.graphics.Color.parseColor("#0C1216")
        private val COLOR_MUTE = WidgetFormat.MUTE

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

        /** Le widget de couverture a son propre receiver : les broadcasts doivent le cibler. */
        private fun providerClassFor(mgr: AppWidgetManager, appWidgetId: Int): Class<*> {
            val className = mgr.getAppWidgetInfo(appWidgetId)?.provider?.className
            return if (className == CoverBusWidgetProvider::class.java.name) {
                CoverBusWidgetProvider::class.java
            } else {
                BusWidgetProvider::class.java
            }
        }

        private fun attachInteractionsAndTabs(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            views: RemoteViews,
            currentStop: StopConfig?
        ) {
            val providerClass = providerClassFor(appWidgetManager, appWidgetId)

            views.setOnClickPendingIntent(
                R.id.widget_btn_refresh,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_REFRESH_WIDGET)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_switch,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_NEXT_STOP)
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
            views.setOnClickPendingIntent(R.id.widget_updated_at, configWidgetPending)

            val (visibleTabs, counterText) = ConfigStore.getVisibleTabsWindow(context, currentStop?.uid)
            val tabIds = intArrayOf(R.id.widget_tab_1, R.id.widget_tab_2, R.id.widget_tab_3)
            val currentStopUid = currentStop?.uid
            val currentBase = currentStop?.let { ConfigStore.baseStopName(it.name) } ?: ""

            views.setTextViewText(
                R.id.widget_updated_at,
                if (counterText.isNotEmpty()) "$counterText ▾" else "▾"
            )

            if (visibleTabs.isEmpty()) {
                views.setViewVisibility(R.id.widget_tab_1, View.VISIBLE)
                views.setTextViewText(R.id.widget_tab_1, currentBase.ifEmpty { "Mes arrêts" })
                views.setInt(R.id.widget_tab_1, "setBackgroundResource", R.drawable.widget_tab_active_bg)
                views.setTextColor(R.id.widget_tab_1, COLOR_BG_DARK)
                views.setOnClickPendingIntent(R.id.widget_tab_1, configWidgetPending)
                views.setViewVisibility(R.id.widget_tab_2, View.GONE)
                views.setViewVisibility(R.id.widget_tab_3, View.GONE)
            } else {
                for (i in tabIds.indices) {
                    val tabViewId = tabIds[i]
                    if (i < visibleTabs.size) {
                        val (tabUid, tabLabel) = visibleTabs[i]
                        val isTabActive = currentStopUid == tabUid
                        views.setViewVisibility(tabViewId, View.VISIBLE)
                        views.setTextViewText(tabViewId, tabLabel)
                        views.setInt(
                            tabViewId,
                            "setBackgroundResource",
                            if (isTabActive) R.drawable.widget_tab_active_bg else R.drawable.widget_btn_bg
                        )
                        views.setTextColor(tabViewId, if (isTabActive) COLOR_BG_DARK else COLOR_MUTE)

                        views.setOnClickPendingIntent(
                            tabViewId,
                            buildBroadcastPendingIntent(
                                context,
                                providerClass,
                                appWidgetId,
                                Constants.ACTION_SELECT_TAB,
                                extraTabUid = tabUid
                            )
                        )
                    } else {
                        views.setViewVisibility(tabViewId, View.GONE)
                    }
                }
            }
        }

        /**
         * Alimente la collection ListView : données en mémoire (WidgetPassagesStore),
         * adapter RemoteViewsService, empty view, template de clic et replis de scroll.
         * Le provider a déjà fait le réseau sur son executor avant d'appeler ceci.
         */
        @Suppress("DEPRECATION")
        private fun bindCollection(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            views: RemoteViews,
            rows: List<Arrival>,
            message: String?,
            rowPending: PendingIntent,
            emptyPending: PendingIntent
        ) {
            WidgetPassagesStore.set(context, appWidgetId, rows)
            val endHm = TIME_FMT.format(Instant.now().plusSeconds(7200))
            views.setTextViewText(R.id.widget_empty, message ?: "Aucun passage prévu sur les 2 h")
            views.setOnClickPendingIntent(R.id.widget_empty, emptyPending)
            views.setViewVisibility(R.id.widget_rail, if (rows.isEmpty()) View.GONE else View.VISIBLE)
            views.setViewVisibility(
                R.id.widget_scroll_controls,
                if (rows.size > 3) View.VISIBLE else View.GONE
            )
            views.setTextViewText(
                R.id.widget_count,
                if (rows.isEmpty()) "— · 2 h" else "${rows.size} passages · → $endHm"
            )

            val now = Instant.now()
            views.setTextViewText(R.id.widget_hour_1, TIME_FMT.format(now))
            views.setTextViewText(R.id.widget_hour_2, TIME_FMT.format(now.plusSeconds(3600)))
            views.setTextViewText(R.id.widget_hour_3, endHm)

            val adapterIntent = Intent(context, PassagesRemoteViewsService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.widget_passages_list, adapterIntent)
            views.setEmptyView(R.id.widget_passages_list, R.id.widget_empty)
            views.setPendingIntentTemplate(R.id.widget_passages_list, rowPending)
            // Pas de reset de scroll ici : seul le bouton « ↑ Prochain » (ACTION_SCROLL_TOP)
            // remet la liste en haut, pour ne pas y ramener l'utilisateur à chaque refresh.

            val providerClass = providerClassFor(appWidgetManager, appWidgetId)
            views.setOnClickPendingIntent(
                R.id.widget_scroll_top,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_SCROLL_TOP)
            )
            views.setOnClickPendingIntent(
                R.id.widget_scroll_down,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_SCROLL_NEXT)
            )
            views.setOnClickPendingIntent(
                R.id.widget_count,
                buildBroadcastPendingIntent(context, providerClass, appWidgetId, Constants.ACTION_REFRESH_WIDGET)
            )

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

        private fun renderWidgetImmediate(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_bus)
                val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
                attachInteractionsAndTabs(context, appWidgetManager, appWidgetId, views, stop)
                val apiKey = ConfigStore.getApiKey(context)
                val nowHm = TIME_FMT.format(Instant.now())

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
                when {
                    stop == null -> {
                        rows = emptyList()
                        message = "Appuie ici pour ajouter un arrêt"
                    }
                    apiKey.isEmpty() -> {
                        rows = emptyList()
                        message = "Clé API PRIM manquante — appuie ici"
                    }
                    else -> {
                        val cached = StopsService.peekDeparturesForWidget(stop.uid)
                        rows = cached?.arrivals ?: emptyList()
                        message = when {
                            cached == null -> "Actualisation…"
                            cached.error != null -> cached.error
                            rows.isEmpty() -> "Aucun passage prévu sur les 2 h"
                            else -> null
                        }
                    }
                }
                // Le compteur d'onglets reste affiché : on ne le remplace par l'heure
                // que dans les états sans arrêt / sans clé (comme dans l'ancienne version).
                if (stop == null || apiKey.isEmpty()) {
                    views.setTextViewText(R.id.widget_updated_at, nowHm)
                }

                bindCollection(
                    context = context,
                    appWidgetManager = appWidgetManager,
                    appWidgetId = appWidgetId,
                    views = views,
                    rows = rows,
                    message = message,
                    rowPending = buildRowPendingIntent(context, appWidgetId, openAppIntent),
                    emptyPending = if (stop == null || apiKey.isEmpty()) openAppPending else refreshPending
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
            val views = RemoteViews(context.packageName, R.layout.widget_bus)
            val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
            attachInteractionsAndTabs(context, appWidgetManager, appWidgetId, views, stop)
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

            bindCollection(
                context = context,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                views = views,
                rows = result.arrivals,
                message = result.error
                    ?: if (result.arrivals.isEmpty()) "Aucun passage prévu sur les 2 h" else null,
                rowPending = buildRowPendingIntent(context, appWidgetId, openAppIntent),
                emptyPending = refreshPending
            )
        }
    }
}
