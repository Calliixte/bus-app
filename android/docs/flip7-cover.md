# Application plein écran sur le FlexWindow du Galaxy Z Flip 7

Cette note décrit la variante **`flip7Cover`** de l’application Android. Elle
affiche le tableau de bord « Mes arrêts » en plein écran dans la zone en L du
FlexWindow, autour de la caméra système, lorsque l’application est lancée sur
l’écran externe via **MultiStar**.

La variante standard reste inchangée et continue de cibler l’écran interne, le
Mode Flex et les widgets d’écran d’accueil.

---

## 1. Cible et mesures de référence

| Élément | Valeur |
|---|---|
| Appareil | Galaxy Z Flip 7 **standard** (pas le Flip 7 FE) |
| Écran externe | 948 × 1048 px |
| Densité | 420 dpi, soit ×2,625 |
| Fenêtre logique | 361,14 × 399,24 dp |
| Caméra système | 520 × 220 px, soit 198,10 × 83,81 dp |
| Origine caméra | (428, 828) px, soit (163,05, 315,43) dp |
| Zone basse gauche | 163,05 × 83,81 dp |
| Rectangle conservateur hors caméra | 948 × 828 px, soit 361,14 × 315,43 dp |
| Coins arrondis | 16 px en haut, 108 px (41,14 dp) en bas |

Ces valeurs servent de **référence de conception** et de tests. L’application ne
les code jamais en dur : elle lit la fenêtre réelle et le `DisplayCutout` à
l’exécution, puis convertit les pixels physiques en dp (pixels CSS de la
WebView) avec la densité de l’écran.

---

## 2. Agencement retenu (proposition A)

Timeline plein cadre, avec un dock d’action dans la seule zone basse gauche
exploitable :

```
┌──────────────────────────────────────────────┐
│  Nom de l’arrêt                  [⇄]  [⊞]  │  en-tête 48 dp
│  ● Temps réel · 2 prochaines heures          │
├──────────────────────────────────────────────┤
│  ┌────────────────────────────────────────┐  │
│  │ 08:12  [42]  Destination          3 min│  │  héros 80 dp
│  └────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────┐  │
│  │ 08:18  [42]  Destination         9 min │  │  ligne 48 dp
│  └────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────┐  │
│  │ 08:24  [42]  Destination        15 min │  │  ligne 48 dp
│  └────────────────────────────────────────┘  │
│  ┌────────────────────────────────────────┐  │
│  │ 08:31  [42]  Destination        22 min │  │  ligne 48 dp
│  └────────────────────────────────────────┘  │
│  ┌───────────────┐                           │
│  │ ↻ Actualiser  │      caméra système       │  dock 48 dp
│  └───────────────┘      (zone réservée)      │
└──────────────────────────────────────────────┘
```

- **En-tête 48 dp** : nom de l’arrêt actif en 16–18 sp, sous-titre 11–12 sp,
  sélecteur d’arrêts `⇄` et réglages `⊞`, tous deux en cibles 48 × 48 dp.
- **Contenu principal** : héros de 80 dp, puis lignes de 48 dp, gouttières de
  4 dp. La timeline défile verticalement ; les quatre prochains passages sont
  rendus, le reste de la journée reste accessible par le rafraîchissement.
- **Dock bas gauche** : bouton `↻ Actualiser` de 48 dp de haut, limité à
  135 dp de large pour rester dans les 163 dp disponibles.
- **Zone caméra** : aucun contenu interactif. Une cellule de grille vide y est
  réservée, et le dock ne déborde jamais dessus.
- Le sélecteur d’arrêts remplace la timeline dans la même zone scrollable ; il
  ne passe jamais sous la caméra.

Le bouton « arrêt suivant » et le refresh de l’en-tête ne sont pas affichés dans
cette variante : le refresh est dans le dock, la sélection se fait par le
sélecteur.

### Clavier et feuilles de saisie

