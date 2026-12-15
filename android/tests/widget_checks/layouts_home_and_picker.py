"""Layouts de l'écran d'accueil, du cover classique et du sélecteur d'arrêts."""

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
    check(root.tag == "LinearLayout" and a(root, "orientation") == "vertical",
          "layout: la racine doit être un LinearLayout vertical")
    check(a(root, "id") == "@android:id/background",
          "layout: le host Android doit pouvoir reconnaître et découper le fond")
    check(a(root, "layout_width") == "match_parent" and a(root, "layout_height") == "match_parent",
          "layout: la racine doit être match_parent sur les deux axes pour "
          "remplir la surface allouée par le host")
    children = [c for c in root if isinstance(c.tag, str)]
    check(len(children) == 2,
          "layout: la racine doit contenir exactement en-tête + liste (pas de "
          "dock sous la liste), %d enfants trouvés" % len(children))
    header, list_box = children[0], children[-1]
    check(a(header, "id") == "@+id/widget_header" and a(header, "layout_height") == "48dp",
          "layout: le premier enfant doit être l'en-tête 48dp")
    check(a(list_box, "id") == "@+id/widget_list_box",
          "layout: le dernier enfant doit être la liste (rien en dessous : "
          "régression « la liste n'utilise pas toute la hauteur »)")
    check(a(list_box, "layout_height") == "0dp" and a(list_box, "layout_weight") == "1",
          "layout: widget_list_box doit être en height=0dp + weight=1 pour "
          "prendre toute la hauteur restante, trouvé height=%r weight=%r"
          % (a(list_box, "layout_height"), a(list_box, "layout_weight")))
    views = {a(v, "id"): v for v in list_box if isinstance(v.tag, str)}
    check("@+id/widget_passages_list" in views,
          "layout: widget_passages_list est absent de la zone de liste")
    list_view = views.get("@+id/widget_passages_list")
    if list_view is not None:
        check(a(list_view, "layout_width") == "match_parent"
              and a(list_view, "layout_height") == "match_parent",
              "layout: la ListView doit être match_parent/match_parent")
        check(a(list_box, "layout_marginStart") == "8dp"
              and a(list_box, "layout_marginEnd") == "8dp",
              "layout: les départs doivent garder 8dp de retrait horizontal")
        check(a(list_view, "paddingTop") == "2dp"
              and a(list_view, "paddingBottom") == "6dp"
              and a(list_view, "clipToPadding") == "false",
              "layout: la liste doit garder 2dp/6dp de padding vertical")
    check("@+id/widget_empty" in views,
          "layout: la vue vide widget_empty doit être sœur de la ListView "
          "(setEmptyView l'exige)")
    for btn in ("@+id/widget_btn_switch", "@+id/widget_btn_refresh"):
        node = next((v for v in root.iter() if isinstance(v.tag, str) and a(v, "id") == btn), None)
        check(node is not None and a(node, "layout_height") == "48dp",
              "layout: %s doit exister dans l'en-tête avec 48dp" % btn)


