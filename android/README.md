# Mes arrêts — Application Android & Widget (Galaxy Z Flip 7)

Version Android autonome de **Mes arrêts** (Île-de-France Mobilités), conçue pour le **Samsung Galaxy Z Flip 7** (Android 15/16, One UI 7/8/9) et tout smartphone Android 8.0+ (`minSdk 26`, `targetSdk 35`).

Contrairement à la version web qui nécessite un serveur Node.js, l'application Android fonctionne **100 % en autonome sur le téléphone** (4G/5G/Wi-Fi) : la clé API PRIM et les arrêts sont enregistrés localement sur l'appareil, et l'application ainsi que le **widget d'écran d'accueil** interrogent directement l'API temps réel PRIM et l'Open Data IDFM.

---

## 1. Fonctionnalités

- **Tableau de bord Bento identique à la version web** : prochains passages en temps réel (`À quai`, `X min` + heure exacte `Europe/Paris`), badge et couleurs officielles de la ligne, animation de véhicule (`🚌`, `🚇`, `🚋`, `🚂🚃🚃`), thème clair/sombre automatique.
- **Interface « One UI » (itération 2)** : écran interne en **focus blocks** (bloc héros pour le prochain passage, blocs secondaires compacts), **Now Bar** en bas, barre de navigation 4 entrées et feuilles de détail / réglages ancrées en bas (cibles 48 dp, rayon 26 dp).
- **Widget Android v3 « Mes arrêts — Prochains passages »** :
  - **Même lecture que l’écran interne** : en-tête 48 dp (arrêt + **⇄** / **↻**), héros 80 dp pour le prochain passage, secondaire 48 dp, lignes 48 dp. Plus d’onglets, de dock ni de boutons de 22 dp : la liste occupe toute la hauteur sous l’en-tête.
  - **Timeline scrollable sur les 2 prochaines heures** : une `ListView` (collection Android `RemoteViewsService`) alimentée par tous les passages à venir dans les 120 min. Le héros est la première ligne de la liste : il disparaît au scroll. Le geste vertical natif est la seule navigation, et le rafraîchissement ne remet pas la liste en tête.
  - **FlexWindow plein écran** sur l’écran externe : le widget cover garde la déclaration `352 × 339 dp` attendue par le sélecteur Samsung et demande l’emplacement **4 × 4** via `targetCellWidth/Height` ; le layout (`match_parent` + liste en `weight 1`) remplit ensuite toute la carte que le host alloue, jusqu’en bas (padding bas de 4 dp : le host Samsung place déjà la carte au-dessus de l’horloge et des caméras). Le widget d’écran d’accueil garde le format **4 × 2** (`minResizeHeight` 204 dp, 134 dp de liste) : en-tête, héros et secondaire restent visibles, la suite défile.
  - **Mode « Toutes les lignes d'un arrêt » sur un même widget** : possibilité de regrouper toutes les lignes desservant un arrêt (ou un quai) sur un seul widget. Chaque passage affiche alors le **badge coloré officiel de sa ligne** (`[4202]`, `[402]`, `[D]`, etc.), le temps d'attente, l'heure et la destination, en garantissant que chaque ligne desservant l'arrêt est représentée.
  - **Mode « Ligne unique »** : affiche les prochains passages d'une ligne précise à l'arrêt choisi.
  - Bandeau et badges dessinés aux couleurs officielles IDFM de la ligne (rond pour Métro, pilule pour Tram, carré arrondi pour Bus/RER).
  - Bouton **↻** sur le widget pour rafraîchir instantanément les horaires en temps réel sans ouvrir l'application.
  - Bouton **⇄** sur le widget pour ouvrir le **sélecteur confort intégré** : les arrêts disponibles remplacent temporairement les passages sous forme de **deux grands carrés par ligne** (158 dp), avec nom, quai/direction, badges et arrêt actif. La liste défile verticalement ; ⇄ devient **×**, et toucher un carré sélectionne l’arrêt puis ferme le sélecteur sans ouvrir d’activité.
  - Boutons **🚏** (widget toutes lignes de l'arrêt) et **📌** (widget de la carte) dans les feuilles de détail / widgets de l'application pour épingler directement un widget sur l'écran d'accueil.
- **Optimisé pour le Samsung Galaxy Z Flip 7** :
  - **Écran interne pliable (22:9) & Mode Flex (plié à 90°)** : option **Mode Flex** dans la feuille « Réglages » pour basculer l'interface en mode horloge de bureau lorsque le Z Flip 7 est posé à demi-plié sur une table.
  - **Écran externe (Flex Window)** : le widget cover dédié (« Mes arrêts (Écran externe Z Flip) ») demande l’emplacement 4 × 4 avec la zone caméras préservée. Le widget d’écran d’accueil porte lui aussi la métadonnée Samsung `sub_screen` : selon le filtre du sélecteur One UI, les deux entrées peuvent apparaître sur le cover — choisir **« Mes arrêts (Écran externe Z Flip) »**, l’autre restant le format 4×2 de l’écran interne. Le widget cover porte aussi la catégorie `home_screen` (compatibilité avec le filtre du sélecteur), il peut donc apparaître dans la liste des widgets de l’écran interne : sur celui-ci, choisir « Mes arrêts — Prochains passages ».

---

## 2. Comment obtenir le fichier APK (`mes-arrets.apk`)

Trois méthodes sont proposées selon les outils installés sur ton ordinateur.

### Méthode A — Avec Docker (recommandé, rien à installer)

Si **Docker** est installé sur ta machine, tu n'as besoin ni d'Android Studio, ni de Java, ni du SDK Android. Le `Dockerfile` fourni télécharge automatiquement le SDK Android 35 et compile l'APK :

```bash
cd android

# Compile l'APK et l'extrait directement dans ./dist/mes-arrets.apk
DOCKER_BUILDKIT=1 docker build --output type=local,dest=./dist .
```

*(Le Dockerfile utilise les cache mounts BuildKit pour conserver les dépendances Gradle entre deux builds : Docker 23+ avec BuildKit, activé par défaut.)*

Le `debug.keystore` versionné dans `android/` est copié dans le conteneur : tous les builds partagent la **même signature**, ce qui permet d'installer une nouvelle version par-dessus l'ancienne (`adb install -r`) sans désinstaller — et donc sans perdre la clé API ni les arrêts enregistrés.

Le fichier installable se trouve alors dans **`android/dist/mes-arrets.apk`**.

#### Tests de régression du widget

```bash
python3 android/tests/test_widget_metadata.py
```

Aucun SDK Android requis : les tests (stdlib Python) vérifient les invariants
qui ont déjà cassé en production — la déclaration du provider cover (**352 × 339 dp**
+ `targetCell 4 × 4`, sans `maxResize` ni `resizeMode="none"` : déclarer le canvas
physique 361 × 399 dp faisait disparaître le widget du sélecteur One UI 8), la
présence des métadonnées Samsung `sub_screen` sur **les deux** receivers, la
catégorie `home_screen|keyguard`, un layout **sans hauteur fixe** (la liste prend
toute la surface allouée) et la **signature debug stable** (`debug.keystore`
versionné et bien copié par le `Dockerfile`).

Le même script est exécuté **pendant le build Docker**, avant l'assemblage de
l'APK, puis l'APK compilé est re-vérifié avec `aapt2`/`apksigner` (métadonnées
réellement sérialisées + empreinte de signature identique au keystore versionné).
Une GitHub Action (`.github/workflows/android-tests.yml`) les relance sur **chaque
commit poussé**, quels que soient les fichiers modifiés, sur les pull requests,
les tags et les releases publiées. Elle peut aussi être lancée manuellement via
`workflow_dispatch`.

---

### Méthode B — Avec Android Studio (interface graphique)

1. Installe et ouvre **[Android Studio](https://developer.android.com/studio)**.
2. Clique sur **Open** et sélectionne le dossier **`android/`** de ce dépôt.
3. Laisse Android Studio synchroniser le projet Gradle (*Gradle Sync*).
4. Dans le menu supérieur, clique sur **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Une notification apparaît en bas à droite : clique sur **Locate** pour récupérer le fichier :
   `android/app/build/outputs/apk/debug/app-debug.apk`.

---

### Méthode C — En ligne de commande avec Gradle (JDK 17 + Android SDK)

Si tu disposes d'un **JDK 17** et du **SDK Android** (`ANDROID_HOME` défini) :

```bash
cd android
./gradlew assembleDebug
```

> Le script `./gradlew` est auto-amorçable : il télécharge automatiquement `gradle-wrapper.jar` et Gradle 8.9 au premier lancement.

L'APK généré se trouve dans :
`android/app/build/outputs/apk/debug/app-debug.apk`.

---

## 3. Installer l'APK sur le Samsung Galaxy Z Flip 7

### Important sur Samsung One UI 7 / 8 (Galaxy Z Flip 7) : le « Bloqueur automatique »

Par défaut sur les Galaxy récents, Samsung active le **Bloqueur automatique** (*Auto Blocker*) qui empêche l'installation d'applications hors Play Store :

1. Sur ton Galaxy Z Flip 7, ouvre **Paramètres → Sécurité et confidentialité → Bloqueur automatique**.
2. Désactive temporairement le **Bloqueur automatique** le temps d'installer l'APK (tu pourras le réactiver juste après).

### Option 1 — Installation par transfert de fichier (sans ADB)

1. Transfère `mes-arrets.apk` (ou `app-debug.apk`) sur ton Galaxy Z Flip 7 (par câble USB, Google Drive, Quick Share, e-mail, etc.).
2. Ouvre l'application **Mes fichiers** sur le téléphone et appuie sur le fichier `.apk`.
3. Autorise l'installation depuis cette source si Android le demande, puis appuie sur **Installer**.

### Option 2 — Installation directe par câble USB via `adb`

1. Sur le Galaxy Z Flip 7, active les **Options de développement** (*Paramètres → À propos du téléphone → Informations sur le logiciel → appuie 7 fois sur « Numéro de version »*).
2. Dans **Paramètres → Options de développement**, active le **Débogage USB**.
3. Branche le téléphone en USB à l'ordinateur et lance :

```bash
adb install -r android/dist/mes-arrets.apk
```

---

## 4. Configurer l'application et ajouter le Widget

### Étape 1 : Renseigner la clé API PRIM

1. Ouvre l'application **Mes arrêts** sur ton téléphone.
2. Colle ta clé API obtenue gratuitement sur [prim.iledefrance-mobilites.fr](https://prim.iledefrance-mobilites.fr/) (après avoir souscrit à l'API *« Prochains passages (requête unitaire) »*).
3. Ajoute ou personnalise tes arrêts via le bouton **+ Arrêt** (les 3 arrêts d'exemple sont déjà préchargés).

### Étape 2 : Ajouter le widget sur l'écran d'accueil (ligne unique ou toutes les lignes d'un arrêt)

Tu peux ajouter le widget de plusieurs façons :

1. **Depuis l'application (en 1 clic)** :
   - Appuie sur **🚏** en haut à droite d'une carte pour épingler un widget regroupant **toutes les lignes passant à cet arrêt**.
   - Ou appuie sur **📌** pour épingler uniquement la carte/ligne courante.
   - *(Astuce : lors de la recherche d'un arrêt avec **+ Arrêt**, un bouton **« 🚏 [Nom de l'arrêt] — Toutes les lignes »** apparaît également en tête des résultats pour créer une carte multi-lignes dans l'application).*
2. **Depuis l'écran d'accueil** :
   - Fais un appui long sur une zone vide de l'écran d'accueil → **Widgets**.
   - Cherche **Mes arrêts** et fais glisser **Mes arrêts — Prochains passages** sur l'écran.
   - Dans l'écran de configuration qui s'ouvre :
     - Choisis dans la première section **« 🚏 [Nom de l'arrêt] — Toutes les lignes »** pour regrouper toutes les lignes et tous les quais de cet arrêt sur le même widget.
     - Ou coche **« Afficher toutes les lignes passant par le quai sélectionné »** avant de choisir un quai précis.
     - Ou sélectionne simplement une ligne particulière.
   - Tu peux ajouter plusieurs widgets sur ton écran d'accueil et les redimensionner librement. En 4×2, l’en-tête, le héros et le passage secondaire restent visibles ; la suite se fait au scroll, sans bouton.

### Étape 3 : Afficher le widget ou l'application sur l'écran externe (Flex Window) du Galaxy Z Flip 7

Sur le **Galaxy Z Flip 7 (One UI 8)**, Samsung applique deux restrictions importantes sur l'écran externe :
1. **Taille du widget** : le receiver cover dédié déclare `352×339dp` (la taille de grille que le sélecteur Samsung accepte pour un widget tiers) et demande l’emplacement **4 × 4** avec `targetCellWidth/Height="4"`, en `widgetCategory="home_screen|keyguard"` pour apparaître quel que soit le filtre du sélecteur. Déclarer directement le canvas physique `361×399dp` fait disparaître le widget de la liste sur le Flip 7. Le layout n’a aucune hauteur fixe : il remplit la carte réellement allouée jusqu’en bas (padding bas de 4 dp, le host Samsung encadrant déjà la carte au-dessus de l’horloge et des caméras). Le sélecteur One UI 8 propose généralement un seul emplacement plein écran aux widgets tiers ; le widget d’écran d’accueil reste en 4×2 (`minResizeHeight="204dp"`) et garde la métadonnée `sub_screen` comme filet de sécurité.
2. **Liste blanche (allowlist) du sélecteur de widgets natif Samsung** : le menu natif *Paramètres → Écran externe → Widgets* de One UI 8 filtre les applications tierces selon une liste blanche interne (seuls les widgets signés par Samsung et quelques partenaires comme Spotify/Google/Outlook y apparaissent directement).

Voici donc les **3 méthodes fonctionnelles** pour avoir **Mes arrêts** sur l'écran externe de ton Galaxy Z Flip 7 :

#### Méthode 1 — Via la fonction native Samsung « Labs / MultiStar » (Recommandé, gratuit & officiel)
L'application **Mes arrêts** intègre un mode d'affichage spécialement adapté à l'écran externe carré 4,1" (`948×1048 px`) du Z Flip 7 :
1. Sur ton Galaxy Z Flip 7 ouvert, va dans **Paramètres → Fonctions avancées → Labs → Applications autorisées sur l'écran externe** *(si MultiStar n'est pas encore installé, appuie sur **Télécharger MultiStar** en bas de cet écran → active **Launcher Widget**)*.
2. Coche **Mes arrêts** dans la liste des applications autorisées.
3. Sur l'écran externe fermé, glisse jusqu'au widget **Applications / MultiStar** et appuie sur **Mes arrêts** : ton tableau de bord s'ouvre directement sur l'écran externe fermé avec toutes tes lignes en temps réel, sans avoir à ouvrir le téléphone.

#### Méthode 2 — Via Good Lock « LockStar » (officiel Samsung)
1. Ouvre **Good Lock** (Galaxy Store) → installe et ouvre le module **LockStar**.
2. Sélectionne l'écran externe (*Cover Screen*), appuie sur **+ → Widgets d'application** et ajoute le widget **Mes arrêts (Écran externe Z Flip)** (celui qui demande le 4 × 4). Si les deux entrées de l’application sont listées, ne prends pas « Mes arrêts — Prochains passages », qui est le format 4 × 2 de l’écran interne.

#### Méthode 3 — Via « CoverWidgets » (pour intégrer le widget Android directement comme page de l'écran externe)
1. Installe **[CoverWidgets](https://play.google.com/store/apps/details?id=apps.ijp.coverwidgets)** depuis le Play Store (conçu spécifiquement pour contourner la liste blanche des widgets d'écran externe de One UI 8 sur Z Flip 7).
2. Choisis un emplacement dans CoverWidgets → sélectionne le widget **Mes arrêts (Écran externe Z Flip)** → active l'emplacement dans *Paramètres → Écran externe → Widgets*.

#### En cas de doute sur la taille réellement allouée

Le provider journalise la catégorie du host et les dimensions reçues :

```
adb logcat -s BusWidget
```

Chaque ligne `widget <id> cover=… host=… min=WxH max=WxH` indique ce que Samsung a
donné au widget ; sur le cover, le padding bas est réduit à 4 dp pour que les
arrêts aillent jusqu'au bas de la carte.

---

## 5. Agencement du code Android

La logique métier dans `android/app/src/main/java/fr/mesarrets/app/` reprend exactement le découpage de `src/server/` :

| Fichier | Rôle |
|---|---|
| `Constants.kt` | URL de base PRIM et Open Data, durées de cache, arrêts par défaut |
| `Cache.kt` | Cache mémoire thread-safe avec TTL (30 s passages, 24 h lignes) |
| `Models.kt` | Modèles de données (`StopConfig`, `Arrival`, `LineInfo`, `MonitoredVisit`) |
| `ConfigStore.kt` | Persistance locale (`SharedPreferences`) de la clé API, des arrêts et des widgets |
| `PrimClient.kt` | Appels temps réel PRIM (`stop-monitoring`), repli `StopPoint` → `StopArea` |
| `OpenDataClient.kt` | Référentiel des lignes (couleurs/mode) et recherche d'arrêts sans clé |
| `StopsService.kt` | Calcul des prochains passages, filtrage par ligne/sens et recherche groupée |
| `MainActivity.kt` | Interface Bento (`assets/index.html`) + pont natif `AndroidBridge` + Mode Flex |
| `BusWidgetProvider.kt` | Widget v3 : en-tête, padding FlexWindow/caméras, broadcasts, rafraîchissement |
| `PassagesRemoteViewsService.kt` | Collection 2 h (héros / secondaire / lignes) et sélecteur confort (2 carrés d’arrêts par ligne), clics fill-in |
| `WidgetFormat.kt` | Formatage `HH:mm`, countdown, tokens de couleur du widget |
| `WidgetConfigActivity.kt` | Écran de sélection de l'arrêt lors de l'ajout ou de la reconfiguration d'un widget |
