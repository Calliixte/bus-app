"""Layouts de l'écran d'accueil, du cover et du sélecteur d'arrêts.

Tous les thèmes partagent les layouts de la famille transparente ; seul le
fond de la racine est remplacé par le provider selon l'apparence choisie.
"""

import xml.etree.ElementTree as ET
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


def test_unified_widget_layout_fills_allocated_space():
    """Structure unique pour l'accueil et le cover, tous thèmes confondus."""
    root = parse(WIDGET_LAYOUT)
    check(root.tag == "FrameLayout",
          "layout unique: la racine doit être un FrameLayout pour porter le voile dépoli")
    check(a(root, "id") == "@android:id/background",
          "layout unique: le host Android doit reconnaître le fond du widget")
    check(a(root, "layout_width") == "match_parent" and a(root, "layout_height") == "match_parent",
          "layout unique: la racine doit être match_parent sur les deux axes pour "
          "remplir la surface allouée par le host")
    check(a(root, "background") == "@drawable/widget_screen_bg_transparent"
          and a(root, "theme") == "@style/WidgetTransparentTheme",
          "layout unique: le fond par défaut reste transparent et le thème impose "
          "le texte blanc à ombre (le provider pose le fond par thème)")
    overlay = find_by_id(root, "@+id/widget_frost_overlay")
    check(overlay is not None and overlay.tag == "FrameLayout"
          and a(overlay, "background") == "@drawable/widget_screen_bg_transparent_frost"
          and a(overlay, "visibility") == "gone",
          "layout unique: le voile dépoli doit exister mais rester masqué par défaut "
          "(le provider l'affiche sur l'accueil uniquement)")
    content = find_by_id(root, "@+id/widget_content")
    check(content is not None and content.tag == "LinearLayout"
          and a(content, "orientation") == "vertical"
          and a(content, "layout_width") == "match_parent"
          and a(content, "layout_height") == "match_parent",
          "layout unique: widget_content doit porter le contenu vertical")
    if content is None:
        return
    for attr in ("padding", "paddingStart", "paddingTop", "paddingEnd", "paddingBottom"):
        check(a(content, attr) is None,
              "layout unique: les marges verticales de widget_content sont posées par "
              "le provider (pas de %s en dur)" % attr)
    children = [c for c in content if isinstance(c.tag, str)]
    check(len(children) == 2,
          "layout unique: widget_content doit contenir exactement en-tête + liste, "
          "%d enfants trouvés" % len(children))
    if len(children) != 2:
        return
    header, list_box = children
    check(a(header, "id") == "@+id/widget_header"
          and a(header, "layout_width") == "match_parent"
          and a(header, "layout_height") == "wrap_content"
          and a(header, "orientation") == "vertical",
          "layout unique: l'en-tête F1 doit être vertical, pleine largeur, sans hauteur fixe")
    check(a(list_box, "id") == "@+id/widget_list_box"
          and a(list_box, "layout_height") == "0dp"
          and a(list_box, "layout_weight") == "1",
          "layout unique: widget_list_box doit être en height=0dp + weight=1 pour "
          "prendre toute la hauteur restante")
    check(a(list_box, "layout_marginStart") == "8dp"
          and a(list_box, "layout_marginEnd") == "8dp"
          and a(list_box, "layout_marginTop") == "6dp",
          "layout unique: les départs doivent garder 8dp de retrait horizontal et 6dp sous l'en-tête")
    header_children = [c for c in header if isinstance(c.tag, str)]
    check([a(c, "id") for c in header_children] == ["@+id/widget_topbar", "@+id/widget_title_box"],
          "layout unique: l'en-tête doit contenir la ligne de compte à rebours puis le titre")
    topbar = header_children[0] if len(header_children) == 2 else None
    title_box = header_children[1] if len(header_children) == 2 else None
    check(topbar is not None and a(topbar, "layout_height") == "56dp"
          and a(topbar, "orientation") == "horizontal"
          and a(topbar, "gravity") == "center_vertical",
          "layout unique: la ligne du haut doit faire 56dp pour le compteur et les actions")
    badge = find_by_id(root, "@+id/widget_glance_badge")
    check(badge is not None and badge.tag == "ImageView"
          and a(badge, "layout_width") == "40dp" and a(badge, "layout_height") == "40dp",
          "layout unique: le badge du prochain départ doit être un ImageView 40dp")
    value = find_by_id(root, "@+id/widget_glance_value")
    check(value is not None and value.tag == "TextView"
          and a(value, "maxLines") == "1" and a(value, "fontFamily") == "sans-serif",
          "layout unique: le compte à rebours doit être un TextView d'une ligne")
    unit = find_by_id(root, "@+id/widget_glance_unit")
    check(unit is not None and unit.tag == "ProgressBar"
          and a(unit, "layout_width") == "20dp" and a(unit, "layout_height") == "20dp"
          and a(unit, "indeterminate") == "true"
          and a(unit, "indeterminateDrawable") == "@drawable/widget_countdown_motif_anim",
          "layout unique: la Virgule tracée écho animée doit être un ProgressBar 20dp")
    check(title_box is not None and a(title_box, "layout_width") == "match_parent",
          "layout unique: l'arrêt et la destination doivent occuper toute la largeur")
    stop = find_by_id(root, "@+id/widget_stop_name")
    check(stop is not None and stop.tag == "TextView" and a(stop, "textAllCaps") == "true"
          and a(stop, "letterSpacing") == "0.07" and a(stop, "textSize") == "10sp"
          and a(stop, "fontFamily") == "sans-serif",
          "layout unique: le surtitre d'arrêt doit suivre le style F1 (majuscules espacées)")
    subtitle = find_by_id(root, "@+id/widget_subtitle")
    check(subtitle is not None and subtitle.tag == "TextView"
          and a(subtitle, "fontFamily") == "sans-serif",
          "layout unique: la destination doit utiliser la famille système")
    check(find_by_id(root, "@+id/widget_live_dot") is None,
          "layout unique: le point live de l'ancien écran d'accueil ne doit plus exister")
    assert_action_button(root, "widget_btn_switch", "ic_oneui_swap")
    assert_action_button(root, "widget_btn_quay", "ic_oneui_direction")
    assert_action_button(root, "widget_btn_refresh", "ic_oneui_refresh")
    topbar_ids = [a(n, "id") for n in list(topbar)] if topbar is not None else []
    for btn_id in ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh"):
        check(btn_id in topbar_ids,
              "layout unique: %s doit être dans la ligne du haut" % btn_id)
    order = [topbar_ids.index(i) for i in
             ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh")
             if i in topbar_ids]
    check(order == sorted(order) and len(order) == 3
          and "@+id/widget_glance_value" in topbar_ids
          and order[0] > topbar_ids.index("@+id/widget_glance_value"),
          "layout unique: les trois actions doivent être regroupées à droite du compteur")

    views = {a(v, "id"): v for v in list_box if isinstance(v.tag, str)}
    list_view = views.get("@+id/widget_passages_list")
    check(list_view is not None and a(list_view, "layout_width") == "match_parent"
          and a(list_view, "layout_height") == "match_parent"
          and a(list_view, "paddingTop") == "2dp"
          and a(list_view, "paddingBottom") == "18dp"
          and a(list_view, "clipToPadding") == "true"
          and a(list_view, "fadeScrollbars") == "false"
          and a(list_view, "scrollbars") == "none"
          and a(list_view, "dividerHeight") == "4dp",
          "layout unique: la liste doit garder ses réglages de défilement, masquer la "
          "barre de scroll et réserver 18dp pour l'horloge")
    check("@+id/widget_empty" in views,
          "layout unique: la vue vide widget_empty doit être sœur de la ListView")
    for text in ("min", "Chargement"):
        check(not any(a(v, "text") and text in a(v, "text") for v in root.iter()
                      if isinstance(v.tag, str) and a(v, "text") != "@string/widget_loading"),
              "layout unique: aucun texte par défaut « %s » ne doit subsister" % text)

    expected_layouts = {"widget_bus_transparent.xml", "widget_secondary_transparent.xml",
                        "widget_passage_row_transparent.xml", "widget_stop_pair_cover.xml"}
    actual_layouts = {p.name for p in (RES / "layout").glob("widget_*.xml")}
    check(actual_layouts == expected_layouts,
          "layout unique: seuls les layouts partagés doivent exister, trouvés %r"
          % sorted(actual_layouts))
    for removed in ("widget_bus_cover_transparent.xml", "widget_hero_transparent.xml",
                    "widget_hero_transparent_cover.xml",
                    "widget_secondary_transparent_cover.xml",
                    "widget_passage_row_transparent_cover.xml"):
        check(not (RES / "layout" / removed).exists(),
              "layout unique: l'ancien layout dupliqué %s doit être supprimé" % removed)