`MainActivity` lit la hauteur du clavier avec `WindowInsets.Type.ime()` et la
transmet à `cover.js`. Une feuille est positionnée au-dessus de **la plus grande**
des deux valeurs suivantes : hauteur de la caméra et hauteur du clavier. Sa
hauteur restante est défilable, et le champ actif est automatiquement révélé
lorsque le clavier s’ouvre. L’inset clavier est neutralisé pour la WebView après
sa lecture afin d’éviter un double déplacement. `WidgetConfigActivity` applique
le même inset dans sa zone de contenu scrollable.

---

## 3. Détection native et repli

`CoverWindowGeometry.compute()` active le mode cover uniquement si **toutes**
les conditions suivantes sont réunies :

1. l’activité est sur un **display secondaire** (écran externe) ;
2. la fenêtre occupe la **totalité** des `maximumWindowMetrics` (plein écran,
   sans barre de navigation résiduelle) ;
3. un `DisplayCutout` existe et touche les bords **bas et droit** de la fenêtre
   (tolérance de 1 px pour les arrondis firmware) ;
4. la densité est valide et les dimensions calculées sont strictement
   positives.

Sinon, la géométrie est désactivée : le layout standard de l’application est
conservé, sans injection CSS/JS. La géométrie est recalculée à chaque
`onApplyWindowInsets`, `onConfigurationChanged` et `onResume`, ce qui couvre le
dépliage, la rotation et le changement de densité.

La zone caméra est lue depuis `WindowInsets.displayCutout.boundingRects` ; le
rectangle le plus grand est utilisé. Aucune coordonnée de la caméra n’est
codée en dur dans l’application.

---

## 4. Variantes et fichiers

| Variante | applicationId | Nom | `COVER_FULLSCREEN` |
|---|---|---|---|
| `standard` | `fr.mesarrets.app` | Mes arrêts | `false` |
| `flip7Cover` | `fr.mesarrets.app.flip7` | Mes arrêts — Flip7 | `true` |

Les deux applications ont des préférences séparées : la clé PRIM et les arrêts
doivent être configurés dans chaque variante. Elles peuvent être installées
côte à côte.

Fichiers principaux :

| Fichier | Rôle |
|---|---|
| `app/src/main/java/fr/mesarrets/app/CoverWindowGeometry.kt` | Calcul pur de la géométrie en L, testable sur JVM |
| `app/src/test/java/fr/mesarrets/app/CoverWindowGeometryTest.kt` | Tests des mesures Flip 7 et des cas de rejet |
| `app/src/main/java/fr/mesarrets/app/MainActivity.kt` | Détection du display/cutout, injection des assets, pont `coverGeometry()` |
| `app/src/flip7Cover/assets/cover.css` | Grille plein écran, en-tête, timeline, dock, zone caméra |
| `app/src/flip7Cover/assets/cover.js` | Dock, en-tête, sélecteur, restauration du chrome standard |
| `app/src/flip7Cover/res/values/themes.xml` | `windowLayoutInDisplayCutoutMode=always` (jour/nuit) |

Le layout standard n’est pas modifié : `cover.css` et `cover.js` ne sont
chargés que si la géométrie native est active.

---

## 5. Compiler et installer

### Docker

```bash
cd android
DOCKER_BUILDKIT=1 docker build --output type=local,dest=./dist .
```

Produit :

- `android/dist/mes-arrets-standard.apk` (`fr.mesarrets.app`) ;
- `android/dist/mes-arrets-flip7.apk` (`fr.mesarrets.app.flip7`).

### Gradle

```bash
cd android
./gradlew assembleStandardDebug assembleFlip7CoverDebug
```

Sorties :

- `app/build/outputs/apk/standard/debug/app-standard-debug.apk` ;
- `app/build/outputs/apk/flip7Cover/debug/app-flip7Cover-debug.apk`.

### Installation côte à côte

```bash
adb install -r android/dist/mes-arrets-standard.apk
adb install -r android/dist/mes-arrets-flip7.apk
```

Comme les `applicationId` diffèrent, Android considère les deux paquets comme
deux applications distinctes.

---

## 6. Lancer l’application sur le FlexWindow

1. Installe **MultiStar** depuis le Galaxy Store.
2. Ouvre **Paramètres → Fonctions avancées → Labs → Applications autorisées sur
   l’écran externe** (ou l’entrée MultiStar équivalente).
