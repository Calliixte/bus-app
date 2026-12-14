#!/usr/bin/env python3
"""Tests de régression du widget « Mes arrêts » (écran d'accueil + FlexWindow).

Exécutable sans SDK Android, avec Python 3 seul :

    python3 android/tests/test_widget_metadata.py     # depuis la racine du dépôt
    python3 tests/test_widget_metadata.py           # depuis android/ (build Docker)

Chaque test encode une régression réellement subie :

  * v1.2.2 a déclaré le canvas physique 361 × 399 dp sur le provider cover et
    passé en resizeMode="none" : le sélecteur « Écran externe → Widgets » de
    One UI 8 a alors purement supprimé le widget de la liste sur le Z Flip 7.
    Les tests figent la déclaration acceptée (352 × 339 dp + targetCell 4 × 4)
    et interdisent maxResize / resizeMode none.
  * v1.2.2 a aussi retiré la métadonnée Samsung sub_screen du widget d'accueil :
    selon le filtre de catégorie du sélecteur, plus aucune entrée n'était
    proposée. Les tests exigent la métadonnée sur les deux receivers et la
    catégorie home_screen|keyguard sur le provider cover.
  * Avant v1.2.3, chaque build Docker régénérait ~/.android/debug.keystore :
    la signature changeait à chaque release et l'APK ne pouvait pas être
    installé par-dessus le précédent. Les tests vérifient que debug.keystore
    est versionné, valide, et bien copié par le Dockerfile.
  * Le layout ne doit coder aucune hauteur : la liste prend tout l'espace
    alloué (régression « les arrêts n'utilisent pas toute la hauteur »).

Le même script est exécuté dans le build Docker avant l'assemblage de l'APK :
une violation fait échouer le build.
"""

import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

BASE = Path(__file__).resolve().parents[1]          # …/android (ou /build dans Docker)
ANDROID_NS = "http://schemas.android.com/apk/res/android"

MANIFEST = BASE / "app/src/main/AndroidManifest.xml"
RES = BASE / "app/src/main/res"
COVER_INFO = RES / "xml/cover_bus_widget_info.xml"
HOME_INFO = RES / "xml/bus_widget_info.xml"
SAMSUNG_INFO = RES / "xml/samsung_widget_cover_info.xml"
WIDGET_LAYOUT = RES / "layout/widget_bus.xml"
COVER_WIDGET_LAYOUT = RES / "layout/widget_bus_cover.xml"
STOP_PAIR_LAYOUT = RES / "layout/widget_stop_pair.xml"
COVER_PREVIEW = RES / "drawable/widget_preview_cover.xml"
PROVIDER_KT = BASE / "app/src/main/java/fr/mesarrets/app/BusWidgetProvider.kt"
COVER_PROVIDER_KT = BASE / "app/src/main/java/fr/mesarrets/app/CoverBusWidgetProvider.kt"
CONFIG_STORE_KT = BASE / "app/src/main/java/fr/mesarrets/app/ConfigStore.kt"
PASSAGES_SERVICE_KT = BASE / "app/src/main/java/fr/mesarrets/app/PassagesRemoteViewsService.kt"
APPEARANCE_KT = BASE / "app/src/main/java/fr/mesarrets/app/WidgetAppearance.kt"
BUILD_GRADLE = BASE / "app/build.gradle"
DOCKERFILE = BASE / "Dockerfile"
KEYSTORE = BASE / "debug.keystore"

FAILURES = []
CHECKS = 0


def check(condition, message):
    global CHECKS
    CHECKS += 1
    if not condition:
        FAILURES.append(message)


def a(el, name):
    """Attribut android:… d'un élément, ou None."""
    return el.get("{%s}%s" % (ANDROID_NS, name))


def parse(path):
    return ET.parse(path).getroot()


def resource_file(ref):
    """Chemin d'une ressource @type/nom si elle existe, sinon None."""
    kind, name = ref.removeprefix("@").split("/", 1)
    for pattern in ("%s*/%s.xml", "%s*/%s.png", "%s*/%s.webp"):
        for hit in sorted(RES.glob(pattern % (kind, name))):
            return hit
    return None


def string_value(name):
    for f in sorted(RES.glob("values*/strings.xml")):
        root = parse(f)
        for s in root.findall("string"):
            if s.get("name") == name:
                return (s.text or "").strip()
    return None


# --------------------------------------------------------------------------
# Provider cover : disponibilité dans le sélecteur Samsung
# --------------------------------------------------------------------------

def test_cover_provider_size_stays_grid_compatible():
    info = parse(COVER_INFO)
    # Régression v1.2.2 : 361 × 399 dp → widget retiré du sélecteur cover.
    check(a(info, "minWidth") == "352dp",
          "cover: minWidth doit rester 352dp (taille acceptée par le sélecteur), "
          "trouvé %r — déclarer le canvas physique fait disparaître le widget" % a(info, "minWidth"))
    check(a(info, "minHeight") == "339dp",
          "cover: minHeight doit rester 339dp, trouvé %r" % a(info, "minHeight"))
    check(a(info, "minResizeWidth") == "352dp",
          "cover: minResizeWidth doit rester 352dp, trouvé %r" % a(info, "minResizeWidth"))
    check(a(info, "minResizeHeight") == "339dp",
          "cover: minResizeHeight doit rester 339dp, trouvé %r" % a(info, "minResizeHeight"))
    # Les plafonds maxResize forçaient l'ancienne taille : interdits.
    check(a(info, "maxResizeWidth") is None,
          "cover: maxResizeWidth doit être absent (il bride le redimensionnement)")
    check(a(info, "maxResizeHeight") is None,
          "cover: maxResizeHeight doit être absent (il bride le redimensionnement)")
    # Le plein écran se demande par la grille, pas par une taille déclarée.
    check(a(info, "targetCellWidth") == "4",
          "cover: targetCellWidth doit valoir 4 (emplacement plein écran), trouvé %r"
          % a(info, "targetCellWidth"))
    check(a(info, "targetCellHeight") == "4",
          "cover: targetCellHeight doit valoir 4 (emplacement plein écran), trouvé %r"
          % a(info, "targetCellHeight"))
    check(a(info, "resizeMode") == "horizontal|vertical",
          "cover: resizeMode doit rester horizontal|vertical (resizeMode=none est "
          "rejeté par le host), trouvé %r" % a(info, "resizeMode"))