def test_unified_layout_is_shared_by_all_themes_and_hosts():
    """Aucun layout ne dépend du host ni du thème ; seuls les fonds varient."""
    src = kt()
    check("WidgetAppearance.rootLayout()" in src
          and "WidgetAppearance.rootLayout(cover" not in src
          and "WidgetAppearance.rootLayout(appearance" not in src,
          "provider: le layout racine ne doit dépendre ni du cover ni du thème")
    check(src.count("WidgetAppearance.rootLayout()") == 2,
          "provider: le même layout racine doit être utilisé dans les deux chemins de rendu")
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for forbidden in ("widget_bus_cover", "widget_hero", "widget_secondary_transparent_cover",
                      "widget_passage_row_transparent_cover", "cover: Boolean = false"):
        check(forbidden not in appearance,
              "apparence: aucune variation de layout par host/thème ne doit rester (%s)"
              % forbidden)
    for fn in ("fun rootLayout(): Int", "fun secondaryLayout(): Int",
               "fun rowLayout(): Int", "fun stopPairLayout(): Int"):
        check(fn in appearance, "apparence: %s doit être unique et sans paramètre host/thème" % fn)
    check("fun rootBackground(cover: Boolean, mode: Int)" in appearance,
          "apparence: seul le fond de racine garde une variation esthétique par thème/host")

    src = kt()
    check("applyRootChrome(" in src
          and "R.id.widget_content" in src
          and "setViewPadding" in src
          and "R.id.widget_frost_overlay" in src
          and "setViewVisibility" in src,
          "provider: le chrome esthétique doit poser padding et voile sur le layout unique")
    check("val fullCover = cover &&" in src
          and "val topDp = if (fullCover) 0 else PAD_TOP_DP" in src
          and "val bottomDp = if (cover) PAD_BOTTOM_COVER_DP else PAD_BOTTOM_HOME_DP" in src,
          "provider: seules les marges verticales diffèrent entre accueil et cover")
    check(src.count("WidgetAppearance.rootBackground(cover, appearance)") == 1,
          "provider: le fond de racine est le seul choix esthétique par thème/host")
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    for forbidden in ("heroLayout", "buildHero", "POSITION_HERO", "skipHero",
                      "oneuiCover", "displayCountdown", "WidgetFormat.countdown("):
        check(forbidden not in service,
              "service: le code de structure ne doit plus contenir de branche héros/cover (%s)"
              % forbidden)
    for expected in ("WidgetAppearance.secondaryLayout()", "WidgetAppearance.rowLayout()",
                     "WidgetAppearance.stopPairLayout()", "WidgetFormat.coverCountdownParts",
                     "R.id.sec_cd_motif", "R.id.row_cd_motif"):
        check(expected in service, "service: layout/format partagé absent (%s)" % expected)


