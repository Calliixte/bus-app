package fr.mesarrets.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrimClientTest {
    private fun journey(
        lineRef: String = "STIF:Line::C01622:",
        directionRef: String = "D1",
        directionName: String = "Juvisy",
        destinationName: String = "Juvisy Gare",
        callDest: String = "Juvisy",
        expDep: String = "2026-01-15T10:05:00Z",
        expArr: String = "2026-01-15T10:04:00Z",
        aimDep: String = "2026-01-15T10:03:00Z",
        aimArr: String = "2026-01-15T10:02:00Z"
    ): JSONObject {
        val call = JSONObject()
            .put("DestinationDisplay", JSONArray().put(JSONObject().put("value", callDest)))
            .put("ExpectedDepartureTime", expDep)
            .put("ExpectedArrivalTime", expArr)
            .put("AimedDepartureTime", aimDep)
            .put("AimedArrivalTime", aimArr)
        return JSONObject()
            .put("LineRef", JSONObject().put("value", lineRef))
            .put("DirectionRef", JSONObject().put("value", directionRef))
            .put("DirectionName", JSONArray().put(JSONObject().put("value", directionName)))
            .put("DestinationName", JSONArray().put(JSONObject().put("value", destinationName)))
            .put("MonitoredCall", call)
    }

    private fun response(vararg journeys: JSONObject): JSONObject {
        val visits = JSONArray()
        journeys.forEach { visits.put(JSONObject().put("MonitoredVehicleJourney", it)) }
        return JSONObject().put(
            "Siri",
            JSONObject().put(
                "ServiceDelivery",
                JSONObject().put(
                    "StopMonitoringDelivery",
                    JSONArray().put(JSONObject().put("MonitoredStopVisit", visits))
                )
            )
        )
    }

    @Test
    fun `parseVisits extrait les champs d une reponse complete`() {
        val visits = PrimClient.parseVisits(response(journey()))
        assertEquals(1, visits.size)
        val v = visits[0]
        assertEquals("STIF:Line::C01622:", v.lineRef)
        assertEquals("D1", v.directionRef)
        assertEquals("Juvisy", v.directionName)
        assertEquals("Juvisy Gare", v.destinationName)
        assertEquals("Juvisy", v.callDestinationDisplay)
        assertEquals("2026-01-15T10:05:00Z", v.expectedDepartureTime)
        assertEquals("2026-01-15T10:04:00Z", v.expectedArrivalTime)
        assertEquals("2026-01-15T10:03:00Z", v.aimedDepartureTime)
        assertEquals("2026-01-15T10:02:00Z", v.aimedArrivalTime)
        assertNotNull(v.rawJson)
        assertEquals("C01622", v.lineId)
    }

    @Test
    fun `parseVisits tolere les champs manquants et les entrees invalides`() {
        assertTrue(PrimClient.parseVisits(JSONObject()).isEmpty())
        assertTrue(PrimClient.parseVisits(JSONObject().put("Siri", JSONObject())).isEmpty())

        val minimal = JSONObject()
            .put("LineRef", JSONObject())
            .put("DirectionRef", JSONObject())
            .put("DirectionName", JSONArray())
            .put("DestinationName", JSONArray())
            .put("MonitoredCall", JSONObject()
                .put("DestinationDisplay", JSONArray())
                .put("ExpectedDepartureTime", "")
                .put("ExpectedArrivalTime", "")
                .put("AimedDepartureTime", "")
                .put("AimedArrivalTime", ""))
        val visitsArray = JSONArray()
        visitsArray.put(JSONObject.NULL)
        visitsArray.put("pas un objet")
        visitsArray.put(JSONObject())
        visitsArray.put(JSONObject().put("MonitoredVehicleJourney", minimal))
        val json = JSONObject().put(
            "Siri",
            JSONObject().put(
                "ServiceDelivery",
                JSONObject().put(
                    "StopMonitoringDelivery",
                    JSONArray().put(JSONObject().put("MonitoredStopVisit", visitsArray))
                )
            )
        )
        val visits = PrimClient.parseVisits(json)
        assertEquals(1, visits.size)
        val v = visits[0]
        assertEquals("", v.lineRef)
        assertEquals("", v.directionRef)
        assertEquals("", v.directionName)
        assertEquals("", v.destinationName)
        assertEquals("", v.callDestinationDisplay)
        assertNull(v.expectedDepartureTime)
        assertNull(v.expectedArrivalTime)
        assertNull(v.aimedDepartureTime)
        assertNull(v.aimedArrivalTime)
        assertEquals("", v.lineId)

        val noCall = JSONObject().put("LineRef", JSONObject().put("value", "STIF:Line::C1:"))
        val parsedNoCall = PrimClient.parseVisits(response(noCall))
        assertEquals(1, parsedNoCall.size)
        assertNull(parsedNoCall[0].expectedDepartureTime)
        assertEquals("", parsedNoCall[0].callDestinationDisplay)

        val emptyCall = JSONObject()
            .put("LineRef", JSONObject().put("value", "STIF:Line::C1:"))
            .put("MonitoredCall", JSONObject())
        val parsedEmptyCall = PrimClient.parseVisits(response(emptyCall))
        assertEquals(1, parsedEmptyCall.size)
        assertNull(parsedEmptyCall[0].expectedDepartureTime)
        assertNull(parsedEmptyCall[0].expectedArrivalTime)
        assertNull(parsedEmptyCall[0].aimedDepartureTime)
        assertNull(parsedEmptyCall[0].aimedArrivalTime)
        assertEquals("", parsedEmptyCall[0].callDestinationDisplay)
    }

    @Test
    fun `parseVisits gere plusieurs passages`() {
        val visits = PrimClient.parseVisits(
            response(journey(lineRef = "STIF:Line::C1:"), journey(lineRef = "STIF:Line::C2:"))
        )
        assertEquals(listOf("C1", "C2"), visits.map { it.lineId })
    }

    @Test
    fun `buildMonitoringUrl encode le MonitoringRef`() {
        assertEquals(
            "${Constants.PRIM_BASE_URL}?MonitoringRef=STIF%3AStopPoint%3AQ%3A3952%3A",
            PrimClient.buildMonitoringUrl("STIF:StopPoint:Q:3952:")
        )
        assertEquals(
            "${Constants.PRIM_BASE_URL}?MonitoringRef=a+b%2Fc",
            PrimClient.buildMonitoringUrl("a b/c")
        )
    }

    @Test
    fun `altRef convertit uniquement les StopPoint numeriques`() {
        assertEquals("STIF:StopArea:SP:3952:", PrimClient.altRef("STIF:StopPoint:Q:3952:"))
        assertNull(PrimClient.altRef("STIF:StopArea:SP:3952:"))
        assertNull(PrimClient.altRef("STIF:StopPoint:Q:abc:"))
        assertNull(PrimClient.altRef("STIF:StopPoint:Q:3952"))
        assertNull(PrimClient.altRef("IDFM:3952"))
        assertNull(PrimClient.altRef(""))
    }

    @Test
    fun `dirKey et destOf appliquent les replis attendus`() {
        fun visit(dirRef: String, dirName: String, destName: String, callDest: String) = MonitoredVisit(
            lineRef = "STIF:Line::C1:",
            directionRef = dirRef,
            directionName = dirName,
            destinationName = destName,
            callDestinationDisplay = callDest,
            expectedDepartureTime = null,
            expectedArrivalTime = null,
            aimedDepartureTime = null,
            aimedArrivalTime = null
        )

        assertEquals("D1", PrimClient.dirKey(visit("D1", "Nom", "Dest", "Call")))
        assertEquals("Nom", PrimClient.dirKey(visit("", "Nom", "Dest", "Call")))
        assertEquals("", PrimClient.dirKey(visit("", "", "Dest", "Call")))
        assertEquals("Dest", PrimClient.destOf(visit("", "", "Dest", "Call")))
        assertEquals("Call", PrimClient.destOf(visit("", "", "", "Call")))
        assertEquals("", PrimClient.destOf(visit("", "", "", "")))
    }
}