def test_cover_provider_is_visible_in_any_picker():
    info = parse(COVER_INFO)
    categories = (a(info, "widgetCategory") or "").split("|")
    # Régression v1.2.2 : keyguard seul → invisible selon le filtre du sélecteur.
    check("home_screen" in categories,
          "cover: widgetCategory doit inclure home_screen (le sélecteur One UI "
          "peut filtrer sur cette catégorie), trouvé %r" % a(info, "widgetCategory"))
    check("keyguard" in categories,
          "cover: widgetCategory doit inclure keyguard (host FlexWindow), "
          "trouvé %r" % a(info, "widgetCategory"))
    check(a(info, "initialKeyguardLayout") is not None,
          "cover: initialKeyguardLayout doit être déclaré (host keyguard)")


def test_cover_provider_uses_cover_layout_for_initial_and_preview():
    info = parse(COVER_INFO)
    for field in ("initialLayout", "initialKeyguardLayout", "previewLayout"):
        check(a(info, field) == "@layout/widget_bus_cover",
              "cover: %s doit pointer vers widget_bus_cover (trouvé %r)"
              % (field, a(info, field)))


def test_cover_provider_references_resolve():
    info = parse(COVER_INFO)
    for ref, why in (
        (a(info, "initialLayout"), "layout initial"),
        (a(info, "initialKeyguardLayout"), "layout keyguard"),
        (a(info, "previewLayout"), "layout d'aperçu"),
    ):
        check(ref is not None and resource_file(ref) is not None,
              "cover: %s pointe sur une ressource inexistante : %r" % (why, ref))
    preview = a(info, "previewImage")
    check(preview is not None and resource_file(preview) is not None,
          "cover: previewImage pointe sur une ressource inexistante : %r" % preview)
    desc = a(info, "description")
    check(desc is not None and desc.startswith("@string/")
          and string_value(desc.split("/", 1)[1]) is not None,
          "cover: description doit référencer une chaîne existante : %r" % desc)
    check(info.get("updatePeriodMillis") is None
          or int(info.get("updatePeriodMillis")) > 0,
          "cover: updatePeriodMillis doit être > 0")


# --------------------------------------------------------------------------
# Widget d'accueil : reste un 4 × 2 raisonnable
# --------------------------------------------------------------------------

def test_home_provider_stays_4x2():
    info = parse(HOME_INFO)
    check(a(info, "targetCellWidth") == "4",
          "home: targetCellWidth doit rester 4 (format 4 × 2), trouvé %r"
          % a(info, "targetCellWidth"))
    check(a(info, "targetCellHeight") == "2",
          "home: targetCellHeight doit rester 2 (format 4 × 2), trouvé %r"
          % a(info, "targetCellHeight"))
    check(a(info, "minResizeHeight") == "204dp",
          "home: minResizeHeight doit rester 204dp (en-tête + héros + secondaire "
          "visibles), trouvé %r" % a(info, "minResizeHeight"))
    categories = (a(info, "widgetCategory") or "").split("|")
    check("home_screen" in categories and "keyguard" in categories,
          "home: widgetCategory doit inclure home_screen et keyguard, trouvé %r"
          % a(info, "widgetCategory"))
    check(a(info, "resizeMode") == "horizontal|vertical",
          "home: resizeMode doit rester horizontal|vertical, trouvé %r"
          % a(info, "resizeMode"))


# --------------------------------------------------------------------------
# Métadonnées Samsung + manifest
# --------------------------------------------------------------------------

def test_samsung_subscreen_metadata():
    root = parse(SAMSUNG_INFO)
    check(root.tag == "samsung-appwidget-provider",
          "samsung: la balise racine doit être samsung-appwidget-provider, "
          "trouvée %r" % root.tag)
    check(root.get("display") == "sub_screen",
          "samsung: display doit valoir sub_screen, trouvé %r" % root.get("display"))


def manifest_receivers():
    root = parse(MANIFEST)
    app = root.find("application")
    return {r.get("{%s}name" % ANDROID_NS): r for r in app.findall("receiver")}


def receiver_meta(receiver, name):
    for meta in receiver.findall("meta-data"):
        if meta.get("{%s}name" % ANDROID_NS) == name:
            return meta
    return None


def test_both_receivers_are_offered_on_the_cover():
    receivers = manifest_receivers()
    check(set(receivers) == {".BusWidgetProvider", ".CoverBusWidgetProvider"},
          "manifest: receivers attendus .BusWidgetProvider et .CoverBusWidgetProvider, "
          "trouvés %r" % sorted(receivers))
    for name, android_info in ((".BusWidgetProvider", "@xml/bus_widget_info"),
                               (".CoverBusWidgetProvider", "@xml/cover_bus_widget_info")):
        receiver = receivers.get(name)
        if receiver is None:
            continue
        check(receiver.get("{%s}exported" % ANDROID_NS) == "true",
              "%s: le receiver doit être exported" % name)
        meta = receiver_meta(receiver, "android.appwidget.provider")
        check(meta is not None and meta.get("{%s}resource" % ANDROID_NS) == android_info,
              "%s: meta-data android.appwidget.provider doit pointer sur %s" % (name, android_info))
        # Régression v1.2.2 : sans sub_screen, l'entrée disparaissait du
        # sélecteur selon son filtre de catégorie.
        samsung = receiver_meta(receiver, "com.samsung.android.appwidget.provider")
        check(samsung is not None
              and samsung.get("{%s}resource" % ANDROID_NS) == "@xml/samsung_widget_cover_info",
              "%s: doit garder la meta-data com.samsung.android.appwidget.provider → "
              "@xml/samsung_widget_cover_info" % name)
        callback = receiver_meta(
            receiver, "com.samsung.android.sdk.subscreen.widget.support_visibility_callback")
        check(callback is not None and callback.get("{%s}value" % ANDROID_NS) == "true",
              "%s: support_visibility_callback doit valoir true" % name)
        actions = [act.get("{%s}name" % ANDROID_NS)
                   for f in receiver.findall("intent-filter")
                   for act in f.findall("action")]
        check("android.appwidget.action.APPWIDGET_UPDATE" in actions,
              "%s: l'intent-filter doit contenir APPWIDGET_UPDATE" % name)


