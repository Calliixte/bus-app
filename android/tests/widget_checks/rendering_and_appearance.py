"""Apparence par widget, contrastes, chrome adaptatif et détection du cover."""

import re
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


def test_provider_padding_constants():
    src = kt()
    # Le host Samsung encadre la carte au-dessus de l'horloge et des caméras.
    # Le layout cover ne conserve aucune marge de racine ; les retraits sont
    # appliqués au contenu de l'en-tête et à la zone de liste.
    m = re.search(r"PAD_BOTTOM_COVER_DP\s*=\s*(\d+)\b", src)
    check(m is not None and int(m.group(1)) == 0,
          "provider: PAD_BOTTOM_COVER_DP doit valoir 0 (plein cadre ; trouvé %r)"
          % (m.group(1) if m else None))
    check(re.search(r"PAD_BOTTOM_HOME_DP\s*=\s*8\b", src) is not None,
          "provider: PAD_BOTTOM_HOME_DP doit valoir 8")
    check(re.search(r"COVER_FULL_HEIGHT_MIN_DP\s*=\s*300\b", src) is not None,
          "provider: COVER_FULL_HEIGHT_MIN_DP doit valoir 300")


def test_widget_appearance_is_per_widget_and_keeps_classic_fallback():
    store = CONFIG_STORE_KT.read_text(encoding="utf-8")
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for expected in ("KEY_WIDGET_GLASS_MODE_PREFIX", "getWidgetGlassMode",
                     "setWidgetGlassMode", "remove(KEY_WIDGET_GLASS_MODE_PREFIX"):
        check(expected in store, "ConfigStore: préférence d'apparence absente (%s)" % expected)
    check("KEY_WIDGET_GLASS_MODE_PREFIX + appWidgetId, WidgetAppearance.TRANSPARENT" in store,
          "ConfigStore: la nouvelle instance de widget doit être transparente par défaut")
    for expected in ("const val CLASSIC = 0", "const val GLASS = 1",
                     "const val GLASS_LIGHT = 2", "const val TRANSPARENT = 3", "fun normalize",
                     "android.R.id.background", "Color.WHITE"):
        check(expected in appearance or expected in kt(),
              "apparence widget: invariant absent (%s)" % expected)

    layout = parse(RES / "layout/activity_widget_config.xml")
    ids = {a(node, "id"): node for node in layout.iter() if isinstance(node.tag, str)}
    group = ids.get("@+id/config_widget_appearance_group")
    check(group is not None and group.tag == "RadioGroup",
          "configuration: le groupe Apparence du widget doit être présent")
    for radio_id in ("config_appearance_classic", "config_appearance_transparent",
                     "config_appearance_glass", "config_appearance_glass_light"):
        radio = ids.get("@+id/" + radio_id)
        check(radio is not None and radio.tag == "RadioButton"
              and a(radio, "minHeight") == "48dp",
              "configuration: %s doit être une option tactile de 48dp" % radio_id)

    provider = kt()
    check("ConfigStore.getWidgetGlassMode(context, appWidgetId)" in provider,
          "provider: le style racine doit être lu pour chaque instance")
    check("WidgetAppearance.rootBackground(cover, appearance)" in provider,
          "provider: les layouts cover/home doivent recevoir le fond choisi")
    check("android.R.id.background" in provider,
          "provider: le host doit identifier le fond pour le recadrage Android 12+")
    config_activity = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetConfigActivity.kt").read_text(
        encoding="utf-8")
    check("R.id.config_widget_appearance_group" in config_activity
          and "BusWidgetProvider.updateSingleWidget" in config_activity,
          "configuration: un changement d'apparence doit être sauvegardé et rafraîchir le widget")
    passages = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    for expected in ("glassMode = ConfigStore.getWidgetGlassMode(context, appWidgetId)",
                     "WidgetAppearance.secondaryLayout()",
                     "WidgetAppearance.rowLayout()",
                     "WidgetAppearance.stopPairLayout()",
                     "WidgetAppearance.secondaryBackground(glassMode)",
                     "WidgetAppearance.rowBackground(glassMode)"):
        check(expected in passages,
              "RemoteViews: l'apparence doit s'appliquer aux items (%s)" % expected)
    for forbidden in ("heroLayout", "heroBackground", "oneuiCover", "cover"):
        check(forbidden not in passages.replace("coverCountdownParts", ""),
              "RemoteViews: la factory ne doit plus dépendre du host (%s)" % forbidden)


