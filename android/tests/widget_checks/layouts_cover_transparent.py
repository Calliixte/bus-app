"""Layouts du cover transparent : thème, polices, icônes, actions et vues RemoteViews."""

from .common import (
    check, a, parse, kt, find_by_id, assert_action_button, res_text, RES, ANDROID_NS,
    PASSAGES_SERVICE_KT, APPEARANCE_KT, BASE
)


def test_transparent_appearance_is_white_shadowed_and_home_frosted():
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for expected in (
        "GLASS, GLASS_LIGHT, TRANSPARENT -> mode",
        "R.layout.widget_bus_cover_transparent", "R.layout.widget_bus_transparent",
        "R.layout.widget_hero_transparent", "R.layout.widget_secondary_transparent",
        "R.layout.widget_passage_row_transparent",
        "R.drawable.widget_screen_bg_transparent",
        "R.drawable.widget_row_bg_transparent",
        "R.drawable.widget_icon_btn_transparent", "fun usesWhiteText",
        "const val TRANSPARENT_HOME_TINT = 0x4D101820",
        "fun transparentHomeTint(): Int = TRANSPARENT_HOME_TINT",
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
            list_view = find_by_id(root, "@+id/widget_passages_list")
            check(list_view is not None and a(list_view, "clipToPadding") == "true"
                  and a(list_view, "paddingBottom") == "18dp",
                  "lisibilité renforcée: la liste doit réserver 18 dp pour l'horloge sans dessiner dedans")
            # Les actions du cover sont vérifiées par test_cover_uses_oneui_radius_and_icons.
            if filename == "widget_bus_transparent.xml":
                for btn_id in ("widget_btn_switch", "widget_btn_refresh"):
                    btn = find_by_id(root, "@+id/" + btn_id)
                    check(btn is not None and a(btn, "layout_width") == "48dp"
                          and a(btn, "layout_height") == "48dp"
                          and a(btn, "background") == "@drawable/widget_icon_btn_transparent",
                          "lisibilité renforcée: %s doit rester une cible de 48 dp sans contour" % btn_id)

    icon_bg = (RES / "drawable/widget_icon_btn_transparent.xml").read_text(encoding="utf-8")
    check("<stroke" not in icon_bg and "#00000000" in icon_bg,
          "lisibilité renforcée: les boutons doivent être transparents sans liseré")

    home_root = parse(RES / "layout/widget_bus_transparent.xml")
    cover_root = parse(RES / "layout/widget_bus_cover_transparent.xml")
    check(home_root.tag == "FrameLayout" and a(home_root, "background") == "#4D101820",
          "apparence transparente: l'accueil doit porter une couleur semi-transparente "
          "(alpha 77) lisible par One UI pour le flou natif")
    overlay = find_by_id(home_root, "@+id/widget_frost_overlay")
    check(overlay is not None and overlay.tag == "FrameLayout"
          and a(overlay, "background") == "@drawable/widget_screen_bg_transparent_frost",
          "apparence transparente: l'accueil doit superposer l'overlay dépoli (FrameLayout RemoteViews)")
    content = find_by_id(home_root, "@+id/widget_content")
    check(content is not None and content.tag == "LinearLayout",
          "apparence transparente: le contenu de l'accueil doit être dans widget_content "
          "(padding déporté pour que le voile couvre toute la surface)")
    check(a(cover_root, "background") == "@drawable/widget_screen_bg_transparent",
          "apparence transparente: le cover doit rester réellement transparent")

    root_bg = (RES / "drawable/widget_screen_bg_transparent.xml").read_text(encoding="utf-8")
    check("#00000000" in root_bg and "gradient" not in root_bg and "stroke" not in root_bg,
          "apparence transparente: le fond du cover ne doit ni voile, ni dégradé, ni liseré")

    frost_bg = (RES / "drawable/widget_screen_bg_transparent_frost.xml").read_text(
        encoding="utf-8")
    for expected in ("gradient", "stroke", "#2EFFFFFF", "#38FFFFFF",
                     "@drawable/widget_frost_grain", "tileMode=\"repeat\"",
                     "android:radius=\"24dp\""):
        check(expected in frost_bg,
              "apparence transparente: voile dépoli incomplet (%s)" % expected)
    for forbidden in ("#57162028", "#4D10181F", "#470A1015"):
        check(forbidden not in frost_bg,
              "apparence transparente: l'overlay ne doit pas porter le voile sombre "
              "(la teinte de la racine active le flou One UI) : %s" % forbidden)
    check((RES / "drawable-nodpi/widget_frost_grain.png").is_file(),
          "apparence transparente: la texture de grain doit être fournie")
    check("TRANSPARENT -> R.drawable.widget_screen_bg_transparent" in appearance,
          "apparence transparente: rootBackground reste transparent (teinte posée par le provider)")

    provider_xml = (RES / "xml/bus_widget_info.xml").read_text(encoding="utf-8")
    for expected in ('xmlns:app="http://schemas.android.com/apk/res-auto"',
                     'app:widgetStyle="colorful"',
                     'app:widgetSize="small|wideSmall|medium|large|extraLarge|extraLargeLong"'):
        check(expected in provider_xml,
              "flou One UI: déclaration provider absente (%s)" % expected)
    attrs = (RES / "values/attrs.xml").read_text(encoding="utf-8")
    for expected in ('<attr name="widgetStyle" format="integer">',
                     '<flag name="colorful" value="0x1" />',
                     '<attr name="widgetSize" format="integer">',
                     '<flag name="small" value="0x2" />',
                     '<flag name="extraLargeLong" value="0x40" />'):
        check(expected in attrs,
              "flou One UI: attribut Samsung absent (%s)" % expected)
    provider = kt()
    for expected in ("WidgetAppearance.isTransparent(appearance)", "transparentHome =",
                     'setBackgroundColor', "WidgetAppearance.transparentHomeTint()",
                     "R.id.widget_content", "setViewOutlinePreferredRadius",
                     "WidgetAppearance.TRANSPARENT_HOME_RADIUS_DP",
                     "Build.VERSION_CODES.S"):
        check(expected in provider,
              "flou One UI: le provider doit poser la teinte, l'arrondi et le padding (%s)"
              % expected)
    check("const val TRANSPARENT_HOME_RADIUS_DP = 24f" in appearance,
          "flou One UI: le rayon du voile dépoli doit être de 24 dp")

    row_bg_path = RES / "drawable/widget_row_bg_transparent.xml"
    row_bg = parse(row_bg_path)
    row_items = list(row_bg)
    row_item = row_items[0] if len(row_items) == 1 else None
    grad = next((node for node in (row_item.iter() if row_item is not None else ())
                 if node.tag == "gradient"), None)
    check(row_bg.tag == "layer-list" and row_item is not None
          and a(row_item, "gravity") == "bottom" and a(row_item, "height") == "1dp"
          and a(row_item, "left") == "12dp" and a(row_item, "right") == "12dp"
          and grad is not None
          and a(grad, "angle") == "0"
          and a(grad, "startColor") == "#00FFFFFF"
          and a(grad, "centerColor") == "#6BFFFFFF"
          and a(grad, "endColor") == "#00FFFFFF"
          and "<solid" not in row_bg_path.read_text(encoding="utf-8"),
          "apparence transparente: les lignes ne doivent garder qu'un séparateur blanc en fondu latéral (1 dp, marges 12 dp)")


def test_cover_transparent_uses_system_sans_family():
    """Régression v1.7.6 : une police embarquée @font/ est ignorée par le host
    du Cover Screen. Seule la famille système « sans-serif » est fiable dans
    les RemoteViews ; sur One UI 6+ elle suit la police par défaut du cover."""
    font_dir = RES / "font"
    check(not font_dir.exists() or not any(font_dir.glob("*.ttf")),
          "police cover: aucune police propriétaire ne doit être embarquée")

    expected_ids = {
        "widget_bus_cover_transparent.xml": (
            "widget_glance_value",
            "widget_stop_name", "widget_subtitle", "widget_empty",
        ),
        "widget_hero_transparent_cover.xml": (
            "hero_meta", "hero_hm", "hero_cd", "hero_dest",
        ),
        "widget_secondary_transparent_cover.xml": (
            "sec_cd", "sec_dest", "sec_hm",
        ),
        "widget_passage_row_transparent_cover.xml": (
            "row_hm", "row_dest", "row_cd",
        ),
        "widget_stop_pair_cover.xml": (
            "stop_left_name", "stop_left_meta", "stop_left_direction",
            "stop_right_name", "stop_right_meta", "stop_right_direction",
        ),
    }
    for filename, ids in expected_ids.items():
        layout = parse(RES / "layout" / filename)
        for view_id in ids:
            node = find_by_id(layout, "@+id/" + view_id)
            check(node is not None and a(node, "fontFamily") == "sans-serif",
                  "police cover: %s.%s doit utiliser la famille système" % (filename, view_id))
        check("@font/" not in (RES / "layout" / filename).read_text(encoding="utf-8"),
              "police cover: %s ne doit plus référencer de police embarquée" % filename)

    # Les passages partagés avec l'accueil gardent leurs polices d'origine ; le
    # sélecteur d'arrêts a lui aussi adopté la nouvelle hiérarchie (nom + lignes).
    for shared in ("widget_passage_row_transparent.xml", "widget_hero_transparent.xml",
                   "widget_secondary_transparent.xml", "widget_bus_transparent.xml"):
        text = (RES / "layout" / shared).read_text(encoding="utf-8")
        check("android:fontFamily=\"sans-serif-condensed\"" in text,
              "police cover: %s doit garder ses polices d'origine (périmètre cover)" % shared)
    picker = parse(RES / "layout/widget_stop_pair_cover.xml")
    check(a(picker, "theme") == "@style/WidgetTransparentTheme",
          "sélecteur transparent: le layout doit appliquer le thème de texte à ombre")
    for side, view_id in (("left", "stop_left_name"), ("right", "stop_right_name")):
        name = find_by_id(picker, "@+id/" + view_id)
        check(name is not None and a(name, "textSize") == "16sp"
              and a(name, "maxLines") == "2",
              "sélecteur transparent: le nom %s doit être le titre en 16sp" % side)
    for drawable in ("widget_stop_tile_transparent_bg.xml",
                     "widget_stop_tile_transparent_active_bg.xml"):
        text = (RES / "drawable" / drawable).read_text(encoding="utf-8")
        check("#38" in text or "#5C" in text,
              "sélecteur transparent: %s doit poser un voile local translucide" % drawable)
        check("solid android:color=\"#19262E\"" not in text,
              "sélecteur transparent: %s ne doit pas réutiliser le fond opaque classique" % drawable)
    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    check("fun stopPairLayout(mode: Int, cover: Boolean = false): Int =\n"
          "        R.layout.widget_stop_pair_cover" in appearance,
          "sélecteur C: tous les thèmes partagent le layout couvert sur cover et accueil")

    appearance = APPEARANCE_KT.read_text(encoding="utf-8")
    for expected in ("widget_hero_transparent_cover", "widget_secondary_transparent_cover",
                     "widget_passage_row_transparent_cover", "widget_stop_pair_cover",
                     "fun rowLayout(mode: Int, cover: Boolean"):
        check(expected in appearance, "police cover: sélection cover absente (%s)" % expected)
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    check("Constants.EXTRA_COVER" in kt() and "Constants.EXTRA_COVER" in service,
          "police cover: le drapeau cover doit transiter vers la collection")


def test_cover_uses_oneui_radius_and_icons():
    """Identité visuelle One UI : rayon officiel des boutons et icônes vectorielles."""
    dimens = res_text("values/dimens_oneui.xml")
    check("oneui_button_radius" in dimens and "18dp" in dimens,
          "One UI: le rayon des boutons 18 dp doit être défini")
    button_bg = res_text("drawable/widget_icon_btn_transparent.xml")
    check("@dimen/oneui_button_radius" in button_bg,
          "One UI: le bouton doit utiliser le rayon 18 dp")

    for name in ("ic_oneui_swap.xml", "ic_oneui_refresh.xml", "ic_oneui_close.xml",
                 "ic_oneui_direction.xml"):
        root = parse(RES / "drawable" / name)
        check(root.tag == "vector" and a(root, "width") == "24dp" and a(root, "height") == "24dp"
              and a(root, "viewportWidth") == "24" and a(root, "viewportHeight") == "24",
              "One UI: %s doit être une icône vectorielle 24 dp" % name)
        check(any(c.get("{%s}fillColor" % ANDROID_NS) == "#FFFFFFFF" for c in root),
              "One UI: %s doit être blanche pour le cover transparent" % name)

    cover = parse(RES / "layout/widget_bus_cover_transparent.xml")
    assert_action_button(cover, "widget_btn_switch", "ic_oneui_swap")
    assert_action_button(cover, "widget_btn_quay", "ic_oneui_direction")
    assert_action_button(cover, "widget_btn_refresh", "ic_oneui_refresh")
    stop = find_by_id(cover, "@+id/widget_stop_name")
    check(stop is not None and a(stop, "letterSpacing") == "0.07",
          "One UI: le surtitre doit utiliser un espacement de surtitre")

    provider = kt()
    for expected in ("ic_oneui_swap", "ic_oneui_close", "ic_oneui_refresh",
                     "ic_oneui_direction", "setImageViewResource", "oneuiCover",
                     "val oneuiCover = cover"):
        check(expected in provider, "One UI: liaison provider absente (%s)" % expected)
    check("= cover && WidgetAppearance.isTransparent" not in provider,
          "One UI: le cover doit utiliser les actions vectorielles pour tous les thèmes")
    home = (RES / "layout/widget_bus_transparent.xml").read_text(encoding="utf-8")
    check("⇄" in home and "↻" in home,
          "One UI: l'accueil conserve ses actions texte ⇄ / ↻ pour tous les thèmes")


def test_cover_transparent_layout_and_actions():
    """Départ étalé horizontalement, actions en haut à droite, seuil à 31 min."""
    root = parse(RES / "layout/widget_bus_cover_transparent.xml")
    check(root.tag == "RelativeLayout",
          "interface cover: la racine doit porter le fond et la liste")
    header = find_by_id(root, "@+id/widget_header")
    check(header is not None and a(header, "layout_width") == "match_parent"
          and a(header, "layout_alignParentTop") == "true"
          and a(header, "orientation") == "vertical",
          "interface cover: l'en-tête doit occuper toute la largeur en haut")
    topbar = find_by_id(root, "@+id/widget_topbar")
    check(topbar is not None and header is not None and topbar in list(header)
          and a(topbar, "orientation") == "horizontal"
          and a(topbar, "gravity") == "center_vertical"
          and a(topbar, "layout_height") == "56dp",
          "interface cover: la ligne du haut doit aligner compteur et actions")
    topbar_ids = [a(n, "id") for n in list(topbar)] if topbar is not None else []
    for btn_id in ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh"):
        check(btn_id in topbar_ids,
              "interface cover: %s doit être en haut à droite" % btn_id)
    if "@+id/widget_glance_value" in topbar_ids:
        order = [topbar_ids.index(i) for i in
                 ("@+id/widget_btn_switch", "@+id/widget_btn_quay", "@+id/widget_btn_refresh")
                 if i in topbar_ids]
        check(order == sorted(order) and len(order) == 3
              and order[0] > topbar_ids.index("@+id/widget_glance_value"),
              "interface cover: les actions doivent être regroupées à droite du compteur")
    title_box = find_by_id(root, "@+id/widget_title_box")
    check(title_box is not None and header is not None and title_box in list(header)
          and list(header).index(title_box) > list(header).index(topbar)
          and a(title_box, "layout_width") == "match_parent",
          "interface cover: l'arrêt et la destination doivent être étalés sous le compteur")
    badge = find_by_id(root, "@+id/widget_glance_badge")
    check(badge is not None and a(badge, "layout_width") == "40dp"
          and a(badge, "layout_height") == "40dp",
          "F1: le panneau de ligne doit rester 40 × 40 dp")
    unit = find_by_id(root, "@+id/widget_glance_unit")
    check(unit is not None and unit.tag == "ProgressBar"
          and a(unit, "layout_width") == "20dp" and a(unit, "layout_height") == "20dp"
          and a(unit, "indeterminate") == "true"
          and a(unit, "indeterminateDrawable") == "@drawable/widget_countdown_motif_anim"
          and a(unit, "layout_gravity") == "top"
          and a(unit, "layout_marginTop") == "1dp",
          "interface cover: l'unité doit porter la Virgule tracée écho animée "
          "via un ProgressBar (taille 20 dp, hauteur validée)")

    for filename, hour_id, cd_id in (
        ("widget_hero_transparent_cover.xml", "hero_hm", "hero_cd"),
        ("widget_secondary_transparent_cover.xml", "sec_hm", "sec_cd"),
        ("widget_passage_row_transparent_cover.xml", "row_hm", "row_cd"),
    ):
        layout = parse(RES / "layout" / filename)
        hour = find_by_id(layout, "@+id/" + hour_id)
        check(hour is not None and a(hour, "visibility") == "gone",
              "interface cover: %s ne doit plus afficher l'heure à gauche" % hour_id)
        if cd_id != "hero_cd":
            side = "sec" if cd_id == "sec_cd" else "row"
            box = find_by_id(layout, "@+id/%s_cd_box" % side)
            check(box is not None and a(box, "layout_width") == "58dp"
                  and a(box, "gravity") == "end|top",
                  "interface cover: %s doit aligner nombre + motif à droite" % cd_id)
            cd = find_by_id(layout, "@+id/" + cd_id)
            check(cd is not None and cd.tag == "TextView"
                  and a(cd, "textSize") in ("14sp", "16sp"),
                  "interface cover: %s doit rester le nombre du décompte" % cd_id)
            motif = find_by_id(layout, "@+id/%s_cd_motif" % side)
            check(motif is not None and motif.tag == "ProgressBar"
                  and a(motif, "layout_width") == "11dp"
                  and a(motif, "layout_height") == "11dp"
                  and a(motif, "indeterminate") == "true"
                  and a(motif, "indeterminateDrawable") == "@drawable/widget_countdown_motif_anim",
                  "interface cover: %s_motif doit afficher la Virgule tracée écho "
                  "en 11 dp via un ProgressBar à la place de l'apostrophe" % side)
            check(a(motif, "layout_marginTop") == "2.5dp",
                  "interface cover: hauteur validée du motif de ligne (décalage 4,5 dp)")

    # Régression 2e arrivée : les minutes doivent être à droite, après la destination.
    secondary = parse(RES / "layout/widget_secondary_transparent_cover.xml")
    secondary_ids = [a(n, "id") for n in secondary.iter() if a(n, "id")]
    check("@+id/sec_cd_box" in secondary_ids and "@+id/sec_dest" in secondary_ids
          and secondary_ids.index("@+id/sec_cd") > secondary_ids.index("@+id/sec_dest"),
          "interface cover: la 2e arrivée doit afficher ses minutes à droite")
    # Toutes les lignes partagent le même retrait de départ : plus de marge
    # héritée de l'ancienne heure à gauche devant le badge.
    row_cover = parse(RES / "layout/widget_passage_row_transparent_cover.xml")
    row_badge = find_by_id(row_cover, "@+id/row_badge")
    check(row_badge is not None and a(row_badge, "layout_marginStart") is None
          and a(row_cover, "paddingStart") == a(secondary, "paddingStart") == "12dp",
          "interface cover: toutes les lignes doivent être alignées au même retrait")

    # Plus de barre de scroll visible : la liste garde le défilement tactile
    # mais rend toute la largeur horizontale disponible.
    passage_list = find_by_id(root, "@+id/widget_passages_list")
    check(passage_list is not None and a(passage_list, "scrollbars") == "none"
          and a(passage_list, "paddingEnd") is None,
          "interface cover: la barre de scroll latérale ne doit plus être affichée")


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


def test_cover_virgule_tracee_echo_replaces_all_apostrophes():
    """Le motif validé (taille en-tête 20 dp / lignes 11 dp, hauteurs réglées)
    remplace toutes les apostrophes du cover : en-tête + lignes + secondaire."""
    anim_path = RES / "drawable/widget_countdown_motif_anim.xml"
    anim = parse(anim_path)
    anim_text = anim_path.read_text(encoding="utf-8")
    targets = [a(n, "name") for n in anim if n.tag == "target"]
    animators = [n for n in anim.iter() if n.tag == "objectAnimator"]
    holders = [n for n in anim.iter() if n.tag == "propertyValuesHolder"]
    keyframes = [n for n in anim.iter() if n.tag == "keyframe"]
    check(anim.tag == "animated-vector"
          and set(targets) == {"main", "echo", "wave"},
          "motif: la Virgule tracée écho doit animer les cibles main, echo et wave")
    check(len(animators) == 3
          and all(a(n, "repeatCount") == "infinite"
                  and a(n, "repeatMode") == "restart"
                  and a(n, "duration") == "2400" for n in animators),
          "motif: la boucle doit durer 2,4 s et repartir de zéro (restart, pas reverse)")
    check(len(holders) == 5 and len(keyframes) >= 14,
          "motif: les keyframes doivent gérer tracé, maintien, fondu et redémarrage")
    for expected in ("trimPathEnd", "strokeAlpha",
                     'android:name="main"', 'android:name="echo"',
                     'android:name="wave"', 'android:value="0"'):
        check(expected in anim_text,
              "motif: animation vectorielle incomplète (%s)" % expected)
    check("scaleX" not in anim_text and "scaleY" not in anim_text
          and 'android:name="motif">\n        <aapt:attr' not in anim_text,
          "motif: ne plus rétracter le motif par scale (fidélité maquette)")

    provider = kt()
    for expected in ("unit == \"'\"", "R.id.widget_glance_unit",
                     "setViewVisibility"):
        check(expected in provider,
              "motif: le provider doit remplacer l'apostrophe de l'en-tête (%s)" % expected)
    f1_block = provider.split("// Cover F1 (tous thèmes)", 1)[1].split(
        "private fun bindCollection", 1)[0]
    check("setImageViewResource" not in f1_block,
          "motif: ne pas remettre l'animation dans un ImageView (elle ne démarre pas)")

    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    for expected in ("WidgetFormat.coverCountdownParts",
                     "R.id.sec_cd_motif", "R.id.row_cd_motif"):
        check(expected in service,
              "motif: les lignes du cover doivent remplacer l'apostrophe (%s)" % expected)
    check("R.drawable.widget_countdown_motif_anim" not in service,
          "motif: les lignes pilotent le ProgressBar par visibilité, pas par setImageViewResource")
    fmt = (BASE / "app/src/main/java/fr/mesarrets/app/WidgetFormat.kt").read_text(encoding="utf-8")
    check("fun coverCountdownParts" in fmt and "\"À quai\" to false" in fmt
          and "value >= 31 -> hm(isoTime) to false" in fmt,
          "motif: le format cover doit exposer nombre + drapeau du motif")


def test_line_badges_b_rounded_for_next_and_f_capsule_for_next_departures():
    """Choix validé : B arrondi pour le prochain départ, F capsule pour les
    départs suivants et le sélecteur d'arrêts."""
    renderer = (BASE / "app/src/main/java/fr/mesarrets/app/BadgeRenderer.kt").read_text(
        encoding="utf-8")
    for expected in ("radiusDp = 12f", "radiusDp = 6f", "heightDp = 20",
                     "borderAlpha = 0.32f", "highlight = true",
                     "BadgeRenderer", "setImageViewBitmap"):
        if expected == "setImageViewBitmap":
            continue
        check(expected in renderer,
              "badges: rendu Bitmap B/F incomplet (%s)" % expected)

    header = parse(RES / "layout/widget_bus_cover_transparent.xml")
    head_badge = find_by_id(header, "@+id/widget_glance_badge")
    check(head_badge is not None and head_badge.tag == "ImageView"
          and a(head_badge, "layout_width") == "40dp"
          and a(head_badge, "layout_height") == "40dp",
          "badges: le prochain départ doit être un ImageView 40 dp (B arrondi)")

    for filename, view_id, expected_height in (
        ("widget_secondary_transparent_cover.xml", "sec_badge", "20dp"),
        ("widget_passage_row_transparent_cover.xml", "row_badge", "20dp"),
        ("widget_hero_transparent_cover.xml", "hero_badge", "18dp"),
    ):
        layout = parse(RES / "layout" / filename)
        node = find_by_id(layout, "@+id/" + view_id)
        check(node is not None and node.tag == "ImageView"
              and a(node, "layout_height") == expected_height,
              "badges: %s doit être un ImageView %s (%s)" % (view_id, expected_height, filename))

    for filename in ("widget_stop_pair_cover.xml",):
        layout = parse(RES / "layout" / filename)
        for side in ("left", "right"):
            for i in range(1, 9):
                node = find_by_id(layout, "@+id/stop_%s_badge_%d" % (side, i))
                check(node is not None and node.tag == "ImageView"
                      and a(node, "layout_height") == "20dp",
                      "badges: %s badge %s_%d doit être une capsule ImageView 20 dp"
                      % (filename, side, i))
    provider = kt()
    check("BadgeRenderer.headerBitmap" in provider
          and "setImageViewBitmap" in provider,
          "badges: l'en-tête doit utiliser BadgeRenderer.headerBitmap")
    service = PASSAGES_SERVICE_KT.read_text(encoding="utf-8")
    for expected in ("BadgeRenderer.pillBitmap", "BadgeRenderer.heroBitmap",
                     "BadgeRenderer.selectorPillBitmap", "setImageViewBitmap"):
        check(expected in service,
              "badges: la factory doit utiliser les Bitmaps B/F (%s)" % expected)


TESTS = [
    test_transparent_appearance_is_white_shadowed_and_home_frosted,
    test_cover_transparent_uses_system_sans_family,
    test_cover_uses_oneui_radius_and_icons,
    test_cover_transparent_layout_and_actions,
    test_cover_virgule_tracee_echo_replaces_all_apostrophes,
    test_line_badges_b_rounded_for_next_and_f_capsule_for_next_departures,
    test_widget_layouts_only_use_remoteviews_safe_views,
]
