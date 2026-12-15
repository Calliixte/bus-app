package fr.mesarrets.app

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Client de l'API temps réel PRIM « Prochains passages » (stop-monitoring).
 * Équivalent de src/server/prim.js : appelle PRIM directement depuis le téléphone.
 */
object PrimClient {
    private val STOP_POINT_REGEX = Regex("^STIF:StopPoint:Q:(\\d+):$")

    internal fun buildMonitoringUrl(ref: String): String {
        val encodedRef = URLEncoder.encode(ref, "UTF-8")
        return "${Constants.PRIM_BASE_URL}?MonitoringRef=$encodedRef"
    }

    fun visitsOf(ref: String, key: String): List<MonitoredVisit> {
        val urlStr = buildMonitoringUrl(ref)

        val json = Cache.cached(urlStr, Constants.PRIM_CACHE_TTL_MS) {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty("apikey", key)
                setRequestProperty("Accept", "application/json")
            }
            try {
                val status = conn.responseCode
                if (status == 401 || status == 403) {
                    throw RuntimeException("Clé refusée par PRIM")
                }
                if (status !in 200..299) {
                    throw RuntimeException("Erreur API PRIM ($status)")
                }
                val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                JSONObject(body)
            } finally {
                conn.disconnect()
            }
        }

        return parseVisits(json)
    }

    /** Extraction pure de la réponse stop-monitoring, testable sans réseau. */
    internal fun parseVisits(json: JSONObject): List<MonitoredVisit> {
        val deliveries = json
            .optJSONObject("Siri")
            ?.optJSONObject("ServiceDelivery")
            ?.optJSONArray("StopMonitoringDelivery")
        val firstDelivery = deliveries?.optJSONObject(0)
        val visits = firstDelivery?.optJSONArray("MonitoredStopVisit") ?: return emptyList()

        val result = mutableListOf<MonitoredVisit>()
        for (i in 0 until visits.length()) {
            val v = visits.optJSONObject(i) ?: continue
            val m = v.optJSONObject("MonitoredVehicleJourney") ?: continue
            val lineRef = m.optJSONObject("LineRef")?.optString("value", "") ?: ""
            val directionRef = m.optJSONObject("DirectionRef")?.optString("value", "") ?: ""
            val directionName = m.optJSONArray("DirectionName")?.optJSONObject(0)?.optString("value", "") ?: ""
            val destinationName = m.optJSONArray("DestinationName")?.optJSONObject(0)?.optString("value", "") ?: ""

            val call = m.optJSONObject("MonitoredCall")
            val callDest = call?.optJSONArray("DestinationDisplay")?.optJSONObject(0)?.optString("value", "") ?: ""

            val expDep = call?.optString("ExpectedDepartureTime", "")?.ifEmpty { null }
            val expArr = call?.optString("ExpectedArrivalTime", "")?.ifEmpty { null }
            val aimDep = call?.optString("AimedDepartureTime", "")?.ifEmpty { null }
            val aimArr = call?.optString("AimedArrivalTime", "")?.ifEmpty { null }

            result.add(
                MonitoredVisit(
                    lineRef = lineRef,
                    directionRef = directionRef,
                    directionName = directionName,
                    destinationName = destinationName,
                    callDestinationDisplay = callDest,
                    expectedDepartureTime = expDep,
                    expectedArrivalTime = expArr,
                    aimedDepartureTime = aimDep,
                    aimedArrivalTime = aimArr,
                    rawJson = m
                )
            )
        }
        return result
    }

    /**
     * RER/Transilien : les données sont souvent sur la zone d'arrêt (StopArea)
     * plutôt que sur le quai (StopPoint).
     */
    fun altRef(ref: String): String? {
        val m = STOP_POINT_REGEX.matchEntire(ref) ?: return null
        return "STIF:StopArea:SP:${m.groupValues[1]}:"
    }

    fun dirKey(m: MonitoredVisit): String {
        return m.directionRef.ifEmpty { m.directionName }
    }

    fun destOf(m: MonitoredVisit): String {
        return m.destinationName.ifEmpty { m.callDestinationDisplay }
    }
}
