package fr.mesarrets.app

import org.json.JSONArray
import org.json.JSONObject

data class StopConfig(
    val uid: String,
    val ref: String,
    val refs: List<String> = emptyList(),
    val line: String = "",
    val allLines: Boolean = false,
    val dir: String? = null,
    val name: String,
    val lineName: String? = null,
    val mode: String? = null,
    val town: String? = null,
    val wide: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("uid", uid)
        put("ref", ref)
        if (refs.isNotEmpty()) put("refs", JSONArray(refs))
        put("line", line)
        if (allLines) put("allLines", true)
        if (!dir.isNullOrEmpty()) put("dir", dir)
        put("name", name)
        if (!lineName.isNullOrEmpty()) put("lineName", lineName)
        if (!mode.isNullOrEmpty()) put("mode", mode)
        if (!town.isNullOrEmpty()) put("town", town)
        if (wide) put("wide", true)
    }

    companion object {
        fun fromJson(o: JSONObject): StopConfig {
            val rawDir = if (o.has("dir") && !o.isNull("dir")) o.optString("dir", "") else ""
            val refsList = mutableListOf<String>()
            val refsArr = o.optJSONArray("refs")
            if (refsArr != null) {
                for (i in 0 until refsArr.length()) {
                    val r = refsArr.optString(i, "")
                    if (r.isNotEmpty()) refsList.add(r)
                }
            }
            val lineVal = o.optString("line", "")
            val allLinesVal = o.optBoolean("allLines", false) || lineVal.isEmpty()
            return StopConfig(
                uid = o.optString("uid", System.currentTimeMillis().toString(36)),
                ref = o.optString("ref", refsList.firstOrNull() ?: ""),
                refs = refsList,
                line = if (o.optBoolean("allLines", false)) "" else lineVal,
                allLines = allLinesVal,
                dir = rawDir.ifEmpty { null },
                name = o.optString("name", o.optString("ref", "?")),
                lineName = o.optString("lineName", "").ifEmpty { null },
                mode = o.optString("mode", "").ifEmpty { null },
                town = o.optString("town", "").ifEmpty { null },
                wide = o.optBoolean("wide", false)
            )
        }
    }
}

data class Arrival(
    val t: String,
    val dest: String,
    val line: String = "",
    val lineName: String = "",
    val lineColor: String = "#667785",
    val lineText: String = "#ffffff",
    val lineMode: String = "",
    val linePicto: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("t", t)
        put("dest", dest)
        if (line.isNotEmpty()) put("line", line)
        if (lineName.isNotEmpty()) put("lineName", lineName)
        if (lineColor.isNotEmpty()) put("lineColor", lineColor)
        if (lineText.isNotEmpty()) put("lineText", lineText)
        if (lineMode.isNotEmpty()) put("lineMode", lineMode)
        if (linePicto.isNotEmpty()) put("linePicto", linePicto)
    }

    companion object {
        /** Relit un passage persisté pour la collection du widget après redémarrage du process. */
        fun fromJson(o: JSONObject): Arrival = Arrival(
            t = o.optString("t", ""),
            dest = o.optString("dest", ""),
            line = o.optString("line", ""),
            lineName = o.optString("lineName", ""),
            lineColor = o.optString("lineColor", "#667785"),
            lineText = o.optString("lineText", "#ffffff"),
            lineMode = o.optString("lineMode", ""),
            linePicto = o.optString("linePicto", "")
        )
    }
}

data class DirInfo(
    val dir: String,
    val dests: List<String>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("dir", dir)
        put("dests", JSONArray(dests))
    }
}

/** Sens et destinations d'une ligne donnée sur un quai/arrêt. */
data class LineDirs(
    val dirs: List<String> = emptyList(),
    val dests: List<String> = emptyList(),
    val byDir: List<DirInfo> = emptyList()
)

/**
 * Sens et destinations d'un quai/arrêt, toutes lignes confondues (dests, byDir)
 * et déclinés par ligne (perLine, clé = identifiant court ex. "C01622").
 */
data class RefDirs(
    val dirs: List<String> = emptyList(),
    val dests: List<String> = emptyList(),
    val byDir: List<DirInfo> = emptyList(),
    val perLine: Map<String, LineDirs> = emptyMap()
)

data class StopDepartureResult(
    val arrivals: List<Arrival> = emptyList(),
    val dests: List<String> = emptyList(),
    val dirs: List<String> = emptyList(),
    val byDir: List<DirInfo> = emptyList(),
    val error: String? = null
) {
    fun toJson(maxArrivals: Int = 2): JSONObject = JSONObject().apply {
        if (error != null) {
            put("error", error)
        } else {
            val arrJson = JSONArray()
            arrivals.take(maxArrivals).forEach { arrJson.put(it.toJson()) }
            put("arrivals", arrJson)
            put("dests", JSONArray(dests))
            put("dirs", JSONArray(dirs))
            val byDirJson = JSONArray()
            byDir.forEach { byDirJson.put(it.toJson()) }
            put("byDir", byDirJson)
        }
    }
}

data class LineInfo(
    val name: String,
    val color: String = "#667785",
    val text: String = "#ffffff",
    val mode: String = "",
    val picto: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("color", color)
        put("text", text)
        put("mode", mode)
        put("picto", picto)
    }
}

data class MonitoredVisit(
    val lineRef: String,
    val directionRef: String,
    val directionName: String,
    val destinationName: String,
    val callDestinationDisplay: String,
    val expectedDepartureTime: String?,
    val expectedArrivalTime: String?,
    val aimedDepartureTime: String?,
    val aimedArrivalTime: String?,
    val rawJson: JSONObject? = null
) {
    val bestTime: String?
        get() = expectedDepartureTime ?: expectedArrivalTime ?: aimedDepartureTime ?: aimedArrivalTime

    /** Extrait l'identifiant court de ligne (ex. "C01622") depuis "STIF:Line::C01622:" */
    val lineId: String
        get() = lineRef.trimEnd(':').substringAfterLast(':')
}

data class RawSearchStop(
    val ref: String,
    val stopCode: String,
    val line: String,
    val name: String,
    val lineName: String,
    val mode: String,
    val town: String
)

/** Autre quai d'un même arrêt dans le référentiel IDFM (même zone d'arrêts). */
data class RefZoneStop(
    val id: String,
    val name: String,
    val town: String,
    val mode: String,
    val lon: Double,
    val lat: Double
)
