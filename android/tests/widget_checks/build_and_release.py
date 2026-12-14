"""Signature stable, Dockerfile, APK classique et workflow de release."""

import re
import shutil
import subprocess
from pathlib import Path
from .common import (
    check, a, parse, kt, manifest_receivers, receiver_meta, string_value, resource_file,
    find_by_id, assert_action_button, res_text, BASE, RES, ANDROID_NS, MANIFEST, COVER_INFO,
    HOME_INFO, SAMSUNG_INFO, WIDGET_LAYOUT, COVER_WIDGET_LAYOUT, STOP_PAIR_LAYOUT,
    COVER_PREVIEW, PROVIDER_KT, COVER_PROVIDER_KT, CONFIG_STORE_KT, PASSAGES_SERVICE_KT,
    APPEARANCE_KT, BUILD_GRADLE, DOCKERFILE, KEYSTORE, _luminance, _composite, _contrast_ratio
)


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


TESTS = [
    test_stable_debug_keystore,
    test_dockerfile_pins_keystore_and_runs_tests,
    test_build_keeps_only_the_classic_apk,
    test_release_workflow_publishes_only_classic_apk,
]