3. Active **Launcher Widget**, puis coche **Mes arrêts — Flip7**.
4. Ajoute le widget lanceur **MultiStar** au FlexWindow. Depuis son panneau,
   lance **Mes arrêts — Flip7** comme application.

L’application détecte alors le display secondaire et le cutout, charge le
layout en L, masque les barres système sur l’écran externe et place le dock
dans la zone basse gauche. Ce parcours ouvre une activité plein écran ; ajouter
le widget Android depuis **Paramètres → Écran externe → Widgets** affiche une
carte dans la page Samsung et ne peut pas masquer son horloge ou ses indicateurs.
Si MultiStar ne fournit pas une fenêtre plein écran ou si le cutout ne touche
pas les bords attendus, l’application retombe automatiquement sur le layout
standard : elle reste utilisable, mais sans optimisation FlexWindow.

> Le widget d’écran externe (`Mes arrêts (Écran externe Z Flip)`) reste
> indépendant de cette variante. Il conserve ses invariants `352 × 339 dp` et
> `targetCell 4 × 4`.

---

## 7. Signature et publication

Les releases GitHub publient les deux APK :

- `mes-arrets-standard-vX.Y.Z.apk` ;
- `mes-arrets-flip7-vX.Y.Z.apk`.

La signature release utilise les secrets suivants :

| Secret | Contenu |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Keystore release encodé en base64 |
| `ANDROID_RELEASE_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `ANDROID_RELEASE_KEY_ALIAS` | Alias de la clé |
| `ANDROID_RELEASE_KEY_PASSWORD` | Mot de passe de la clé |

En l’absence de ces quatre secrets, un build local `assemble*Release` est signé
avec la clé debug versionnée, comme avant. Le workflow de release applique le
même repli lorsque les quatre secrets sont **tous absents**, avec un
avertissement explicite dans ses logs. Une configuration partielle des secrets
fait échouer la publication pour éviter une signature involontaire.

### Migration de signature

Un APK signé avec une nouvelle clé ne peut pas être installé par-dessus une
version signée avec l’ancienne : Android refuse la mise à jour. Pour passer à
la clé release :

1. sauvegarder la configuration (clé PRIM et arrêts) ;
2. désinstaller l’ancienne application ;
3. installer l’APK release ;
4. restaurer la configuration.

Cette opération est à faire une seule fois par variante. Les mises à jour
suivantes, signées avec la même clé release, s’installent normalement.

---

## 8. Checklist de validation sur appareil

- [ ] Lancer la variante Flip7 via MultiStar sur le FlexWindow fermé.
- [ ] Vérifier qu’aucun texte, bouton ou zone tactile ne se trouve dans le
      rectangle caméra `(428, 828) → (948, 1048) px`.
- [ ] Vérifier que le dock `↻ Actualiser` est entièrement dans la zone basse
      gauche et mesure au moins 48 dp de haut.
- [ ] Faire défiler la timeline jusqu’au dernier passage : le scroll est
      complet et ne passe pas sous la caméra.
- [ ] Ouvrir le sélecteur `⇄`, choisir un autre arrêt, vérifier le retour
      aux passages.
- [ ] Ouvrir `⊞`, vérifier que la feuille de réglages reste au-dessus de la
      caméra et du clavier.
- [ ] Tester en thème clair et sombre.
- [ ] Tester avec la police à 1,0× puis 1,3× : aucun chevauchement, textes
      lisibles, cibles toujours ≥ 48 dp.
- [ ] Replier/déplier le téléphone et vérifier le retour au layout standard
      sur l’écran interne.
- [ ] Vérifier que la variante standard et le widget 4 × 4 ne sont pas
      impactés.

---

## 9. Limites connues

- Les mesures correspondent au **Flip 7 standard**. Le Flip 7 FE, les autres
  générations et les firmwares qui déplacent la caméra utilisent la géométrie
  réellement rapportée par `WindowInsets` ; le layout s’adapte, mais n’a pas été
  validé visuellement sur ces appareils.
- MultiStar doit fournir une fenêtre plein écran sur le display secondaire.
  Une fenêtre avec barres système résiduelles désactive l’optimisation.
- La variante Flip7 ne partage pas ses préférences avec la variante standard.
