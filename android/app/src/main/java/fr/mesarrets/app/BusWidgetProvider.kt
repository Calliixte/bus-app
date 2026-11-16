package fr.mesarrets.app

import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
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
import kotlin.math.roundToLong

/**
 * Widget Android « Mes arrêts — Option A (En-tête Onglets Fusionnés + Micro-Timeline) »
 * conçu pour tenir parfaitement au-dessus des 2 caméras de l'écran externe du Galaxy Z Flip 7
 * ainsi que dans les emplacements compacts 4x2 de One UI 8.
 */
open class BusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            renderWidgetImmediate(context, appWidgetManager, id, isRefreshing = true)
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
        if (
            action == Constants.ACTION_REFRESH_WIDGET ||
            action == Constants.ACTION_NEXT_STOP ||
            action == Constants.ACTION_SELECT_TAB
        ) {
            val mgr = AppWidgetManager.getInstance(context)
            val targetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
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
                renderWidgetImmediate(context, mgr, id, isRefreshing = true)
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
        renderWidgetImmediate(context, appWidgetManager, appWidgetId, isRefreshing = false)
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
        }
    }

    companion object {
        private val executor = Executors.newSingleThreadExecutor()
        private val PARIS_ZONE = ZoneId.of("Europe/Paris")
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.FRANCE).withZone(PARIS_ZONE)

        private val COLOR_BG_DARK = Color.parseColor("#0C1216")
        private val COLOR_SOON = Color.parseColor("#FF6B4A")
        private val COLOR_INK = Color.parseColor("#EEF4F7")
        private val COLOR_MUTE = Color.parseColor("#7E93A1")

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
                renderWidgetImmediate(appContext, mgr, id, isRefreshing = forceRefresh)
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
            renderWidgetImmediate(appContext, mgr, appWidgetId, isRefreshing = forceRefresh)
            executor.execute {
                updateWidgetInternal(appContext, mgr, appWidgetId)
            }
        }

        private fun parseColorSafe(hex: String?, fallback: String = "#00A88F"): Int {
            return try {
                if (!hex.isNullOrEmpty() && hex.startsWith("#")) Color.parseColor(hex)
                else Color.parseColor(fallback)
            } catch (_: Exception) {
                Color.parseColor(fallback)
            }
        }

        private fun formatCountdown(isoTime: String): Pair<String, Boolean> {
            return try {
                val targetMs = Instant.parse(isoTime).toEpochMilli()
                val diffMin = ((targetMs - System.currentTimeMillis()) / 60_000.0).roundToLong()
                if (diffMin <= 0) "À quai" to true
                else if (diffMin >= 60) "${diffMin / 60}h${(diffMin % 60).toString().padStart(2, '0')}" to false
                else "$diffMin min" to (diffMin <= 3)
            } catch (_: Exception) {
                "?" to false
            }
        }

        private fun countdownMinutes(isoTime: String): Long {
            return try {
                val targetMs = Instant.parse(isoTime).toEpochMilli()
                ((targetMs - System.currentTimeMillis()) / 60_000.0).roundToLong()
            } catch (_: Exception) {
                -1L
            }
        }

        private fun formatParisHm(isoTime: String): String {
            return try {
                TIME_FMT.format(Instant.parse(isoTime))
            } catch (_: Exception) {
                ""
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
         * Dessine le point du rail avec découpe sombre (#0C1216) et halo lumineux sur le 1er départ.
         */
        private fun createTimelineDotBitmap(colorHex: String?, isFirstRow: Boolean): Bitmap {
            val size = 44
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val mainColor = parseColorSafe(colorHex, "#00D4B4")
            val cx = size / 2f
            val cy = size / 2f

            if (isFirstRow) {
                val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = mainColor
                    alpha = 85
                }
                canvas.drawCircle(cx, cy, 20f, haloPaint)
            }

            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = COLOR_BG_DARK
            }
            val dotRadius = if (isFirstRow) 12f else 9.5f
            canvas.drawCircle(cx, cy, dotRadius + 3.5f, ringPaint)

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = mainColor
            }
            canvas.drawCircle(cx, cy, dotRadius, dotPaint)
            return bmp
        }

        /**
         * Dessine un badge de ligne rectangulaire compact (format pilule IDFM 112x76) très lisible.
         */
        private fun createLineBadgeBitmap(line: LineInfo): Bitmap {
            val w = 112
            val h = 76
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = parseColorSafe(line.color, "#00A88F")
            }

            val rect = RectF(2f, 2f, (w - 2).toFloat(), (h - 2).toFloat())
            canvas.drawRoundRect(rect, 18f, 18f, bgPaint)

            val rawName = line.name.ifEmpty { "?" }
            val label = if (rawName.length == 1 && line.mode.lowercase().contains("rapid")) {
                "RER $rawName"
            } else {
                rawName.take(6)
            }
            val textSize = when {
                label.length <= 2 -> 44f
                label.length <= 4 -> 38f
                label.length == 5 -> 30f
                else -> 25f
            }

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = parseColorSafe(line.text, "#FFFFFF")
                this.textSize = textSize
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            }

            val yPos = (h / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
            canvas.drawText(label, w / 2f, yPos, textPaint)
            return bmp
        }

        private fun hideAllArrivalRows(views: RemoteViews) {
            views.setViewVisibility(R.id.widget_rail, View.GONE)
            views.setViewVisibility(R.id.widget_row_1, View.GONE)
            views.setViewVisibility(R.id.widget_row_2, View.GONE)
            views.setViewVisibility(R.id.widget_row_3, View.GONE)
            views.setViewVisibility(R.id.widget_row_4, View.GONE)
        }

        private fun bindArrivalRow(
            views: RemoteViews,
            rowId: Int,
            dotId: Int,
            badgeId: Int,
            cdId: Int,
            hmId: Int,
            destId: Int,
            arrival: Arrival,
            fallbackLineInfo: LineInfo,
            stopHint: String,
            isFirstRow: Boolean
        ) {
            val (cd, imminent) = formatCountdown(arrival.t)
            val minutes = countdownMinutes(arrival.t)

            views.setViewVisibility(rowId, View.VISIBLE)
            views.setTextViewText(cdId, cd)
            views.setTextViewText(hmId, formatParisHm(arrival.t))

            val destText = if (stopHint.isNotEmpty() && !arrival.dest.contains(" · ")) {
                "${arrival.dest} · $stopHint"
            } else {
                arrival.dest
            }
            views.setTextViewText(destId, destText)

            val dotColor = arrival.lineColor.ifEmpty { fallbackLineInfo.color }
            views.setImageViewBitmap(dotId, createTimelineDotBitmap(dotColor, isFirstRow))

            val isSoon = isFirstRow || imminent || (minutes in 0..4)
            views.setInt(
                cdId,
                "setBackgroundResource",
                if (isSoon) R.drawable.widget_cd_soon_bg else R.drawable.widget_cd_pill_bg
            )
            val cdColor = when {
                isSoon -> COLOR_SOON
                minutes > 20 -> COLOR_MUTE
                else -> COLOR_INK
            }
            views.setTextColor(cdId, cdColor)
            views.setTextColor(hmId, if (isFirstRow) COLOR_INK else COLOR_MUTE)

            val rowLine = LineInfo(
                name = arrival.lineName.ifEmpty { fallbackLineInfo.name.ifEmpty { "?" } },
                color = arrival.lineColor.ifEmpty { fallbackLineInfo.color },
                text = arrival.lineText.ifEmpty { fallbackLineInfo.text },
                mode = arrival.lineMode.ifEmpty { fallbackLineInfo.mode }
            )
            views.setViewVisibility(badgeId, View.VISIBLE)
            views.setImageViewBitmap(badgeId, createLineBadgeBitmap(rowLine))
        }

        private fun attachInteractionsAndTabs(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            views: RemoteViews,
            currentStop: StopConfig?
        ): Int {
            val providerClassName = appWidgetManager.getAppWidgetInfo(appWidgetId)?.provider?.className
            val isCoverWidget = providerClassName == CoverBusWidgetProvider::class.java.name
            val targetProviderClass = if (isCoverWidget) CoverBusWidgetProvider::class.java else BusWidgetProvider::class.java

            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val rawMinHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val minHeightDp = when {
                isCoverWidget -> 180
                rawMinHeight > 0 -> rawMinHeight
                else -> 160
            }

            val refreshPending = buildBroadcastPendingIntent(
                context,
                targetProviderClass,
                appWidgetId,
                Constants.ACTION_REFRESH_WIDGET
            )
            val switchPending = buildBroadcastPendingIntent(
                context,
                targetProviderClass,
                appWidgetId,
                Constants.ACTION_NEXT_STOP
            )

            views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPending)
            views.setOnClickPendingIntent(R.id.widget_btn_switch, switchPending)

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
            views.setOnClickPendingIntent(R.id.widget_timeline, refreshPending)
            views.setOnClickPendingIntent(R.id.widget_arrivals_box, refreshPending)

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

                        val tabPending = buildBroadcastPendingIntent(
                            context,
                            targetProviderClass,
                            appWidgetId,
                            Constants.ACTION_SELECT_TAB,
                            extraTabUid = tabUid
                        )
                        views.setOnClickPendingIntent(tabViewId, tabPending)
                    } else {
                        views.setViewVisibility(tabViewId, View.GONE)
                    }
                }
            }

            return minHeightDp
        }

        private fun stopShortHint(stop: StopConfig): String {
            if (stop.uid == ConfigStore.UID_ALL_STOPS) return ""
            if (stop.name.contains(" (")) {
                val hint = stop.name.substringAfter(" (").removeSuffix(")").trim()
                if (!hint.startsWith("→") && !hint.startsWith("Toutes")) return hint
            }
            return ConfigStore.baseStopName(stop.name)
        }

        private fun populateDeparturesIntoViews(
            views: RemoteViews,
            stop: StopConfig,
            headerLineInfo: LineInfo,
            result: StopDepartureResult?,
            minHeightDp: Int,
            nowHm: String,
            isRefreshing: Boolean
        ) {
            if (result == null) {
                hideAllArrivalRows(views)
                views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                views.setTextViewText(R.id.widget_status_text, "Actualisation…")
                return
            }

            if (result.error != null) {
                hideAllArrivalRows(views)
                views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                views.setTextViewText(R.id.widget_status_text, result.error)
                return
            }

            val arrivals = result.arrivals
            if (arrivals.isEmpty()) {
                hideAllArrivalRows(views)
                views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                views.setTextViewText(R.id.widget_status_text, "Aucun passage prévu")
                return
            }

            views.setViewVisibility(R.id.widget_status_text, View.GONE)
            views.setViewVisibility(R.id.widget_rail, View.VISIBLE)
            val hint = stopShortHint(stop)

            bindArrivalRow(
                views,
                R.id.widget_row_1,
                R.id.widget_r1_dot,
                R.id.widget_r1_badge,
                R.id.widget_r1_cd,
                R.id.widget_r1_hm,
                R.id.widget_r1_dest,
                arrivals[0],
                headerLineInfo,
                hint,
                isFirstRow = true
            )

            if (arrivals.size >= 2 && minHeightDp >= 75) {
                bindArrivalRow(
                    views,
                    R.id.widget_row_2,
                    R.id.widget_r2_dot,
                    R.id.widget_r2_badge,
                    R.id.widget_r2_cd,
                    R.id.widget_r2_hm,
                    R.id.widget_r2_dest,
                    arrivals[1],
                    headerLineInfo,
                    hint,
                    isFirstRow = false
                )
            } else {
                views.setViewVisibility(R.id.widget_row_2, View.GONE)
            }

            if (arrivals.size >= 3 && minHeightDp >= 95) {
                bindArrivalRow(
                    views,
                    R.id.widget_row_3,
                    R.id.widget_r3_dot,
                    R.id.widget_r3_badge,
                    R.id.widget_r3_cd,
                    R.id.widget_r3_hm,
                    R.id.widget_r3_dest,
                    arrivals[2],
                    headerLineInfo,
                    hint,
                    isFirstRow = false
                )
            } else {
                views.setViewVisibility(R.id.widget_row_3, View.GONE)
            }

            if (arrivals.size >= 4 && minHeightDp >= 115) {
                bindArrivalRow(
                    views,
                    R.id.widget_row_4,
                    R.id.widget_r4_dot,
                    R.id.widget_r4_badge,
                    R.id.widget_r4_cd,
                    R.id.widget_r4_hm,
                    R.id.widget_r4_dest,
                    arrivals[3],
                    headerLineInfo,
                    hint,
                    isFirstRow = false
                )
            } else {
                views.setViewVisibility(R.id.widget_row_4, View.GONE)
            }
        }

        private fun renderWidgetImmediate(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isRefreshing: Boolean
        ) {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_bus)
                val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
                val minHeightDp = attachInteractionsAndTabs(
                    context,
                    appWidgetManager,
                    appWidgetId,
                    views,
                    stop
                )
                val apiKey = ConfigStore.getApiKey(context)
                val nowHm = TIME_FMT.format(Instant.now())

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    data = Uri.parse("mesarrets://open/$appWidgetId")
                }
                val openAppPending = buildActivityPendingIntent(context, appWidgetId * 10 + 3, openAppIntent)

                if (stop == null) {
                    hideAllArrivalRows(views)
                    views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                    views.setTextViewText(R.id.widget_status_text, "Appuie ici pour ajouter un arrêt")
                    views.setOnClickPendingIntent(R.id.widget_timeline, openAppPending)
                    views.setOnClickPendingIntent(R.id.widget_arrivals_box, openAppPending)
                    views.setTextViewText(R.id.widget_updated_at, nowHm)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                    return
                }

                val isAllLinesMode = stop.allLines || stop.line.isEmpty() || stop.uid == ConfigStore.UID_ALL_STOPS
                val cachedLineInfo = if (!isAllLinesMode && stop.line.isNotEmpty()) {
                    Cache.peek<LineInfo>("line${stop.line}")
                        ?: LineInfo(name = stop.lineName ?: "?", mode = stop.mode ?: "")
                } else {
                    LineInfo(name = "🚏", color = "#00A88F", text = "#FFFFFF", mode = stop.mode ?: "")
                }

                if (apiKey.isEmpty()) {
                    hideAllArrivalRows(views)
                    views.setViewVisibility(R.id.widget_status_text, View.VISIBLE)
                    views.setTextViewText(R.id.widget_status_text, "Clé API PRIM manquante — appuie ici")
                    views.setOnClickPendingIntent(R.id.widget_timeline, openAppPending)
                    views.setOnClickPendingIntent(R.id.widget_arrivals_box, openAppPending)
                    views.setTextViewText(R.id.widget_updated_at, nowHm)
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                    return
                }

                val cachedResult = StopsService.peekDeparturesForWidget(stop.uid)
                populateDeparturesIntoViews(
                    views = views,
                    stop = stop,
                    headerLineInfo = cachedLineInfo,
                    result = cachedResult,
                    minHeightDp = minHeightDp,
                    nowHm = nowHm,
                    isRefreshing = isRefreshing
                )
                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (_: Throwable) {
                // Ignore
            }
        }

        private fun updateWidgetInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_bus)
            val stop = ConfigStore.resolveStopForWidget(context, appWidgetId)
            val minHeightDp = attachInteractionsAndTabs(
                context,
                appWidgetManager,
                appWidgetId,
                views,
                stop
            )
            val apiKey = ConfigStore.getApiKey(context)
            val nowHm = TIME_FMT.format(Instant.now())

            if (stop == null || apiKey.isEmpty()) {
                renderWidgetImmediate(context, appWidgetManager, appWidgetId, isRefreshing = false)
                return
            }

            val isAllLinesMode = stop.allLines || stop.line.isEmpty() || stop.uid == ConfigStore.UID_ALL_STOPS
            val headerLineInfo = if (!isAllLinesMode && stop.line.isNotEmpty()) {
                try {
                    OpenDataClient.lineInfo(stop.line)
                } catch (_: Exception) {
                    LineInfo(name = stop.lineName ?: "?", mode = stop.mode ?: "")
                }
            } else {
                LineInfo(name = "🚏", color = "#00A88F", text = "#FFFFFF", mode = stop.mode ?: "")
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

            populateDeparturesIntoViews(
                views = views,
                stop = stop,
                headerLineInfo = headerLineInfo,
                result = result,
                minHeightDp = minHeightDp,
                nowHm = nowHm,
                isRefreshing = false
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
