package fr.mesarrets.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDataClientTest {
    @Test
    fun `stopRefCode extrait le code des formats IDFM et STIF`() {
        assertEquals("3952", OpenDataClient.stopRefCode("STIF:StopPoint:Q:3952:"))
        assertEquals("45860", OpenDataClient.stopRefCode("STIF:StopArea:SP:45860:"))
        assertEquals("12345", OpenDataClient.stopRefCode("IDFM:12345"))
        assertEquals("678", OpenDataClient.stopRefCode("IDFM:monomodalStopPlace:678"))
        assertEquals("42", OpenDataClient.stopRefCode(" STIF:StopPoint:Q:42: "))
        assertNull(OpenDataClient.stopRefCode("IDFM:"))
        assertNull(OpenDataClient.stopRefCode("inconnu"))
        assertNull(OpenDataClient.stopRefCode("STIF:StopPoint:Q:abc:"))
    }

    @Test
    fun `parseLineInfo lit les couleurs, le nom, le mode et le picto`() {
        val row = JSONObject()
            .put("shortname_line", "4202")
            .put("colourweb_hexa", "112233")
            .put("textcolourweb_hexa", "ffffff")
            .put("transportmode", "Bus")
            .put("picto", JSONObject().put("url", "https://exemple/picto.png"))
        assertEquals(
            LineInfo("4202", "#112233", "#ffffff", "Bus", "https://exemple/picto.png"),
            OpenDataClient.parseLineInfo("C01622", row)
        )
    }

    @Test
    fun `parseLineInfo applique les replis sur les champs absents ou invalides`() {
        assertEquals(
            LineInfo("C01622", "#667785", "#ffffff", "", ""),
            OpenDataClient.parseLineInfo("C01622", JSONObject())
        )
        assertEquals(
            "C01622",
            OpenDataClient.parseLineInfo("C01622", JSONObject().put("shortname_line", "")).name
        )

        val invalid = JSONObject()
            .put("shortname_line", "L1")
            .put("colourweb_hexa", "12")
            .put("textcolourweb_hexa", "xyz")
            .put("picto", JSONObject())
        assertEquals(
            LineInfo("L1", "#667785", "#ffffff", "", ""),
            OpenDataClient.parseLineInfo("C01622", invalid)
        )

        val sized = JSONObject()
            .put("colourweb_hexa", "12345678")
            .put("textcolourweb_hexa", "ABC")
        val parsed = OpenDataClient.parseLineInfo("L2", sized)
        assertEquals("#12345678", parsed.color)
        assertEquals("#ABC", parsed.text)
    }

    @Test
    fun `parseRawSearchStops convertit les quais, zones et modes rail`() {
        assertTrue(OpenDataClient.parseRawSearchStops(JSONObject()).isEmpty())
        assertTrue(OpenDataClient.parseRawSearchStops(JSONObject().put("results", JSONArray())).isEmpty())

        val results = JSONArray()
            .put(JSONObject.NULL)
            .put("pas un objet")
            .put(
                JSONObject()
                    .put("stop_id", "IDFM:monomodalStopPlace:123")
                    .put("id", "STIF:Line::C01728")
                    .put("stop_name", "Grand Bourg")
                    .put("shortname", "D")
                    .put("mode", "Bus")
                    .put("nom_commune", "Ris-Orangis")
            )
            .put(
                JSONObject()
                    .put("stop_id", "IDFM:124")
                    .put("id", "STIF:Line::C01622")
                    .put("stop_name", "Gare Rail")
                    .put("shortname", "RER")
                    .put("mode", "rail")
                    .put("nom_commune", "Paris")
            )
            .put(
                JSONObject()
                    .put("stop_id", "IDFM:125")
                    .put("id", "STIF:Line::C01622")
                    .put("stop_name", "Arret Bus")
                    .put("shortname", "4202")
                    .put("mode", "Bus")
                    .put("nom_commune", "Evry")
            )
            .put(
                JSONObject()
                    .put("stop_id", "IDFM:126")
                    .put("id", "STIF:Line::C1")
                    .put("mode", "Bus")
            )
            .put(
                JSONObject()
                    .put("stop_id", "IDFM:127")
                    .put("id", "STIF:Line::C2")
                    .put("stop_name", "Zone sans nom")
                    .put("shortname", "C2")
                    .put("mode", "Bus")
            )
            .put(JSONObject().put("stop_id", ""))
            .put(JSONObject().put("stop_id", "IDFM:zda:999").put("id", "STIF:Line::C3"))

        val parsed = OpenDataClient.parseRawSearchStops(JSONObject().put("results", results))
        assertEquals(6, parsed.size)

        assertEquals(
            RawSearchStop(
                ref = "STIF:StopArea:SP:123:",
                stopCode = "123",
                line = "C01728",
                name = "Grand Bourg",
                lineName = "D",
                mode = "Bus",
                town = "Ris-Orangis"
            ),
            parsed[0]
        )
        assertEquals("STIF:StopArea:SP:124:", parsed[1].ref)
        assertEquals("STIF:StopPoint:Q:125:", parsed[2].ref)
        assertEquals("C01622", parsed[2].line)
        assertEquals("STIF:StopPoint:Q:126:", parsed[3].ref)
        assertEquals("?", parsed[3].name)
        assertEquals("?", parsed[3].lineName)
        assertEquals("", parsed[3].town)
        assertEquals("STIF:StopPoint:Q:127:", parsed[4].ref)
        assertEquals("STIF:StopArea:SP:999:", parsed[5].ref)
        assertEquals("C3", parsed[5].line)
    }
}
