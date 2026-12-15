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


def test_layout_fills_allocated_space():
    root = parse(WIDGET_LAYOUT)
    check(root.tag == "FrameLayout",
          "layout accueil: la racine doit être un FrameLayout pour porter l'overlay dépoli")
    check(a(root, "id") == "@android:id/background",
          "layout accueil: le host Android doit reconnaître le fond du widget")
    check(a(root, "layout_width") == "match_parent" and a(root, "layout_height") == "match_parent",
          "layout accueil: la racine doit être match_parent sur les deux axes pour "
          "remplir la surface allouée par le host")
    check(a(root, "background") == "#4D101820"
          and a(root, "theme") == "@style/WidgetTransparentTheme",
          "layout accueil: la racine doit garder la teinte 30 % et le thème de texte blanc")
    overlay = find_by_id(root, "@+id/widget_frost_overlay")
    check(overlay is not None and overlay.tag == "FrameLayout"
          and a(overlay, "background") == "@drawable/widget_screen_bg_transparent_frost",
          "layout accueil: l'overlay dépoli doit couvrir toute la surface")
    content = find_by_id(root, "@+id/widget_content")
    check(content is not None and content.tag == "LinearLayout"
          and a(content, "orientation") == "vertical"
          and a(content, "layout_width") == "match_parent"
          and a(content, "layout_height") == "match_parent",
          "layout accueil: widget_content doit porter le contenu vertical")
    if content is None:
        return
    for attr, expected in (("paddingStart", "12dp"), ("paddingTop", "8dp"),
                           ("paddingEnd", "12dp"), ("paddingBottom", "8dp")):
        check(a(content, attr) == expected,
              "layout accueil: widget_content doit garder %s=%s" % (attr, expected))
    children = [c for c in content if isinstance(c.tag, str)]
    check(len(children) == 2,
          "layout accueil: widget_content doit contenir exactement en-tête + liste "
          "(pas de dock sous la liste), %d enfants trouvés" % len(children))
    if len(children) != 2:
        return
    header, list_box = children
    check(a(header, "id") == "@+id/widget_header" and a(header, "layout_height") == "48dp",
          "layout accueil: le premier enfant doit être l'en-tête 48dp")
    check(a(list_box, "id") == "@+id/widget_list_box",
          "layout accueil: le dernier enfant doit être la liste (rien en dessous)")
    check(a(list_box, "layout_height") == "0dp" and a(list_box, "layout_weight") == "1",
          "layout accueil: widget_list_box doit être en height=0dp + weight=1 pour "
          "prendre toute la hauteur restante, trouvé height=%r weight=%r"
          % (a(list_box, "layout_height"), a(list_box, "layout_weight")))
    check(a(list_box, "layout_marginStart") == "8dp"
          and a(list_box, "layout_marginEnd") == "8dp"
          and a(list_box, "layout_marginTop") == "6dp",
          "layout accueil: les départs doivent garder 8dp de retrait horizontal et 6dp sous l'en-tête")
    views = {a(v, "id"): v for v in list_box if isinstance(v.tag, str)}
    check("@+id/widget_passages_list" in views,
          "layout accueil: widget_passages_list est absent de la zone de liste")
    list_view = views.get("@+id/widget_passages_list")
    if list_view is not None:
        check(a(list_view, "layout_width") == "match_parent"
              and a(list_view, "layout_height") == "match_parent",
              "layout accueil: la ListView doit être match_parent/match_parent")
        check(a(list_view, "paddingTop") == "2dp"
              and a(list_view, "paddingBottom") == "18dp"
              and a(list_view, "clipToPadding") == "true"
              and a(list_view, "fadeScrollbars") == "false"
              and a(list_view, "dividerHeight") == "4dp",
              "layout accueil: la liste doit garder ses réglages de défilement et 18dp pour l'horloge")
    check("@+id/widget_empty" in views,
          "layout accueil: la vue vide widget_empty doit être sœur de la ListView "
          "(setEmptyView l'exige)")
    for btn in ("@+id/widget_btn_switch", "@+id/widget_btn_refresh"):
        node = next((v for v in root.iter() if isinstance(v.tag, str) and a(v, "id") == btn), None)
        check(node is not None and node.tag == "TextView"
              and a(node, "layout_height") == "48dp"
              and a(node, "layout_width") == "48dp"
              and a(node, "background") == "@drawable/widget_icon_btn_transparent",
              "layout accueil: %s doit exister dans l'en-tête avec 48dp sans contour" % btn)


