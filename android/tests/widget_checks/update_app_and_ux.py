"""Mise à jour Android, états UX de l'application et champs de version."""

import re
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


def test_github_self_update_keeps_android_install_confirmation():
    updater_path = BASE / "app/src/main/java/fr/mesarrets/app/AppUpdateManager.kt"
    version_path = BASE / "app/src/main/java/fr/mesarrets/app/UpdateVersion.kt"
    unit_test = BASE / "app/src/test/java/fr/mesarrets/app/UpdateVersionTest.kt"
    check(updater_path.exists() and version_path.exists() and unit_test.exists(),
          "mise à jour: manager, comparateur de versions et tests JVM doivent exister")
    if not updater_path.exists():
        return
    updater = updater_path.read_text(encoding="utf-8")
    manifest = MANIFEST.read_text(encoding="utf-8")
    main = (BASE / "app/src/main/java/fr/mesarrets/app/MainActivity.kt").read_text(encoding="utf-8")
    for expected in (
        "https://api.github.com/repos/Calliixte/bus-app/releases/latest",
        "DownloadManager.Request", "setDestinationInExternalFilesDir",
        "browser_download_url", "UpdateVersion.isNewer",
        "getPackageArchiveInfo", "archive.packageName != activity.packageName",
        "archiveCode > currentCode", "canRequestPackageInstalls",
        "Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES", "Intent.FLAG_GRANT_READ_URI_PERMISSION",
        "activity.startActivity(install)", "KEY_OFFERED_TAG",
    ):
        check(expected in updater, "mise à jour: sécurité ou mécanisme absent (%s)" % expected)
    check("android.permission.REQUEST_INSTALL_PACKAGES" in manifest,
          "mise à jour: la permission REQUEST_INSTALL_PACKAGES doit être déclarée")
    check("Uri.fromFile" not in updater,
          "mise à jour: utiliser l'URI content du DownloadManager, jamais file://")
    for expected in ("AppUpdateManager(this)", "appUpdateManager.onResume()",
                     "appUpdateManager.onPause()", "appUpdateManager.close()"):
        check(expected in main, "MainActivity: cycle de vie de la mise à jour absent (%s)" % expected)
    for expected in ("/api/update/status", "/api/update/check",
                     "/api/update/cancel", "/api/update/install",
                     "openReleaseNotes"):
        check(expected in main,
              "AndroidBridge: route d’état/contrôle de mise à jour absente (%s)" % expected)
    if version_path.exists():
        version = version_path.read_text(encoding="utf-8")
        check('Regex("^v(' in version and "fun isNewer" in version and "fun assetName" in version
              and "mes-arrets-standard-" in version,
              "mise à jour: les tags vX.Y.Z et l’asset standard doivent être validés")
        check("silent" not in updater.lower() or "aucune installation" in updater,
          "mise à jour: ne jamais promettre une installation silencieuse sans autorisation système")


def test_android_app_ux_states_accessibility_and_settings():
    assets = BASE / "app/src/main/assets/index.html"
    check(assets.exists(), "interface Android: index.html doit être présent dans assets")
    if not assets.exists():
        return
    html = assets.read_text(encoding="utf-8")
    for expected in (
        "id=\"statusBanner\"", "aria-live=\"polite\"", "empty-state",
        "data-empty-action=\"add\"", "role=\"button\" tabindex=\"0\" aria-label=",
        "onkeydown", "[hidden]{display:none!important}",
        "Aucun passage prévu sur les 2 prochaines heures",
        "data-theme-choice=\"system\"", "data-theme-choice=\"light\"",
        "data-theme-choice=\"dark\"", "updateWifiOnly", "bCompactAuto",
        "Mode Compact automatique",
        "/api/update/status", "/api/update/check", "/api/update/cancel", "/api/update/install",
        "recentSearches", "aria-busy=\"false\"", "Afficher la suite ·",
        "aria-expanded=\"false\"", "data-a=\"move-up\"", "data-a=\"move-down\"",
        "Annuler", "Télécharger les mises à jour uniquement en Wi",
    ):
        check(expected in html, "UX Android: amélioration absente (%s)" % expected)

    check("fonts.googleapis.com" not in html and "fonts.gstatic.com" not in html,
          "polices: l’application doit rester typographiquement stable hors ligne")
    for font in ("barlow-400.ttf", "barlow-600.ttf", "barlow-700.ttf",
                 "barlow-condensed-500.ttf", "barlow-condensed-700.ttf",
                 "OFL-barlow.txt", "OFL-barlow-condensed.txt"):
        check((BASE / "app/src/main/assets/fonts" / font).is_file(),
              "polices: fichier local/licence absent (%s)" % font)

    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    for expected in ("getAppTheme", "setAppTheme", "APP_THEME_SYSTEM",
                     "isUpdateWifiOnly", "setUpdateWifiOnly",
                     "getRecentSearches", "setRecentSearches",
                     "getCompactMode", "setCompactMode", "isFlexMode", "setFlexMode"):
        check(expected in config, "ConfigStore: préférence utilisateur absente (%s)" % expected)
    service = (BASE / "app/src/main/java/fr/mesarrets/app/StopsService.kt").read_text(
        encoding="utf-8")
    check("departures(s, key, maxRows = 30)" in service and "val maxArr = 30" in service,
          "départs: l’API doit exposer jusqu’à 30 horaires pour la timeline détaillée")
    provider = (BASE / "app/src/main/java/fr/mesarrets/app/MainActivity.kt").read_text(
        encoding="utf-8")
    cache = BASE / "app/src/main/java/fr/mesarrets/app/DashboardCache.kt"
    check(cache.exists(), "cache Android: DashboardCache doit préserver les derniers horaires")
    if cache.exists():
        cache_source = cache.read_text(encoding="utf-8")
        for expected in ("SharedPreferences", "fun get(", "fun set(", "saved_at"):
            check(expected in cache_source, "cache Android: persistance manquante (%s)" % expected)
    check("/api/cache" in provider, "AndroidBridge: route de cache absente")
    manager = (BASE / "app/src/main/java/fr/mesarrets/app/AppUpdateManager.kt").read_text(
        encoding="utf-8")
    for expected in ("COLUMN_BYTES_DOWNLOADED_SO_FAR", "COLUMN_TOTAL_SIZE_BYTES",
                     "STATE_READY", "installDownloadedUpdate", "isUpdateWifiOnly",
                     "DOWNLOAD_QUERY_RETRIES", "attempts < DOWNLOAD_QUERY_RETRIES"):
        check(expected in manager, "AppUpdateManager: progression/reprise absente (%s)" % expected)