def test_widget_labels_are_distinct():
    home = string_value("widget_title")
    cover = string_value("widget_cover_title")
    check(home is not None, "strings: widget_title est absente")
    check(cover is not None, "strings: widget_cover_title est absente")
    check(home != cover and home and cover,
          "strings: les deux widgets doivent avoir des libellés distincts pour "
          "pouvoir choisir la bonne entrée dans le sélecteur cover")


# --------------------------------------------------------------------------
# Layout : la liste occupe toute la surface allouée
# --------------------------------------------------------------------------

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
    # Aucun contrôle interactif dans la zone caméras : les boutons restent
    # dans l'en-tête, jamais après la liste.
    after_list = [a(v, "id") for v in root if isinstance(v.tag, str)][2:]
    check(not after_list, "layout: aucun élément ne doit suivre la liste, "
          "trouvés %r" % after_list)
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


# --------------------------------------------------------------------------
# Sélecteur d'arrêts : option A « confort », deux carrés par ligne
# --------------------------------------------------------------------------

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
        direction = next((v for v in root.iter()
                          if a(v, "id") == "@+id/stop_%s_direction" % side), None)
        check(direction is not None and a(direction, "maxLines") == "3"
              and a(direction, "textSize") == "15sp",
              "sélecteur C1: la direction %s doit être le héros en 15sp sur 3 lignes"
              % side)
        name = next((v for v in root.iter() if a(v, "id") == "@+id/stop_%s_name" % side), None)
        check(name is not None and a(name, "maxLines") == "1"
              and a(name, "textSize") == "11sp",
              "sélecteur C1: le nom %s doit rester en pied en 11sp" % side)
        badges = [v for v in root.iter()
                  if (a(v, "id") or "").startswith("@+id/stop_%s_badge_" % side)]
        check(len(badges) == 3,
              "sélecteur: le carré %s doit pouvoir afficher 2 badges + le surplus"
              % side)
        first_row = next((v for v in root.iter() if v.tag == "LinearLayout"
                          and any((a(c, "id") or "").startswith("@+id/stop_%s_badge_" % side)
                                  for c in v)), None)
        check(first_row is not None and a(first_row, "layout_height") == "22dp",
              "sélecteur C1: les badges %s doivent être en tête du carré" % side)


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
    check("WidgetAppearance.stopPairLayout(glassMode, cover)" in service
          and "(stopOptions.size + 1) / 2" in service,
          "sélecteur: la RemoteViewsFactory doit grouper les arrêts deux par deux")
    check("setOnClickFillInIntent" in service and "EXTRA_TAB_UID" in service,
          "sélecteur: chaque carré doit fournir l'UID de son arrêt au template")
    check("VIEW_TYPE_COUNT = 4" in service,
          "sélecteur: la factory doit déclarer les 3 types de passages + la paire d'arrêts")
    check("getStopOptionsForWidget" in config and "setWidgetStopPickerOpen" in config,
          "sélecteur: l'état ouvert/fermé et les options doivent survivre au process")
    for receiver in manifest_receivers().values():
        actions = [act.get("{%s}name" % ANDROID_NS)
                   for f in receiver.findall("intent-filter")
                   for act in f.findall("action")]
        check("fr.mesarrets.app.ACTION_TOGGLE_STOP_PICKER" in actions,
              "sélecteur: le receiver doit accepter ACTION_TOGGLE_STOP_PICKER")


def test_stop_picker_c1_direction_and_rer_badges():
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    config = CONFIG_STORE_KT.read_text(encoding="utf-8")
    check("val direction: String" in config and "val meta: String" in config,
          "sélecteur C1: WidgetStopOption doit séparer direction et meta")
    check("setTextViewText(\n                ids.direction," in service,
          "sélecteur C1: la factory doit alimenter la direction héros")
    check('"🚆"' in service and '"🚌"' in service,
          "sélecteur C1: chaque badge doit contenir l'emoji du mode + le numéro")
    check('"🚆" else "🚌"} ${badge.label}' in service
          or 'if (rail) "🚆" else "🚌"} ${badge.label}' in service,
          "sélecteur C1: le badge RER doit être « 🚆 D », sans le texte RER")
    check('"RER " +' not in service and '"RER $' not in service,
          "sélecteur C1: ne jamais ajouter l'écriture RER dans le badge")
    check("option.badges.take(2)" in service and '"+${option.badges.size - 2}"' in service,
          "sélecteur C1: deux logos visibles puis +N pour le surplus")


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


def test_preview_matches_declared_cover_size():
    if not COVER_PREVIEW.exists():
        return
    root = parse(COVER_PREVIEW)
    # L'aperçu doit rester aligné sur la taille déclarée du provider cover.
    check(root.get("{%s}width" % ANDROID_NS) == "352dp",
          "aperçu cover: width doit être 352dp (aligné sur le provider), "
          "trouvé %r" % root.get("{%s}width" % ANDROID_NS))
    check(root.get("{%s}height" % ANDROID_NS) == "339dp",
          "aperçu cover: height doit être 339dp (aligné sur le provider), "
          "trouvé %r" % root.get("{%s}height" % ANDROID_NS))


# --------------------------------------------------------------------------
# Provider Kotlin : chrome adaptatif + détection du cover
# --------------------------------------------------------------------------

def kt():
    return PROVIDER_KT.read_text(encoding="utf-8")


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
                     "WidgetAppearance.heroLayout(glassMode, cover)",
                     "WidgetAppearance.secondaryLayout(glassMode, cover)",
                     "WidgetAppearance.rowLayout(glassMode, cover)",
                     "WidgetAppearance.heroBackground(glassMode, soon)",
                     "WidgetAppearance.secondaryBackground(glassMode)",
                     "WidgetAppearance.rowBackground(glassMode)"):
        check(expected in passages,
              "RemoteViews: l'apparence doit s'appliquer aux items (%s)" % expected)