def test_cover_layout_is_full_bleed_with_top_right_actions():
    root = parse(COVER_WIDGET_LAYOUT)
    check(root.tag == "RelativeLayout",
          "cover: la racine RelativeLayout doit porter le fond et la liste")
    check(a(root, "id") == "@android:id/background",
          "cover: le host Android doit reconnaître le fond du widget")
    check(a(root, "layout_width") == "match_parent" and
          a(root, "layout_height") == "match_parent",
          "cover: la racine doit occuper toute la surface allouée par le host")
    check(a(root, "theme") == "@style/WidgetTransparentTheme",
          "cover: le layout doit appliquer le thème de texte blanc à ombre")
    for attr in ("padding", "paddingStart", "paddingTop", "paddingEnd", "paddingBottom"):
        check(a(root, attr) is None,
              "cover: aucune marge interne XML ne doit subsister (%s)" % attr)
    check(a(root, "background") == "@drawable/widget_screen_bg_transparent",
          "cover: le fond par défaut du layout doit rester transparent")

    children = [c for c in root if isinstance(c.tag, str)]
    check([a(c, "id") for c in children] ==
          ["@+id/widget_header", "@+id/widget_list_box"],
          "cover: la racine doit contenir uniquement l'en-tête et la liste")
    if len(children) != 2:
        return
    header, list_box = children
    check(a(header, "layout_width") == "match_parent"
          and a(header, "layout_alignParentTop") == "true"
          and a(header, "orientation") == "vertical",
          "cover: l'en-tête doit occuper toute la largeur en haut")
    topbar = find_by_id(header, "@+id/widget_topbar")
    check(topbar is not None and a(topbar, "layout_height") == "56dp",
          "cover: la ligne du haut doit faire 56dp pour le compteur et les actions")
    title_box = find_by_id(header, "@+id/widget_title_box")
    check(title_box is not None and a(title_box, "layout_width") == "match_parent",
          "cover: l'arrêt et la destination doivent être étalés sous le compteur")
    check(a(list_box, "layout_height") == "match_parent"
          and a(list_box, "layout_below") == "@id/widget_header"
          and a(list_box, "layout_alignParentBottom") == "true",
          "cover: la liste doit occuper tout l'espace sous l'en-tête")
    check(a(list_box, "layout_marginStart") == "8dp"
          and a(list_box, "layout_marginEnd") == "8dp",
          "cover: la liste doit garder 8dp de retrait à gauche et à droite")
    passages = find_by_id(list_box, "@+id/widget_passages_list")
    check(passages is not None and a(passages, "layout_width") == "match_parent"
          and a(passages, "layout_height") == "match_parent"
          and a(passages, "paddingTop") == "2dp"
          and a(passages, "paddingBottom") == "18dp"
          and a(passages, "clipToPadding") == "true"
          and a(passages, "scrollbars") == "none"
          and a(passages, "dividerHeight") == "4dp",
          "cover: la liste doit remplir l'espace, réserver 18dp pour l'horloge et masquer la barre de scroll")
    check(find_by_id(list_box, "@+id/widget_empty") is not None,
          "cover: la vue vide widget_empty doit être sœur de la ListView")
    assert_action_button(root, "widget_btn_switch", "ic_oneui_swap")
    assert_action_button(root, "widget_btn_quay", "ic_oneui_direction")
    assert_action_button(root, "widget_btn_refresh", "ic_oneui_refresh")
    check(not any(a(v, "id") == "@+id/widget_cover_dock" for v in root.iter()),
          "cover: aucun dock ne doit rester en bas et chevaucher l'horloge")

    src = kt()
    check(src.count("WidgetAppearance.rootLayout(cover, appearance)") == 2,
          "provider: le layout cover/home choisi doit être utilisé dans les deux chemins de rendu")
    check("val fullCover = cover &&" in src and "if (fullCover) 0 else PAD_SIDE_DP" in src,
          "provider: le cover doit supprimer les marges latérales internes")
    check(src.count("WidgetAppearance.rootBackground(cover, appearance)") == 2,
          "provider: le fond de racine par thème doit être posé pour l'accueil et le cover")
    check("R.id.widget_content" in src and "setViewPadding" in src,
          "provider: le padding d'accueil doit être déporté sur widget_content pour tous les thèmes")

    bg = ET.parse(RES / "drawable/widget_screen_bg_cover.xml").getroot()
    check(bg.find("corners") is None,
          "cover: le fond ne doit pas réintroduire de coins de carte")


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
    test_layout_fills_allocated_space,
    test_cover_layout_is_full_bleed_with_top_right_actions,
    test_stop_picker_comfort_layout,
]
