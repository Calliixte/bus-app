package fr.mesarrets.app

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.cos

/**
 * Client open data IDFM (sans clé) : référentiel des lignes et recherche d'arrêts
 * (équivalent de src/server/openData.js).
 */
object OpenDataClient {
    private val HEX_COLOR_REGEX = Regex("^#[0-9a-fA-F]{3,8}$")
    private val STOP_AREA_REGEX = Regex("StopPlace|StopArea|zd[ac]", RegexOption.IGNORE_CASE)
    private val RAIL_MODE_REGEX = Regex("rail|train|rer", RegexOption.IGNORE_CASE)
    private val SANITIZE_REGEX = Regex("[\"(),\\\\]")
    private val STOP_REF_CODE_REGEX =
        Regex("^(?:STIF:(?:StopPoint:Q|StopArea:SP):|IDFM:(?:monomodalStopPlace:)?)(\\d+):?$")

    private data class RefStopRecord(
        val id: String,
        val name: String,
        val zdaid: String,
        val town: String,
        val mode: String,
        val lon: Double,
        val lat: Double
    )

    private data class StopLineRow(
        val lineId: String,
        val label: String,
        val mode: String
    )

    private fun hexOk(v: String?): Boolean = v != null && HEX_COLOR_REGEX.matches(v)

