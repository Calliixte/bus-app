package fr.mesarrets.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class StopsServiceTest {
    private val now = Instant.parse("2026-01-15T10:00:00Z").toEpochMilli()

    private fun at(offsetSeconds: Long): String =
        Instant.ofEpochMilli(now + offsetSeconds * 1000).toString()

    private fun visit(
        line: String,
        dirRef: String = "D1",
        dirName: String = "",
        dest: String = "",
        callDest: String = "",
        expDep: String? = null,
        expArr: String? = null,
        aimDep: String? = null,
        aimArr: String? = null
    ): MonitoredVisit {
        val lineRef = if (line.isEmpty()) "" else "STIF:Line::$line:"
        return MonitoredVisit(
            lineRef = lineRef,
            directionRef = dirRef,
            directionName = dirName,
            destinationName = dest,
            callDestinationDisplay = callDest,
            expectedDepartureTime = expDep,
            expectedArrivalTime = expArr,
            aimedDepartureTime = aimDep,
            aimedArrivalTime = aimArr
        )
    }

    private fun departures(
        stop: StopConfig,
        visitsByRef: Map<String, List<MonitoredVisit>>,
        maxRows: Int = 6,
        horizonMinutes: Int = 0,
        lineInfos: Map<String, LineInfo> = emptyMap(),
        visitedRefs: MutableList<String>? = null,
        visitedLines: MutableList<String>? = null
    ): StopDepartureResult = StopsService.departuresWith(
        stop = stop,
        maxRows = maxRows,
        horizonMinutes = horizonMinutes,
        nowMs = now,
        fetchVisits = { ref ->
            visitedRefs?.add(ref)
            visitsByRef[ref].orEmpty()
        },
        fetchLineInfo = { id ->
            visitedLines?.add(id)
            lineInfos[id] ?: throw RuntimeException("ligne absente")
        }
    )

    @Test
    fun `departures filtre par ligne, trie, deduplique et enrichit les lignes`() {
        val stop = StopConfig(
            uid = "u",
            ref = "STIF:StopPoint:Q:3952:",
            line = "C01622",
            name = "Ratisbonne",
            lineName = "4202",
            mode = "Bus",
            town = "Évry"
        )
        val visits = listOf(
            visit("C01622", dest = "Juvisy", expDep = at(300)),
            visit("C01622", dest = "Juvisy", expDep = at(300)),
            visit("C01622", dest = "Juvisy", expDep = at(360)),
            visit("C01622", dest = "Paris", expDep = at(420)),
            visit("C01622", dest = "Arrivée", expArr = at(250)),
            visit("C01622", dest = "", callDest = "CallDest", expDep = at(450)),
            visit("C01622", dest = "Aimed", aimArr = at(480)),
            visit("C01728", dest = "Autre ligne", expDep = at(240)),
            visit("C01622", dest = "Ancien", expDep = at(-120)),
            visit("C01622", dest = "Cutoff", expDep = at(-60)),
            visit("C01622", dest = "Invalide", expDep = "invalide"),
            visit("C01622", dest = "Sans heure"),
            visit("C01728", dest = "Autre ligne", expDep = at(240))
        )
        val lineInfos = mapOf(
            "C01622" to LineInfo("4202", "#112233", "#ffffff", "Bus", "picto")
        )
        val queriedLines = mutableListOf<String>()
        val result = departures(stop, mapOf(stop.ref to visits), lineInfos = lineInfos, visitedLines = queriedLines)

        assertEquals(
            listOf(at(250), at(300), at(360), at(420), at(450), at(480)),
            result.arrivals.map { it.t }
        )
        assertEquals(
            listOf("Arrivée", "Juvisy", "Juvisy", "Paris", "CallDest", "Aimed"),
            result.arrivals.map { it.dest }
        )
        val first = result.arrivals.first()
        assertEquals("C01622", first.line)
        assertEquals("4202", first.lineName)
        assertEquals("#112233", first.lineColor)
        assertEquals("#ffffff", first.lineText)
        assertEquals("Bus", first.lineMode)
        assertEquals("picto", first.linePicto)
        assertEquals(listOf("Arrivée", "Juvisy"), result.dests)
        assertEquals(listOf("D1"), result.dirs)
        assertEquals(1, result.byDir.size)
        assertEquals("D1", result.byDir[0].dir)
        assertEquals(listOf("Juvisy", "Paris"), result.byDir[0].dests)
        assertEquals(listOf("C01622"), queriedLines)
        assertNull(result.error)
    }

    @Test
    fun `departures retombe sur les metadonnees de l arret si la ligne est inconnue`() {
        val stop = StopConfig(
            uid = "u",
            ref = "STIF:StopPoint:Q:1:",
            line = "C01622",
            name = "N",
            lineName = "4202",
            mode = "Bus"
        )
        val result = departures(
            stop,
            mapOf(stop.ref to listOf(visit("C01622", dest = "D", expDep = at(60))))
        )
        val row = result.arrivals.single()
        assertEquals("4202", row.lineName)
        assertEquals("#667785", row.lineColor)
        assertEquals("#ffffff", row.lineText)
        assertEquals("Bus", row.lineMode)
        assertEquals("", row.linePicto)

        val noFallback = departures(
            stop.copy(lineName = null, mode = null),
            mapOf(stop.ref to listOf(visit("C01622", dest = "D", expDep = at(60))))
        ).arrivals.single()
        assertEquals("C01622", noFallback.lineName)
        assertEquals("", noFallback.lineMode)
    }

    @Test
    fun `departures renvoie vide si aucune visite ne correspond a la ligne`() {
        val stop = StopConfig(
            uid = "u",
            ref = "STIF:StopPoint:Q:1:",
            line = "C01622",
            name = "N"
        )
        val result = departures(
            stop,
            mapOf(stop.ref to listOf(visit("C01728", dest = "Autre", expDep = at(60))))
        )
        assertTrue(result.arrivals.isEmpty())
        assertTrue(result.dests.isEmpty())
        assertTrue(result.dirs.isEmpty())
        assertTrue(result.byDir.isEmpty())
        assertNull(result.error)
    }

    @Test
    fun `departures en mode toutes lignes garde d abord le prochain passage de chaque ligne`() {
        val stop = StopConfig(
            uid = "all",
            ref = "STIF:StopPoint:Q:1:",
            line = "",
            allLines = true,
            name = "Tous",
            lineName = "Toutes"
        )
        val visits = mapOf(
            stop.ref to listOf(
                visit("A", dest = "A1", expDep = at(60)),
                visit("A", dest = "A2", expDep = at(120)),
                visit("A", dest = "A3", expDep = at(180)),
                visit("B", dest = "B1", expDep = at(600)),
                visit("C", dest = "C1", expDep = at(240))
            )
        )
        val lineInfos = mapOf(
            "A" to LineInfo("Alpha"),
            "B" to LineInfo("Beta"),
            "C" to LineInfo("Gamma")
        )
        val three = departures(stop, visits, maxRows = 3, lineInfos = lineInfos)
        assertEquals(listOf("A", "C", "B"), three.arrivals.map { it.line })
        assertEquals(listOf("Lignes Alpha · Gamma · Beta"), three.dests)

        val four = departures(stop, visits, maxRows = 4, lineInfos = lineInfos)
        assertEquals(listOf(at(60), at(120), at(240), at(600)), four.arrivals.map { it.t })
    }

    @Test
    fun `departures avec horizon garde l ordre chronologique et filtre les bornes`() {
        val stop = StopConfig(
            uid = "all",
            ref = "STIF:StopPoint:Q:1:",
            line = "",
            allLines = true,
            name = "Tous",
            lineName = "Toutes"
        )
        val visits = listOf(
            visit("A", dest = "Au dela", expDep = at(300)),
            visit("A", dest = "Borne haute", expDep = at(120)),
            visit("A", dest = "Avant", expDep = at(60)),
            visit("B", dest = "Juste apres", expDep = at(61)),
            visit("A", dest = "Hors horizon", expDep = at(121)),
            visit("A", dest = "Borne basse", expDep = at(-60)),
            visit("B", dest = "Juste avant borne", expDep = at(-59))
        )
        val result = departures(
            stop,
            mapOf(stop.ref to visits),
            maxRows = 10,
            horizonMinutes = 2
        )
        assertEquals(
            listOf(at(-59), at(60), at(61), at(120)),
            result.arrivals.map { it.t }
        )

        val truncated = departures(
            stop,
            mapOf(stop.ref to visits),
            maxRows = 2,
            horizonMinutes = 2
        )
        assertEquals(listOf(at(-59), at(60)), truncated.arrivals.map { it.t })
    }

    @Test
    fun `le filtre de direction s applique aux lignes uniques et aux zones toutes lignes`() {
        val pointVisit = listOf(
            visit("C1", dirRef = "Aller", dest = "A", expDep = at(60)),
            visit("C1", dirRef = "Retour", dest = "R", expDep = at(120)),
            visit("C1", dirRef = "", dirName = "Aller", dest = "N", expDep = at(180))
        )
        val pointSingle = StopConfig(
            uid = "u",
            ref = "STIF:StopPoint:Q:1:",
            line = "C1",
            dir = "Aller",
            name = "N"
        )
        val single = departures(pointSingle, mapOf(pointSingle.ref to pointVisit))
        assertEquals(listOf(at(60), at(180)), single.arrivals.map { it.t })
        assertEquals(listOf("A", "N"), single.arrivals.map { it.dest })
        assertEquals(listOf("Aller", "Retour"), single.dirs)
        assertEquals(2, single.byDir.size)
        assertEquals("Aller", single.byDir[0].dir)
        assertEquals(listOf("A", "N"), single.byDir[0].dests)
        assertEquals("Retour", single.byDir[1].dir)
        assertEquals(listOf("R"), single.byDir[1].dests)

        val areaVisits = listOf(
            visit("C1", dirRef = "Aller", dest = "A", expDep = at(60)),
            visit("C2", dirRef = "Retour", dest = "R", expDep = at(120)),
            visit("C3", dirRef = "Aller", dest = "A2", expDep = at(180))
        )
        val area = StopConfig(
            uid = "a",
            ref = "STIF:StopArea:SP:1:",
            line = "",
            allLines = true,
            dir = "Aller",
            name = "Zone"
        )
        val areaResult = departures(area, mapOf(area.ref to areaVisits))
        assertEquals(listOf(at(60), at(180)), areaResult.arrivals.map { it.t })

        val pointAll = StopConfig(
            uid = "p",
            ref = "STIF:StopPoint:Q:1:",
            line = "",
            allLines = true,
            dir = "Aller",
            name = "Quai"
        )
        val pointAllResult = departures(pointAll, mapOf(pointAll.ref to areaVisits))
        assertEquals(listOf(at(60), at(120), at(180)), pointAllResult.arrivals.map { it.t })
    }

    @Test
    fun `departures interroge le StopArea de repli quand le StopPoint est vide`() {
        val stop = StopConfig(
            uid = "u",
            ref = "STIF:StopPoint:Q:3952:",
            line = "C1",
            name = "N"
        )
        val queried = mutableListOf<String>()
        val alt = "STIF:StopArea:SP:3952:"
        val fromAlt = departures(
            stop,
            mapOf(alt to listOf(visit("C1", dest = "D", expDep = at(60)))),
            visitedRefs = queried
        )
        assertEquals(listOf(stop.ref, alt), queried)
        assertEquals(1, fromAlt.arrivals.size)

        val queriedPresent = mutableListOf<String>()
        val direct = departures(
            stop,
            mapOf(stop.ref to listOf(visit("C1", dest = "D", expDep = at(60)))),
            visitedRefs = queriedPresent
        )
        assertEquals(listOf(stop.ref), queriedPresent)
        assertEquals(1, direct.arrivals.size)

        val queriedArea = mutableListOf<String>()
        val areaStop = stop.copy(ref = alt)
        val empty = departures(areaStop, emptyMap(), visitedRefs = queriedArea)
        assertEquals(listOf(alt), queriedArea)
        assertTrue(empty.arrivals.isEmpty())
    }

    @Test
    fun `departures interroge chaque ref distincte et deduplique les passages`() {
        val stop = StopConfig(
            uid = "u",
            ref = "rA",
            refs = listOf("rB", "rA", "", "rC"),
            line = "",
            allLines = true,
            name = "N"
        )
        val queried = mutableListOf<String>()
        val visits = mapOf(
            "rA" to listOf(visit("C1", dest = "A", expDep = at(60))),
            "rB" to listOf(visit("C1", dest = "A", expDep = at(60))),
            "rC" to listOf(visit("C1", dest = "B", expDep = at(60)))
        )
        val result = departures(stop, visits, maxRows = 10, visitedRefs = queried)
        assertEquals(listOf("rB", "rA", "rC"), queried)
        assertEquals(2, result.arrivals.size)
        assertEquals(listOf("A", "B"), result.arrivals.map { it.dest })

        val duplicates = mapOf(
            "rA" to listOf(
                visit("C1", dest = "A", expDep = at(60)),
                visit("C1", dest = "A", expDep = at(60)),
                visit("C1", dest = "A", expDep = at(120)),
                visit("C2", dest = "A", expDep = at(60))
            )
        )
        val deduped = departures(
            stop.copy(ref = "rA", refs = emptyList()),
            duplicates,
            maxRows = 10
        )
        assertEquals(3, deduped.arrivals.size)
        assertEquals(listOf(at(60), at(60), at(120)), deduped.arrivals.map { it.t })
        assertEquals(listOf("C1", "C2", "C1"), deduped.arrivals.map { it.line })
    }

    @Test
    fun `departures ne demande les infos que pour les identifiants de ligne valides`() {
        val stop = StopConfig(
            uid = "u",
            ref = "r",
            line = "",
            allLines = true,
            name = "N",
            lineName = null,
            mode = null
        )
        val queriedLines = mutableListOf<String>()
        val visits = listOf(
            visit("C01622", dest = "D1", expDep = at(60)),
            visit("bad-line", dest = "D2", expDep = at(120)),
            visit("C0", dest = "D3", expDep = at(180))
        )
        val result = departures(
            stop,
            mapOf("r" to visits),
            lineInfos = mapOf(
                "C01622" to LineInfo("4202", "#112233", "#ffffff", "Bus", "picto"),
                "C0" to LineInfo("Ligne 0")
            ),
            visitedLines = queriedLines
        )
        assertEquals(listOf("C01622", "C0"), queriedLines)
        val rows = result.arrivals
        assertEquals("4202", rows[0].lineName)
        assertEquals("#112233", rows[0].lineColor)
        assertEquals("Bus", rows[0].lineMode)
        assertEquals("picto", rows[0].linePicto)
        assertEquals("bad-line", rows[1].lineName)
        assertEquals("#667785", rows[1].lineColor)
        assertEquals("", rows[1].lineMode)
        assertEquals("Ligne 0", rows[2].lineName)
        assertEquals("#667785", rows[2].lineColor)
    }

    @Test
    fun `departures resume les destinations si aucune ligne n a de nom`() {
        val stop = StopConfig(
            uid = "u",
            ref = "r",
            line = "",
            allLines = true,
            name = "N",
            lineName = "",
            mode = "Bus"
        )
        val visits = mapOf(
            "r" to listOf(
                visit("", dest = "Dest1", expDep = at(60)),
                visit("", dest = "Dest2", expDep = at(120)),
                visit("", dest = "Dest1", expDep = at(180))
            )
        )
        val result = departures(stop, visits, maxRows = 10)
        assertEquals(listOf("Dest1", "Dest2"), result.dests)
        assertEquals(listOf("", "", ""), result.arrivals.map { it.line })
    }

    @Test
    fun `departures utilise un point d interrogation sans nom de ligne ni de ligne`() {
        val stop = StopConfig(
            uid = "u",
            ref = "r",
            line = "",
            allLines = true,
            name = "N",
            lineName = null,
            mode = null
        )
        val result = departures(
            stop,
            mapOf("r" to listOf(visit("", dest = "D", expDep = at(60))))
        )
        assertEquals("?", result.arrivals.single().lineName)
    }

    @Test
    fun `buildRefDirs agrege directions et destinations par ligne`() {
        val empty = StopsService.buildRefDirs(emptyList())
        assertTrue(empty.dirs.isEmpty())
        assertTrue(empty.dests.isEmpty())
        assertTrue(empty.byDir.isEmpty())
        assertTrue(empty.perLine.isEmpty())

        val visits = listOf(
            visit("C1", dirRef = "A", dest = "Juvisy"),
            visit("C1", dirRef = "", dirName = "B", dest = "", callDest = "Corbeil"),
            visit("C2", dirRef = "A", dest = "Paris"),
            visit("bad-line", dirRef = "A", dest = "Bad"),
            visit("C1", dirRef = "A", dest = "Juvisy"),
            visit("C1", dirRef = "A", dest = "Paris")
        )
        val result = StopsService.buildRefDirs(visits)

        assertEquals(listOf("A", "B"), result.dirs)
        assertEquals(listOf("Juvisy", "Corbeil"), result.dests)
        assertEquals(listOf("A", "B"), result.byDir.map { it.dir })
        assertEquals(listOf("Juvisy", "Paris"), result.byDir[0].dests)
        assertEquals(listOf("Corbeil"), result.byDir[1].dests)

        assertEquals(setOf("C1", "C2"), result.perLine.keys)
        val c1 = result.perLine["C1"]!!
        assertEquals(listOf("A", "B"), c1.dirs)
        assertEquals(listOf("Juvisy", "Corbeil"), c1.dests)
        assertEquals(listOf("A", "B"), c1.byDir.map { it.dir })
        assertEquals(listOf("Juvisy", "Paris"), c1.byDir[0].dests)
        assertEquals(listOf("Corbeil"), c1.byDir[1].dests)

        val c2 = result.perLine["C2"]!!
        assertEquals(listOf("A"), c2.dirs)
        assertEquals(listOf("Paris"), c2.dests)
        assertEquals(listOf("Paris"), c2.byDir.single().dests)
    }
}
