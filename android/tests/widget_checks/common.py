#!/usr/bin/env python3
"""Constantes, helpers et état partagés des tests de régression du widget."""

import xml.etree.ElementTree as ET
from pathlib import Path

BASE = Path(__file__).resolve().parents[2]          # …/android (ou /build dans Docker)
ANDROID_NS = "http://schemas.android.com/apk/res/android"

MANIFEST = BASE / "app/src/main/AndroidManifest.xml"
RES = BASE / "app/src/main/res"
COVER_INFO = RES / "xml/cover_bus_widget_info.xml"
HOME_INFO = RES / "xml/bus_widget_info.xml"
SAMSUNG_INFO = RES / "xml/samsung_widget_cover_info.xml"
WIDGET_LAYOUT = RES / "layout/widget_bus_transparent.xml"
# Layout racine unique : le cover utilise exactement le même fichier que l'accueil.
COVER_WIDGET_LAYOUT = WIDGET_LAYOUT
STOP_PAIR_LAYOUT = RES / "layout/widget_stop_pair_cover.xml"
COVER_PREVIEW = RES / "drawable/widget_preview_cover.xml"
PROVIDER_KT = BASE / "app/src/main/java/fr/mesarrets/app/BusWidgetProvider.kt"
COVER_PROVIDER_KT = BASE / "app/src/main/java/fr/mesarrets/app/CoverBusWidgetProvider.kt"
CONFIG_STORE_KT = BASE / "app/src/main/java/fr/mesarrets/app/ConfigStore.kt"
PASSAGES_SERVICE_KT = BASE / "app/src/main/java/fr/mesarrets/app/PassagesRemoteViewsService.kt"
APPEARANCE_KT = BASE / "app/src/main/java/fr/mesarrets/app/WidgetAppearance.kt"
BUILD_GRADLE = BASE / "app/build.gradle"
DOCKERFILE = BASE / "Dockerfile"
KEYSTORE = BASE / "debug.keystore"

CHECKS = 0
FAILURES = []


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


def kt():
    return PROVIDER_KT.read_text(encoding="utf-8")


def manifest_receivers():
    root = parse(MANIFEST)
    app = root.find("application")
    return {r.get("{%s}name" % ANDROID_NS): r for r in app.findall("receiver")}


def receiver_meta(receiver, name):
    for meta in receiver.findall("meta-data"):
        if meta.get("{%s}name" % ANDROID_NS) == name:
            return meta
    return None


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


def find_by_id(root, view_id):
    """Premier nœud portant l'identifiant donné, ou None."""
    return next((n for n in root.iter()
                 if isinstance(n.tag, str) and a(n, "id") == view_id), None)


def assert_action_button(layout, view_id, icon_name, target="48dp"):
    """Vérifie une action du cover : ImageView 48 dp, fond transparent, icône One UI."""
    node = find_by_id(layout, "@+id/" + view_id)
    check(node is not None and node.tag == "ImageView"
          and a(node, "src") == "@drawable/" + icon_name
          and a(node, "layout_width") == target and a(node, "layout_height") == target
          and a(node, "background") == "@drawable/widget_icon_btn_transparent",
          "interface cover: %s doit rester une cible %s avec l'icône %s"
          % (view_id, target, icon_name))
    return node


def res_text(relative_path):
    return (RES / relative_path).read_text(encoding="utf-8")
