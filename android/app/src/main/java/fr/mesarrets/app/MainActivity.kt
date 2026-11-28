package fr.mesarrets.app

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Insets
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.Executors

/**
 * Activité principale : affiche le tableau de bord bento « Mes arrêts »
 * (identique à la version web, adapté au format pliable du Galaxy Z Flip 7)
 * et synchronise la configuration avec les widgets Android.
 */
class MainActivity : Activity() {
    private lateinit var webView: WebView
    private val ioExecutor = Executors.newFixedThreadPool(4)
    private var coverPageReady = false
    private var coverAssetsInjected = false
    private var coverGeometryEnabled = false
    private var lastCoverGeometryJson = "{\"enabled\":false}"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.COVER_FULLSCREEN) {
            configureCoverWindow()
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    coverPageReady = true
                    view?.requestApplyInsets()
                    syncCoverExperience()
                }
            }
            addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        }

        setContentView(webView)
        if (BuildConfig.COVER_FULLSCREEN) {
            webView.setOnApplyWindowInsetsListener { _, insets ->
                updateCoverGeometry(insets)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && coverGeometryEnabled) {
                    // La feuille est déplacée par cover.css. En neutralisant
                    // l'inset IME pour la WebView, on évite qu'elle applique
                    // aussi son propre déplacement/resize par-dessus le nôtre.
                    // Sur l'écran interne, la WebView garde son comportement normal.
                    WindowInsets.Builder(insets)
                        .setInsets(WindowInsets.Type.ime(), Insets.NONE)
                        .setVisible(WindowInsets.Type.ime(), false)
                        .build()
                } else {
                    insets
                }
            }
        }
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        BusWidgetProvider.updateAllWidgets(this, forceRefresh = false)
        if (BuildConfig.COVER_FULLSCREEN && this::webView.isInitialized) {
            hideCoverSystemBarsIfNeeded()
            refreshCoverGeometry()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && BuildConfig.COVER_FULLSCREEN) {
            hideCoverSystemBarsIfNeeded()
        }
    }

    private fun configureCoverWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        }
        hideCoverSystemBarsIfNeeded()
    }

    /**
     * MultiStar ouvre l'activité sur l'écran externe. Masquer les barres système
     * uniquement sur cet écran laisse la variante Flip7 utilisable normalement
     * si elle est ouverte sur l'écran principal.
     */
    private fun hideCoverSystemBarsIfNeeded() {
        val targetDisplayId = display?.displayId ?: return
        if (targetDisplayId == Display.DEFAULT_DISPLAY) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                )
                controller.systemBarsBehavior =
                    android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (BuildConfig.COVER_FULLSCREEN && this::webView.isInitialized) {
            refreshCoverGeometry()
        }
    }

    private fun refreshCoverGeometry() {
        webView.rootWindowInsets?.let { updateCoverGeometry(it) }
        webView.requestApplyInsets()
    }

    private fun updateCoverGeometry(insets: WindowInsets) {
        val imeBottom = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            insets.isVisible(WindowInsets.Type.ime())
        ) {
            insets.getInsets(WindowInsets.Type.ime()).bottom / resources.displayMetrics.density
        } else {
            0f
        }
        val geometry = computeCoverGeometry(insets)
        coverGeometryEnabled = geometry.enabled
        lastCoverGeometryJson = geometryJson(geometry, imeBottom)
        syncCoverExperience()
    }

    private fun computeCoverGeometry(insets: WindowInsets): CoverGeometry {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return CoverGeometry.disabled()
        val currentBounds = windowManager.currentWindowMetrics.bounds
        val maximumBounds = windowManager.maximumWindowMetrics.bounds
        // adjustResize peut réduire temporairement les metrics pendant l'affichage
        // du clavier. Une géométrie cover déjà validée reste alors basée sur la
        // fenêtre maximale, sans activer le mode sur une autre fenêtre secondaire.
        val keepCoverDuringIme = coverGeometryEnabled &&
            insets.isVisible(WindowInsets.Type.ime()) &&
            currentBounds.width() == maximumBounds.width()
        val isFullScreen = currentBounds == maximumBounds || keepCoverDuringIme
        val geometryBounds = if (keepCoverDuringIme) maximumBounds else currentBounds
        val isSecondaryDisplay = display?.displayId?.let { it != Display.DEFAULT_DISPLAY } == true
        val cutout = insets.displayCutout?.boundingRects?.maxByOrNull {
            it.width() * it.height()
        }
        return CoverWindowGeometry.compute(
            isSecondaryDisplay = isSecondaryDisplay,
            isFullScreen = isFullScreen,
            windowLeft = geometryBounds.left,
            windowTop = geometryBounds.top,
            windowRight = geometryBounds.right,
            windowBottom = geometryBounds.bottom,
            cutoutLeft = cutout?.left,
            cutoutTop = cutout?.top,
            cutoutRight = cutout?.right,
            cutoutBottom = cutout?.bottom,
            density = resources.displayMetrics.density
        )
    }

    private fun geometryJson(geometry: CoverGeometry, imeBottom: Float): String = JSONObject().apply {
        put("enabled", geometry.enabled)
        put("windowWidth", geometry.windowWidth.toDouble())
        put("windowHeight", geometry.windowHeight.toDouble())
        put("dockWidth", geometry.dockWidth.toDouble())
        put("cameraWidth", geometry.cameraWidth.toDouble())
        put("cameraHeight", geometry.cameraHeight.toDouble())
        put("cameraLeft", geometry.cameraLeft.toDouble())
        put("cameraTop", geometry.cameraTop.toDouble())
        put("mainContentBottom", geometry.mainContentBottom.toDouble())
        put("imeBottom", imeBottom.toDouble())
    }.toString()

    private fun syncCoverExperience() {
        if (!BuildConfig.COVER_FULLSCREEN || !coverPageReady) return
        val enabled = JSONObject(lastCoverGeometryJson).optBoolean("enabled", false)
        if (enabled && !coverAssetsInjected) {
            coverAssetsInjected = true
            webView.evaluateJavascript(
                """
                (function() {
                  if (!document.getElementById('flip7-cover-css')) {
                    var link = document.createElement('link');
                    link.id = 'flip7-cover-css';
                    link.rel = 'stylesheet';
                    link.href = 'cover.css';
                    document.head.appendChild(link);
                  }
                  if (!document.getElementById('flip7-cover-js')) {
                    var script = document.createElement('script');
                    script.id = 'flip7-cover-js';
                    script.src = 'cover.js';
                    document.body.appendChild(script);
                  }
                })();
                """.trimIndent(),
                null
            )
        } else if (coverAssetsInjected) {
            webView.evaluateJavascript(
                "window.__onCoverGeometry && window.__onCoverGeometry($lastCoverGeometryJson);",
                null
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    inner class AndroidBridge {

        @JavascriptInterface
        fun coverGeometry(): String = lastCoverGeometryJson

        @JavascriptInterface
        fun request(reqId: Int, method: String, urlStr: String, bodyJson: String?) {
            ioExecutor.execute {
                val responseStr = try {
                    handleApiRequest(method.uppercase(), urlStr, bodyJson)
                } catch (e: Exception) {
                    JSONObject().put("error", e.message ?: "Erreur interne").toString()
                }
                val escaped = JSONObject.quote(responseStr)
                runOnUiThread {
                    if (!isDestroyed && !isFinishing) {
                        webView.evaluateJavascript("window.__onAndroidResponse($reqId, $escaped);", null)
                    }
                }
            }
        }

        /**
         * Épingle directement un arrêt sous forme de widget sur l'écran d'accueil
         * du Galaxy Z Flip 7 (soit pour la ligne de la carte, soit pour toutes les lignes de l'arrêt).
         */
        @JavascriptInterface
        fun pinWidget(stopUid: String, allLines: Boolean) {
            runOnUiThread {
                val mgr = AppWidgetManager.getInstance(this@MainActivity)
                val provider = ComponentName(this@MainActivity, BusWidgetProvider::class.java)
                val targetUid = if (allLines && !stopUid.startsWith(ConfigStore.PREFIX_ALL_STOP)) {
                    val stop = ConfigStore.getStops(this@MainActivity).find { it.uid == stopUid }
                    when {
                        stop == null -> stopUid
                        // Carte déjà « toutes les lignes — par sens » : épingler telle quelle,
                        // sans fusionner avec l'autre sens via le groupe virtuel ALL_STOP:<nom>.
                        stop.allLines || stop.line.isEmpty() -> stopUid
                        else -> ConfigStore.PREFIX_ALL_STOP + ConfigStore.baseStopName(stop.name)
                    }
                } else {
                    stopUid
                }
                ConfigStore.setPendingPinStopUid(this@MainActivity, targetUid, allLines)

                // Si un widget est déjà actif sur l'écran externe du Z Flip, le met à jour avec cet arrêt
                val coverIds = BusWidgetProvider.getCoverWidgetIds(this@MainActivity, mgr)
                if (coverIds.isNotEmpty()) {
                    for (cid in coverIds) {
                        ConfigStore.setWidgetStopUid(this@MainActivity, cid, targetUid)
                        ConfigStore.setWidgetStopPickerOpen(this@MainActivity, cid, false)
                        ConfigStore.setWidgetAllLines(this@MainActivity, cid, allLines)
                    }
                    BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = true)
                    Toast.makeText(
                        this@MainActivity,
                        "Widget écran externe mis à jour avec cet arrêt",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported) {
                    val callbackIntent = Intent(this@MainActivity, BusWidgetProvider::class.java).apply {
                        action = Constants.ACTION_REFRESH_WIDGET
                    }
                    val successCallback = android.app.PendingIntent.getBroadcast(
                        this@MainActivity,
                        targetUid.hashCode(),
                        callbackIntent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                    val pinned = mgr.requestPinAppWidget(provider, null, successCallback)
                    if (!pinned) {
                        Toast.makeText(
                            this@MainActivity,
                            "Ajoute le widget « Mes arrêts » depuis l'écran d'accueil",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = true)
                    Toast.makeText(
                        this@MainActivity,
                        "Arrêt sélectionné pour le widget Mes arrêts",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        private fun handleApiRequest(method: String, urlStr: String, bodyJson: String?): String {
            val uri = URI(urlStr)
            val path = uri.path ?: "/"

            return when {
                path == "/api/config" && method == "GET" -> {
                    ConfigStore.getConfigJson(this@MainActivity).toString()
                }
                path == "/api/config" && method == "PUT" -> {
                    val body = if (!bodyJson.isNullOrEmpty()) JSONObject(bodyJson) else JSONObject()
                    ConfigStore.updateFromJson(this@MainActivity, body)
                    BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = true)
                    JSONObject().put("ok", true).toString()
                }
                path == "/api/data" -> {
                    val res = StopsService.getDataJson(this@MainActivity)
                    BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = false)
                    res.toString()
                }
                path == "/api/search" -> {
                    val q = parseQueryParam(uri.rawQuery, "q")
                    StopsService.getSearchJson(this@MainActivity, q).toString()
                }
                else -> JSONObject().put("error", "Not found").toString()
            }
        }

        private fun parseQueryParam(rawQuery: String?, key: String): String {
            if (rawQuery.isNullOrEmpty()) return ""
            for (pair in rawQuery.split("&")) {
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                    if (k == key) {
                        return URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                    }
                }
            }
            return ""
        }
    }
}
