package fr.mesarrets.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/**
 * Écran de configuration du widget : s'ouvre à l'ajout du widget sur l'écran
 * d'accueil (ou l'écran externe du Galaxy Z Flip 7) ou via un appui long → Paramètres.
 * Permet de choisir soit « Toutes les lignes passant à un arrêt » sur le même widget,
 * soit un quai / une ligne spécifique (avec case à cocher pour afficher toutes les lignes du quai).
 */
class WidgetConfigActivity : Activity() {
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.COVER_FULLSCREEN) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
            }
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        setResult(RESULT_CANCELED)
        setContentView(R.layout.activity_widget_config)
        applyCoverInsets(findViewById(R.id.config_content_root))

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            // Si ouvert sans ID explicite, prend le premier widget actif disponible
            val mgr = AppWidgetManager.getInstance(this)
            val allIds = BusWidgetProvider.getAllWidgetIds(this, mgr)
            if (allIds.isNotEmpty()) {
                appWidgetId = allIds.first()
            } else {
                finish()
                return
            }
        }

        val keyInput = findViewById<EditText>(R.id.config_api_key_input)
        val saveKeyBtn = findViewById<Button>(R.id.config_save_key_btn)
        val openAppBtn = findViewById<Button>(R.id.config_open_app_btn)
        val allLinesCheckbox = findViewById<CheckBox>(R.id.config_all_lines_checkbox)

        keyInput.setText(ConfigStore.getApiKey(this))
        allLinesCheckbox.isChecked = ConfigStore.getWidgetAllLines(this, appWidgetId)

        saveKeyBtn.setOnClickListener {
            val k = keyInput.text.toString().trim()
            if (k.isNotEmpty()) {
                ConfigStore.setApiKey(this, k)
                Cache.clearPrim()
                Toast.makeText(this, "Clé API enregistrée", Toast.LENGTH_SHORT).show()
            }
        }

        openAppBtn.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (newId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetId = newId
        }
        populateStopsList()
    }

    override fun onResume() {
        super.onResume()
        populateStopsList()
    }

    private fun applyCoverInsets(root: View) {
        if (!BuildConfig.COVER_FULLSCREEN) return
        root.setOnApplyWindowInsetsListener { view, insets ->
            val base = (20 * resources.displayMetrics.density).toInt()
            val (topInset, bottomInset) = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    val safe = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() or
                            android.view.WindowInsets.Type.displayCutout() or
                            android.view.WindowInsets.Type.ime()
                    )
                    safe.top to safe.bottom
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    maxOf(insets.systemWindowInsetTop, insets.displayCutout?.safeInsetTop ?: 0) to
                        maxOf(insets.systemWindowInsetBottom, insets.displayCutout?.safeInsetBottom ?: 0)
                }
                else -> insets.systemWindowInsetTop to insets.systemWindowInsetBottom
            }
            view.setPadding(base, base + topInset, base, base + bottomInset)
            insets
        }
        root.requestApplyInsets()
    }

    private fun populateStopsList() {
        val allLinesContainer = findViewById<LinearLayout>(R.id.config_all_lines_stops_container)
        val singleStopsContainer = findViewById<LinearLayout>(R.id.config_stops_container)
        val allLinesCheckbox = findViewById<CheckBox>(R.id.config_all_lines_checkbox)

        allLinesContainer.removeAllViews()
        singleStopsContainer.removeAllViews()

        val stops = ConfigStore.getStops(this)
        val currentUid = ConfigStore.getWidgetStopUid(this, appWidgetId)
        val density = resources.displayMetrics.density
        val pad = (14 * density).toInt()

        // 0. Option globale : « Tous mes arrêts » (fusionne chronologiquement tous les arrêts enregistrés)
        if (stops.size > 1) {
            val allStopsSelected = if (currentUid == ConfigStore.UID_ALL_STOPS) "✓ " else ""
            val allBtn = Button(this).apply {
                text = "${allStopsSelected}✨ Tous mes arrêts — Timeline chronologique fusionnée"
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(android.graphics.Color.parseColor("#EEF4F7"))
                setBackgroundResource(R.drawable.widget_bg)
                minHeight = (48 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    selectStopAndFinish(ConfigStore.UID_ALL_STOPS, forceAllLines = true)
                }
            }
            val allParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (10 * density).toInt()
            }
            allLinesContainer.addView(allBtn, allParams)
        }

        // 1. Boutons regroupés par arrêt : « Toutes les lignes passant à <Nom de l'arrêt> »
        val groupedByBaseName = stops.groupBy { ConfigStore.baseStopName(it.name) }
        for ((baseName, matchingStops) in groupedByBaseName) {
            val allStopUid = ConfigStore.PREFIX_ALL_STOP + baseName
            val linesPreview = matchingStops.mapNotNull { it.lineName }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
            val town = matchingStops.firstNotNullOfOrNull { it.town } ?: ""
            val townSuffix = if (town.isNotEmpty()) " · $town" else ""
            val linesSuffix = if (linesPreview.isNotEmpty()) " (lignes $linesPreview & toutes lignes du poteau)" else " (toutes les lignes)"
            val selectedMark = if (currentUid == allStopUid) "✓ " else ""

            val btn = Button(this).apply {
                text = "${selectedMark}🚏 $baseName — Toutes les lignes$linesSuffix$townSuffix"
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(android.graphics.Color.parseColor("#EEF4F7"))
                setBackgroundResource(R.drawable.widget_bg)
                minHeight = (48 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    selectStopAndFinish(allStopUid, forceAllLines = true)
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (10 * density).toInt()
            }
            allLinesContainer.addView(btn, params)
        }

        // 2. Boutons individuels par quai / ligne (avec prise en compte de la case à cocher « Toutes les lignes »)
        for (stop in stops) {
            val btn = Button(this).apply {
                val badge = if (stop.allLines || stop.line.isEmpty()) "[Toutes lignes] "
                else if (!stop.lineName.isNullOrEmpty()) "[${stop.lineName}] "
                else ""
                val townSuffix = if (!stop.town.isNullOrEmpty()) " · ${stop.town}" else ""
                val selectedMark = if (stop.uid == currentUid) "✓ " else ""
                text = "$selectedMark$badge${stop.name}$townSuffix"
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextColor(android.graphics.Color.parseColor("#EEF4F7"))
                setBackgroundResource(R.drawable.widget_bg)
                minHeight = (48 * density).toInt()
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    val useAllLines = allLinesCheckbox.isChecked || stop.allLines || stop.line.isEmpty()
                    selectStopAndFinish(stop.uid, forceAllLines = useAllLines)
                }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (10 * density).toInt()
            }
            singleStopsContainer.addView(btn, params)
        }
    }

    private fun selectStopAndFinish(stopUid: String, forceAllLines: Boolean) {
        val keyInput = findViewById<EditText>(R.id.config_api_key_input)
        val enteredKey = keyInput.text.toString().trim()
        if (enteredKey.isNotEmpty() && enteredKey != ConfigStore.getApiKey(this)) {
            ConfigStore.setApiKey(this, enteredKey)
        }

        ConfigStore.setWidgetStopUid(this, appWidgetId, stopUid)
        ConfigStore.setWidgetStopPickerOpen(this, appWidgetId, false)
        ConfigStore.setWidgetAllLines(this, appWidgetId, forceAllLines)
        BusWidgetProvider.updateSingleWidget(this, appWidgetId, forceRefresh = true)

        val resultValue = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        setResult(RESULT_OK, resultValue)
        finish()
    }
}
