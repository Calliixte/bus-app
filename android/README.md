# Mes arrêts — Application Android & Widget (Galaxy Z Flip 7)

Version Android autonome de **Mes arrêts** (Île-de-France Mobilités), conçue pour le **Samsung Galaxy Z Flip 7** (Android 15/16, One UI 7/8/9) et tout smartphone Android 8.0+ (`minSdk 26`, `targetSdk 35`).

Le projet produit **un seul APK**, paquet `fr.mesarrets.app` :

Il fournit l’application standard et deux providers de widget : le widget 4×2 pour l’écran d’accueil et le widget 4×4 pour le FlexWindow. Le mode application plein écran dédié au Flip7 est abandonné ; le widget cover reste disponible sur l’APK standard.

Contrairement à la version web qui nécessite un serveur Node.js, l'application Android fonctionne **100 % en autonome sur le téléphone** (4G/5G/Wi-Fi) : la clé API PRIM et les arrêts sont enregistrés localement sur l'appareil, et l'application ainsi que le **widget d'écran d'accueil** interrogent directement l'API temps réel PRIM et l'Open Data IDFM.

---

## 1. Fonctionnalités

- **Tableau de bord Bento identique à la version web** : prochains passages en temps réel (`À quai`, `X min` + heure exacte `Europe/Paris`), badge et couleurs officielles de la ligne, animation de véhicule (`🚌`, `🚇`, `🚋`, `🚂🚃🚃`), thème clair/sombre automatique.
- **Interface « One UI » (itération 2)** : écran interne en **focus blocks** (bloc héros pour le prochain passage, blocs secondaires compacts), **Now Bar** en bas, barre de navigation 4 entrées et feuilles de détail / réglages ancrées en bas (cibles 48 dp, rayon 26 dp).
- **Confort quotidien** : état vide guidant vers la clé API ou l’ajout d’un arrêt, dernières données conservées en cas de réseau intermittent, recherche récente et classée par pertinence, thème Système/Clair/Sombre, cartes accessibles au clavier, ordre des arrêts personnalisable et suppression annulable. L’écran de détail expose jusqu’à 30 départs sur 2 h.
- **Retours haptiques** : impulsions courtes et différenciées (ticks de navigation, clics de confirmation, vibration plus marquée pour les suppressions) sur les actions importantes de l’application, de la configuration et du widget (⇄, ↻, sens, sélection d’arrêt, épinglage), dans le respect du réglage système Android.
- **Hors ligne et mises à jour** : polices Barlow embarquées, cache local non sensible pour garder les derniers horaires à l’écran, progression/annulation du téléchargement d’APK et option « Wi‑Fi uniquement ». Les notes GitHub et la dernière vérification sont accessibles depuis Réglages.
- **Mise à jour depuis GitHub** : au lancement, l’application consulte la dernière release publiée et télécharge automatiquement l’APK standard si sa version est plus récente. Elle vérifie le paquet et son `versionCode`, puis ouvre l’installateur Android. La première fois, il faut autoriser l’installation d’applications inconnues ; **Android demande toujours une confirmation avant l’installation**, aucune mise à jour silencieuse n’est possible sans privilège système/root.
- **Widget Android v3 « Mes arrêts — Prochains passages »** :
  - **Un seul layout et un seul code de structure pour tous les widgets et tous les thèmes** : l’accueil 4×2 et le cover 4×4 partagent le même layout `widget_bus_transparent.xml`, les mêmes items et la même logique. En-tête F1 commun : badge du prochain départ, grand compte à rebours avec **Virgule tracée écho** animée, et **trois actions vectorielles One UI** de 48 dp en haut à droite (**⇄** changer d’arrêt, **⇅** changer de sens/de quai, **↻** rafraîchir), puis arrêt en surtitre et destination. Sur l’accueil 4×2, seules les tailles typographiques du compte à rebours sont réduites pour tenir à côté des trois actions ; les marges verticales diffèrent (8 dp en haut/bas sur l’accueil, plein cadre sur le cover). Il n’y a plus de héros ni de boutons texte ⇄ / ↻ séparés.
  - **Timeline scrollable sur les 2 prochaines heures** : une `ListView` (collection Android `RemoteViewsService`) alimentée par tous les passages à venir dans les 120 min. Le prochain passage est dans l’en-tête F1 ; la liste commence au second passage (secondaire 50 dp) puis enchaîne les lignes 50 dp. Le geste vertical natif est la seule navigation, et le rafraîchissement ne remet pas la liste en tête.
  - **Widget cover** : il utilise exactement le même layout unifié et la même structure que l’accueil, dans la surface attribuée par Samsung ; seuls le fond de racine (transparent réel sur le cover), l’absence du voile dépoli d’accueil et les marges verticales diffèrent. Il reste dans la carte de la page Widgets Samsung. Sur les deux formats, la liste conserve **8 dp de retrait horizontal** et **2/6 dp de padding vertical** pour que les départs ne touchent plus les bords.
  - **Apparence du widget, au choix pour chaque instance** : **Transparent (par défaut)**, Classique opaque, verre fumé (78 %) ou verre fin (60 %). Tous les thèmes et les deux widgets partagent le **même layout et le même design que Transparent** : texte blanc gras à ombre XML, famille système **`sans-serif`** (police par défaut sur One UI 6+ ; aucune police `@font/` embarquée, non fiable dans les `RemoteViews`), actions vectorielles sans contour mais cibles de 48 dp, 18 dp réservés en bas de liste pour dégager l’horloge, lignes sans carte à séparateur blanc en fondu latéral et voile dépoli sur l’accueil (brume, grain, liseré 24 dp). Seul l’arrière-plan de la racine diffère : opaque pour classique, teinte translucide pour verre fumé ou verre fin, et couche transparente pour transparent. Sur l’écran d’accueil, le mode transparent active en plus le flou natif du lanceur One UI 7+ via la teinte 30 % ; le cover transparent reste réellement transparent et masque le voile dépoli d’accueil. Tous les widgets adoptent le triptyque **F1** : panneau de ligne 40 dp, compte à rebours dominant avec Virgule tracée écho animée, arrêt en surtitre et destination juste dessous ; le prochain passage n’est pas répété dans la liste. Le départ prochain est étalé horizontalement sur toute la largeur : badge et grand compte à rebours en haut à gauche, trois actions regroupées en haut à droite (48 dp chacune : changer d'arrêt, changer de sens/de quai, rafraîchir, icônes vectorielles au tracé Samsung), arrêt et destination sur toute la largeur juste dessous ; sur l’accueil 4×2, seules les tailles du compte à rebours sont réduites. Le bouton de sens fonctionne même si un seul sens est chargé dans l'application : le quai opposé (ou l'autre direction d'un StopArea) est découvert dans le référentiel IDFM via la même zone d'arrêts (`arrets` / `arrets-lignes`), sans recherche par nom, puis mémorisé comme override du widget. La liste garde le défilement tactile mais n'affiche plus de barre de scroll latérale, ce qui rend toute la largeur horizontale disponible. Les lignes de tous les widgets n'affichent plus l'heure à gauche : à droite (y compris pour la deuxième arrivée), elles montrent `25'` jusqu'à 30 min inclus puis l'heure exacte dès 31 min ; le grand en-tête suit la même règle mais garde `1 h 05` au-delà d'une heure. Le wallpaper reste réellement visible et la lisibilité dépend de ses couleurs. Les fonds verre conservent une teinte et un liseré ; le flou d’arrière-plan n’est pas disponible dans `RemoteViews`. La [prévisualisation interactive](../preview-liquid-glass-widget.html) permet de comparer les options sur plusieurs fonds d’écran. Une [maquette seamless dédiée](../preview-widget-seamless.html) compare aussi texte transparent, halos locaux et flou CSS (explicitement non disponible dans un widget), avec wallpapers importables et retrait réglable.
  - **Mode « Toutes les lignes d'un arrêt » sur un même widget** : possibilité de regrouper toutes les lignes desservant un arrêt (ou un quai) sur un seul widget. Chaque passage affiche alors le **badge coloré officiel de sa ligne** (`[4202]`, `[402]`, `[D]`, etc.), le temps d'attente, l'heure et la destination, en garantissant que chaque ligne desservant l'arrêt est représentée.
  - **Mode « Ligne unique »** : affiche les prochains passages d'une ligne précise à l'arrêt choisi.
  - Bandeau et badges dessinés aux couleurs officielles IDFM de la ligne (rond pour Métro, pilule pour Tram, carré arrondi pour Bus/RER).
  - Bouton **↻** sur le widget pour rafraîchir instantanément les horaires en temps réel sans ouvrir l'application.
  - Bouton **⇄** sur le widget pour ouvrir le **sélecteur confort intégré** : les arrêts disponibles remplacent temporairement les passages sous forme de **deux grands carrés par ligne** (142 dp), avec **le nom de l’arrêt en titre et toutes les lignes desservies en badges officiels** (deux rangées de quatre, surplus « +N » au-delà), le quai/la ville en méta et la direction seulement en sous-ligne discrète pour distinguer les deux sens d’un StopArea RER/train. Dans tous les thèmes, la variante C « verre local » utilise un voile local translucide sans flou, texte blanc à ombre et sélection bleue One UI ; les lignes de chaque arrêt sont préchargées depuis Open Data et mises en cache 24 h. La liste défile verticalement ; ⇄ devient **×**, et toucher un carré sélectionne l’arrêt puis ferme le sélecteur sans ouvrir d’activité.
  - Boutons **🚏** (widget toutes lignes de l'arrêt) et **📌** (widget de la carte) dans les feuilles de détail / widgets de l'application pour épingler directement un widget sur l'écran d'accueil.
- **Optimisé pour le Samsung Galaxy Z Flip 7** :
  - **Écran interne pliable (22:9) & Mode Flex (plié à 90°)** : option **Mode Flex** dans la feuille « Réglages » pour basculer l'interface en mode horloge de bureau lorsque le Z Flip 7 est posé à demi-plié sur une table.
  - **Écran externe (Flex Window)** : le widget Android « Mes arrêts (Écran externe Z Flip) » reste accessible depuis la page Widgets Samsung. Le mode application plein écran via MultiStar n’est plus fourni.

---

## 2. Comment obtenir l’APK (`mes-arrets-standard.apk`)

Trois méthodes sont proposées selon les outils installés sur ton ordinateur.

### Méthode A — Avec Docker (recommandé, rien à installer)

Si **Docker** est installé sur ta machine, tu n'as besoin ni d'Android Studio, ni de Java, ni du SDK Android. Le `Dockerfile` fourni télécharge automatiquement le SDK Android 35, lance les tests, puis compile l’APK standard :

```bash
cd android

# Compile l’APK standard et l’extrait directement dans ./dist
DOCKER_BUILDKIT=1 docker build --output type=local,dest=./dist .
```

*(Le Dockerfile utilise les cache mounts BuildKit pour conserver les dépendances Gradle entre deux builds : Docker 23+ avec BuildKit, activé par défaut.)*

Le `debug.keystore` versionné dans `android/` est copié dans le conteneur : tous les builds **debug** partagent la **même signature**, ce qui permet d'installer une nouvelle version par-dessus l'ancienne (`adb install -r`) sans désinstaller — et donc sans perdre la clé API ni les arrêts enregistrés.

L’APK installable se trouve dans :

- **`android/dist/mes-arrets-standard.apk`** — application et widgets d’accueil / cover.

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

Le même script est exécuté **pendant le build Docker**, avant l’assemblage ;
l’APK est ensuite revérifié avec `aapt2` et `apksigner`.

```bash
cd android
./gradlew testDebugUnitTest
```

Une GitHub Action (`.github/workflows/android-tests.yml`) relance les tests
Python, les tests JVM et la compilation de l’APK standard. Le workflow
`.github/workflows/android-release.yml` publie un seul asset :
`mes-arrets-standard-vX.Y.Z.apk`.

---

### Méthode B — Avec Android Studio (interface graphique)

1. Installe et ouvre **[Android Studio](https://developer.android.com/studio)**.
2. Clique sur **Open** et sélectionne le dossier **`android/`** de ce dépôt.
3. Laisse Android Studio synchroniser le projet Gradle (*Gradle Sync*).
4. Dans le menu supérieur, clique sur **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Une notification apparaît en bas à droite : clique sur **Locate** pour récupérer les fichiers :
   - `android/app/build/outputs/apk/debug/app-debug.apk`.

---

### Méthode C — En ligne de commande avec Gradle (JDK 17 + Android SDK)

Si tu disposes d'un **JDK 17** et du **SDK Android** (`ANDROID_HOME` défini) :

```bash
cd android
./gradlew assembleDebug
```

> Le script `./gradlew` est auto-amorçable : il télécharge automatiquement `gradle-wrapper.jar` et Gradle 8.9 au premier lancement.

Les APK générés se trouvent dans :

- `android/app/build/outputs/apk/debug/app-debug.apk`.

---

## 3. Installer les APK sur le Samsung Galaxy Z Flip 7

### Important sur Samsung One UI 7 / 8 (Galaxy Z Flip 7) : le « Bloqueur automatique »

Par défaut sur les Galaxy récents, Samsung active le **Bloqueur automatique** (*Auto Blocker*) qui empêche l'installation d'applications hors Play Store :

1. Sur ton Galaxy Z Flip 7, ouvre **Paramètres → Sécurité et confidentialité → Bloqueur automatique**.
2. Désactive temporairement le **Bloqueur automatique** le temps d'installer les APK (tu pourras le réactiver juste après).

### Installation par transfert de fichier (sans ADB)

1. Transfère `mes-arrets-standard.apk` (ou `app-debug.apk`) sur ton Galaxy Z Flip 7 (par câble USB, Google Drive, Quick Share, e-mail, etc.).
2. Ouvre l'application **Mes fichiers** sur le téléphone et appuie sur le fichier `.apk`.
3. Autorise l'installation depuis cette source si Android le demande, puis appuie sur **Installer**.
### Installation directe par câble USB via `adb`

1. Sur le Galaxy Z Flip 7, active les **Options de développement** (*Paramètres → À propos du téléphone → Informations sur le logiciel → appuie 7 fois sur « Numéro de version »*).
2. Dans **Paramètres → Options de développement**, active le **Débogage USB**.
3. Branche le téléphone en USB à l'ordinateur et lance :

```bash
adb install -r android/dist/mes-arrets-standard.apk
```

---

## 4. Configurer l'application et ajouter le Widget

### Étape 1 : Renseigner la clé API PRIM

1. Ouvre l'application **Mes arrêts** sur ton téléphone.
2. Colle ta clé API obtenue gratuitement sur [prim.iledefrance-mobilites.fr](https://prim.iledefrance-mobilites.fr/) (après avoir souscrit à l'API *« Prochains passages (requête unitaire) »*).
3. Ajoute ou personnalise tes arrêts via le bouton **+ Arrêt** (les 3 arrêts d'exemple sont déjà préchargés).

Si une ancienne version **Mes arrêts — Flip7** est encore installée, elle est maintenant obsolète et peut être désinstallée. Configure la clé API dans l’application standard avant de retirer l’ancienne variante si tu n’as pas encore migré tes réglages.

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
      - Choisis **Classique**, **Transparent — texte blanc**, **Verre fumé (78 %)** ou **Verre fin (60 %)** dans « Apparence du widget ». Le choix est mémorisé par widget ; touche le nom de l’arrêt dans l’en-tête d’une instance existante pour le modifier séparément.
   - Tu peux ajouter plusieurs widgets sur ton écran d'accueil et les redimensionner librement. En 4×2, l’en-tête F1, le passage secondaire et les premières lignes restent visibles ; la suite se fait au scroll, sans bouton.

### Étape 3 : Ajouter le widget au FlexWindow

1. Sur le Galaxy Z Flip 7 ouvert, ajoute **Mes arrêts (Écran externe Z Flip)** depuis **Paramètres → Écran externe → Widgets**.
2. Si One UI ne propose pas le widget, vérifie le sélecteur de widget et les catégories activées sur ton modèle. Le provider cover déclare `352×339dp` et `targetCell 4×4`.
3. Le widget conserve son propre layout cover et les boutons **⇄ / ↻** en haut à droite. Comme tout widget Android, il reste dans la carte que Samsung lui attribue ; il ne remplace pas l’écran d’accueil externe ni ne masque l’horloge système.

Après une mise à jour du widget, supprime puis réajoute l’instance si Samsung conserve son ancien aperçu ou layout initial.

Pour diagnostiquer les dimensions reçues du host :

```bash
adb logcat -s BusWidget
```

---

## 5. Agencement du code Android

La logique métier dans `android/app/src/main/java/fr/mesarrets/app/` reprend exactement le découpage de `src/server/` :

| Fichier | Rôle |
|---|---|
| `Constants.kt` | URL de base PRIM et Open Data, durées de cache, arrêts par défaut |
| `Cache.kt` | Cache mémoire thread-safe avec TTL (30 s passages, 24 h lignes) |
| `Models.kt` | Modèles de données (`StopConfig`, `Arrival`, `LineInfo`, `MonitoredVisit`) |
| `ConfigStore.kt` | Persistance locale (`SharedPreferences`) de la clé API, des arrêts et des widgets |
| `WidgetAppearance.kt` | Apparence par widget : design transparent commun à tous les thèmes, seul le fond de racine change |
| `PrimClient.kt` | Appels temps réel PRIM (`stop-monitoring`), repli `StopPoint` → `StopArea` |
| `OpenDataClient.kt` | Référentiel des lignes (couleurs/mode) et recherche d'arrêts sans clé |
| `StopsService.kt` | Calcul des prochains passages, filtrage par ligne/sens et recherche groupée |
| `MainActivity.kt` | Interface Bento (`assets/index.html`) + pont natif `AndroidBridge` + Mode Flex + cycle de vie des mises à jour |
| `AppUpdateManager.kt` | Release GitHub, téléchargement `DownloadManager`, validation de l’APK et installateur Android |
| `UpdateVersion.kt` | Validation et comparaison numérique des tags `vX.Y.Z` |
| `BusWidgetProvider.kt` | Widgets 4×2 / cover 4×4 : en-tête, arrière-plan, broadcasts et rafraîchissement |
| `PassagesRemoteViewsService.kt` | Collection 2 h (secondaire / lignes) et sélecteur confort (2 carrés d’arrêts par ligne), clics fill-in |
| `WidgetFormat.kt` | Formatage `HH:mm`, countdown, tokens de couleur du widget |
| `WidgetConfigActivity.kt` | Écran de sélection de l'arrêt lors de l'ajout ou de la reconfiguration d'un widget |

---

## 6. Signature et releases

Le projet publie une seule application (`applicationId fr.mesarrets.app`).

Un build local signe les APK avec `debug.keystore`. Le workflow de release
`.github/workflows/android-release.yml` utilise une clé dédiée lorsque les
quatre secrets GitHub suivants sont configurés :

| Secret | Contenu |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Keystore release encodé en base64 |
| `ANDROID_RELEASE_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `ANDROID_RELEASE_KEY_ALIAS` | Alias de la clé |
| `ANDROID_RELEASE_KEY_PASSWORD` | Mot de passe de la clé |

Si les quatre secrets sont **tous absents**, le workflow utilise explicitement
la clé debug stable du projet et affiche un avertissement, ce qui conserve les
mises à jour par-dessus les releases précédentes. Une configuration **partielle**
des secrets fait échouer le workflow plutôt que de publier avec une signature
involontaire.

Chaque release publie uniquement `mes-arrets-standard-vX.Y.Z.apk`.

### Migration de signature

Un APK signé avec la clé release ne peut pas être installé par-dessus un APK
signé avec la clé debug : Android refuse la mise à jour. Lors du premier
passage à la clé release, sauvegarde la configuration, désinstalle l’ancienne
version, installe le nouvel APK puis restaure la configuration. Les mises à
jour suivantes, signées avec la même clé, s’installent normalement.
