"""Providers de widgets, manifest, métadonnées Samsung et libellés."""

import re
from pathlib import Path
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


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


def test_cover_provider_metadata():
    info = parse(COVER_INFO)
    categories = (a(info, "widgetCategory") or "").split("|")
    # Régression v1.2.2 : keyguard seul → invisible selon le filtre du sélecteur.
    check("home_screen" in categories,
          "cover: widgetCategory doit inclure home_screen (le sélecteur One UI "
          "peut filtrer sur cette catégorie), trouvé %r" % a(info, "widgetCategory"))
    check("keyguard" in categories,
          "cover: widgetCategory doit inclure keyguard (host FlexWindow), "
          "trouvé %r" % a(info, "widgetCategory"))
    for field in ("initialLayout", "initialKeyguardLayout", "previewLayout"):
        check(a(info, field) == "@layout/widget_bus_transparent",
              "cover: %s doit pointer vers le layout unique widget_bus_transparent "
              "(trouvé %r)" % (field, a(info, field)))
        check(a(info, field) is not None and resource_file(a(info, field)) is not None,
              "cover: %s pointe sur une ressource inexistante : %r"
              % (field, a(info, field)))
    preview_image = a(info, "previewImage")
    check(preview_image is not None and resource_file(preview_image) is not None,
          "cover: previewImage pointe sur une ressource inexistante : %r" % preview_image)
    desc = a(info, "description")
    check(desc is not None and desc.startswith("@string/")
          and string_value(desc.split("/", 1)[1]) is not None,
          "cover: description doit référencer une chaîne existante : %r" % desc)
    check(info.get("updatePeriodMillis") is None
          or int(info.get("updatePeriodMillis")) > 0,
          "cover: updatePeriodMillis doit être > 0")
    if COVER_PREVIEW.exists():
        preview = parse(COVER_PREVIEW)
        check(preview.get("{%s}width" % ANDROID_NS) == a(info, "minWidth")
              and preview.get("{%s}height" % ANDROID_NS) == a(info, "minHeight"),
              "aperçu cover: dimensions alignées sur minWidth/minHeight du provider")


def test_home_provider_stays_4x2():
    info = parse(HOME_INFO)
    check(a(info, "targetCellWidth") == "4",
          "home: targetCellWidth doit rester 4 (format 4 × 2), trouvé %r"
          % a(info, "targetCellWidth"))
    check(a(info, "targetCellHeight") == "2",
          "home: targetCellHeight doit rester 2 (format 4 × 2), trouvé %r"
          % a(info, "targetCellHeight"))
    check(a(info, "minResizeHeight") == "204dp",
          "home: minResizeHeight doit rester 204dp (en-tête F1 + secondaire + ligne "
          "visibles), trouvé %r" % a(info, "minResizeHeight"))
    categories = (a(info, "widgetCategory") or "").split("|")
    check("home_screen" in categories and "keyguard" in categories,
          "home: widgetCategory doit inclure home_screen et keyguard, trouvé %r"
          % a(info, "widgetCategory"))
    check(a(info, "resizeMode") == "horizontal|vertical",
          "home: resizeMode doit rester horizontal|vertical, trouvé %r"
          % a(info, "resizeMode"))
    for field in ("initialLayout", "previewLayout"):
        check(a(info, field) == "@layout/widget_bus_transparent",
              "home: %s doit pointer vers widget_bus_transparent (trouvé %r)"
              % (field, a(info, field)))
        check(a(info, field) is not None and resource_file(a(info, field)) is not None,
              "home: %s pointe sur une ressource inexistante : %r"
              % (field, a(info, field)))
    cover = parse(COVER_INFO)
    check(a(info, "initialLayout") == a(cover, "initialLayout")
          and a(info, "previewLayout") == a(cover, "previewLayout"),
          "home et cover doivent déclarer exactement le même layout initial et le "
          "même aperçu (structure unique)")


def test_samsung_subscreen_metadata():
    root = parse(SAMSUNG_INFO)
    check(root.tag == "samsung-appwidget-provider",
          "samsung: la balise racine doit être samsung-appwidget-provider, "
          "trouvée %r" % root.tag)
    check(root.get("display") == "sub_screen",
          "samsung: display doit valoir sub_screen, trouvé %r" % root.get("display"))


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
    check(home is not None and cover is not None and home != cover,
          "strings: les deux widgets doivent avoir des libellés présents et distincts pour "
          "pouvoir choisir la bonne entrée dans le sélecteur cover")


TESTS = [
    test_cover_provider_size_stays_grid_compatible,
    test_cover_provider_metadata,
    test_home_provider_stays_4x2,
    test_samsung_subscreen_metadata,
    test_both_receivers_are_offered_on_the_cover,
    test_widget_labels_are_distinct,
]