    private fun fetchRecords(dataset: String, where: String, limit: Int = 100): List<JSONObject> {
        val encodedWhere = URLEncoder.encode(where, "UTF-8")
        val urlStr = "${Constants.OPEN_DATA_BASE_URL}$dataset/records?limit=$limit&where=$encodedWhere"
        val results = fetchJson(urlStr).optJSONArray("results") ?: return emptyList()
        val list = mutableListOf<JSONObject>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            list.add(r)
        }
        return list
    }

    private fun parseRefStop(o: JSONObject): RefStopRecord? {
        val id = o.optString("arrid", "")
        if (id.isEmpty()) return null
        val geo = o.optJSONObject("arrgeopoint")
        return RefStopRecord(
            id = id,
            name = o.optString("arrname", ""),
            zdaid = o.optString("zdaid", ""),
            town = o.optString("arrtown", ""),
            mode = o.optString("arrtype", ""),
            lon = geo?.optDouble("lon", Double.NaN) ?: Double.NaN,
            lat = geo?.optDouble("lat", Double.NaN) ?: Double.NaN
        )
    }

    private fun normalizeStopName(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .trim()

    private fun distanceSq(a: RefStopRecord, b: RefStopRecord): Double {
        if (a.lon.isNaN() || a.lat.isNaN() || b.lon.isNaN() || b.lat.isNaN()) return Double.MAX_VALUE
        val dx = (a.lon - b.lon) * cos(Math.toRadians((a.lat + b.lat) / 2.0))
        val dy = a.lat - b.lat
        return dx * dx + dy * dy
    }

    fun stopRefCode(ref: String): String? =
        STOP_REF_CODE_REGEX.matchEntire(ref.trim())?.groupValues?.get(1)

    private fun fetchJson(urlStr: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseLineInfo(id: String, r: JSONObject): LineInfo {
        val rawColor = r.optString("colourweb_hexa", "").let { if (it.isNotEmpty()) "#$it" else "#667785" }
        val rawText = r.optString("textcolourweb_hexa", "").let { if (it.isNotEmpty()) "#$it" else "#ffffff" }
        val pictoUrl = r.optJSONObject("picto")?.optString("url", "") ?: ""

        return LineInfo(
            name = r.optString("shortname_line", "").ifEmpty { id },
            color = if (hexOk(rawColor)) rawColor else "#667785",
            text = if (hexOk(rawText)) rawText else "#ffffff",
            mode = r.optString("transportmode", ""),
            picto = pictoUrl
        )
    }

    /**
     * Nom, couleurs et logo d'une ligne (open data IDFM, sans clé, cache 24 h).
     */
    fun lineInfo(id: String): LineInfo = Cache.cached("line$id", Constants.LINE_CACHE_TTL_MS) {
        val cleanId = id.take(20).replace(SANITIZE_REGEX, "")
        val whereClause = URLEncoder.encode("id_line=\"$cleanId\"", "UTF-8")
        val urlStr = "${Constants.OPEN_DATA_BASE_URL}referentiel-des-lignes/records?limit=1&where=$whereClause"
        val json = fetchJson(urlStr)
        val r = json.optJSONArray("results")?.optJSONObject(0) ?: JSONObject()
        parseLineInfo(id, r)
    }

    /** Précharge les infos de plusieurs lignes en une seule requête Open Data. */
    private fun prefetchLineInfos(ids: Collection<String>) {
        val clean = ids.mapNotNull { raw ->
            raw.take(20).replace(SANITIZE_REGEX, "").trim().takeIf { it.isNotEmpty() }
        }.distinct().filter { Cache.peek<LineInfo>("line$it") == null }
        if (clean.isEmpty()) return

        val where = "id_line in (" + clean.joinToString(",") { "\"$it\"" } + ")"
        val rows = fetchRecords("referentiel-des-lignes", where, 100)
        val byId = rows.associateBy { it.optString("id_line", "") }
        for (id in clean) {
            val r = byId[id] ?: JSONObject()
            Cache.cached("line$id", Constants.LINE_CACHE_TTL_MS) { parseLineInfo(id, r) }
        }
    }

    private fun isRailModeValue(mode: String): Boolean =
        Regex("train|rail|rapid|metro", RegexOption.IGNORE_CASE).containsMatchIn(mode)

    private fun datasetStopId(ref: String): String? {
        val code = stopRefCode(ref) ?: return null
        return if (ref.contains("StopArea", ignoreCase = true)) {
            "IDFM:monomodalStopPlace:$code"
        } else {
            "IDFM:$code"
        }
    }

    /**
     * Regroupe les lignes desservant chaque arrêt configuré, pour le sélecteur
     * d'arrêts du widget : le nom de l'arrêt et TOUTES ses lignes remplacent la
     * direction comme information principale. Deux requêtes Open Data au total
     * (arrêts-lignes puis référentiel des lignes), résultats mis en cache 24 h.
     */
    fun prefetchStopLines(refs: Collection<String>) {
        val uniqueRefs = refs.filter { it.isNotBlank() }.distinct()
        val missingRefs = uniqueRefs.filter { Cache.peek<List<WidgetStopBadge>>("stoplines|$it") == null }
        if (missingRefs.isEmpty()) return

        val refsByStopId = mutableMapOf<String, MutableList<String>>()
        for (ref in missingRefs) {
            val stopId = datasetStopId(ref) ?: continue
            refsByStopId.getOrPut(stopId) { mutableListOf() }.add(ref)
        }
        if (refsByStopId.isEmpty()) return

        val idsClause = refsByStopId.keys.joinToString(",") { "\"$it\"" }
        val rows = fetchRecords("arrets-lignes", "stop_id in ($idsClause)", 100)

        val byStop = mutableMapOf<String, MutableList<StopLineRow>>()
        for (row in rows) {
            val stopId = row.optString("stop_id", "")
            val shortId = row.optString("id", "").substringAfterLast(':')
            val label = row.optString("shortname", "").ifEmpty { shortId }
            if (stopId.isEmpty() || shortId.isEmpty()) continue
            byStop.getOrPut(stopId) { mutableListOf() }
                .add(StopLineRow(shortId, label, row.optString("mode", "")))
        }
        prefetchLineInfos(byStop.values.flatten().map { it.lineId })

        for ((stopId, targetRefs) in refsByStopId) {
            val badges = byStop[stopId].orEmpty()
                .distinctBy { it.lineId.uppercase() }
                .sortedBy { it.label.lowercase() }
                .map {
                    WidgetStopBadge(
                        label = it.label,
                        lineId = it.lineId,
                        rail = isRailModeValue(it.mode)
                    )
                }
            for (ref in targetRefs) {
                Cache.cached("stoplines|$ref", Constants.ZONE_CACHE_TTL_MS) { badges }
            }
        }
    }

    /**
     * Retrouve les autres quais du même arrêt (même zone d'arrêts dans le
     * référentiel IDFM), sans recherche nominale :
     * - `arrets` : arrid du quai courant -> zdaid -> tous les arrêts de la zone ;
     * - `arrets-lignes` : quais de la zone desservis par la même ligne (ou, en
     *   mode « toutes les lignes », partageant au moins une ligne avec le quai courant).
     */
    fun findOtherQuays(ref: String, line: String?): List<RefZoneStop> {
        val code = stopRefCode(ref) ?: return emptyList()
        val hasLine = !line.isNullOrBlank()
        val cleanLine = line.orEmpty().trim().replace(SANITIZE_REGEX, "").take(20)
        val lineId = if (hasLine) {
            if (cleanLine.startsWith("IDFM:")) cleanLine else "IDFM:$cleanLine"
        } else {
            null
        }
        if (hasLine && lineId == "IDFM:") return emptyList()

        return Cache.cached("quays|$code|${lineId.orEmpty()}", Constants.ZONE_CACHE_TTL_MS) {
            val own = fetchRecords("arrets", "arrid=\"$code\"", 1)
                .firstOrNull()?.let(::parseRefStop)
                ?: return@cached emptyList()
            if (own.zdaid.isEmpty()) return@cached emptyList()

            val zoneRecords = fetchRecords("arrets", "zdaid=\"${own.zdaid}\"", 100)
                .mapNotNull(::parseRefStop)
            val zoneStops = zoneRecords.ifEmpty { listOf(own) }
            val current = zoneStops.firstOrNull { it.id == own.id } ?: own
            val others = zoneStops.filter { it.id != own.id }
            if (others.isEmpty()) return@cached emptyList()

            val zoneStopIds = zoneStops.joinToString(",") { "\"IDFM:${it.id}\"" }
            val where = if (lineId != null) {
                "id=\"$lineId\" and stop_id in ($zoneStopIds)"
            } else {
                "stop_id in ($zoneStopIds)"
            }
            val assoc = fetchRecords("arrets-lignes", where, 100)
            val linesByStop = mutableMapOf<String, MutableSet<String>>()
            for (r in assoc) {
                val stopId = r.optString("stop_id", "")
                val candidateLine = r.optString("id", "")
                if (stopId.isNotEmpty() && candidateLine.isNotEmpty()) {
                    linesByStop.getOrPut(stopId) { mutableSetOf() }.add(candidateLine)
                }
            }

            val candidates = if (lineId != null) {
                others.filter { linesByStop["IDFM:${it.id}"]?.contains(lineId) == true }
            } else {
                val currentLines = linesByStop["IDFM:${current.id}"].orEmpty()
                if (currentLines.isEmpty()) {
                    emptyList()
                } else {
                    others.filter { candidate ->
                        linesByStop["IDFM:${candidate.id}"].orEmpty().any { it in currentLines }
                    }
                }
            }
            val currentName = normalizeStopName(current.name)
            val sameName = candidates.filter { normalizeStopName(it.name) == currentName }
            val preferred = if (sameName.isNotEmpty()) sameName else candidates
            preferred.sortedBy { distanceSq(it, current) }.map { r ->
                RefZoneStop(
                    id = r.id,
                    name = r.name,
                    town = r.town,
                    mode = r.mode,
                    lon = r.lon,
                    lat = r.lat
                )
            }
        }
    }

    /**
     * Recherche d'arrêts par nom (open data IDFM, sans clé).
     */
    fun search(q: String): List<RawSearchStop> {
        val clean = q.take(50).replace(SANITIZE_REGEX, "").trim()
        if (clean.length < 3) return emptyList()

        val whereClause = URLEncoder.encode("search(stop_name,\"$clean\")", "UTF-8")
        // limit élevé : un arrêt peut combiner beaucoup de (ligne, quai) ; indispensable
        // pour lister TOUTES les lignes d'un quai dans les boutons « Toutes les lignes — par sens ».
        val urlStr = "${Constants.OPEN_DATA_BASE_URL}arrets-lignes/records?limit=100&where=$whereClause"
        val json = fetchJson(urlStr)
        return parseRawSearchStops(json)
    }

    /** Extraction pure des résultats de recherche, testable sans réseau. */
    internal fun parseRawSearchStops(json: JSONObject): List<RawSearchStop> {
        val results = json.optJSONArray("results") ?: return emptyList()

        val list = mutableListOf<RawSearchStop>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val stopId = r.optString("stop_id", "")
            val code = stopId.substringAfterLast(':')
            if (code.isEmpty()) continue
            val mode = r.optString("mode", "")
            val isStopArea = STOP_AREA_REGEX.containsMatchIn(stopId) || RAIL_MODE_REGEX.containsMatchIn(mode)
            val prefix = if (isStopArea) "STIF:StopArea:SP:" else "STIF:StopPoint:Q:"
            val lineId = r.optString("id", "").substringAfterLast(':')

            list.add(
                RawSearchStop(
                    ref = "$prefix$code:",
                    stopCode = code,
                    line = lineId,
                    name = r.optString("stop_name", "?"),
                    lineName = r.optString("shortname", "?"),
                    mode = mode,
                    town = r.optString("nom_commune", "")
                )
            )
        }
        return list
    }
}
