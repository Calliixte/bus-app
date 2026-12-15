package fr.mesarrets.app

import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConfigStorePureTest {
    @Before
    fun setUp() {
        Cache.clear()
    }

    @After
    fun tearDown() {
        Cache.clear()
    }

    private fun stop(
        uid: String,
        ref: String,
        name: String,
        line: String = "",
        lineName: String? = null,
        mode: String? = null,
        town: String? = null,
        allLines: Boolean = false,
        dir: String? = null,
        refs: List<String> = emptyList()
    ) = StopConfig(
        uid = uid,
        ref = ref,
        refs = refs,
        line = line,
        allLines = allLines,
        dir = dir,
        name = name,
        lineName = lineName,
        mode = mode,
        town = town
    )

    @Test
    fun `baseStopName retire le suffixe entre parentheses`() {
        assertEquals("Ratisbonne", ConfigStore.baseStopName("Ratisbonne (Quai 3952)"))
        assertEquals("Grand Bourg", ConfigStore.baseStopName("  Grand Bourg (→ Juvisy) "))
        assertEquals("Station", ConfigStore.baseStopName("Station"))
    }

    @Test
    fun `parseStops ignore les entrees invalides et les entrees sans ref`() {
        val raw = """
            [
              {"uid":"a","ref":"r1","name":"A"},
              {"uid":"b","refs":["r2",""],"name":"B"},
              {"uid":"c"},
              {"uid":"d","ref":"","name":"D"},
              null
            ]
        """.trimIndent()
        val stops = ConfigStore.parseStops(raw)
        assertEquals(listOf("a", "b"), stops.map { it.uid })
        assertEquals("r1", stops[0].ref)
        assertEquals("r2", stops[1].ref)
        assertEquals(listOf("r2"), stops[1].refs)

        assertTrue(ConfigStore.parseStops("pas du json").isEmpty())
        assertTrue(ConfigStore.parseStops("{}").isEmpty())
        assertTrue(ConfigStore.parseStops("[]").isEmpty())
    }

    @Test
    fun `normalisation du theme et du mode compact`() {
        assertEquals("light", ConfigStore.normalizeAppTheme("light"))
        assertEquals("dark", ConfigStore.normalizeAppTheme("dark"))
        assertEquals("system", ConfigStore.normalizeAppTheme("system"))
        assertEquals("system", ConfigStore.normalizeAppTheme("inconnu"))
        assertEquals("system", ConfigStore.normalizeAppTheme(null))

        assertEquals("on", ConfigStore.normalizeCompactMode("on"))
        assertEquals("off", ConfigStore.normalizeCompactMode("off"))
        assertEquals("auto", ConfigStore.normalizeCompactMode("auto"))
        assertEquals("auto", ConfigStore.normalizeCompactMode("inconnu"))
        assertEquals("auto", ConfigStore.normalizeCompactMode(null))
    }

    @Test
    fun `recentSearches nettoie, deduplique et plafonne a cinq`() {
        val parsed = ConfigStore.parseRecentSearches("""["Paris","Lyon"]""")
        assertEquals(2, parsed.length())
        assertEquals("Paris", parsed.getString(0))
        assertEquals(0, ConfigStore.parseRecentSearches("{invalide").length())
        assertEquals(0, ConfigStore.parseRecentSearches(null).length())

        val input = JSONArray(listOf("  Paris  ", "Paris", "ab", "  a  ", "Lyon", "LYON", "Metz", "Nice", "Brest", "Lille"))
        val clean = ConfigStore.normalizeRecentSearches(input)
        assertEquals(listOf("Paris", "Lyon", "Metz", "Nice", "Brest"), (0 until clean.length()).map { clean.getString(it) })
    }

    @Test
    fun `buildAllStopsConfig regroupe les refs et les noms distincts`() {
        assertNull(ConfigStore.buildAllStopsConfig(emptyList()))

        val stops = listOf(
            stop("u1", "r1", "Ratisbonne (Quai 3952)", line = "C1", mode = "Bus", town = "Évry", refs = listOf("r1", "r1b")),
            stop("u2", "r2", "  Ratisbonne (Quai 3953)", line = "C1", mode = "Bus", town = "Évry"),
            stop("u3", "r3", "Grand Bourg (→ Juvisy)", line = "D", mode = "RapidTransit", town = "Ris", refs = listOf(""))
        )
        val all = ConfigStore.buildAllStopsConfig(stops)!!
        assertEquals(ConfigStore.UID_ALL_STOPS, all.uid)
        assertEquals("r1", all.ref)
        assertEquals(listOf("r1", "r1b", "r2", "r3"), all.refs)
        assertEquals("", all.line)
        assertTrue(all.allLines)
        assertNull(all.dir)
        assertEquals("Tous les arrêts (Ratisbonne · Grand Bourg)", all.name)
        assertEquals("Tous", all.lineName)
        assertEquals("Bus", all.mode)
        assertEquals("Ratisbonne · Grand Bourg", all.town)
    }

    @Test
    fun `buildAllLinesStopForName regroupe les quais d un meme arret`() {
        assertNull(ConfigStore.buildAllLinesStopForName(emptyList(), "Ratisbonne"))

        val stops = listOf(
            stop("u1", "r1", "Ratisbonne (Quai 1)", line = "C1", mode = "Bus", town = "Évry", lineName = "4202"),
            stop("u2", "r2", "Ratisbonne (Quai 2)", line = "C2", mode = "Bus", town = "Évry", refs = listOf("r2b")),
            stop("u3", "r3", "Grand Bourg (Quai 1)", line = "D", mode = "RapidTransit", town = "Ris")
        )
        val grouped = ConfigStore.buildAllLinesStopForName(stops, "ratisbonne")!!
        assertEquals(ConfigStore.PREFIX_ALL_STOP + "ratisbonne", grouped.uid)
        assertEquals("r1", grouped.ref)
        assertEquals(listOf("r1", "r2b", "r2"), grouped.refs)
        assertEquals("", grouped.line)
        assertTrue(grouped.allLines)
        assertNull(grouped.dir)
        assertEquals("ratisbonne (Toutes les lignes)", grouped.name)
        assertEquals("Toutes", grouped.lineName)
        assertEquals("Bus", grouped.mode)
        assertEquals("Évry", grouped.town)

        assertNull(ConfigStore.buildAllLinesStopForName(stops, "Inconnu"))
    }

    @Test
    fun `applyAllLinesOption respecte la ligne unique, les quais et les zones`() {
        val single = stop("u1", "STIF:StopPoint:Q:3952:", "Ratisbonne", line = "C01622", lineName = "4202", mode = "Bus", town = "Évry")
        assertEquals(single, ConfigStore.applyAllLinesOption(single, forceAllLines = false))

        val forcedStopPoint = ConfigStore.applyAllLinesOption(single, forceAllLines = true)
        assertEquals(listOf("STIF:StopPoint:Q:3952:"), forcedStopPoint.refs)
        assertEquals("", forcedStopPoint.line)
        assertTrue(forcedStopPoint.allLines)
        assertNull(forcedStopPoint.dir)
        assertEquals("Toutes", forcedStopPoint.lineName)

        val area = stop(
            "u2",
            "STIF:StopArea:SP:45860:",
            "Grand Bourg",
            line = "C01728",
            lineName = "D",
            mode = "RapidTransit",
            town = "Ris",
            dir = "Retour"
        )
        val forcedArea = ConfigStore.applyAllLinesOption(area, forceAllLines = true)
        assertEquals("Retour", forcedArea.dir)
        assertTrue(forcedArea.allLines)

        val pointWithAreaRef = single.copy(refs = listOf("STIF:StopArea:SP:45860:"), dir = "A")
        assertEquals("A", ConfigStore.applyAllLinesOption(pointWithAreaRef, forceAllLines = true).dir)

        val alreadyAll = single.copy(allLines = true, line = "C01622", dir = "A")
        val normalized = ConfigStore.applyAllLinesOption(alreadyAll, forceAllLines = false)
        assertEquals("", normalized.line)
        assertNull(normalized.dir)
        assertTrue(normalized.allLines)
    }

    @Test
    fun `buildAllTabs produit Tous, les regroupements et les libelles courts`() {
        assertTrue(ConfigStore.buildAllTabs(emptyList()).isEmpty())

        val stops = listOf(
            stop("u1", "r1", "Ratisbonne (Quai 3952)", line = "C1", lineName = "4202", mode = "Bus"),
            stop("u2", "r2", "Ratisbonne (Quai 3953)", line = "C1", lineName = "4202", mode = "Bus"),
            stop("u3", "r3", "Grand Bourg (→ Juvisy · Paris)", line = "C2", lineName = "D", mode = "RapidTransit"),
            stop("u4", "r4", "Long nom de station (Voie 3)", line = "C3", lineName = null, mode = "Bus")
        )
        val tabs = ConfigStore.buildAllTabs(stops)
        assertEquals(
            listOf(
                ConfigStore.UID_ALL_STOPS to "Tous",
                ConfigStore.PREFIX_ALL_STOP + "Ratisbonne" to "🚏 Ratisbonne",
                "u1" to "Ratisbonne·3952",
                "u2" to "Ratisbonne·3953",
                "u3" to "Grand Bou… (D)",
                "u4" to "Long nom…"
            ),
            tabs
        )
    }

    @Test
    fun `buildAllTabs gere les indices de quai, voie, texte et les doublons`() {
        val stops = listOf(
            stop("u1", "r1", "Gare (Voie 3)", line = "C1"),
            stop("u2", "r2", "Gare (Quai 4)", line = "C2"),
            stop("u3", "r3", "Gare (Accès Nord)", line = "C3"),
            stop("u4", "r4", "Gare (Toutes les lignes)", line = "", lineName = "Toutes", allLines = true),
            stop("u1", "r5", "Doublon (Quai 9)", line = "C4")
        )
        val tabs = ConfigStore.buildAllTabs(stops)
        assertFalse(tabs.any { it.first == ConfigStore.PREFIX_ALL_STOP + "Gare" })
        assertEquals(
            listOf(
                ConfigStore.UID_ALL_STOPS to "Tous",
                "u1" to "Gare·V.3",
                "u2" to "Gare·4",
                "u3" to "Gare·Accès N",
                "u4" to "Gare·Toutes"
            ),
            tabs
        )

        val single = ConfigStore.buildAllTabs(
            listOf(stop("s", "r", "Ratisbonne (Quai 1)", line = "C1", lineName = "4202"))
        )
        assertEquals(listOf("s" to "Ratisbonne (4202)"), single)

        val withoutLine = ConfigStore.buildAllTabs(
            listOf(stop("s", "r", "Ratisbonne (Quai 1)", line = "C1", lineName = "Toutes"))
        )
        assertEquals(listOf("s" to "Ratisbonne"), withoutLine)
    }

    @Test
    fun `buildCycleEntries reprend les onglets avec leur mode toutes lignes`() {
        assertTrue(ConfigStore.buildCycleEntries(emptyList()).isEmpty())

        val singleLine = stop("s1", "r1", "Ratisbonne", line = "C1")
        assertEquals(listOf("s1" to false), ConfigStore.buildCycleEntries(listOf(singleLine)))

        val stops = listOf(
            stop("s1", "r1", "A (Quai 1)", line = "C1"),
            stop("s2", "r2", "A (Quai 2)", line = "C2"),
            stop("s3", "r3", "B (Toutes)", line = "", lineName = "Toutes", allLines = true)
        )
        assertEquals(
            listOf(
                ConfigStore.UID_ALL_STOPS to true,
                ConfigStore.PREFIX_ALL_STOP + "A" to true,
                "s1" to false,
                "s2" to false,
                "s3" to true
            ),
            ConfigStore.buildCycleEntries(stops)
        )
    }

    @Test
    fun `isRailMode reconnait les modes ferroviaires sans tenir compte de la casse`() {
        for (mode in listOf("train", "RAIL", "RapidTransit", "Metro", "TRAIN express")) {
            assertTrue(mode, ConfigStore.isRailMode(mode))
        }
        for (mode in listOf("Bus", "Tram", "tramway", "", null)) {
            assertFalse(mode ?: "null", ConfigStore.isRailMode(mode))
        }
    }

    @Test
    fun `stopOptionBadges deduplique les libelles et marque les modes rail`() {
        val stops = listOf(
            stop("1", "r1", "A", line = "C1", lineName = "4202", mode = "Bus"),
            stop("2", "r2", "B", line = "C2", lineName = "4202", mode = "Bus"),
            stop("3", "r3", "C", line = "C3", lineName = "d", mode = "RapidTransit"),
            stop("4", "r4", "D", line = "C4", lineName = null, mode = "Bus"),
            stop("5", "r5", "E", line = "C5", lineName = "Toutes", mode = "Bus"),
            stop("6", "r6", "F", line = "C6", lineName = "T", mode = "Tram")
        )
        val badges = ConfigStore.stopOptionBadges(stops)
        assertEquals(
            listOf(
                WidgetStopBadge("4202", "C1", false),
                WidgetStopBadge("d", "C3", true),
                WidgetStopBadge("T", "C6", false)
            ),
            badges
        )
    }

    @Test
    fun `optionBadges prefere le cache stoplines puis retombe sur la configuration`() {
        val stops = listOf(
            stop("u1", "r1", "A", line = "C1", lineName = "L1"),
            stop("u2", "r1", "A bis", line = "C2", lineName = "L2", refs = listOf("r2"))
        )
        assertEquals(
            ConfigStore.stopOptionBadges(stops),
            ConfigStore.optionBadges(stops)
        )

        Cache.cached("stoplines|r1", 60_000L) {
            listOf(
                WidgetStopBadge("B", "l2", false),
                WidgetStopBadge("A", "l1", true)
            )
        }
        Cache.cached("stoplines|r2", 60_000L) {
            listOf(
                WidgetStopBadge("A2", "l1", false),
                WidgetStopBadge("C", "", false),
                WidgetStopBadge("c", "", true)
            )
        }
        assertEquals(
            listOf(
                WidgetStopBadge("A", "l1", true),
                WidgetStopBadge("B", "l2", false),
                WidgetStopBadge("C", "", false)
            ),
            ConfigStore.optionBadges(stops)
        )

        Cache.clear()
        Cache.cached("stoplines|r1", 60_000L) { emptyList<WidgetStopBadge>() }
        Cache.cached("stoplines|r2", 60_000L) { emptyList<WidgetStopBadge>() }
        assertEquals(
            ConfigStore.stopOptionBadges(stops),
            ConfigStore.optionBadges(stops)
        )
    }

    @Test
    fun `stopOptionTexts calcule direction et meta pour bus et RER`() {
        val bus = stop(
            "u1", "STIF:StopPoint:Q:3952:", "Ratisbonne (Quai 3952)",
            line = "C01622", lineName = "4202", mode = "Bus", town = "Évry"
        )
        assertEquals("" to "Quai 3952 · Évry", ConfigStore.stopOptionTexts(bus))

        val busNoHint = stop("u2", "STIF:StopPoint:Q:3952:", "Ratisbonne", line = "C1", town = null)
        assertEquals("" to "Quai 3952", ConfigStore.stopOptionTexts(busNoHint))

        val voie = stop("u3", "r", "Gare (Voie 3)", line = "C1", town = "Ville")
        assertEquals("" to "Voie 3 · Ville", ConfigStore.stopOptionTexts(voie))

        val noQuay = stop("u4", "ref-invalide", "Station", line = "C1", town = null)
        assertEquals("" to "", ConfigStore.stopOptionTexts(noQuay))

        val allLines = stop(
            "u5", "STIF:StopPoint:Q:1:", "Ratisbonne (Quai 1)",
            line = "", lineName = "Toutes", allLines = true, town = "Évry"
        )
        assertEquals("" to "Toutes les lignes · Évry", ConfigStore.stopOptionTexts(allLines))

        val allLinesByHint = stop("u6", "r", "Station (Toutes les lignes)", line = "C1", town = "")
        assertEquals("" to "Toutes les lignes", ConfigStore.stopOptionTexts(allLinesByHint))
    }

    @Test
    fun `stopOptionTexts gere les zones RER, directions et cache refdirs`() {
        val area = stop(
            "u1", "STIF:StopArea:SP:45860:", "Grand Bourg (→ Juvisy · Paris Gare de Lyon)",
            line = "C01728", lineName = "D", mode = "RapidTransit", town = "Ris-Orangis", dir = "Retour"
        )
        assertEquals(
            "Juvisy · Paris Gare de Lyon" to "RER D · Ris-Orangis",
            ConfigStore.stopOptionTexts(area)
        )

        val areaCached = stop(
            "u2", "STIF:StopArea:SP:45860:", "Grand Bourg (Toutes les lignes)",
            line = "C01728", lineName = "Toutes", mode = "RapidTransit", town = "Ris-Orangis", dir = "A"
        )
        Cache.cached("refdirs|STIF:StopArea:SP:45860:", 60_000L) {
            RefDirs(
                dirs = listOf("A", "B"),
                dests = listOf("Global 1", "Global 2"),
                byDir = listOf(
                    DirInfo("A", listOf("Juvisy", "Paris")),
                    DirInfo("B", listOf("Corbeil"))
                )
            )
        }
        assertEquals("Juvisy · Paris" to "Ris-Orangis", ConfigStore.stopOptionTexts(areaCached))

        val areaAllDests = areaCached.copy(uid = "u3", dir = null)
        assertEquals("Global 1 · Global 2" to "Ris-Orangis", ConfigStore.stopOptionTexts(areaAllDests))

        val areaCustomDir = stop(
            "u4", "STIF:StopArea:SP:1:", "Station (Toutes)",
            line = "C1", lineName = "D", mode = "Bus", town = "Ville", dir = "Custom"
        )
        assertEquals("Custom" to "D · Ville", ConfigStore.stopOptionTexts(areaCustomDir))

        val areaEmpty = stop(
            "u5", "STIF:StopArea:SP:1:", "Station",
            line = "C1", lineName = "Toutes", mode = "Bus", town = null, dir = null
        )
        assertEquals("" to "", ConfigStore.stopOptionTexts(areaEmpty))
    }

    @Test
    fun `visibleTabsWindow centre une fenetre circulaire de trois onglets`() {
        assertEquals(emptyList<Pair<String, String>>() to "", ConfigStore.visibleTabsWindow(emptyList(), "x"))

        val two = listOf("a" to "A", "b" to "B")
        val small = ConfigStore.visibleTabsWindow(two, "b")
        assertEquals(two, small.first)
        assertEquals("2/2", small.second)
        val unknown = ConfigStore.visibleTabsWindow(two, "inconnu")
        assertEquals(two, unknown.first)
        assertEquals("1/2", unknown.second)

        val tabs = listOf("a" to "A", "b" to "B", "c" to "C", "d" to "D")
        val first = ConfigStore.visibleTabsWindow(tabs, "a")
        assertEquals(listOf("d" to "D", "a" to "A", "b" to "B"), first.first)
        assertEquals("1/4", first.second)

        val middle = ConfigStore.visibleTabsWindow(tabs, "c")
        assertEquals(listOf("b" to "B", "c" to "C", "d" to "D"), middle.first)
        assertEquals("3/4", middle.second)

        val last = ConfigStore.visibleTabsWindow(tabs, "d")
        assertEquals(listOf("c" to "C", "d" to "D", "a" to "A"), last.first)
        assertEquals("4/4", last.second)
    }
}