def test_stop_picker_comfort_layout():
    root = parse(STOP_PAIR_LAYOUT)
    check(root.tag == "LinearLayout" and a(root, "orientation") == "horizontal",
          "sélecteur: une ligne doit être un LinearLayout horizontal")
    check(a(root, "theme") == "@style/WidgetTransparentTheme",
          "sélecteur: le layout doit appliquer le thème de texte blanc à ombre")
    check(a(root, "layout_height") == "146dp" and a(root, "paddingBottom") == "4dp",
          "sélecteur: la ligne doit faire 146dp (142dp de carrés + 4dp), trouvé "
          "height=%r padding=%r" % (a(root, "layout_height"), a(root, "paddingBottom")))
    cells = [c for c in root if isinstance(c.tag, str)]
    check([a(c, "id") for c in cells] == ["@+id/stop_left_root", "@+id/stop_right_root"],
          "sélecteur: chaque ligne doit contenir exactement les carrés gauche et droit")
    for cell in cells:
        check(a(cell, "layout_width") == "0dp" and a(cell, "layout_weight") == "1"
              and a(cell, "layout_height") == "match_parent",
              "sélecteur: %s doit partager la largeur en deux colonnes et remplir les carrés"
              % a(cell, "id"))
        check(a(cell, "background") == "@drawable/widget_stop_tile_transparent_bg",
              "sélecteur: %s doit garder le voile local translucide" % a(cell, "id"))
    if len(cells) == 2:
        check(a(cells[1], "layout_marginStart") == "8dp",
              "sélecteur: les deux carrés doivent être séparés par 8dp")
    for side in ("left", "right"):
        name = next((v for v in root.iter() if a(v, "id") == "@+id/stop_%s_name" % side), None)
        check(name is not None and a(name, "maxLines") == "2"
              and a(name, "textSize") == "16sp",
              "sélecteur C: le nom %s doit être le titre en 16sp sur 2 lignes" % side)
        direction = next((v for v in root.iter()
                          if a(v, "id") == "@+id/stop_%s_direction" % side), None)
        check(direction is not None and a(direction, "maxLines") == "1"
              and a(direction, "textSize") == "9.5sp",
              "sélecteur C: la direction %s redevient une sous-ligne en 9.5sp" % side)
        meta = next((v for v in root.iter() if a(v, "id") == "@+id/stop_%s_meta" % side), None)
        check(meta is not None and a(meta, "maxLines") == "1",
              "sélecteur C: la méta %s (quai/ville) doit tenir sur une ligne" % side)
        badges = [v for v in root.iter()
                  if (a(v, "id") or "").startswith("@+id/stop_%s_badge_" % side)]
        check(len(badges) == 8,
              "sélecteur C: le carré %s doit pouvoir afficher toutes les lignes "
              "(2 rangées de 4 badges + surplus)" % side)
        rows = [v for v in root.iter()
                if (a(v, "id") or "").startswith("@+id/stop_%s_badges_row_" % side)]
        check(len(rows) == 2,
              "sélecteur C: les badges %s doivent être répartis sur deux rangées" % side)


TESTS = [
    test_unified_widget_layout_fills_allocated_space,
    test_unified_layout_is_shared_by_all_themes_and_hosts,
    test_stop_picker_comfort_layout,
]