def test_transparent_appearance_is_white_shadowed_and_really_transparent():
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for expected in (
        "GLASS, GLASS_LIGHT, TRANSPARENT -> mode",
        "R.layout.widget_bus_cover_transparent", "R.layout.widget_bus_transparent",
        "R.layout.widget_hero_transparent", "R.layout.widget_secondary_transparent",
        "R.layout.widget_passage_row_transparent",
        "R.drawable.widget_screen_bg_transparent", "R.drawable.widget_row_bg_transparent",
        "R.drawable.widget_icon_btn_transparent", "fun usesWhiteText",
    ):
        check(expected in appearance, "apparence transparente: référence absente (%s)" % expected)

    # Les ombres sont figées dans un thème XML dédié : setShadowLayer prend quatre
    # arguments et ne peut pas être commuté par les setters RemoteViews à un argument.
    themes = (RES / "values/themes.xml").read_text(encoding="utf-8")
    for expected in ('name="WidgetTransparentTheme"', 'name="WidgetTransparentText"',
                     'name="android:textColor">#FFFFFFFF', 'name="android:textStyle">bold',
                     'name="android:shadowColor">#99000000',
                     'name="android:shadowRadius">2'):
        check(expected in themes, "lisibilité renforcée: style de texte absent (%s)" % expected)

    layouts = {
        "widget_bus_transparent.xml": None,
        "widget_bus_cover_transparent.xml": None,
        "widget_hero_transparent.xml": "82dp",
        "widget_secondary_transparent.xml": "50dp",
        "widget_passage_row_transparent.xml": "50dp",
    }
    for filename, expected_height in layouts.items():
        root = parse(RES / "layout" / filename)
        check(a(root, "theme") == "@style/WidgetTransparentTheme",
              "lisibilité renforcée: %s doit appliquer le thème de texte" % filename)
        if expected_height:
            check(a(root, "layout_height") == expected_height,
                  "lisibilité renforcée: %s doit mesurer %s" % (filename, expected_height))
        else:
            check(a(root, "id") == "@android:id/background",
                  "lisibilité renforcée: %s doit conserver l'identifiant de fond" % filename)
            list_view = next((node for node in root.iter()
                              if a(node, "id") == "@+id/widget_passages_list"), None)
            check(list_view is not None and a(list_view, "clipToPadding") == "true"
                  and a(list_view, "paddingBottom") == "18dp",
                  "lisibilité renforcée: la liste doit réserver 18 dp pour l'horloge sans dessiner dedans")
            buttons = [node for node in root.iter()
                       if a(node, "id") in ("@+id/widget_btn_switch", "@+id/widget_btn_refresh")]
            check(len(buttons) == 2 and all(a(b, "layout_width") == "48dp"
                                            and a(b, "layout_height") == "48dp"
                                            and a(b, "background") == "@drawable/widget_icon_btn_transparent"
                                            for b in buttons),
                  "lisibilité renforcée: les actions doivent rester des cibles de 48 dp sans contour")

    icon_bg = (RES / "drawable/widget_icon_btn_transparent.xml").read_text(encoding="utf-8")
    check("<stroke" not in icon_bg and "#00000000" in icon_bg,
          "lisibilité renforcée: les boutons doivent être transparents sans liseré")

    cover_transparent = parse(RES / "layout/widget_bus_cover_transparent.xml")
    for view_id in ("@+id/widget_glance_badge", "@+id/widget_glance_value", "@+id/widget_glance_unit"):
        check(any(a(node, "id") == view_id for node in cover_transparent.iter()),
              "F1: l’en-tête cover doit contenir %s" % view_id)
    badge = next((node for node in cover_transparent.iter()
                  if a(node, "id") == "@+id/widget_glance_badge"), None)
    check(badge is not None and a(badge, "layout_width") == "40dp"
          and a(badge, "layout_height") == "40dp",
          "F1: le panneau de ligne doit rester 40 × 40 dp")

    provider = kt()
    for expected in ("WidgetFormat.glanceParts", "R.id.widget_glance_value",
                     "R.id.widget_glance_badge", "Constants.EXTRA_SKIP_HERO"):
        check(expected in provider, "F1: liaison du provider absente (%s)" % expected)
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("skipHero" in service and "items.size - 1" in service,
          "F1: la collection cover doit masquer le héros déjà affiché dans l’en-tête")
    fmt = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetFormat.kt").read_text(encoding="utf-8")
    for expected in ("fun glanceParts", '"À quai" to ""', 'to "\'"',
                     'value >= 31', 'fun coverCountdown', '"$value\'"'):
        check(expected in fmt, "F1: formatage du compte à rebours absent (%s)" % expected)

    root_bg = (RES / "drawable/widget_screen_bg_transparent.xml").read_text(encoding="utf-8")
    check("#00000000" in root_bg and "gradient" not in root_bg and "stroke" not in root_bg,
          "apparence transparente: aucun voile global, dégradé ou liseré ne doit assombrir le wallpaper")
    row_bg = parse(RES / "drawable/widget_row_bg_transparent.xml")
    check(row_bg.tag == "layer-list" and len(list(row_bg)) == 1
          and "#40FFFFFF" in (RES / "drawable/widget_row_bg_transparent.xml").read_text(encoding="utf-8"),
          "apparence transparente: les lignes ne doivent garder qu'un séparateur blanc local")

    config = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetConfigActivity.kt").read_text(
        encoding="utf-8")
    check(config.count("R.id.config_appearance_transparent") >= 2
          and "WidgetAppearance.TRANSPARENT" in config,
          "configuration: Transparent doit être sélectionnable et correctement restauré")


