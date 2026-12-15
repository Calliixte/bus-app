package fr.mesarrets.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    @Test
    fun `StopConfig fait un aller retour JSON complet`() {
        val stop = StopConfig(
            uid = "uid1",
            ref = "STIF:StopPoint:Q:3952:",
            refs = listOf("STIF:StopPoint:Q:3952:", "STIF:StopPoint:Q:3953:"),
            line = "",
            allLines = true,
            dir = "Retour",
            name = "Ratisbonne (Quai 3952)",
            lineName = "4202",
            mode = "Bus",
            town = "Évry",
            wide = true
        )
        val json = stop.toJson()
        assertEquals("uid1", json.getString("uid"))
        assertEquals(2, json.getJSONArray("refs").length())
        assertTrue(json.getBoolean("allLines"))
        assertEquals("Retour", json.getString("dir"))
        assertTrue(json.getBoolean("wide"))

        val parsed = StopConfig.fromJson(JSONObject(json.toString()))
        assertEquals(stop, parsed)

        val single = stop.copy(refs = emptyList(), allLines = false, line = "C01622", wide = false)
        assertEquals(single, StopConfig.fromJson(JSONObject(single.toJson().toString())))
    }

    @Test
    fun `StopConfig omet les champs optionnels vides`() {
        val minimal = StopConfig(uid = "u", ref = "r", line = "C1", name = "n")
        val json = minimal.toJson()
        assertFalse(json.has("refs"))
        assertFalse(json.has("dir"))
        assertFalse(json.has("lineName"))
        assertFalse(json.has("mode"))
        assertFalse(json.has("town"))
        assertFalse(json.has("allLines"))
        assertFalse(json.has("wide"))
        assertEquals(minimal, StopConfig.fromJson(JSONObject(json.toString())))

        val emptyLine = StopConfig(uid = "u", ref = "r", name = "n")
        assertTrue(StopConfig.fromJson(JSONObject(emptyLine.toJson().toString())).allLines)
    }

    @Test
    fun `StopConfig fromJson applique les valeurs par defaut et replis`() {
        val parsed = StopConfig.fromJson(
            JSONObject("""{"refs":["ref1","",null,"ref2"],"allLines":true,"line":"C1","dir":"","lineName":"","mode":"","town":""}""")
        )
        assertEquals("ref1", parsed.ref)
        assertEquals(listOf("ref1", "ref2"), parsed.refs)
        assertEquals("", parsed.line)
        assertTrue(parsed.allLines)
        assertNull(parsed.dir)
        assertNull(parsed.lineName)
        assertNull(parsed.mode)
        assertNull(parsed.town)
        assertFalse(parsed.wide)
        assertTrue(parsed.uid.isNotEmpty())
        assertEquals("?", parsed.name)

        val nameFallback = StopConfig.fromJson(JSONObject("""{"ref":"rX"}"""))
        assertEquals("rX", nameFallback.name)

        val byLine = StopConfig.fromJson(JSONObject("""{"ref":"r","line":"","name":"N","dir":null}"""))
        assertTrue(byLine.allLines)
        assertEquals("", byLine.line)
        assertNull(byLine.dir)

        val fallbackRef = StopConfig.fromJson(JSONObject("""{"refs":["r1"],"name":"N"}"""))
        assertEquals("r1", fallbackRef.ref)
        assertEquals("N", fallbackRef.name)

        val unnamed = StopConfig.fromJson(JSONObject("""{}"""))
        assertEquals("", unnamed.ref)
        assertEquals("?", unnamed.name)
    }

    @Test
    fun `Arrival fait un aller retour et applique les couleurs par defaut`() {
        val arrival = Arrival(
            t = "2026-01-15T10:05:00Z",
            dest = "Juvisy",
            line = "C01622",
            lineName = "4202",
            lineColor = "#112233",
            lineText = "#445566",
            lineMode = "Bus",
            linePicto = "https://img"
        )
        assertEquals(arrival, Arrival.fromJson(JSONObject(arrival.toJson().toString())))

        val minimal = Arrival(t = "t", dest = "d")
        val json = minimal.toJson()
        assertFalse(json.has("line"))
        assertFalse(json.has("lineName"))
        assertFalse(json.has("lineMode"))
        assertFalse(json.has("linePicto"))
        assertEquals("#667785", json.getString("lineColor"))
        assertEquals("#ffffff", json.getString("lineText"))

        val defaults = Arrival.fromJson(JSONObject("""{"t":"t","dest":"d"}"""))
        assertEquals("", defaults.line)
        assertEquals("", defaults.lineName)
        assertEquals("#667785", defaults.lineColor)
        assertEquals("#ffffff", defaults.lineText)
        assertEquals("", defaults.lineMode)
        assertEquals("", defaults.linePicto)
    }

    @Test
    fun `DirInfo LineInfo et StopDepartureResult serialisent correctement`() {
        val dirInfo = DirInfo("A", listOf("Juvisy", "Paris"))
        val dirJson = dirInfo.toJson()
        assertEquals("A", dirJson.getString("dir"))
        assertEquals(2, dirJson.getJSONArray("dests").length())

        val info = LineInfo("4202", "#123456", "#abcdef", "Bus", "picto")
        val infoJson = info.toJson()
        assertEquals("4202", infoJson.getString("name"))
        assertEquals("#123456", infoJson.getString("color"))
        assertEquals("#abcdef", infoJson.getString("text"))
        assertEquals("Bus", infoJson.getString("mode"))
        assertEquals("picto", infoJson.getString("picto"))

        val infoDefaults = LineInfo("4202")
        assertEquals("#667785", infoDefaults.color)
        assertEquals("#ffffff", infoDefaults.text)
        assertEquals("", infoDefaults.mode)
        assertEquals("", infoDefaults.picto)

        val ok = StopDepartureResult(
            arrivals = listOf(
                Arrival("t1", "d1"),
                Arrival("t2", "d2"),
                Arrival("t3", "d3")
            ),
            dests = listOf("d1", "d2"),
            dirs = listOf("A"),
            byDir = listOf(dirInfo)
        )
        val okJson = ok.toJson(maxArrivals = 2)
        assertFalse(okJson.has("error"))
        assertEquals(2, okJson.getJSONArray("arrivals").length())
        assertEquals("d1", okJson.getJSONArray("dests").getString(0))
        assertEquals(1, okJson.getJSONArray("dirs").length())
        assertEquals(1, okJson.getJSONArray("byDir").length())

        val errorJson = StopDepartureResult(error = "boom").toJson()
        assertEquals("boom", errorJson.getString("error"))
        assertFalse(errorJson.has("arrivals"))
        assertFalse(errorJson.has("dests"))
        assertFalse(errorJson.has("dirs"))
        assertFalse(errorJson.has("byDir"))
    }

    @Test
    fun `MonitoredVisit choisit le meilleur horaire et extrait l identifiant de ligne`() {
        fun visit(
            dep: String? = null,
            arr: String? = null,
            aimDep: String? = null,
            aimArr: String? = null,
            lineRef: String = "STIF:Line::C01622:"
        ) = MonitoredVisit(
            lineRef = lineRef,
            directionRef = "D",
            directionName = "Dir",
            destinationName = "Dest",
            callDestinationDisplay = "Call",
            expectedDepartureTime = dep,
            expectedArrivalTime = arr,
            aimedDepartureTime = aimDep,
            aimedArrivalTime = aimArr
        )

        assertEquals("dep", visit(dep = "dep", arr = "arr", aimDep = "ad", aimArr = "aa").bestTime)
        assertEquals("arr", visit(arr = "arr", aimDep = "ad", aimArr = "aa").bestTime)
        assertEquals("ad", visit(aimDep = "ad", aimArr = "aa").bestTime)
        assertEquals("aa", visit(aimArr = "aa").bestTime)
        assertNull(visit().bestTime)
        assertEquals("C01622", visit().lineId)
        assertEquals("C01622", visit(lineRef = "STIF:Line::C01622:").lineId)
    }
}
