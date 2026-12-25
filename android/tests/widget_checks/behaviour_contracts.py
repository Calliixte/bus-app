"""Contrats de comportement : sélecteur natif, formatage et cycle de quai."""

import re
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


def test_stop_picker_is_native_and_does_not_open_an_activity():
    provider = kt()
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    check("ACTION_TOGGLE_STOP_PICKER" in provider,
          "sélecteur: ⇄ doit ouvrir/fermer le sélecteur, pas cycler aveuglément")
    check("buildStopPickerPendingIntent" in provider
          and "PendingIntent.FLAG_MUTABLE" in provider,
          "sélecteur: le template broadcast des carrés doit être mutable")
    check("setPendingIntentTemplate" in provider and "ACTION_SELECT_TAB" in provider,
          "sélecteur: les carrés doivent sélectionner via un broadcast du widget")
    check("WidgetAppearance.stopPairLayout()" in service
          and "(stopOptions.size + 1) / 2" in service,
          "sélecteur: la RemoteViewsFactory doit grouper les arrêts deux par deux")
    check("setOnClickFillInIntent" in service and "EXTRA_TAB_UID" in service,
          "sélecteur: chaque carré doit fournir l'UID de son arrêt au template")
    check("VIEW_TYPE_COUNT = 3" in service,
          "sélecteur: la factory doit déclarer les 2 types de passages unifiés + la paire d'arrêts")
    check("getStopOptionsForWidget" in config and "setWidgetStopPickerOpen" in config,
          "sélecteur: l'état ouvert/fermé et les options doivent survivre au process")
    for receiver in manifest_receivers().values():
        actions = [act.get("{%s}name" % ANDROID_NS)
                   for f in receiver.findall("intent-filter")
                   for act in f.findall("action")]
        check("fr.mesarrets.app.ACTION_TOGGLE_STOP_PICKER" in actions,
              "sélecteur: le receiver doit accepter ACTION_TOGGLE_STOP_PICKER")


def test_stop_picker_variant_c_name_lines_and_transparent_badges():
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    open_data = (BASE / "app/src/main/java/fr/mesarrets/app/OpenDataClient.kt").read_text(encoding="utf-8")
    check("val direction: String" in config and "val meta: String" in config,
          "sélecteur C: WidgetStopOption doit séparer direction et meta")
    for expected in ("rv.setTextViewText(ids.name, option.name)",
                     "if (option.direction.isBlank())",
                     "rv.setViewVisibility(ids.direction, View.GONE)",
                     "BadgeRenderer.selectorPillBitmap",
                     "ids.badgeRows", "option.badges.size > maxSlots",
                     '"+$overflow"', "widget_stop_tile_transparent_active_bg",
                     "widget_stop_tile_transparent_bg"):
        check(expected in service, "sélecteur C: rendu nom + lignes / transparent absent (%s)"
              % expected)
    check("transparentPicker" not in service
          and "WidgetAppearance.isTransparent(glassMode)" not in service,
          "sélecteur C: tous les thèmes doivent utiliser les tuiles transparentes sans branche par mode")
    for expected in ("prefetchStopOptionLines", "optionBadges", '"stoplines|$ref"',
                     "fun stopOptionBadges", "Toutes les lignes",
                     "direction = if (!isArea) \"\" else"):
        check(expected in config, "sélecteur C: données nom + toutes les lignes absentes (%s)"
              % expected)
    for expected in ("fun prefetchStopLines", "arrets-lignes", "prefetchLineInfos",
                     "stop_id in ($idsClause)"):
        check(expected in open_data,
              "sélecteur C: préchargement Open Data des lignes absent (%s)" % expected)
    check("ConfigStore.prefetchStopOptionLines(context)" in kt(),
          "sélecteur C: le provider doit précharger les lignes hors thread principal")


def test_stop_picker_preserves_remoteviews_and_timeline():
    provider = kt()
    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    check('"setDividerHeight"' not in provider,
          "sélecteur: ListView.setDividerHeight n'est pas @RemotableViewMethod ; "
          "l'espacement doit rester en XML")
    check("if (!pickerOpen)" in provider
          and provider.count("WidgetPassagesStore.get(context, appWidgetId)") >= 2
          and "result.error != null && result.arrivals.isEmpty()" in provider,
          "sélecteur: les rendus immédiat et asynchrone doivent tous deux conserver "
          "la timeline persistée quand le cache est vide ou le réseau en erreur")
    setter = re.search(r"fun setWidgetStopUid\((.*?)\n    \}", config, flags=re.S)
    check(setter is not None and "KEY_WIDGET_PICKER_PREFIX" not in setter.group(0),
          "sélecteur: résoudre un arrêt par défaut ne doit pas fermer le sélecteur")
    selection = re.search(r"fun selectTabForWidget\((.*?)\n    \}", config, flags=re.S)
    check(selection is not None
          and re.search(r"setWidgetStopPickerOpen\(context, appWidgetId, false\)",
                        selection.group(0)) is not None,
          "sélecteur: le choix explicite d'un carré doit fermer le sélecteur")