def test_all_themes_share_transparent_design_only_root_background_differs():
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for forbidden in ("R.layout.widget_bus,", "R.layout.widget_bus_cover,",
                      "R.layout.widget_hero,", "R.layout.widget_secondary,",
                      "R.layout.widget_passage_row,", "R.layout.widget_stop_pair,",
                      "R.drawable.widget_row_bg,", "R.drawable.widget_card_bg",
                      "R.drawable.widget_hero_bg", "R.drawable.widget_icon_btn_bg",
                      "R.drawable.widget_icon_btn_glass", "widget_bus_cover_transparent",
                      "widget_hero_transparent", "widget_secondary_transparent_cover",
                      "widget_passage_row_transparent_cover"):
        check(forbidden not in appearance,
              "apparence: les anciennes ressources par thème ne doivent plus être référencées (%s)"
              % forbidden)
    for removed in ("widget_bus.xml", "widget_bus_cover.xml", "widget_hero.xml",
                    "widget_secondary.xml", "widget_passage_row.xml", "widget_stop_pair.xml",
                    "widget_bus_cover_transparent.xml", "widget_hero_transparent.xml",
                    "widget_hero_transparent_cover.xml",
                    "widget_secondary_transparent_cover.xml",
                    "widget_passage_row_transparent_cover.xml"):
        check(not (RES / "layout" / removed).exists(),
              "apparence: l'ancien layout %s doit être supprimé" % removed)
    for removed in ("widget_card_bg.xml", "widget_hero_bg.xml", "widget_row_bg.xml",
                    "widget_icon_btn_bg.xml", "widget_stop_tile_bg.xml"):
        check(not (RES / "drawable" / removed).exists(),
              "apparence: l'ancien drawable %s doit être supprimé" % removed)

    provider = kt()
    for forbidden in ("val oneuiCover", "val skipHero", "skipHero", "EXTRA_SKIP_HERO",
                      "EXTRA_COVER", "heroLayout", "buildHero"):
        check(forbidden not in provider,
              "provider: plus aucune branche structurelle cover/héros (%s)" % forbidden)
    header_block = provider.split("private fun bindHeader", 1)[1].split(
        "private fun bindCollection", 1)[0]
    check("if (cover)" not in header_block
          and "R.id.widget_glance_value" in header_block
          and "R.id.widget_glance_unit" in header_block
          and "R.id.widget_btn_quay" in header_block
          and "ic_oneui_swap" in header_block,
          "provider: l'en-tête F1 et les trois actions doivent être liés sans condition de host")
    check("val transparentHome = !cover && WidgetAppearance.isTransparent(appearance)" in provider
          and provider.count("WidgetAppearance.rootBackground(cover, appearance)") == 1,
          "provider: seul le fond de racine varie par thème ; le flou One UI reste propre à TRANSPARENT")
    chrome_block = provider.split("private fun applyRootChrome", 1)[1].split(
        "private fun widgetTitle", 1)[0]
    check('"setBackgroundResource"' in chrome_block
          and "WidgetAppearance.rootBackground(cover, appearance)" in chrome_block
          and "R.id.widget_content" in chrome_block
          and "R.id.widget_frost_overlay" in chrome_block,
          "provider: applyRootChrome doit reposer le fond de racine pour tous les thèmes "
          "et gérer le voile/padding sur le layout unique")
    check("if (!WidgetAppearance.isTransparent(appearance))" not in chrome_block
          and "setBackgroundColor" in chrome_block,
          "provider: le cover transparent doit reposer explicitement son fond de racine")
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("oneuiCover" not in service and "skipHero" not in service
          and "buildHero" not in service
          and "widget_stop_tile_transparent_active_bg" in service
          and "widget_stop_tile_transparent_bg" in service
          and "transparentPicker" not in service,
          "service: tous les widgets utilisent les mêmes items et les tuiles C translucides")


