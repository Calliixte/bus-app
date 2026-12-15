package fr.mesarrets.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class WidgetStopBadge(
    val label: String,
    val lineId: String,
    val rail: Boolean
)

data class WidgetStopOption(
    val uid: String,
    val name: String,
    val direction: String,
    val meta: String,
    val badges: List<WidgetStopBadge>,
    val mode: String?
)

/**
 * Persistance locale de la configuration (clé API PRIM, liste des arrêts suivis,
 * association widget -> arrêt et option « toutes les lignes ») dans SharedPreferences.
 */
object ConfigStore {
    const val APP_THEME_SYSTEM = "system"
    const val APP_THEME_LIGHT = "light"
    const val APP_THEME_DARK = "dark"
    private const val PREFS_NAME = "mes_arrets_prefs"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_STOPS = "stops_json"
    private const val KEY_RECENT_SEARCHES = "recent_searches"
    private const val KEY_APP_THEME = "app_theme"
    private const val KEY_UPDATE_WIFI_ONLY = "update_wifi_only"
    private const val KEY_COMPACT_MODE = "compact_mode"
    private const val KEY_FLEX_MODE = "flex_mode"
    private const val KEY_WIDGET_STOP_PREFIX = "widget_stop_"
    private const val KEY_WIDGET_ALL_LINES_PREFIX = "widget_all_lines_"
    private const val KEY_WIDGET_PICKER_PREFIX = "widget_stop_picker_"
    private const val KEY_WIDGET_GLASS_MODE_PREFIX = "widget_glass_mode_"
    private const val KEY_WIDGET_OVERRIDE_PREFIX = "widget_stop_override_"
    private const val KEY_LAST_PINNED_STOP = "last_pinned_stop_uid"
    private const val KEY_LAST_PINNED_ALL_LINES = "last_pinned_all_lines"

    const val PREFIX_ALL_STOP = "ALL_STOP:"
    const val UID_ALL_STOPS = "ALL_STOPS"

    fun baseStopName(fullName: String): String {
        return fullName.substringBefore(" (").trim()
    }