def test_stop_picker_overflow_badge_is_rendered_as_bitmap():
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("fun bindOverflowBadge" in service
          and "bindOverflowBadge(rv, context, badgeId, overflow)" in service,
          "sélecteur: le badge « +N » doit passer par bindOverflowBadge")
    check("setTextViewText(badgeId" not in service
          and "setTextColor(badgeId" not in service,
          "sélecteur: les emplacements de badges sont des ImageView ; "
          "setTextViewText/setTextColor y provoquent une ActionException qui "
          "laisse la paire bloquée sur « Chargement… »")
    overflow_fn = re.search(r"fun bindOverflowBadge\((.*?)\n\}", service, flags=re.S)
    check(overflow_fn is not None
          and "setImageViewBitmap" in overflow_fn.group(0)
          and "BadgeRenderer.selectorPillBitmap" in overflow_fn.group(0),
          "sélecteur: bindOverflowBadge doit dessiner « +N » en Bitmap")


def test_cover_header_binding_contracts():
    provider = kt()
    for expected in ("WidgetFormat.glanceParts", "R.id.widget_glance_value",
                     "R.id.widget_glance_badge", "R.id.widget_glance_unit",
                     "ic_oneui_swap", "ic_oneui_direction", "ic_oneui_refresh"):
        check(expected in provider, "F1: liaison du provider absente (%s)" % expected)
    for forbidden in ("Constants.EXTRA_SKIP_HERO", "Constants.EXTRA_COVER",
                      "val oneuiCover", "val skipHero"):
        check(forbidden not in provider,
              "F1: l'en-tête et la liste ne doivent plus dépendre du host (%s)" % forbidden)
    header = provider.split("private fun bindHeader", 1)[1].split(
        "private fun bindCollection", 1)[0]
    check("if (cover)" not in header,
          "F1: l'en-tête doit être lié sans condition de host")
    check("nextArrival == null" in header and "WidgetFormat.glanceParts" in header
          and "R.id.widget_glance_unit" in header and "setViewVisibility" in header,
          "F1: le compte à rebours et la Virgule tracée écho sont liés pour tous les widgets")
    check("compact" in header and "WIDE_WIDGET_MIN_WIDTH_DP" in provider,
          "F1: seules les tailles typographiques s'adaptent à la largeur allouée")
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("maxOf(0, items.size - 1)" in service and "val source = position + 1" in service,
          "F1: la collection de tous les widgets masque le héros déjà affiché dans l’en-tête")
    for forbidden in ("skipHero", "oneuiCover", "buildHero", "POSITION_HERO"):
        check(forbidden not in service,
              "F1: plus de branche héros/cover dans la factory (%s)" % forbidden)


def test_cover_formatting_rules():
    fmt = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetFormat.kt").read_text(encoding="utf-8")
    for expected in ("fun glanceParts", '"À quai" to ""', 'to "\'"',
                     'value >= 31', 'fun coverCountdown', '"$value\'"',
                     'value >= 60 ->'):
        check(expected in fmt, "interface cover: règle de formatage absente (%s)" % expected)


def test_cover_quay_cycle_is_autonomous():
    provider = kt()
    for expected in ("ACTION_CYCLE_QUAY", "cycleNextQuayForWidget",
                     "42f", "48f", "24f", "36f", "widget_btn_quay"):
        check(expected in provider, "interface unifiée: liaison provider absente (%s)" % expected)
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("WidgetFormat.coverCountdownParts" in service
          and "displayCountdown" not in service
          and "WidgetFormat.countdown(" not in service,
          "interface unifiée: les lignes de tous les widgets utilisent le format "
          "apostrophe/HH:MM avec motif")
    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    for expected in ("fun cycleNextQuayForWidget", "discoverQuayChoices",
                     "getWidgetOverrideStop", "setWidgetOverrideStop",
                     "OpenDataClient.findOtherQuays", "StopsService.refDirections",
                     "KEY_WIDGET_OVERRIDE_PREFIX"):
        check(expected in config,
              "interface cover: le cycle de quai autonome doit être implémenté (%s)" % expected)
    check("OpenDataClient.search(base)" not in config,
          "interface cover: le changement de sens ne doit pas reposer sur une recherche nominale")
    open_data = (BASE / "app/src/main/java/fr/mesarrets/app/OpenDataClient.kt").read_text(encoding="utf-8")
    for expected in ("fun findOtherQuays", '"arrets"', '"arrets-lignes"', "zdaid"):
        check(expected in open_data,
              "interface cover: découverte des quais par zone d'arrêts attendue (%s)" % expected)
    check('widget_cycle_quay' in (RES / "values/strings.xml").read_text(encoding="utf-8"),
          "interface unifiée: le libellé du bouton de sens doit exister")


TESTS = [
    test_stop_picker_is_native_and_does_not_open_an_activity,
    test_stop_picker_variant_c_name_lines_and_transparent_badges,
    test_stop_picker_preserves_remoteviews_and_timeline,
    test_stop_picker_overflow_badge_is_rendered_as_bitmap,
    test_cover_header_binding_contracts,
    test_cover_formatting_rules,
    test_cover_quay_cycle_is_autonomous,
]