def test_haptic_feedback_on_app_and_widget_interactions():
    manifest = MANIFEST.read_text(encoding="utf-8")
    check("android.permission.VIBRATE" in manifest,
          "haptique: la permission VIBRATE doit être déclarée")
    haptics_path = BASE / "app/src/main/java/fr/mesarrets/app/Haptics.kt"
    check(haptics_path.exists(), "haptique: Haptics.kt doit exister")
    if haptics_path.exists():
        haptics = haptics_path.read_text(encoding="utf-8")
        for expected in (
            "enum class Kind { TICK, CLICK, HEAVY }",
            "VibrationEffect.createPredefined", "EFFECT_TICK", "EFFECT_CLICK",
            "EFFECT_HEAVY_CLICK", "VibratorManager",
            "Settings.System.HAPTIC_FEEDBACK_ENABLED", "hasVibrator()",
            "Build.VERSION_CODES.Q", "Build.VERSION_CODES.S",
            "catch (_: Throwable)",
        ):
            check(expected in haptics,
                  "haptique: implémentation native incomplète (%s)" % expected)
    main = (BASE / "app/src/main/java/fr/mesarrets/app/MainActivity.kt").read_text(
        encoding="utf-8")
    for expected in ("@JavascriptInterface", "fun haptic(kind: String?)",
                     "Haptics.perform(this@MainActivity, effect)",
                     "isWidgetOpenIntent", "override fun onNewIntent",
                     "data.scheme == \"mesarrets\" && data.host == \"open\""):
        check(expected in main,
              "haptique application: pont/ouverture widget absent (%s)" % expected)
    provider = kt()
    for expected in ('intent.data?.scheme == "mesarrets"',
                     "Haptics.click(context)", "Haptics.tick(context)"):
        check(expected in provider,
              "haptique widget: retour sur les actions du widget absent (%s)" % expected)
    config_activity = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetConfigActivity.kt").read_text(
        encoding="utf-8")
    for expected in ("isWidgetConfigIntent", "Haptics.tick(this)",
                     "Haptics.click(this)", "setOnCheckedChangeListener"):
        check(expected in config_activity,
              "haptique configuration: retour des choix widget absent (%s)" % expected)
    html = (BASE / "app/src/main/assets/index.html").read_text(encoding="utf-8")
    for expected in ("function haptic(kind = 'tick')",
                     "window.AndroidBridge?.haptic",
                     "function hapticKindFor(el)",
                     "document.addEventListener('click'",
                     "document.addEventListener('change'",
                     "haptic('tick')", "haptic('heavy')",
                     "action === 'del'", "'pin'", "saveKey"):
        check(expected in html,
              "haptique interface: retour sur les actions importantes absent (%s)" % expected)


def test_version_fields():
    gradle = BUILD_GRADLE.read_text(encoding="utf-8")
    version_code = re.search(r"versionCode\s+(\d+)", gradle)
    version_name = re.search(r'versionName\s+"([^"]+)"', gradle)
    check(version_code is not None and int(version_code.group(1)) >= 1,
          "build.gradle: versionCode doit être un entier positif")
    check(version_name is not None
          and re.fullmatch(r"\d+\.\d+\.\d+", version_name.group(1)) is not None,
          "build.gradle: versionName doit être au format X.Y.Z")


TESTS = [
    test_github_self_update_keeps_android_install_confirmation,
    test_android_app_ux_states_accessibility_and_settings,
    test_haptic_feedback_on_app_and_widget_interactions,
    test_version_fields,
]
