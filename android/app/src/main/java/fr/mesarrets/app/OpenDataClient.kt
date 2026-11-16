package fr.mesarrets.app

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Client open data IDFM (sans clé) : référentiel des lignes et recherche d'arrêts
 * (équivalent de src/server/openData.js).
 */
object OpenDataClient {
    private val HEX_COLOR_REGEX = Regex("^#[0-9a-fA-F]{3,8}$")
    private val STOP_AREA_REGEX = Regex("StopPlace|StopArea|zd[ac]", RegexOption.IGNORE_CASE)
    private val RAIL_MODE_REGEX = Regex("rail|train|rer", RegexOption.IGNORE_CASE)
    private val SANITIZE_REGEX = Regex("[\"(),\\\\]")

    private fun hexOk(v: String?): Boolean = v != null && HEX_COLOR_REGEX.matches(v)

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

    /**
     * Nom, couleurs et logo d'une ligne (open data IDFM, sans clé, cache 24 h).
     */
    fun lineInfo(id: String): LineInfo = Cache.cached("line$id", Constants.LINE_CACHE_TTL_MS) {
        val cleanId = id.take(20).replace(SANITIZE_REGEX, "")
        val whereClause = URLEncoder.encode("id_line=\"$cleanId\"", "UTF-8")
        val urlStr = "${Constants.OPEN_DATA_BASE_URL}referentiel-des-lignes/records?limit=1&where=$whereClause"
        val json = fetchJson(urlStr)
        val r = json.optJSONArray("results")?.optJSONObject(0) ?: JSONObject()

        val rawColor = r.optString("colourweb_hexa", "").let { if (it.isNotEmpty()) "#$it" else "#667785" }
        val rawText = r.optString("textcolourweb_hexa", "").let { if (it.isNotEmpty()) "#$it" else "#ffffff" }
        val pictoUrl = r.optJSONObject("picto")?.optString("url", "") ?: ""

        LineInfo(
            name = r.optString("shortname_line", "").ifEmpty { id },
            color = if (hexOk(rawColor)) rawColor else "#667785",
            text = if (hexOk(rawText)) rawText else "#ffffff",
            mode = r.optString("transportmode", ""),
            picto = pictoUrl
        )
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