def test_glass_text_contrast_and_surface_alpha():
    # Worst-case sample: pure white wallpaper behind a dark, translucent surface.
    for root_alpha, name in ((0.78, "verre fumé"), (0.60, "verre fin")):
        root_background = _composite("#10171c" if root_alpha == 0.60 else "#141e25",
                                     "#ffffff", root_alpha)
        top_color, top_alpha = (
            ("#10171c", 0.65) if root_alpha == 0.60 else ("#1a2730", 0.80)
        )
        top_background = _composite(top_color, "#ffffff", top_alpha)
        row_background = _composite("#121c23", root_background, 0.20)
        check(_contrast_ratio("#ffffff", root_background) >= 4.5,
              "%s: le texte de l'en-tête doit rester >= 4.5:1" % name)
        check(_contrast_ratio("#ffffff", top_background) >= 4.5,
              "%s: le haut éclairé doit garder le contraste de l'en-tête" % name)
        check(_contrast_ratio("#ffffff", row_background) >= 4.5,
              "%s: le texte des passages doit rester >= 4.5:1" % name)

    src = APPEARANCE_KT.read_text(encoding="utf-8")
    check("if (usesWhiteText(mode)) Color.WHITE" in src,
          "verre/transparent: encre blanche opaque pour le texte lisible sur fond clair")
    check("#C7" in (RES / "drawable/widget_screen_bg_glass.xml").read_text(encoding="utf-8"),
          "verre fumé: la surface doit être à environ 78% d'opacité")
    check("#99" in (RES / "drawable/widget_screen_bg_glass_light.xml").read_text(encoding="utf-8"),
          "verre fin: la surface doit être à environ 60% d'opacité")


def test_app_light_theme_small_text_has_wcag_aa_contrast():
    root = parse(RES / "values/colors.xml")
    colors = {node.get("name"): node.text for node in root.findall("color")}
    surfaces = ("#E8ECEF", "#FFFFFF", "#F1F5F8")
    for token in ("mute", "accent", "soon_badge"):
        foreground = colors.get(token)
        check(foreground is not None, "thème clair: couleur %s absente" % token)
        if foreground is None:
            continue
        for background in surfaces:
            check(_contrast_ratio(foreground, background) >= 4.5,
                  "thème clair: %s doit atteindre 4.5:1 sur %s" % (token, background))


def test_apply_root_chrome_uses_allocated_height():
    src = kt()
    # Régression de compilation v1.2.2 : un appel sans heightDp.
    signature = re.search(r"fun applyRootChrome\(([^)]*)\)", src)
    check(signature is not None and "heightDp" in signature.group(1),
          "provider: applyRootChrome doit prendre la hauteur allouée (heightDp)")
    lines = src.splitlines()
    call_sites = [i for i, line in enumerate(lines) if "applyRootChrome(" in line
                  and "fun applyRootChrome" not in line]
    check(len(call_sites) == 2,
          "provider: applyRootChrome doit être appelée exactement 2 fois "
          "(rendu immédiat + mise à jour différée), %d appels trouvés"
          % len(call_sites))
    for i in call_sites:
        window = "\n".join(lines[i:i + 8])
        check("allocatedHeightDp(" in window,
              "provider: l'appel applyRootChrome ligne %d doit passer "
              "allocatedHeightDp(...) pour l'adaptation du padding caméras" % (i + 1))
    check("dp(bottomDp)" in src,
          "provider: le padding bas appliqué doit être dp(bottomDp) (adaptatif)")


def test_cover_detection_signals():
    src = kt()
    check("CoverBusWidgetProvider::class.java.name" in src,
          "provider: isCoverWidget doit reconnaître CoverBusWidgetProvider")
    check("OPTION_APPWIDGET_HOST_CATEGORY" in src,
          "provider: la catégorie du host doit être lue "
          "(OPTION_APPWIDGET_HOST_CATEGORY)")
    check("WIDGET_CATEGORY_KEYGUARD" in src,
          "provider: la détection doit comparer à WIDGET_CATEGORY_KEYGUARD")


def test_allocated_size_is_logged():
    src = kt()
    check(re.search(r"fun logAllocatedSize", src) is not None,
          "provider: logAllocatedSize doit exister (diagnostic adb logcat)")
    calls = len(re.findall(r"logAllocatedSize\(", src)) - 1
    check(calls >= 2,
          "provider: logAllocatedSize doit être appelée depuis les deux chemins "
          "de mise à jour, %d appels trouvés" % calls)
    check("host=" in src,
          "provider: le log doit inclure host= (catégorie du host)")
    check(COVER_PROVIDER_KT.exists()
          and "class CoverBusWidgetProvider : BusWidgetProvider()" in
          COVER_PROVIDER_KT.read_text(encoding="utf-8"),
          "CoverBusWidgetProvider doit hériter de BusWidgetProvider")


TESTS = [
    test_provider_padding_constants,
    test_widget_appearance_is_per_widget_and_keeps_classic_fallback,
    test_all_themes_share_transparent_design_only_root_background_differs,
    test_glass_text_contrast_and_surface_alpha,
    test_app_light_theme_small_text_has_wcag_aa_contrast,
    test_apply_root_chrome_uses_allocated_height,
    test_cover_detection_signals,
    test_allocated_size_is_logged,
]
