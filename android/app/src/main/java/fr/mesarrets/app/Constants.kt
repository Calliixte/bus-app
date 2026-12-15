package fr.mesarrets.app

/**
 * Constantes partagées de l'application Android (équivalent de src/server/constants.js).
 * La clé API PRIM reste stockée localement sur le téléphone dans SharedPreferences.
 */
object Constants {
    const val PRIM_BASE_URL = "https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring"
    const val OPEN_DATA_BASE_URL = "https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/"

    const val PRIM_CACHE_TTL_MS = 30_000L
    const val LINE_CACHE_TTL_MS = 86_400_000L
    const val ZONE_CACHE_TTL_MS = 86_400_000L
    const val DIRS_CACHE_TTL_MS = 60_000L

    const val ACTION_REFRESH_WIDGET = "fr.mesarrets.app.ACTION_REFRESH_WIDGET"
    const val ACTION_NEXT_STOP = "fr.mesarrets.app.ACTION_NEXT_STOP"
    const val ACTION_TOGGLE_STOP_PICKER = "fr.mesarrets.app.ACTION_TOGGLE_STOP_PICKER"
    const val ACTION_CYCLE_QUAY = "fr.mesarrets.app.ACTION_CYCLE_QUAY"
    const val ACTION_SELECT_TAB = "fr.mesarrets.app.ACTION_SELECT_TAB"
    const val EXTRA_STOP_UID = "extra_stop_uid"
    const val EXTRA_TAB_UID = "extra_tab_uid"
    const val EXTRA_PASSAGE_POSITION = "extra_passage_position"
    const val EXTRA_SKIP_HERO = "extra_skip_hero"
    const val EXTRA_COVER = "extra_cover"

    // Arrêts préconfigurés par défaut (identiques à data/config.example.json)
    const val DEFAULT_STOPS_JSON = """
    [
      {
        "uid": "muts1juy",
        "ref": "STIF:StopPoint:Q:3952:",
        "line": "C01622",
        "name": "Ratisbonne (Quai 3952)",
        "lineName": "4202",
        "mode": "Bus",
        "town": "Évry-Courcouronnes"
      },
      {
        "uid": "muts1nhw",
        "ref": "STIF:StopPoint:Q:3953:",
        "line": "C01622",
        "name": "Ratisbonne (Quai 3953)",
        "lineName": "4202",
        "mode": "Bus",
        "town": "Évry-Courcouronnes"
      },
      {
        "uid": "muts1z5p",
        "ref": "STIF:StopArea:SP:45860:",
        "line": "C01728",
        "dir": "Retour",
        "name": "Grand Bourg (→ Juvisy · Paris Gare de Lyon)",
        "lineName": "D",
        "mode": "RapidTransit",
        "town": "Ris-Orangis"
      }
    ]
    """
}