    fun getApiKey(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_API_KEY, "")?.trim() ?: ""
    }

    fun setApiKey(context: Context, apiKey: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_API_KEY, apiKey.trim()).commit()
    }

    internal fun parseStops(raw: String): List<StopConfig> {
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<StopConfig>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("ref").isNotEmpty() || obj.optJSONArray("refs") != null) {
                    list.add(StopConfig.fromJson(obj))
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getStops(context: Context): List<StopConfig> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_STOPS, null) ?: Constants.DEFAULT_STOPS_JSON
        return parseStops(raw)
    }

    fun saveStops(context: Context, stops: List<StopConfig>) {
        val arr = JSONArray()
        stops.forEach { arr.put(it.toJson()) }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_STOPS, arr.toString()).commit()
    }

    fun getConfigJson(context: Context): JSONObject {
        val key = getApiKey(context)
        val stops = getStops(context)
        val arr = JSONArray()
        stops.forEach { arr.put(it.toJson()) }
        return JSONObject().apply {
            put("hasKey", key.isNotEmpty())
            put("stops", arr)
            put("recentSearches", getRecentSearches(context))
            put("theme", getAppTheme(context))
            put("updateWifiOnly", isUpdateWifiOnly(context))
            put("compactMode", getCompactMode(context))
            put("flexMode", isFlexMode(context))
        }
    }

    fun updateFromJson(context: Context, body: JSONObject) {
        if (body.has("apiKey") && !body.isNull("apiKey")) {
            setApiKey(context, body.optString("apiKey", ""))
            Cache.clearPrim()
        }
        if (body.has("stops") && body.opt("stops") is JSONArray) {
            val arr = body.getJSONArray("stops")
            val stops = mutableListOf<StopConfig>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                stops.add(StopConfig.fromJson(item))
            }
            saveStops(context, stops)
        }
        if (body.has("recentSearches") && body.opt("recentSearches") is JSONArray) {
            setRecentSearches(context, body.getJSONArray("recentSearches"))
        }
        if (body.has("theme") && !body.isNull("theme")) {
            setAppTheme(context, body.optString("theme", APP_THEME_SYSTEM))
        }
        if (body.has("updateWifiOnly")) {
            setUpdateWifiOnly(context, body.optBoolean("updateWifiOnly", false))
        }
        if (body.has("compactMode") && !body.isNull("compactMode")) {
            setCompactMode(context, body.optString("compactMode", COMPACT_MODE_AUTO))
        }
        if (body.has("flexMode")) setFlexMode(context, body.optBoolean("flexMode", false))
    }

    internal fun normalizeAppTheme(value: String?): String = when (value) {
        APP_THEME_LIGHT, APP_THEME_DARK -> value
        else -> APP_THEME_SYSTEM
    }

    fun getAppTheme(context: Context): String {
        val value = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_THEME, APP_THEME_SYSTEM)
        return normalizeAppTheme(value)
    }

    fun setAppTheme(context: Context, theme: String) {
        val normalized = normalizeAppTheme(theme)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_THEME, normalized)
            .apply()
    }

    fun isUpdateWifiOnly(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UPDATE_WIFI_ONLY, false)

    fun setUpdateWifiOnly(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UPDATE_WIFI_ONLY, enabled)
            .apply()
    }

    internal fun normalizeCompactMode(value: String?): String = when (value) {
        COMPACT_MODE_ON, COMPACT_MODE_OFF -> value
        else -> COMPACT_MODE_AUTO
    }

    fun getCompactMode(context: Context): String {
        val value = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COMPACT_MODE, COMPACT_MODE_AUTO)
        return normalizeCompactMode(value)
    }

    fun setCompactMode(context: Context, mode: String) {
        val normalized = normalizeCompactMode(mode)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COMPACT_MODE, normalized)
            .apply()
    }

    fun isFlexMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FLEX_MODE, false)

    fun setFlexMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FLEX_MODE, enabled)
            .apply()
    }

    const val COMPACT_MODE_AUTO = "auto"
    const val COMPACT_MODE_ON = "on"
    const val COMPACT_MODE_OFF = "off"

    internal fun parseRecentSearches(raw: String?): JSONArray {
        return try {
            JSONArray(raw ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
    }

    internal fun normalizeRecentSearches(searches: JSONArray): JSONArray {
        val clean = JSONArray()
        val seen = mutableSetOf<String>()
        for (index in 0 until searches.length()) {
            val value = searches.optString(index).trim()
            val normalized = value.lowercase()
            if (value.length >= 3 && seen.add(normalized)) clean.put(value)
            if (clean.length() == 5) break
        }
        return clean
    }

    fun getRecentSearches(context: Context): JSONArray {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_SEARCHES, "[]")
        return parseRecentSearches(raw)
    }

    private fun setRecentSearches(context: Context, searches: JSONArray) {
        val clean = normalizeRecentSearches(searches)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_SEARCHES, clean.toString())
            .apply()
    }

    fun getWidgetStopUid(context: Context, appWidgetId: Int): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_WIDGET_STOP_PREFIX + appWidgetId, null)
    }

    fun setWidgetStopUid(context: Context, appWidgetId: Int, stopUid: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_WIDGET_STOP_PREFIX + appWidgetId, stopUid)
            .remove(KEY_WIDGET_OVERRIDE_PREFIX + appWidgetId)
            .commit()
    }

    /** Quai/sens découvert par le bouton ⇅ qui ne figure pas dans les arrêts de l'appli. */
    fun getWidgetOverrideStop(context: Context, appWidgetId: Int): StopConfig? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_WIDGET_OVERRIDE_PREFIX + appWidgetId, null) ?: return null
        return try {
            StopConfig.fromJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    fun setWidgetOverrideStop(context: Context, appWidgetId: Int, stop: StopConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_WIDGET_OVERRIDE_PREFIX + appWidgetId, stop.toJson().toString())
            .commit()
    }

    private fun clearWidgetOverrideStop(context: Context, appWidgetId: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_WIDGET_OVERRIDE_PREFIX + appWidgetId)
            .commit()
    }

    fun isWidgetStopPickerOpen(context: Context, appWidgetId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_WIDGET_PICKER_PREFIX + appWidgetId, false)
    }

    fun setWidgetStopPickerOpen(context: Context, appWidgetId: Int, open: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_WIDGET_PICKER_PREFIX + appWidgetId, open).commit()
    }

    fun getWidgetAllLines(context: Context, appWidgetId: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getWidgetStopUid(context, appWidgetId) ?: ""
        if (uid == UID_ALL_STOPS || uid.startsWith(PREFIX_ALL_STOP)) return true
        return prefs.getBoolean(KEY_WIDGET_ALL_LINES_PREFIX + appWidgetId, false)
    }

    fun setWidgetAllLines(context: Context, appWidgetId: Int, allLines: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_WIDGET_ALL_LINES_PREFIX + appWidgetId, allLines).commit()
    }

    fun getWidgetGlassMode(context: Context, appWidgetId: Int): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetAppearance.normalize(
            prefs.getInt(KEY_WIDGET_GLASS_MODE_PREFIX + appWidgetId, WidgetAppearance.TRANSPARENT)
        )
    }

    fun setWidgetGlassMode(context: Context, appWidgetId: Int, mode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(KEY_WIDGET_GLASS_MODE_PREFIX + appWidgetId, WidgetAppearance.normalize(mode))
            .commit()
    }

    fun removeWidgetStopUid(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_WIDGET_STOP_PREFIX + appWidgetId)
            .remove(KEY_WIDGET_ALL_LINES_PREFIX + appWidgetId)
            .remove(KEY_WIDGET_PICKER_PREFIX + appWidgetId)
            .remove(KEY_WIDGET_OVERRIDE_PREFIX + appWidgetId)
            .remove(KEY_WIDGET_GLASS_MODE_PREFIX + appWidgetId)
            .commit()
    }

    fun setPendingPinStopUid(context: Context, stopUid: String, allLines: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LAST_PINNED_STOP, stopUid)
            .putBoolean(KEY_LAST_PINNED_ALL_LINES, allLines)
            .commit()
    }

    fun consumePendingPinStop(context: Context): Pair<String, Boolean>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = prefs.getString(KEY_LAST_PINNED_STOP, null) ?: return null
        val allLines = prefs.getBoolean(KEY_LAST_PINNED_ALL_LINES, false)
        prefs.edit()
            .remove(KEY_LAST_PINNED_STOP)
            .remove(KEY_LAST_PINNED_ALL_LINES)
            .commit()
        return uid to allLines
    }

    /**
     * Construit un StopConfig regroupant tous les arrêts enregistrés (onglet « Tous »).
     */
    fun buildAllStopsConfig(stops: List<StopConfig>): StopConfig? {
        if (stops.isEmpty()) return null
        val allRefs = stops.flatMap { s ->
            if (s.refs.isNotEmpty()) s.refs + s.ref else listOf(s.ref)
        }.filter { it.isNotEmpty() }.distinct()
        val first = stops.first()
        val names = stops.map { baseStopName(it.name) }.distinct().joinToString(" · ")
        return StopConfig(
            uid = UID_ALL_STOPS,
            ref = allRefs.firstOrNull() ?: first.ref,
            refs = allRefs,
            line = "",
            allLines = true,
            dir = null,
            name = "Tous les arrêts ($names)",
            lineName = "Tous",
            mode = first.mode,
            town = names
        )
    }

    /**
     * Construit un StopConfig regroupant toutes les lignes et tous les quais enregistrés
     * pour un même nom d'arrêt (ex. "Ratisbonne").
     */
    fun buildAllLinesStopForName(stops: List<StopConfig>, stopBaseName: String): StopConfig? {
        val matching = stops.filter { baseStopName(it.name).equals(stopBaseName, ignoreCase = true) }
        if (matching.isEmpty()) return null
        val allRefs = matching.flatMap { s ->
            if (s.refs.isNotEmpty()) s.refs + s.ref else listOf(s.ref)
        }.filter { it.isNotEmpty() }.distinct()
        val first = matching.first()
        return StopConfig(
            uid = PREFIX_ALL_STOP + stopBaseName,
            ref = allRefs.firstOrNull() ?: first.ref,
            refs = allRefs,
            line = "",
            allLines = true,
            dir = null,
            name = "$stopBaseName (Toutes les lignes)",
            lineName = "Toutes",
            mode = first.mode,
            town = first.town
        )
    }

    /**
     * Convertit un StopConfig individuel en mode « Toutes les lignes » sur son quai/arrêt.
     * StopPoint (bus/tram/métro) : le quai physique détermine à lui seul le sens, on
     * abandonne donc `dir` (c'était le DirectionRef d'une seule ligne, les autres lignes
     * du quai peuvent utiliser des valeurs différentes pour le même sens physique).
     * StopArea (RER/train) : un seul identifiant couvre les 2 sens, `dir` est le seul
     * discriminant → on le conserve (« toutes les lignes — direction X »).
     */
    internal fun applyAllLinesOption(stop: StopConfig, forceAllLines: Boolean): StopConfig {
        if (!forceAllLines && !stop.allLines && stop.line.isNotEmpty()) return stop
        val mergedRefs = (stop.refs + stop.ref).filter { it.isNotEmpty() }.distinct()
        val isArea = mergedRefs.any { it.contains("StopArea", ignoreCase = true) }
        return stop.copy(
            refs = mergedRefs,
            line = "",
            allLines = true,
            dir = if (isArea) stop.dir else null,
            lineName = "Toutes"
        )
    }

    /**
     * Liste ordonnée et sans doublon de TOUS les onglets disponibles sur le widget :
     * - "Tous" (si plusieurs arrêts)
     * - Regroupement "🚏 <Nom>" (si plusieurs quais portent le même nom)
     * - Chaque arrêt / quai individuel avec un libellé court distinctif.
     */
    internal fun buildAllTabs(stops: List<StopConfig>): List<Pair<String, String>> {
        if (stops.isEmpty()) return emptyList()

        val tabs = mutableListOf<Pair<String, String>>()
        val grouped = stops.groupBy { baseStopName(it.name) }

        if (stops.size > 1) {
            tabs.add(UID_ALL_STOPS to "Tous")
        }

        for ((bName, groupStops) in grouped) {
            val shortBase = if (bName.length > 10) bName.take(9).trim() + "…" else bName
            val alreadyHasAllLinesCard = groupStops.any { it.allLines || it.line.isEmpty() }
            if (groupStops.size > 1 && !alreadyHasAllLinesCard) {
                tabs.add((PREFIX_ALL_STOP + bName) to "🚏 $shortBase")
            }
            for (s in groupStops) {
                val paren = if (s.name.contains(" (")) {
                    s.name.substringAfter(" (").removeSuffix(")").trim()
                } else {
                    ""
                }
                val shortHint = when {
                    paren.startsWith("Quai ", ignoreCase = true) -> paren.removePrefix("Quai ").removePrefix("quai ").trim()
                    paren.startsWith("Voie ", ignoreCase = true) -> "V." + paren.removePrefix("Voie ").removePrefix("voie ").trim()
                    paren.startsWith("Toutes", ignoreCase = true) -> "Toutes"
                    // Cartes « toutes lignes — par sens » : flèche retirée pour garder
                    // 2 onglets distinguables malgré la place limitée.
                    paren.startsWith("→") -> paren.removePrefix("→").trim().take(8)
                    !s.lineName.isNullOrEmpty() && s.lineName != "Toutes" -> s.lineName
                    paren.isNotEmpty() -> paren.take(7)
                    else -> ""
                }
                val label = if (groupStops.size > 1 && shortHint.isNotEmpty()) {
                    "$shortBase·$shortHint"
                } else if (!s.lineName.isNullOrEmpty() && s.lineName != "Toutes" && groupStops.size == 1) {
                    "$shortBase (${s.lineName})"
                } else {
                    shortBase
                }
                tabs.add(s.uid to label)
            }
        }
        return tabs.distinctBy { it.first }
    }

    fun getAllTabsForWidget(context: Context): List<Pair<String, String>> =
        buildAllTabs(getStops(context))

    /**
     * Liste ordonnée des entrées du cycle (identique aux onglets).
     */
    fun buildCycleEntries(stops: List<StopConfig>): List<Pair<String, Boolean>> {
        if (stops.isEmpty()) return emptyList()
        val entries = mutableListOf<Pair<String, Boolean>>()
        val grouped = stops.groupBy { baseStopName(it.name) }

        if (stops.size > 1) {
            entries.add(UID_ALL_STOPS to true)
        }

        for ((bName, groupStops) in grouped) {
            val alreadyHasAllLinesCard = groupStops.any { it.allLines || it.line.isEmpty() }
            if (groupStops.size > 1 && !alreadyHasAllLinesCard) {
                entries.add((PREFIX_ALL_STOP + bName) to true)
            }
            for (s in groupStops) {
                entries.add(s.uid to (s.allLines || s.line.isEmpty()))
            }
        }
        return entries.distinctBy { it.first }
    }

    fun isRailMode(mode: String?): Boolean = mode?.let {
        it.contains("train", ignoreCase = true) ||
            it.contains("rail", ignoreCase = true) ||
            it.contains("rapid", ignoreCase = true) ||
            it.contains("metro", ignoreCase = true)
    } == true

    internal fun stopOptionBadges(stops: List<StopConfig>): List<WidgetStopBadge> {
        return stops
            .filter { !it.lineName.isNullOrEmpty() && it.lineName != "Toutes" }
            .distinctBy { it.lineName!!.uppercase() }
            .map {
                WidgetStopBadge(
                    label = it.lineName!!,
                    lineId = it.line,
                    rail = isRailMode(it.mode)
                )
            }
    }

    /**
     * Toutes les lignes desservant l'arrêt : d'abord le cache Open Data
     * (`stoplines|ref`, préchargé par le provider), avec repli sur les seules
     * lignes configurées pour que le premier rendu ne soit jamais vide.
     */
    internal fun optionBadges(stops: List<StopConfig>): List<WidgetStopBadge> {
        val refs = stops.flatMap { listOf(it.ref) + it.refs }
            .filter { it.isNotEmpty() }
            .distinct()
        val cached = mutableListOf<WidgetStopBadge>()
        var hasCache = false
        for (ref in refs) {
            val lines = Cache.peek<List<WidgetStopBadge>>("stoplines|$ref")
            if (lines != null) {
                hasCache = true
                cached.addAll(lines)
            }
        }
        val merged = cached
            .distinctBy { it.lineId.ifEmpty { it.label }.uppercase() }
            .sortedBy { it.label.lowercase() }
        return if (hasCache && merged.isNotEmpty()) merged else stopOptionBadges(stops)
    }

    /** Précharge (hors thread principal) les lignes de tous les arrêts configurés. */
    fun prefetchStopOptionLines(context: Context) {
        val stops = getStops(context)
        val refs = stops.flatMap { listOf(it.ref) + it.refs }
            .filter { it.isNotEmpty() }
            .distinct()
        if (refs.isEmpty()) return
        try {
            OpenDataClient.prefetchStopLines(refs)
        } catch (_: Exception) {
            // Repli silencieux : les badges configurés restent affichés.
        }
    }

    /**
     * Prépare les textes du carré d'arrêt : le nom est le titre, le repère
     * quai/ville est la méta, et la direction n'est conservée en sous-ligne
     * que pour un StopArea (RER/train) où deux sens partagent le même nom.
     */
    internal fun stopOptionTexts(stop: StopConfig): Pair<String, String> {
        val hint = if (stop.name.contains(" (")) {
            stop.name.substringAfter(" (").removeSuffix(")").trim()
        } else {
            ""
        }
        val refs = (stop.refs + stop.ref).filter { it.isNotEmpty() }
        val isArea = refs.any { it.contains("StopArea", ignoreCase = true) }
        val allLines = stop.allLines || stop.line.isEmpty() ||
            hint.startsWith("Toutes", ignoreCase = true)
        val cached = Cache.peek<RefDirs>("refdirs|${stop.ref}")
        val dirDests = cached?.byDir?.firstOrNull { it.dir == stop.dir }?.dests.orEmpty()
        val allDests = cached?.dests.orEmpty()
        val fromData = when {
            hint.startsWith("→") -> hint.removePrefix("→").trim()
            dirDests.isNotEmpty() -> dirDests.joinToString(" · ")
            allDests.isNotEmpty() -> allDests.joinToString(" · ")
            !stop.dir.isNullOrEmpty() &&
                !stop.dir.equals("Aller", ignoreCase = true) &&
                !stop.dir.equals("Retour", ignoreCase = true) -> stop.dir
            else -> ""
        }
        val direction = if (!isArea) "" else fromData.ifEmpty { stop.dir.orEmpty() }
        val town = stop.town?.trim().orEmpty()
        val meta = if (isArea) {
            val lineLabel = stop.lineName
                ?.takeIf { it.isNotBlank() && it != "Toutes" }
                ?.let { ln -> if (isRailMode(stop.mode) && ln.length == 1) "RER $ln" else ln }
            listOfNotNull(lineLabel, town.takeIf { it.isNotEmpty() })
                .joinToString(" · ")
                .ifEmpty { hint }
        } else if (allLines) {
            listOf("Toutes les lignes", town)
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" · ")
        } else {
            val quay = when {
                hint.startsWith("Quai ", ignoreCase = true) ||
                    hint.startsWith("Voie ", ignoreCase = true) -> hint
                else -> OpenDataClient.stopRefCode(stop.ref)?.let { "Quai $it" } ?: ""
            }
            listOf(quay, town)
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
        }
        return direction to meta
    }

    /**
     * Entrées complètes du sélecteur confort : deux carrés par ligne dans le widget.
     * Badges et couleurs viennent du cache Open Data préchargé par le provider ;
     * aucun réseau n'est déclenché ici (la factory RemoteViews reste hors ligne).
     */
    fun getStopOptionsForWidget(context: Context): List<WidgetStopOption> {
        val stops = getStops(context)
        return buildCycleEntries(stops).mapNotNull { (uid, _) ->
            when {
                uid == UID_ALL_STOPS -> WidgetStopOption(
                    uid = uid,
                    name = "Tous les arrêts",
                    direction = "",
                    meta = "Vue chronologique",
                    badges = optionBadges(stops),
                    mode = null
                )
                uid.startsWith(PREFIX_ALL_STOP) -> {
                    val baseName = uid.removePrefix(PREFIX_ALL_STOP)
                    val matching = stops.filter {
                        baseStopName(it.name).equals(baseName, ignoreCase = true)
                    }
                    if (matching.isEmpty()) {
                        null
                    } else {
                        val town = matching.first().town?.trim().orEmpty()
                        WidgetStopOption(
                            uid = uid,
                            name = baseName,
                            direction = "",
                            meta = listOf("Toutes les lignes", town)
                                .filter { it.isNotEmpty() }
                                .distinct()
                                .joinToString(" · "),
                            badges = optionBadges(matching),
                            mode = matching.first().mode
                        )
                    }
                }
                else -> {
                    val stop = stops.find { it.uid == uid } ?: return@mapNotNull null
                    val related = if (stop.allLines || stop.line.isEmpty()) {
                        val refs = (stop.refs + stop.ref).filter { it.isNotEmpty() }.toSet()
                        stops.filter { candidate ->
                            (candidate.refs + candidate.ref).any { it in refs }
                        }.ifEmpty { listOf(stop) }
                    } else {
                        listOf(stop)
                    }
                    val (direction, meta) = stopOptionTexts(stop)
                    WidgetStopOption(
                        uid = uid,
                        name = baseStopName(stop.name),
                        direction = direction,
                        meta = meta,
                        badges = optionBadges(related),
                        mode = stop.mode
                    )
                }
            }
        }
    }

    /**
     * Retourne une fenêtre glissante de 3 onglets centrée sur l'arrêt actif, ainsi que
     * la position actuelle sous forme "(indexActif + 1)/total".
     * Permet de faire défiler tous les arrêts en touchant l'onglet de droite/gauche ou le bouton ⇄.
     */
    internal fun visibleTabsWindow(
        allTabs: List<Pair<String, String>>,
        currentStopUid: String?
    ): Pair<List<Pair<String, String>>, String> {
        if (allTabs.isEmpty()) return emptyList<Pair<String, String>>() to ""

        val activeIdx = allTabs.indexOfFirst { it.first == currentStopUid }.let { if (it < 0) 0 else it }
        val counterText = "${activeIdx + 1}/${allTabs.size}"

        if (allTabs.size <= 3) {
            return allTabs to counterText
        }

        // Fenêtre circulaire de 3 onglets : [précédent, actif, suivant]
        val prevIdx = (activeIdx - 1 + allTabs.size) % allTabs.size
        val nextIdx = (activeIdx + 1) % allTabs.size
        val window = listOf(allTabs[prevIdx], allTabs[activeIdx], allTabs[nextIdx])
        return window to counterText
    }

    fun getVisibleTabsWindow(
        context: Context,
        currentStopUid: String?
    ): Pair<List<Pair<String, String>>, String> =
        visibleTabsWindow(getAllTabsForWidget(context), currentStopUid)

    /**
     * Résout l'arrêt associé à un widget :
     * - Consomme un éventuel arrêt en attente d'épinglage UNIQUEMENT si ce widget n'a pas encore d'arrêt.
     * - Gère "ALL_STOPS", "ALL_STOP:<nom>", et les arrêts individuels.
     */
    fun resolveStopForWidget(context: Context, appWidgetId: Int): StopConfig? {
        val stops = getStops(context)
        if (stops.isEmpty()) return null

        getWidgetOverrideStop(context, appWidgetId)?.let { return it }

        var savedUid = getWidgetStopUid(context, appWidgetId)
        if (savedUid == null) {
            val pending = consumePendingPinStop(context)
            if (pending != null) {
                val (pUid, pAllLines) = pending
                setWidgetStopUid(context, appWidgetId, pUid)
                setWidgetAllLines(context, appWidgetId, pAllLines)
                savedUid = pUid
            }
        }

        val forceAllLines = getWidgetAllLines(context, appWidgetId)

        if (savedUid != null) {
            if (savedUid == UID_ALL_STOPS) {
                return buildAllStopsConfig(stops)
            }
            if (savedUid.startsWith(PREFIX_ALL_STOP)) {
                val baseName = savedUid.removePrefix(PREFIX_ALL_STOP)
                val grouped = buildAllLinesStopForName(stops, baseName)
                if (grouped != null) return grouped
            }
            val match = stops.find { it.uid == savedUid }
            if (match != null) {
                return applyAllLinesOption(match, forceAllLines)
            }
        }

        // Par défaut sur un nouveau widget : vue chronologique « Tous » s'il y a plusieurs arrêts
        if (stops.size > 1) {
            setWidgetStopUid(context, appWidgetId, UID_ALL_STOPS)
            setWidgetAllLines(context, appWidgetId, true)
            return buildAllStopsConfig(stops)
        }

        val first = stops.first()
        setWidgetStopUid(context, appWidgetId, first.uid)
        return applyAllLinesOption(first, forceAllLines)
    }

    /**
     * Sélectionne directement un onglet sur le widget.
     */
    fun selectTabForWidget(context: Context, appWidgetId: Int, tabUid: String): StopConfig? {
        val stops = getStops(context)
        val isAll = tabUid == UID_ALL_STOPS ||
            tabUid.startsWith(PREFIX_ALL_STOP) ||
            stops.find { it.uid == tabUid }?.let { it.allLines || it.line.isEmpty() } == true
        setWidgetStopUid(context, appWidgetId, tabUid)
        setWidgetStopPickerOpen(context, appWidgetId, false)
        setWidgetAllLines(context, appWidgetId, isAll)
        return resolveStopForWidget(context, appWidgetId)
    }

    /**
     * Passe à l'entrée suivante sur le widget (bouton ⇄) sans doublon.
     */
    fun cycleNextStopForWidget(context: Context, appWidgetId: Int): StopConfig? {
        val stops = getStops(context)
        val cycleUids = buildCycleEntries(stops)
        if (cycleUids.isEmpty()) return null

        val currentUid = getWidgetStopUid(context, appWidgetId)
        val currentIndex = cycleUids.indexOfFirst { (u, _) -> u == currentUid }
        val nextIndex = if (currentIndex < 0) 0 else (currentIndex + 1) % cycleUids.size
        val (nextUid, nextAll) = cycleUids[nextIndex]
        setWidgetStopUid(context, appWidgetId, nextUid)
        setWidgetStopPickerOpen(context, appWidgetId, false)
        setWidgetAllLines(context, appWidgetId, nextAll)
        return resolveStopForWidget(context, appWidgetId)
    }

    /**
     * Passe au quai/sens suivant du même arrêt (bouton ⇅ du cover), sans
     * ouvrir le sélecteur et sans toucher aux autres arrêts du cycle.
     *
     * - StopArea (RER/train) : même ref, autre DirectionRef via PRIM.
     * - StopPoint (bus/tram/métro) : autre quai de la même zone d'arrêts dans
     *   le référentiel IDFM, desservi par la même ligne (ou partageant une ligne
     *   en mode « Toutes les lignes »).
     *
     * Le résultat est mémorisé comme override du widget si le quai n'est pas
     * déjà dans les arrêts configurés de l'application.
     */
    fun cycleNextQuayForWidget(context: Context, appWidgetId: Int): StopConfig? {
        val stops = getStops(context)
        val current = resolveStopForWidget(context, appWidgetId) ?: return null
        if (current.uid == UID_ALL_STOPS || current.uid.startsWith(PREFIX_ALL_STOP)) return null
        val base = baseStopName(current.name)
        if (base.isEmpty()) return null

        val refs = (current.refs + current.ref).filter { it.isNotEmpty() }.distinct()
        val isArea = refs.any { it.contains("StopArea", ignoreCase = true) }
        val allLines = current.allLines || current.line.isEmpty()
        val key = getApiKey(context)
        val localStops = stops.filter { !it.uid.startsWith(PREFIX_ALL_STOP) }.distinctBy { it.uid }
        val choices = mutableListOf<StopConfig>()

        if (isArea) {
            // Un StopArea configuré sans direction (« tous sens ») bascule directement
            // entre ses directions ; un arrêt configuré avec direction revient sur sa
            // configuration d'origine après avoir fait le tour.
            val local = localStops.filter { s ->
                val sRefs = (s.refs + s.ref).filter { it.isNotEmpty() }
                sRefs.any { refs.contains(it) }
            }
            val discovered = discoverQuayChoices(current, base, allLines, key)
            for (s in local) {
                if (s.dir == null && discovered.isNotEmpty()) continue
                if (choices.none { sameQuay(it, s) }) choices.add(s)
            }
            for (candidate in discovered) {
                if (choices.none { sameQuay(it, candidate) }) choices.add(candidate)
            }
        } else {
            // Bus/tram/métro : les autres quais sont ceux de la même zone d'arrêts,
            // jamais des homonymes trouvés par leur nom dans une autre commune.
            val discovered = try {
                discoverQuayChoices(current, base, allLines, key)
            } catch (_: Exception) {
                emptyList()
            }
            val stationRefs = (discovered.map { it.ref } + current.ref)
                .filter { it.isNotEmpty() }
                .toSet()
            val local = localStops.filter { s ->
                val sRefs = (s.refs + s.ref).filter { it.isNotEmpty() }
                sRefs.any { stationRefs.contains(it) }
            }
            for (candidate in discovered) {
                val configured = local.firstOrNull { sameTarget(it, candidate) }
                val choice = configured ?: candidate
                if (choices.none { sameQuay(it, choice) }) choices.add(choice)
            }
        }

        if (choices.none { sameQuay(it, current) }) choices.add(current)
        if (choices.size < 2) return current

        val currentIndex = choices.indexOfFirst { sameQuay(it, current) }
        val nextIndex = if (currentIndex >= 0) (currentIndex + 1) % choices.size else 0
        val next = choices[nextIndex]
        setWidgetStopPickerOpen(context, appWidgetId, false)
        setWidgetAllLines(context, appWidgetId, next.allLines || next.line.isEmpty())
        if (localStops.any { it.uid == next.uid }) {
            setWidgetStopUid(context, appWidgetId, next.uid)
        } else {
            setWidgetOverrideStop(context, appWidgetId, next)
        }
        return resolveStopForWidget(context, appWidgetId)
    }

    private fun sameQuay(a: StopConfig, b: StopConfig): Boolean =
        a.ref == b.ref && (a.dir ?: "") == (b.dir ?: "")

    /**
     * Même quai et même mode (ligne unique ou toutes lignes) : évite de basculer
     * vers la carte d'une autre ligne configurée sur le même quai.
     */
    private fun sameTarget(configured: StopConfig, target: StopConfig): Boolean {
        if (!sameQuay(configured, target)) return false
        val configuredAll = configured.allLines || configured.line.isEmpty()
        val targetAll = target.allLines || target.line.isEmpty()
        return configuredAll == targetAll && (targetAll || configured.line == target.line)
    }

    /**
     * Découvre les autres quais / sens du même arrêt :
     * - StopArea (RER/train) : même ref, autres DirectionRef via PRIM ;
     * - StopPoint (bus/tram/métro) : autres quais de la même zone d'arrêts
     *   du référentiel IDFM (`arrets` / `arrets-lignes`), enrichis des
     *   destinations PRIM si une clé existe.
     */
    private fun discoverQuayChoices(
        current: StopConfig,
        base: String,
        allLines: Boolean,
        key: String
    ): List<StopConfig> {
        val refs = (current.refs + current.ref).filter { it.isNotEmpty() }.distinct()
        val isArea = refs.any { it.contains("StopArea", ignoreCase = true) }

        if (isArea) {
            val rd = if (key.isEmpty()) RefDirs() else try {
                StopsService.refDirections(current.ref, key)
            } catch (_: Exception) {
                RefDirs()
            }
            val currentDir = current.dir
            return rd.byDir
                .filter { it.dir != currentDir }
                .map { info ->
                    val label = if (info.dests.isNotEmpty()) {
                        "→ " + info.dests.joinToString(" · ")
                    } else {
                        "sens " + info.dir
                    }
                    current.copy(
                        uid = "QUAY:${current.ref}:${info.dir}",
                        ref = current.ref,
                        refs = refs,
                        line = if (allLines) "" else current.line,
                        allLines = allLines,
                        dir = info.dir,
                        name = "$base ($label)"
                    )
                }
        }

        val candidates = try {
            OpenDataClient.findOtherQuays(current.ref, if (allLines) null else current.line)
        } catch (_: Exception) {
            emptyList()
        }
        return candidates.map { r ->
            val ref = "STIF:StopPoint:Q:${r.id}:"
            val rd = if (key.isEmpty()) RefDirs() else try {
                StopsService.refDirections(ref, key)
            } catch (_: Exception) {
                RefDirs()
            }
            val lineDirs = if (!allLines) rd.perLine[current.line] else null
            val dests = (lineDirs?.dests ?: rd.dests).take(2)
            val label = if (dests.isNotEmpty()) {
                "→ " + dests.joinToString(" · ")
            } else {
                "Quai ${r.id}"
            }
            StopConfig(
                uid = "QUAY:$ref:${current.line}",
                ref = ref,
                refs = listOf(ref),
                line = if (allLines) "" else current.line,
                allLines = allLines,
                dir = null,
                name = "$base ($label)",
                lineName = if (allLines) "Toutes" else current.lineName,
                mode = current.mode?.ifEmpty { r.mode } ?: r.mode,
                town = current.town?.ifEmpty { r.town } ?: r.town
            )
        }
    }
}