def test_cover_layout_is_full_bleed_with_top_right_actions():
    root = parse(COVER_WIDGET_LAYOUT)
    check(a(root, "id") == "@android:id/background",
          "cover: le host Android doit reconnaître le fond du widget")
    check(a(root, "layout_width") == "match_parent" and
          a(root, "layout_height") == "match_parent",
          "cover: la racine doit occuper toute la surface allouée par le host")
    for attr in ("padding", "paddingStart", "paddingTop", "paddingEnd", "paddingBottom"):
        check(a(root, attr) is None,
              "cover: aucune marge interne XML ne doit subsister (%s)" % attr)

    children = [c for c in root if isinstance(c.tag, str)]
    check([a(c, "id") for c in children] ==
          ["@+id/widget_header", "@+id/widget_list_box"],
          "cover: la racine doit contenir uniquement l'en-tête et la liste")
    if len(children) != 2:
        return
    header, list_box = children
    check(a(header, "layout_height") == "64dp",
          "cover: l'en-tête doit faire 64dp pour les commandes de 48dp")
    check(a(header, "paddingStart") == "12dp" and a(header, "paddingEnd") == "12dp",
          "cover: l'en-tête doit garder 12dp de marge à gauche et à droite")
    check(a(header, "gravity") == "center_vertical",
          "cover: le titre et les boutons doivent être centrés verticalement")
    check(a(list_box, "layout_height") == "0dp" and a(list_box, "layout_weight") == "1",
          "cover: la liste doit occuper toute la hauteur restante")
    check(a(list_box, "layout_marginTop") == "6dp",
          "cover: conserver 6dp d'espace après l'en-tête")
    check(a(list_box, "layout_marginStart") == "8dp"
          and a(list_box, "layout_marginEnd") == "8dp",
          "cover: la liste doit garder 8dp de retrait à gauche et à droite")
    passages = next((v for v in list_box
                     if a(v, "id") == "@+id/widget_passages_list"), None)
    check(passages is not None and a(passages, "paddingTop") == "2dp"
          and a(passages, "paddingBottom") == "6dp"
          and a(passages, "clipToPadding") == "false",
          "cover: la liste doit avoir 2dp/6dp de padding vertical sans rogner le dernier départ")
    title_box = next((v for v in header if a(v, "id") == "@+id/widget_title_box"), None)
    check(title_box is not None and a(title_box, "layout_weight") == "1",
          "cover: le titre doit garder l'espace flexible à gauche des actions")
    if title_box is not None:
        check(a(title_box, "paddingEnd") == "8dp",
              "cover: garder 8dp entre le titre et les boutons")
    for btn in ("@+id/widget_btn_switch", "@+id/widget_btn_refresh"):
        check(any(a(v, "id") == btn for v in header),
              "cover: %s doit être placé directement dans l'en-tête" % btn)
    buttons = [v for v in header if a(v, "id") in
               ("@+id/widget_btn_switch", "@+id/widget_btn_refresh")]
    check([a(v, "id") for v in buttons] ==
          ["@+id/widget_btn_switch", "@+id/widget_btn_refresh"],
          "cover: l'en-tête doit contenir ⇄ puis ↻ en haut à droite")
    for btn in buttons:
        check(a(btn, "layout_width") == "48dp" and a(btn, "layout_height") == "48dp",
              "cover: chaque action doit conserver une cible tactile de 48dp")
    if len(buttons) == 2:
        check(a(buttons[1], "layout_marginStart") == "6dp",
              "cover: les boutons en haut à droite doivent être séparés de 6dp")
    check(not any(a(v, "id") == "@+id/widget_cover_dock" for v in root.iter()),
          "cover: aucun dock ne doit rester en bas et chevaucher l'horloge")

    src = kt()
    check(src.count("WidgetAppearance.rootLayout(cover, appearance)") == 2,
          "provider: le layout cover/home choisi doit être utilisé dans les deux chemins de rendu")
    check("val fullCover = cover &&" in src and "if (fullCover) 0 else PAD_SIDE_DP" in src,
          "provider: le cover doit supprimer les marges latérales internes")

    bg = ET.parse(RES / "drawable/widget_screen_bg_cover.xml").getroot()
    check(bg.find("corners") is None,
          "cover: le fond ne doit pas réintroduire de coins de carte")


def test_stop_picker_comfort_layout():
    root = parse(STOP_PAIR_LAYOUT)
    check(root.tag == "LinearLayout" and a(root, "orientation") == "horizontal",
          "sélecteur: une ligne doit être un LinearLayout horizontal")
    check(a(root, "layout_height") == "162dp" and a(root, "paddingBottom") == "4dp",
          "sélecteur: la ligne doit faire 162dp (158dp de carrés + 4dp), trouvé "
          "height=%r padding=%r" % (a(root, "layout_height"), a(root, "paddingBottom")))
    cells = [c for c in root if isinstance(c.tag, str)]
    check([a(c, "id") for c in cells] == ["@+id/stop_left_root", "@+id/stop_right_root"],
          "sélecteur: chaque ligne doit contenir exactement les carrés gauche et droit")
    for cell in cells:
        check(a(cell, "layout_width") == "0dp" and a(cell, "layout_weight") == "1"
              and a(cell, "layout_height") == "match_parent",
              "sélecteur: %s doit partager la largeur en deux colonnes et remplir 158dp"
              % a(cell, "id"))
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
