package fr.mesarrets.app

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
    private lateinit var appUpdateManager: AppUpdateManager
    private val ioExecutor = Executors.newFixedThreadPool(4)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        }

        appUpdateManager = AppUpdateManager(this)
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
        if (savedInstanceState == null && isWidgetOpenIntent(intent)) Haptics.tick(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isWidgetOpenIntent(intent)) Haptics.tick(this)
    }

    /** Ouvre l'application depuis une ligne du widget (data mesarrets://open/<id>). */
    private fun isWidgetOpenIntent(intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        return data.scheme == "mesarrets" && data.host == "open"
    }

    override fun onResume() {
        super.onResume()
        BusWidgetProvider.updateAllWidgets(this, forceRefresh = false)
        if (::appUpdateManager.isInitialized) appUpdateManager.onResume()
    }

    override fun onPause() {
        if (::appUpdateManager.isInitialized) appUpdateManager.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::appUpdateManager.isInitialized) appUpdateManager.close()
        super.onDestroy()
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

        /** Retour haptique demandé par l'interface WebView (tick, click ou heavy). */
        @JavascriptInterface
        fun haptic(kind: String?) {
            val effect = when (kind) {
                "click", "confirm" -> Haptics.Kind.CLICK
                "heavy", "warning" -> Haptics.Kind.HEAVY
                else -> Haptics.Kind.TICK
            }
            runOnUiThread { Haptics.perform(this@MainActivity, effect) }
        }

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

        @JavascriptInterface
        fun openReleaseNotes() {
            runOnUiThread {
                try {
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://github.com/Calliixte/bus-app/releases")
                        )
                    )
                } catch (_: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "Impossible d’ouvrir les notes de version",
                        Toast.LENGTH_SHORT
                    ).show()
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
                path == "/api/cache" && method == "GET" -> {
                    DashboardCache.get(this@MainActivity).toString()
                }
                path == "/api/cache" && method == "PUT" -> {
                    val body = if (!bodyJson.isNullOrEmpty()) JSONObject(bodyJson) else JSONObject()
                    val cached = body.optJSONObject("data")
                    if (cached != null) {
                        DashboardCache.set(
                            this@MainActivity,
                            cached,
                            body.optLong("at", System.currentTimeMillis())
                        )
                    }
                    JSONObject().put("ok", cached != null).toString()
                }
                path == "/api/config" && method == "GET" -> {
                    ConfigStore.getConfigJson(this@MainActivity).toString()
                }
                path == "/api/config" && method == "PUT" -> {
                    val body = if (!bodyJson.isNullOrEmpty()) JSONObject(bodyJson) else JSONObject()
                    ConfigStore.updateFromJson(this@MainActivity, body)
                    if (body.has("apiKey") || body.has("stops")) {
                        BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = true)
                    }
                    JSONObject().put("ok", true).toString()
                }
                path == "/api/data" -> {
                    val res = StopsService.getDataJson(this@MainActivity)
                    BusWidgetProvider.updateAllWidgets(this@MainActivity, forceRefresh = false)
                    res.toString()
                }
                path == "/api/update/status" && method == "GET" -> {
                    appUpdateManager.statusJson().toString()
                }
                path == "/api/update/check" && method == "POST" -> {
                    appUpdateManager.checkNow()
                    appUpdateManager.statusJson().toString()
                }
                path == "/api/update/cancel" && method == "POST" -> {
                    appUpdateManager.cancelDownload()
                    appUpdateManager.statusJson().toString()
                }
                path == "/api/update/install" && method == "POST" -> {
                    appUpdateManager.installDownloadedUpdate()
                    appUpdateManager.statusJson().toString()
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
