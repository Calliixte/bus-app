"""Validité XML des ressources et documentation Android."""

import re
import xml.etree.ElementTree as ET

from .common import check, RES, MANIFEST, BASE


def test_xml_files_are_well_formed_and_comments_valid():
    files = [MANIFEST] + sorted(RES.rglob("*.xml"))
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


TESTS = [
    test_xml_files_are_well_formed_and_comments_valid,
    test_readme_documents_the_real_size,
]