def test_cover_transparent_uses_system_sans_family():
    """Régression v1.7.6 : une police embarquée @font/ est ignorée par le host
    du Cover Screen. Seule la famille système « sans-serif » est fiable dans
    les RemoteViews ; sur One UI 6+ elle suit la police par défaut du cover."""
    font_dir = RES / "font"
    check(not font_dir.exists() or not any(font_dir.glob("*.ttf")),
          "police cover: aucune police propriétaire ne doit être embarquée")

    expected_ids = {
        "widget_bus_cover_transparent.xml": (
            "widget_glance_badge", "widget_glance_value", "widget_glance_unit",
            "widget_stop_name", "widget_subtitle", "widget_empty",
        ),
        "widget_hero_transparent_cover.xml": (
            "hero_meta", "hero_hm", "hero_cd", "hero_badge", "hero_dest",
        ),
        "widget_secondary_transparent_cover.xml": (
            "sec_cd", "sec_badge", "sec_dest", "sec_hm",
        ),
        "widget_passage_row_transparent_cover.xml": (
            "row_hm", "row_badge", "row_dest", "row_cd",
        ),
        "widget_stop_pair_cover.xml": (
            "stop_left_name", "stop_left_meta", "stop_left_direction",
            "stop_right_name", "stop_right_meta", "stop_right_direction",
        ),
    }
    for filename, ids in expected_ids.items():
        layout = parse(RES / "layout" / filename)
        for view_id in ids:
            node = next((n for n in layout.iter() if a(n, "id") == "@+id/" + view_id), None)
            check(node is not None and a(node, "fontFamily") == "sans-serif",
                  "police cover: %s.%s doit utiliser la famille système" % (filename, view_id))
        check("@font/" not in (RES / "layout" / filename).read_text(encoding="utf-8"),
              "police cover: %s ne doit plus référencer de police embarquée" % filename)

    # Le périmètre reste le cover : les layouts partagés avec l'accueil sont intacts.
    for shared in ("widget_passage_row_transparent.xml", "widget_hero_transparent.xml",
                   "widget_secondary_transparent.xml", "widget_bus_transparent.xml",
                   "widget_stop_pair.xml"):
        text = (RES / "layout" / shared).read_text(encoding="utf-8")
        check("android:fontFamily=\"sans-serif-condensed\"" in text,
              "police cover: %s doit garder ses polices d'origine (périmètre cover)" % shared)

    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for expected in ("widget_hero_transparent_cover", "widget_secondary_transparent_cover",
                     "widget_passage_row_transparent_cover", "widget_stop_pair_cover",
                     "fun rowLayout(mode: Int, cover: Boolean"):
        check(expected in appearance, "police cover: sélection cover absente (%s)" % expected)
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("Constants.EXTRA_COVER" in kt() and "Constants.EXTRA_COVER" in service,
          "police cover: le drapeau cover doit transiter vers la collection")


def test_cover_uses_oneui_tokens_and_icons():
    """Identité visuelle One UI : couleurs officielles, rayons, icônes, ombre douce."""
    colors = (RES / "values/colors_oneui.xml").read_text(encoding="utf-8")
    for token in ("#0381FE", "#0072DE", "#3E91FF", "#FAFAFA"):
        check(token in colors, "One UI: couleur officielle absente (%s)" % token)
    dimens = (RES / "values/dimens_oneui.xml").read_text(encoding="utf-8")
    for token in ("oneui_button_radius", "18dp", "oneui_card_radius", "12dp"):
        check(token in dimens, "One UI: rayon absent (%s)" % token)
    button_bg = (RES / "drawable/widget_icon_btn_transparent.xml").read_text(encoding="utf-8")
    check("@dimen/oneui_button_radius" in button_bg,
          "One UI: le bouton doit utiliser le rayon 18 dp")

    for name in ("ic_oneui_swap.xml", "ic_oneui_refresh.xml", "ic_oneui_close.xml"):
        root = parse(RES / "drawable" / name)
        check(root.tag == "vector" and a(root, "width") == "24dp" and a(root, "height") == "24dp"
              and a(root, "viewportWidth") == "24" and a(root, "viewportHeight") == "24",
              "One UI: %s doit être une icône vectorielle 24 dp" % name)
        check(any(c.get("{%s}fillColor" % ANDROID_NS) == "#FFFFFFFF" for c in root),
              "One UI: %s doit être blanche pour le cover transparent" % name)

    cover = parse(RES / "layout/widget_bus_cover_transparent.xml")
    for view_id, src in (("widget_btn_switch", "ic_oneui_swap"),
                         ("widget_btn_refresh", "ic_oneui_refresh")):
        node = next((n for n in cover.iter() if a(n, "id") == "@+id/" + view_id), None)
        check(node is not None and node.tag == "ImageView"
              and a(node, "src") == "@drawable/" + src
              and a(node, "layout_width") == "48dp" and a(node, "layout_height") == "48dp"
              and a(node, "background") == "@drawable/widget_icon_btn_transparent",
              "One UI: %s doit rester une cible 48 dp avec l'icône %s" % (view_id, src))
    unit = next((n for n in cover.iter() if a(n, "id") == "@+id/widget_glance_unit"), None)
    check(unit is not None and a(unit, "letterSpacing") == "0.04",
          "One UI: l'unité doit utiliser un espacement de label")
    stop = next((n for n in cover.iter() if a(n, "id") == "@+id/widget_stop_name"), None)
    check(stop is not None and a(stop, "letterSpacing") == "0.07",
          "One UI: le surtitre doit utiliser un espacement de surtitre")

    provider = kt()
    for expected in ("ic_oneui_swap", "ic_oneui_close", "ic_oneui_refresh",
                     "ic_oneui_direction", "setImageViewResource", "oneuiCover"):
        check(expected in provider, "One UI: liaison provider absente (%s)" % expected)
    for shared in ("widget_bus_transparent.xml", "widget_bus.xml", "widget_bus_cover.xml"):
        check("⇄" in (RES / "layout" / shared).read_text(encoding="utf-8"),
              "One UI: les autres formats conservent leurs actions texte (%s)" % shared)


