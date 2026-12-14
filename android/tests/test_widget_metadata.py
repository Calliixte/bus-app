#!/usr/bin/env python3
"""Tests de régression du widget « Mes arrêts » (écran d'accueil + FlexWindow).

Exécutable sans SDK Android, avec Python 3 seul :

    python3 android/tests/test_widget_metadata.py     # depuis la racine du dépôt
    python3 tests/test_widget_metadata.py             # depuis android/ (build Docker)

Le même script est exécuté dans le build Docker avant l'assemblage de l'APK :
une violation fait échouer le build. Les contrôles sont répartis dans le paquet
`widget_checks/` par thème (providers, layouts, apparence, comportements...).
"""

import sys

from widget_checks import (
    behaviour_contracts,
    build_and_release,
    common,
    layouts_cover_transparent,
    layouts_home_and_picker,
    provider_metadata,
    rendering_and_appearance,
    resources_and_previews,
    update_app_and_ux,
)

MODULES = [
    provider_metadata,
    layouts_home_and_picker,
    layouts_cover_transparent,
    rendering_and_appearance,
    behaviour_contracts,
    update_app_and_ux,
    build_and_release,
    resources_and_previews,
]


def main():
    for module in MODULES:
        for test in module.TESTS:
            try:
                test()
            except Exception as exc:  # un test qui plante reste un échec lisible
                common.FAILURES.append(
                    "%s: exception inattendue — %s" % (test.__name__, exc)
                )
    print("Tests de régression du widget : %d vérifications" % common.CHECKS)
    if common.FAILURES:
        print("\nÉCHECS (%d) :" % len(common.FAILURES))
        for failure in common.FAILURES:
            print("  ✗ %s" % failure)
        return 1
    print("OK — aucune régression détectée")
    return 0


if __name__ == "__main__":
    sys.exit(main())
