package fr.mesarrets.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Logique métier : prochains passages d'un arrêt suivi (ligne unique OU toutes les lignes
 * passant à l'arrêt), repli StopPoint -> StopArea et recherche groupée.
 */
object StopsService {
    private val WORD_REGEX = Regex("^\\w+$")

    /** Widget de couverture : timeline scrollable sur les 2 prochaines heures. */
    const val WIDGET_HORIZON_MIN = 120
    const val WIDGET_MAX_ROWS = 30

    private fun parseEpochMillis(isoTime: String?): Long? {
        if (isoTime.isNullOrEmpty()) return null
        return try {
            Instant.parse(isoTime).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Récupère les prochains passages d'un arrêt.
     * Si stop.allLines est vrai (ou stop.line est vide), récupère toutes les lignes passant
     * à cet arrêt (sur l'ensemble de ses quais/refs), garantit qu'au moins le prochain passage
     * de chaque ligne présente est inclus, et enrichit chaque passage avec le badge de sa ligne.
     *
     * @param maxRows nombre maximum de passages conservés (6 pour les cartes de l'appli).
     * @param horizonMinutes si > 0, conserve TOUS les passages dans les N prochaines
     *   minutes (120 pour le widget scrollable « 2 h »), sans élagage « une ligne d'abord ».
     */
    fun departures(
        stop: StopConfig,
        key: String,
        maxRows: Int = 6,
        horizonMinutes: Int = 0
    ): StopDepartureResult = departuresWith(
        stop = stop,
        maxRows = maxRows,
        horizonMinutes = horizonMinutes,
        nowMs = System.currentTimeMillis(),
        fetchVisits = { ref -> PrimClient.visitsOf(ref, key) },
        fetchLineInfo = { id -> OpenDataClient.lineInfo(id) }
    )

    /** Cœur testable de [departures] : dépendances réseau et horloge injectées. */
    internal fun departuresWith(
        stop: StopConfig,
        maxRows: Int = 6,
        horizonMinutes: Int = 0,
        nowMs: Long = System.currentTimeMillis(),
        fetchVisits: (String) -> List<MonitoredVisit>,
        fetchLineInfo: (String) -> LineInfo
    ): StopDepartureResult {
        val isAllLines = stop.allLines || stop.line.isEmpty()
        val wide = horizonMinutes > 0
        val endMs = nowMs + horizonMinutes * 60_000L
        val targetRefs = (stop.refs + stop.ref).filter { it.isNotEmpty() }.distinct()

        val allVisits = mutableListOf<MonitoredVisit>()
        for (ref in targetRefs) {
            var vs = fetchVisits(ref)
            if (vs.isEmpty()) {
                val alt = PrimClient.altRef(ref)
                if (alt != null) {
                    vs = fetchVisits(alt)
                }
            }
            allVisits.addAll(vs)
        }

        val mine = if (isAllLines) {
            allVisits
        } else {
            allVisits.filter { m -> m.lineRef.contains(":${stop.line}:") }
        }

        if (allVisits.isNotEmpty() && mine.isEmpty()) {
            return StopDepartureResult(arrivals = emptyList())
        }

        val dirs = mine.map { PrimClient.dirKey(it) }.filter { it.isNotEmpty() }.distinct().sorted()
        val cutoff = nowMs - 60_000L

        // Le filtre « sens » s'applique aussi en mode « Toutes les lignes » sur un
        // StopArea RER/train (un seul identifiant pour les 2 sens). Sur un StopPoint
        // (bus/tram/métro) le quai détermine déjà le sens : un `dir` hérité d'une seule
        // ligne (DirectionRef propre à cette ligne) filtrerait à tort les autres lignes.
        val areaMode = targetRefs.any { it.contains("StopArea", ignoreCase = true) }
        val filteredByDir = if (!stop.dir.isNullOrEmpty() && (!isAllLines || areaMode)) {
            mine.filter { PrimClient.dirKey(it) == stop.dir }
        } else {
            mine
        }

        data class TimedCandidate(
            val ms: Long,
            val iso: String,
            val dest: String,
            val lineId: String
        )

        val candidates = filteredByDir
            .mapNotNull { m ->
                val t = m.bestTime ?: return@mapNotNull null
                val ms = parseEpochMillis(t) ?: return@mapNotNull null
                if (ms <= cutoff) return@mapNotNull null
                if (wide && ms > endMs) return@mapNotNull null
                TimedCandidate(
                    ms = ms,
                    iso = t,
                    dest = PrimClient.destOf(m),
                    lineId = m.lineId.ifEmpty { stop.line }
                )
            }
            .distinctBy { "${it.lineId}|${it.iso}|${it.dest}" }
            .sortedBy { it.ms }

        // En mode « Toutes les lignes » (hors horizon 2 h du widget), sélectionne
        // d'abord le prochain passage de chaque ligne distincte pour qu'aucune ligne
        // ne soit masquée, puis complète chronologiquement. Sur 2 h on garde tout
        // l'ordre chronologique : c'est une timeline que l'utilisateur fait défiler.
        val selectedCandidates = if (isAllLines && !wide && candidates.size > 1) {
            val picked = mutableListOf<TimedCandidate>()
            val seenLineKeys = mutableSetOf<String>()
            for (c in candidates) {
                val k = c.lineId.ifEmpty { c.dest }
                if (seenLineKeys.add(k)) {
                    picked.add(c)
                }
            }
            for (c in candidates) {
                if (picked.size >= maxRows) break
                if (!picked.contains(c)) {
                    picked.add(c)
                }
            }
            picked.sortedBy { it.ms }.take(maxRows)
        } else {
            candidates.take(maxRows)
        }

        val lineInfoMap = mutableMapOf<String, LineInfo>()
        for (lid in selectedCandidates.map { it.lineId }.filter { WORD_REGEX.matches(it) }.distinct()) {
            try {
                lineInfoMap[lid] = fetchLineInfo(lid)
            } catch (_: Exception) {
                // repli sur l'identifiant brut
            }
        }

        val rows = selectedCandidates.map { c ->
            val li = lineInfoMap[c.lineId]
            Arrival(
                t = c.iso,
                dest = c.dest,
                line = c.lineId,
                lineName = li?.name ?: stop.lineName ?: c.lineId.ifEmpty { "?" },
                lineColor = li?.color ?: "#667785",
                lineText = li?.text ?: "#ffffff",
                lineMode = li?.mode ?: stop.mode ?: "",
                linePicto = li?.picto ?: ""
            )
        }

        val byDir = dirs.map { d ->
            val destsForDir = mine
                .filter { PrimClient.dirKey(it) == d }
                .map { PrimClient.destOf(it) }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(2)
            DirInfo(dir = d, dests = destsForDir)
        }

        val summaryDests = if (isAllLines) {
            val lineNames = rows.map { it.lineName }.filter { it.isNotEmpty() }.distinct()
            if (lineNames.isNotEmpty()) listOf("Lignes " + lineNames.joinToString(" · "))
            else rows.map { it.dest }.filter { it.isNotEmpty() }.distinct().take(2)
        } else {
            rows.map { it.dest }.filter { it.isNotEmpty() }.distinct().take(2)
        }

        return StopDepartureResult(
            arrivals = rows,
            dests = summaryDests,
            dirs = dirs,
            byDir = byDir
        )
    }

    /**
     * Sens de circulation d'un quai/arrêt, TOUTES lignes confondues ET par ligne,
     * à partir d'un seul appel PRIM sans filtre de ligne (cache 60 s).
     *
     * Discriminant de direction : pour les bus/trams/métros chaque quai (stop_id)
     * ne dessert qu'un sens — les lignes d'un même quai vont donc toutes dans la
     * même direction. Pour les RER/trains (StopArea), un seul identifiant couvre
     * les 2 sens : c'est le DirectionRef PRIM qui les distingue (exposés via byDir).
     */
    fun refDirections(ref: String, key: String): RefDirs {
        return Cache.cached("refdirs|$ref", Constants.DIRS_CACHE_TTL_MS) {
            // L'échec est mis en cache 60 s (résultat vide) pour protéger le quota PRIM.
            try {
                var vs = PrimClient.visitsOf(ref, key)
                if (vs.isEmpty()) {
                    val alt = PrimClient.altRef(ref)
                    if (alt != null) vs = PrimClient.visitsOf(alt, key)
                }
                buildRefDirs(vs)
            } catch (_: Exception) {
                RefDirs()
            }
        }
    }

    /** Agrège les sens/destinations d'un ensemble de passages, sans réseau. */
    internal fun buildRefDirs(visits: List<MonitoredVisit>): RefDirs {
        fun destsOf(list: List<MonitoredVisit>) =
            list.map { PrimClient.destOf(it) }.filter { it.isNotEmpty() }.distinct().take(2)
        fun dirsOf(list: List<MonitoredVisit>) =
            list.map { PrimClient.dirKey(it) }.filter { it.isNotEmpty() }.distinct().sorted()

        val dirs = dirsOf(visits)
        val byDir = dirs.map { d -> DirInfo(d, destsOf(visits.filter { PrimClient.dirKey(it) == d })) }
        val perLine = visits.map { it.lineId }.filter { WORD_REGEX.matches(it) }.distinct()
            .associateWith { lid ->
                val lv = visits.filter { it.lineId == lid }
                val ldirs = dirsOf(lv)
                LineDirs(
                    dirs = ldirs,
                    dests = destsOf(lv),
                    byDir = ldirs.map { d -> DirInfo(d, destsOf(lv.filter { PrimClient.dirKey(it) == d })) }
                )
            }
        return RefDirs(dirs = dirs, dests = destsOf(visits), byDir = byDir, perLine = perLine)
    }

    /**
     * Lecture immédiate (0 ms, sans réseau) du dernier résultat calculé pour un arrêt de widget.
     */
    fun peekDeparturesForWidget(stopUid: String): StopDepartureResult? {
        return Cache.peek("widget_dep|$stopUid", maxAgeMs = 300_000L)
    }

    /**
     * Récupère les passages pour le widget (gère l'onglet « Tous » multi-arrêts ainsi que chaque arrêt)
     * et mémorise le résultat dans le cache rapide pour un basculement d'onglet instantané.
     */
    fun departuresForWidget(context: Context, stop: StopConfig, key: String): StopDepartureResult {
        val result = if (stop.uid == ConfigStore.UID_ALL_STOPS) {
            val stopsList = ConfigStore.getStops(context)
            val merged = mutableListOf<Pair<Long, Arrival>>()
            var lastError: String? = null
            for (s in stopsList) {
                try {
                    val dep = departures(s, key, maxRows = WIDGET_MAX_ROWS, horizonMinutes = WIDGET_HORIZON_MIN)
                    val sBase = ConfigStore.baseStopName(s.name)
                    for (a in dep.arrivals) {
                        val ms = parseEpochMillis(a.t) ?: continue
                        val enrichedDest = if (a.dest.isNotEmpty() && !a.dest.contains(sBase, ignoreCase = true)) {
                            "${a.dest} · $sBase"
                        } else if (a.dest.isEmpty()) {
                            sBase
                        } else {
                            a.dest
                        }
                        merged.add(ms to a.copy(dest = enrichedDest))
                    }
                } catch (e: Exception) {
                    lastError = e.message
                }
            }
            if (merged.isEmpty() && lastError != null) {
                StopDepartureResult(error = lastError)
            } else {
                val sorted = merged
                    .distinctBy { (_, a) -> "${a.line}|${a.t}|${a.dest}" }
                    .sortedBy { it.first }
                // Timeline sur 2 h : ordre chronologique pur (le scroll permet de tout voir),
                // plus d'élagage « une ligne/arrêt d'abord » qui casserait la chronologie.
                val finalRows = sorted.map { it.second }.take(WIDGET_MAX_ROWS)
                val lineNames = finalRows.map { it.lineName }.filter { it.isNotEmpty() }.distinct()
                val summary = if (lineNames.isNotEmpty()) {
                    listOf("Lignes " + lineNames.joinToString(" · "))
                } else {
                    emptyList()
                }
                StopDepartureResult(arrivals = finalRows, dests = summary)
            }
        } else {
            departures(stop, key, maxRows = WIDGET_MAX_ROWS, horizonMinutes = WIDGET_HORIZON_MIN)
        }
        Cache.cached("widget_dep|${stop.uid}", 0L) { result }
        return result
    }

    /**
     * Équivalent de GET /api/data dans routes.js.
     */
    fun getDataJson(context: Context): JSONObject {
        val key = ConfigStore.getApiKey(context)
        if (key.isEmpty()) {
            return JSONObject().put("error", "Pas de clé API")
        }
        val stopsList = ConfigStore.getStops(context)
        val stopsJson = JSONObject()
        val linesJson = JSONObject()
        val discoveredLines = mutableSetOf<String>()

        for (s in stopsList) {
            if (WORD_REGEX.matches(s.line)) discoveredLines.add(s.line)
            try {
                // L’écran de détail ouvre une timeline de 2 h. Garder jusqu’à
                // 30 passages permet d’exposer l’horizon sans tronquer à 6.
                val dep = departures(s, key, maxRows = 30)
                dep.arrivals.forEach { a ->
                    if (WORD_REGEX.matches(a.line)) discoveredLines.add(a.line)
                }
                val maxArr = 30
                stopsJson.put(s.uid, dep.toJson(maxArrivals = maxArr))
            } catch (e: Exception) {
                stopsJson.put(s.uid, JSONObject().put("error", e.message ?: "Erreur"))
            }
        }

        for (id in discoveredLines) {
            try {
                linesJson.put(id, OpenDataClient.lineInfo(id).toJson())
            } catch (_: Exception) {
                linesJson.put(id, JSONObject.NULL)
            }
        }

        return JSONObject().apply {
            put("stops", stopsJson)
            put("lines", linesJson)
        }
    }

    /**
     * Équivalent de GET /api/search?q=... dans routes.js.
     */
    fun getSearchJson(context: Context, query: String): JSONArray {
        val q = query.trim()
        if (q.length < 3 || q.length > 50) return JSONArray()

        val flat = OpenDataClient.search(q)

        data class PartMut(
            val ref: String,
            val stopCode: String,
            var dirs: List<String> = emptyList(),
            var dests: List<String> = emptyList(),
            var byDir: List<DirInfo> = emptyList(),
            // Toutes lignes confondues sur le quai (boutons « Toutes les lignes — par sens »)
            var allDests: List<String> = emptyList(),
            var allByDir: List<DirInfo> = emptyList()
        )

        data class GroupMut(
            val name: String,
            val line: String,
            val lineName: String,
            val mode: String,
            val town: String,
            var color: String? = null,
            var text: String? = null,
            var picto: String? = null,
            var lineMode: String? = null,
            val parts: MutableList<PartMut> = mutableListOf()
        )

        val groups = mutableListOf<GroupMut>()
        val seen = mutableMapOf<String, Int>()

        for (r in flat) {
            val k = "${r.name}|${r.line}"
            val idx = seen.getOrPut(k) {
                groups.add(
                    GroupMut(
                        name = r.name,
                        line = r.line,
                        lineName = r.lineName,
                        mode = r.mode,
                        town = r.town
                    )
                )
                groups.lastIndex
            }
            val g = groups[idx]
            if (g.parts.none { it.ref == r.ref }) {
                g.parts.add(PartMut(ref = r.ref, stopCode = r.stopCode))
            }
        }

        val lineIds = groups.map { it.line }.filter { WORD_REGEX.matches(it) }.distinct()
        val infos = mutableMapOf<String, LineInfo>()
        for (id in lineIds) {
            try {
                infos[id] = OpenDataClient.lineInfo(id)
            } catch (_: Exception) {
                // ignore
            }
        }

        for (g in groups) {
            val li = infos[g.line]
            if (li != null) {
                g.color = li.color
                g.text = li.text
                g.picto = li.picto
                if (li.mode.isNotEmpty()) g.lineMode = li.mode
            }
        }

        fun prio(m: String?): Int {
            val lower = (m ?: "").lowercase()
            return when {
                Regex("rapid|rer|rail|train").containsMatchIn(lower) -> 0
                lower.contains("metro") -> 1
                lower.contains("tram") -> 2
                lower.contains("bus") -> 3
                else -> 4
            }
        }

        groups.sortBy { prio(it.lineMode ?: it.mode) }

        val key = ConfigStore.getApiKey(context)
        if (key.isNotEmpty()) {
            // Un seul appel PRIM par quai unique (toutes lignes confondues) : alimente
            // les boutons « Toutes les lignes — par sens » ET les boutons par ligne.
            // Plafonné à 10 quais + cache 60 s (y compris échec) pour protéger le quota.
            val partsByRef = LinkedHashMap<String, MutableList<Pair<GroupMut, PartMut>>>()
            for (g in groups) {
                for (p in g.parts) {
                    partsByRef.getOrPut(p.ref) { mutableListOf() }.add(g to p)
                }
            }
            for ((ref, pairs) in partsByRef.entries.take(10)) {
                val rd = try {
                    refDirections(ref, key)
                } catch (_: Exception) {
                    RefDirs() // conserve le libellé quai
                }
                for ((g, p) in pairs) {
                    val ld = rd.perLine[g.line] ?: LineDirs()
                    p.dirs = ld.dirs
                    p.dests = ld.dests
                    p.byDir = ld.byDir
                    p.allDests = rd.dests
                    p.allByDir = rd.byDir
                }
            }
        }

        val out = JSONArray()
        for (g in groups) {
            val partsJson = JSONArray()
            for (p in g.parts) {
                val byDirJson = JSONArray()
                p.byDir.forEach { byDirJson.put(it.toJson()) }
                val allByDirJson = JSONArray()
                p.allByDir.forEach { allByDirJson.put(it.toJson()) }
                partsJson.put(
                    JSONObject().apply {
                        put("ref", p.ref)
                        put("stopCode", p.stopCode)
                        put("dirs", JSONArray(p.dirs))
                        put("dests", JSONArray(p.dests))
                        put("byDir", byDirJson)
                        put("allDests", JSONArray(p.allDests))
                        put("allByDir", allByDirJson)
                    }
                )
            }
            out.put(
                JSONObject().apply {
                    put("name", g.name)
                    put("line", g.line)
                    put("lineName", g.lineName)
                    put("mode", g.mode)
                    put("town", g.town)
                    put("color", g.color ?: JSONObject.NULL)
                    put("text", g.text ?: JSONObject.NULL)
                    put("picto", g.picto ?: JSONObject.NULL)
                    if (g.lineMode != null) put("lineMode", g.lineMode)
                    put("parts", partsJson)
                }
            )
        }
        return out
    }
}