def test_cover_new_departure_layout():
    """Départ étalé horizontalement, menu compact en bas à gauche, seuil à 31 min."""
    root = parse(RES / "layout/widget_bus_cover_transparent.xml")
    check(root.tag == "RelativeLayout",
          "interface cover: la racine doit permettre le menu superposé en bas")
    header = next((n for n in root.iter() if a(n, "id") == "@+id/widget_header"), None)
    check(header is not None and a(header, "layout_width") == "match_parent"
          and a(header, "layout_alignParentTop") == "true"
          and a(header, "orientation") == "vertical",
          "interface cover: l'en-tête doit occuper toute la largeur en haut")
    topbar = next((n for n in root.iter() if a(n, "id") == "@+id/widget_topbar"), None)
    check(topbar is not None and topbar in list(header)
          and a(topbar, "orientation") == "horizontal"
          and a(topbar, "gravity") == "center_vertical"
          and a(topbar, "layout_height") == "56dp",
          "interface cover: la ligne du haut doit aligner compteur et actions")
    topbar_ids = [a(n, "id") for n in list(topbar)]
    for btn_id in ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh"):
        check(btn_id in topbar_ids,
              "interface cover: %s doit être en haut à droite" % btn_id)
    order = [topbar_ids.index(i) for i in ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh") if i in topbar_ids]
    check(order == sorted(order) and len(order) == 3
          and order[0] > topbar_ids.index("@+id/widget_glance_value"),
          "interface cover: les actions doivent être regroupées à droite du compteur")
    title_box = next((n for n in root.iter() if a(n, "id") == "@+id/widget_title_box"), None)
    check(title_box is not None and title_box in list(header)
          and list(header).index(title_box) > list(header).index(topbar)
          and a(title_box, "layout_width") == "match_parent",
          "interface cover: l'arrêt et la destination doivent être étalés sous le compteur")
    check(not any(a(n, "id") == "@+id/widget_action_menu" for n in root.iter()),
          "interface cover: l'ancien menu latéral ne doit plus exister")
    quay = next((n for n in root.iter() if a(n, "id") == "@+id/widget_btn_quay"), None)
    check(quay is not None and quay.tag == "ImageView"
          and a(quay, "src") == "@drawable/ic_oneui_direction"
          and a(quay, "layout_width") == "48dp" and a(quay, "layout_height") == "48dp",
          "interface cover: le bouton de sens/quai doit rester une cible de 48 dp")
    unit = next((n for n in root.iter() if a(n, "id") == "@+id/widget_glance_unit"), None)
    check(unit is not None and a(unit, "text") == "'" and a(unit, "textColor") == "#FFFFFF",
          "interface cover: l'unité doit être une apostrophe blanche")

    for filename, hour_id, cd_id in (
        ("widget_hero_transparent_cover.xml", "hero_hm", "hero_cd"),
        ("widget_secondary_transparent_cover.xml", "sec_hm", "sec_cd"),
        ("widget_passage_row_transparent_cover.xml", "row_hm", "row_cd"),
    ):
        layout = parse(RES / "layout" / filename)
        hour = next((n for n in layout.iter() if a(n, "id") == "@+id/" + hour_id), None)
        check(hour is not None and a(hour, "visibility") == "gone",
              "interface cover: %s ne doit plus afficher l'heure à gauche" % hour_id)
        if cd_id != "hero_cd":
            cd = next((n for n in layout.iter() if a(n, "id") == "@+id/" + cd_id), None)
            check(cd is not None and a(cd, "layout_width") == "58dp"
                  and a(cd, "gravity") == "end",
                  "interface cover: %s doit afficher HH:MM aligné à droite" % cd_id)

    # Régression 2e arrivée : les minutes doivent être à droite, après la destination.
    secondary = parse(RES / "layout/widget_secondary_transparent_cover.xml")
    secondary_ids = [a(n, "id") for n in secondary.iter() if a(n, "id")]
    check("@+id/sec_cd" in secondary_ids and "@+id/sec_dest" in secondary_ids
          and secondary_ids.index("@+id/sec_cd") > secondary_ids.index("@+id/sec_dest"),
          "interface cover: la 2e arrivée doit afficher ses minutes à droite")
    # Toutes les lignes partagent le même retrait de départ : plus de marge
    # héritée de l'ancienne heure à gauche devant le badge.
    row_cover = parse(RES / "layout/widget_passage_row_transparent_cover.xml")
    row_badge = next((n for n in row_cover.iter() if a(n, "id") == "@+id/row_badge"), None)
    check(row_badge is not None and a(row_badge, "layout_marginStart") is None
          and a(row_cover, "paddingStart") == a(secondary, "paddingStart") == "12dp",
          "interface cover: toutes les lignes doivent être alignées au même retrait")

    # Plus de barre de scroll visible : la liste garde le défilement tactile
    # mais rend toute la largeur horizontale disponible.
    passage_list = next((n for n in root.iter()
                         if a(n, "id") == "@+id/widget_passages_list"), None)
    check(passage_list is not None and a(passage_list, "scrollbars") == "none"
          and a(passage_list, "paddingEnd") is None,
          "interface cover: la barre de scroll latérale ne doit plus être affichée")

    fmt = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetFormat.kt").read_text(encoding="utf-8")
    for expected in ("fun coverCountdown", 'value >= 31 -> hm(isoTime)',
                     '-> "$value\'"', 'value >= 60 ->'):
        check(expected in fmt, "interface cover: règle de seuil absente (%s)" % expected)
    provider = kt()
    for expected in ("ACTION_CYCLE_QUAY", "cycleNextQuayForWidget", "48f", "36f"):
        check(expected in provider, "interface cover: liaison provider absente (%s)" % expected)
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("displayCountdown(a.t)" in service and "WidgetFormat.coverCountdown" in service,
          "interface cover: les lignes doivent utiliser le format apostrophe/HH:MM")
    config = (BASE / "app/src/main/java/fr/mesarrets/app/ConfigStore.kt").read_text(encoding="utf-8")
    for expected in ("fun cycleNextQuayForWidget", "discoverQuayChoices",
                     "getWidgetOverrideStop", "setWidgetOverrideStop",
                     "OpenDataClient.search(base)", "StopsService.refDirections",
                     "KEY_WIDGET_OVERRIDE_PREFIX"):
        check(expected in config,
              "interface cover: le cycle de quai autonome doit être implémenté (%s)" % expected)
    check('widget_cycle_quay' in (RES / "values/strings.xml").read_text(encoding="utf-8"),
          "interface cover: le libellé du bouton de sens doit exister")


def test_widget_layouts_only_use_remoteviews_safe_views():
    """Régression v1.7.10 : un <View> espaceur a fait planter l'inflation
    RemoteViews sur le Cover Screen (« Class not allowed to be inflated »)."""
    allowed = {
        "LinearLayout", "RelativeLayout", "FrameLayout", "GridLayout",
        "TextView", "ImageView", "Button", "ImageButton", "ListView",
        "GridView", "ProgressBar", "Chronometer", "TextClock",
    }
    for layout_path in sorted((RES / "layout").glob("widget_*.xml")):
        root = parse(layout_path)
        for node in root.iter():
            if not isinstance(node.tag, str):
                continue
            check(node.tag in allowed,
                  "RemoteViews: %s utilise une vue interdite (%s)" % (layout_path.name, node.tag))


def _luminance(hex_color):
    channels = [int(hex_color[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    linear = [
        channel / 12.92 if channel <= 0.04045 else ((channel + 0.055) / 1.055) ** 2.4
        for channel in channels
    ]
    return sum(channel * weight for channel, weight in zip(linear, (0.2126, 0.7152, 0.0722)))


def _composite(foreground, background, alpha):
    fg = [int(foreground[i:i + 2], 16) for i in (1, 3, 5)]
    bg = [int(background[i:i + 2], 16) for i in (1, 3, 5)]
    mixed = [round(f * alpha + b * (1 - alpha)) for f, b in zip(fg, bg)]
    return "#" + "".join("%02x" % channel for channel in mixed)


def _contrast_ratio(first, second):
    lighter, darker = sorted((_luminance(first), _luminance(second)), reverse=True)
    return (lighter + 0.05) / (darker + 0.05)


def test_glass_text_contrast_on_bright_wallpaper():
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
    check("#" not in src or "backdrop-filter" not in src,
          "RemoteViews: ne pas prétendre appliquer un flou de fond")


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


def test_glass_preview_covers_modes_wallpapers_and_limitation():
    # Le Dockerfile prend android/ comme contexte et ne copie pas le dépôt racine.
    if not (BASE.parent / "README.md").exists():
        return
    preview = BASE.parent / "preview-liquid-glass-widget.html"
    check(preview.exists(), "preview: preview-liquid-glass-widget.html doit être versionné")
    if not preview.exists():
        return
    text = preview.read_text(encoding="utf-8")
    for expected in ("opaque", "glass", "light-glass", "wall-aurora", "wall-light",
                     "wall-photo", "Flou CSS démo", "RemoteViews ne sait pas flouter",
                     "contrast('#ffffff'"):
        check(expected in text, "preview verre: élément interactif manquant (%s)" % expected)


def test_seamless_preview_is_standalone_interactive_and_honest():
    # Comme la preview verre, ce fichier racine n'existe pas dans le contexte Docker.
    if not (BASE.parent / "README.md").exists():
        return
    preview = BASE.parent / "preview-widget-seamless.html"
    check(preview.exists(), "preview seamless: preview-widget-seamless.html doit être versionné")
    if not preview.exists():
        return
    text = preview.read_text(encoding="utf-8")
    for expected in (
        'data-mode="transparent"', 'data-mode="blur"', 'data-mode="halo"',
        'data-wall="night"', 'data-wall="light"', 'data-wall="photo"', 'data-wall="vivid"',
        'type="file"', 'accept="image/*"', 'URL.createObjectURL',
        'type="range" min="0" max="16" step="1" value="8"',
        'backdrop-filter: blur(22px)', 'Simulation CSS',
        'flou indisponible dans un widget Android RemoteViews',
        "value=\"both\">Accueil + cover", '352 × 339 dp', 'updateContrast()',
    ):
        check(expected in text, "preview seamless: élément interactif manquant (%s)" % expected)
    check("<script src=" not in text and 'rel="stylesheet"' not in text,
          "preview seamless: la maquette doit rester autonome, sans dépendance externe")
    check("sampleImage(image)" in text and "getImageData" in text,
          "preview seamless: le contraste d'un wallpaper importé doit être échantillonné localement")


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


# --------------------------------------------------------------------------
# Signature stable entre les builds
# --------------------------------------------------------------------------

def test_stable_debug_keystore():
    # Dans le build Docker, le keystore effectif est celui copié dans
    # /root/.android (le fichier du dépôt n'est pas copié dans /build) :
    # c'est bien la clé avec laquelle Gradle va signer.
    if not KEYSTORE.exists():
        in_builder = Path("/root/.android/debug.keystore")
        path = in_builder if in_builder.exists() else None
    else:
        path = KEYSTORE
    check(path is not None,
          "signature: android/debug.keystore doit être versionné (sans lui chaque "
          "build change de signature et l'APK ne s'installe plus par-dessus le "
          "précédent)")
    if path is None:
        return
    check(path.stat().st_size >= 2000,
          "signature: debug.keystore paraît vide ou invalide (%d octets)"
          % path.stat().st_size)
    keytool = shutil.which("keytool")
    if keytool:
        proc = subprocess.run(
            [keytool, "-list", "-keystore", str(path), "-storepass", "android"],
            capture_output=True, text=True)
        check(proc.returncode == 0 and "androiddebugkey" in proc.stdout,
              "signature: debug.keystore doit être un keystore debug valide "
              "(mot de passe android, alias androiddebugkey)")
    git = shutil.which("git")
    if git and KEYSTORE.exists():
        proc = subprocess.run([git, "check-ignore", "-q", str(KEYSTORE)],
                              cwd=str(BASE))
        check(proc.returncode != 0,
              "signature: debug.keystore ne doit pas être ignoré par .gitignore")


def test_dockerfile_pins_keystore_and_runs_tests():
    if not DOCKERFILE.exists():
        # Le Dockerfile n'est pas copié dans l'image : il est vérifié sur
        # l'hôte et par la CI. Le build applique de toute façon sa propre
        # recette — le contrôle de signature en fin de build échoue si la
        # clé n'y est pas copiée.
        return
    dockerfile = DOCKERFILE.read_text(encoding="utf-8")
    check("COPY debug.keystore /root/.android/debug.keystore" in dockerfile,
          "Dockerfile: doit copier debug.keystore dans /root/.android avant le "
          "build Gradle (sinon la signature change à chaque build)")
    check("python3" in dockerfile,
          "Dockerfile: doit installer python3 pour exécuter les tests de "
          "régression pendant le build")
    check("tests/test_widget_metadata.py" in dockerfile,
          "Dockerfile: doit exécuter tests/test_widget_metadata.py avant "
          "d'assembler l'APK")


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
    for path in ("/api/update/status", "/api/update/check", "/api/update/cancel",
                 "/api/update/install", "/api/cache"):
        check(path in provider, "AndroidBridge: route de mise à jour absente (%s)" % path)
    manager = (BASE / "app/src/main/java/fr/mesarrets/app/AppUpdateManager.kt").read_text(
        encoding="utf-8")
    for expected in ("COLUMN_BYTES_DOWNLOADED_SO_FAR", "COLUMN_TOTAL_SIZE_BYTES",
                     "STATE_READY", "installDownloadedUpdate", "isUpdateWifiOnly",
                     "DOWNLOAD_QUERY_RETRIES", "attempts < DOWNLOAD_QUERY_RETRIES"):
        check(expected in manager, "AppUpdateManager: progression/reprise absente (%s)" % expected)

    root = ET.parse(RES / "values/colors.xml").getroot()
    colors = {node.get("name"): node.text for node in root.findall("color")}
    check(colors.get("mute") == "#536674" and colors.get("accent") == "#007565",
          "thème Android: texte secondaire et accent doivent atteindre le contraste AA en clair")


def test_version_fields():
    gradle = BUILD_GRADLE.read_text(encoding="utf-8")
    version_code = re.search(r"versionCode\s+(\d+)", gradle)
    version_name = re.search(r'versionName\s+"([^"]+)"', gradle)
    check(version_code is not None and int(version_code.group(1)) >= 1,
          "build.gradle: versionCode doit être un entier positif")
    check(version_name is not None
          and re.fullmatch(r"\d+\.\d+\.\d+", version_name.group(1)) is not None,
          "build.gradle: versionName doit être au format X.Y.Z")


# --------------------------------------------------------------------------
# Validité XML des ressources (les commentaires contenant « -- » cassent aapt)
# --------------------------------------------------------------------------

def test_xml_files_are_well_formed_and_comments_valid():
    files = [MANIFEST, COVER_INFO, HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT]
    files += sorted(RES.glob("layout/widget_*.xml"))
    files += sorted(RES.glob("drawable/widget_*.xml"))
    for path in files:
        try:
            ET.parse(path)
        except ET.ParseError as exc:
            check(False, "XML invalide : %s (%s)" % (path, exc))
            continue
        for comment in re.findall(r"<!--(.*?)-->", path.read_text(encoding="utf-8"),
                                  flags=re.S):
            check("--" not in comment,
                  "commentaire XML invalide (contient « -- ») : %s" % path)


# --------------------------------------------------------------------------
# Documentation (uniquement si présente dans le contexte d'exécution)
# --------------------------------------------------------------------------

def test_readme_documents_the_real_size():
    readme = BASE / "README.md"
    if not readme.exists():
        return
    text = readme.read_text(encoding="utf-8")
    check("352" in text and "339" in text,
          "android/README.md: doit documenter la taille déclarée 352 × 339 dp")
    check("targetCell" in text,
          "android/README.md: doit expliquer que le plein écran est demandé via "
          "targetCell 4 × 4")


# --------------------------------------------------------------------------
# APK standard uniquement : le widget cover reste disponible dans cette APK
# --------------------------------------------------------------------------

def test_build_keeps_only_the_classic_apk():
    gradle = BUILD_GRADLE.read_text(encoding="utf-8")
    check('applicationId "fr.mesarrets.app"' in gradle,
          "build.gradle: conserver l'identifiant classique")
    check("productFlavors" not in gradle and "applicationIdSuffix" not in gradle,
          "build.gradle: ne plus générer de variante Flip7")
    cover_source_set = BASE / "app/src/flip7Cover"
    check(not cover_source_set.exists() or not any(p.is_file() for p in cover_source_set.rglob("*")),
          "sourceSet flip7Cover doit être supprimé")
    main_activity = BASE / "app/src/main/java/fr/mesarrets/app/MainActivity.kt"
    check("COVER_FULLSCREEN" not in main_activity.read_text(encoding="utf-8"),
          "MainActivity: supprimer le mode application plein écran")
    check((BASE / "app/src/main/java/fr/mesarrets/app/CoverBusWidgetProvider.kt").exists(),
          "le provider de widget cover doit rester dans l'APK classique")


def test_release_workflow_publishes_only_classic_apk():
    repo = BASE.parent
    release = repo / ".github/workflows/android-release.yml"
    # Le contexte Docker ne contient que android/ : la release est vérifiée
    # sur l'hôte et dans la CI, pas à l'intérieur de l'image de compilation.
    if not release.exists():
        return
    text = release.read_text(encoding="utf-8")
    for expected in ("assembleRelease", "mes-arrets-standard-",
                     "ANDROID_KEYSTORE_BASE64", "gh release upload", "--clobber",
                     "Aucun secret de signature", "Configuration de signature incomplète"):
        check(expected in text, "release: élément absent du workflow : %s" % expected)
    check("flip7" not in text.lower(),
          "release: ne plus publier ni construire un APK Flip7 distinct")
    check("softprops/action-gh-release" not in text,
          "release: gh release upload évite la réécriture interdite de target_commitish")
    check("android-actions/setup-android" not in text,
          "release: setup-android@v3 installe des outils incompatibles avec sdkmanager tools")
    check("cmdline-tools/latest/bin/sdkmanager" in text,
          "release: le SDK préinstallé du runner doit être utilisé")
    check('cp android/debug.keystore "$RUNNER_TEMP/android-release.keystore"' in text
          and 'ANDROID_RELEASE_KEYSTORE_PATH=$RUNNER_TEMP/android-release.keystore' in text
          and '>> "$GITHUB_ENV"' in text,
          "release: la clé stable versionnée doit être utilisée quand aucun secret n’est configuré")
    check("ANDROID_RELEASE_KEYSTORE_PATH: ${{ runner.temp }}" not in text,
          "release: ne pas écraser la configuration de signature exportée par GITHUB_ENV")

    tests_ci = repo / ".github/workflows/android-tests.yml"
    if tests_ci.exists():
        tests_text = tests_ci.read_text(encoding="utf-8")
        check("android-actions/setup-android" not in tests_text,
              "CI: ne pas réintroduire setup-android@v3 et son appel sdkmanager tools")
        check("cmdline-tools/latest/bin/sdkmanager" in tests_text,
              "CI: le SDK préinstallé du runner doit être utilisé")


def main():
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    for test in tests:
        try:
            test()
        except Exception as exc:  # un test qui plante reste un échec lisible
            FAILURES.append("%s: exception inattendue — %s" % (test.__name__, exc))
    print("Tests de régression du widget : %d vérifications" % CHECKS)
    if FAILURES:
        print("\nÉCHECS (%d) :" % len(FAILURES))
        for failure in FAILURES:
            print("  ✗ %s" % failure)
        return 1
    print("OK — aucune régression détectée")
    return 0


if __name__ == "__main__":
    sys.exit(main())
