# Mes arrêts — tableau de bord bento IDF Mobilités

Affiche les 2 prochains passages de tes arrêts (bus, RER, métro, tram), en heure de Paris, avec le logo de la ligne et une petite animation de véhicule.

## 1. Prérequis

- **Node.js 24 LTS** (https://nodejs.org). Aucune dépendance à installer.

## 2. Récupérer une clé API

1. Va sur **https://prim.iledefrance-mobilites.fr/** et crée un compte gratuit.
2. Ouvre ton compte → **Mon jeton API** → **Générer le jeton**.
3. Dans le catalogue d'API, **souscris à « Prochains passages » (requête unitaire)**. Sans abonnement, l'API répond 401/403.

Quota indiqué par IDFM : environ 20 000 requêtes/jour. L'appli rafraîchit toutes les 60 s avec un cache de 30 s côté serveur : jusqu'à ~10 arrêts, tu restes dans la limite.

## 3. Lancer

```bash
cd appTransport
node server.js
```

Ouvre **http://localhost:3000**. Au premier lancement, une fenêtre te demande ta clé API (ou lance avec `PRIM_API_KEY=ta_clé node server.js`).

### Avec Docker

```bash
docker build -t mes-arrets .
docker run -d --name mes-arrets -p 3000:3000 -v mes-arrets-data:/app/data mes-arrets
```

Ouvre **http://localhost:3000**. La configuration (dont la clé API) est conservée dans le volume Docker `mes-arrets-data` et n'est pas copiée dans l'image ni suivie par Git.

## 4. Utilisation

- **Ajouter un arrêt** : tape son nom (ex. « Villepinte ») et choisis la ligne/quai dans la liste.
- **⇔** agrandit/réduit une carte, **✕** la supprime.
- Tout est enregistré dans `data/config.json` (clé et arrêts) : tu retrouves ta configuration à chaque lancement.
- `data/config.example.json` contient les arrêts actuels sans clé API ; le fichier local `data/config.json` reste ignoré par Git.

## 5. Si la recherche ne trouve rien

Le code n'a pas été testé avec une vraie clé : si la recherche ne renvoie rien, utilise **Saisie manuelle** dans la fenêtre d'ajout.

1. Trouve ton arrêt sur la carte « Périmètre temps réel » de PRIM, ou dans le jeu de données « Référentiel des arrêts » sur data.iledefrance-mobilites.fr.
2. Identifiant au format `STIF:StopPoint:Q:12345:` (un quai = un sens de circulation). Pour les RER/Transilien, privilégie l'identifiant de la gare.
3. Ligne facultative, au format `C01371` : elle filtre les passages et sert à charger logo et couleurs.

## 6. Fonctionnement

- La clé API reste côté serveur (jamais envoyée au navigateur). Le serveur appelle `…/marketplace/stop-monitoring?MonitoringRef=…` avec l'en-tête `apikey`.
- Logo, nom et couleur de ligne viennent du jeu de données ouvert « Référentiel des lignes » ; si l'image officielle ne charge pas, un badge aux couleurs de la ligne s'affiche.
- Les heures sont converties en `Europe/Paris` dans le navigateur.
- L'animation accélère quand le prochain passage approche (≤ 5 min, puis ≤ 1 min) ; elle s'arrête si ton système demande de réduire les animations.

## 7. Agencement du code

`server.js` est un simple point d'entrée (création du serveur HTTP, gestion 500, écoute). La logique vit dans `src/server/` :

| Fichier | Rôle |
|---|---|
| `constants.js` | Chemins, port, URL de base PRIM et open data |
| `cache.js` | Cache mémoire avec TTL (économise le quota PRIM) |
| `httpUtils.js` | Envoi JSON et lecture du corps des requêtes |
| `configStore.js` | Chargement / sauvegarde de `data/config.json` |
| `prim.js` | Appels temps réel PRIM — seul endroit qui touche la clé API |
| `openData.js` | Référentiel des lignes et recherche d'arrêts (sans clé) |
| `stops.js` | Logique métier : prochains passages, repli StopPoint → StopArea, sens détectés |
| `routes.js` | Un endpoint = une fonction (`/api/config`, `/api/data`, `/api/debug`, `/api/search`, `/`) |

Le client reste un fichier unique et autonome : `index.html` (HTML + CSS + JS inline, aucune dépendance).

Les fichiers d'origine, avant découpage, sont conservés tels quels dans `.original/` (`server.js`, `index.html`).

## 8. Dépannage

| Message | Cause probable |
|---|---|
| Clé refusée | Clé erronée ou abonnement « Prochains passages » manquant |
| Aucun passage prévu | Mauvais identifiant d'arrêt, ligne non couverte en temps réel, ou service terminé |
| Erreur API PRIM (429) | Quota dépassé : espace les rafraîchissements |

## 9. Application Android & Widget (Samsung Galaxy Z Flip 7)

Le dossier **[`android/`](./android/README.md)** contient une version Android native et autonome de l'application (`minSdk 26`, `targetSdk 35`), adaptée au **Samsung Galaxy Z Flip 7** (écran pliable 22:9, Mode Flex à 90°, et écran externe *Flex Window*).

Elle est déclinée en **deux APK installables côte à côte** :

| Variante | Paquet | Usage |
|---|---|---|
| **Standard** | `fr.mesarrets.app` | Écran interne, Mode Flex et widgets d’écran d’accueil |
| **Flip7** | `fr.mesarrets.app.flip7` | Application plein écran sur le FlexWindow via MultiStar |

La variante standard fonctionne sans serveur externe (la clé PRIM et les arrêts sont stockés sur le téléphone) et expose un **widget** (`Mes arrêts — Prochains passages`) qui reprend la hiérarchie de l’écran interne : en-tête 48 dp avec **⇄** / **↻**, puis héros 80 dp pour le prochain passage, secondaire et lignes de 48 dp. La liste occupe toute la hauteur restante et se parcourt au scroll natif, sans boutons de navigation. Le bouton **⇄** ouvre un sélecteur intégré de deux grands carrés d’arrêts par ligne, également scrollable ; le choix d’un carré revient aux passages. Sur le **FlexWindow**, le widget dédié demande l’emplacement 4 × 4 (`targetCell 4×4`, déclaration `352×339 dp` acceptée par le sélecteur Samsung), supprime toute marge de racine et place **⇄ / ↻** dans l’en-tête en haut à droite, avec une marge de 12 dp. Il reste toutefois dans la carte de la page Widgets Samsung ; pour masquer l’horloge et occuper le FlexWindow entier, lancer l’application Flip7 via **MultiStar Launcher Widget**. Sur l’écran d’accueil, l’autre widget reste en 4×2 avec ces actions dans l’en-tête. Il permet d'afficher au choix **toutes les lignes passant à un arrêt sur un même widget** (avec le badge coloré de chaque ligne sur chaque passage) ou une ligne précise.

La variante **Flip7** va plus loin : lancée sur l’écran externe via **MultiStar**, elle occupe tout le FlexWindow autour de la caméra. L’en-tête de 48 dp regroupe le nom de l’arrêt, le sélecteur `⇄` et les réglages `⊞` ; la timeline défile au-dessus de la caméra ; le bouton `↻ Actualiser` est placé dans la zone basse gauche de 163 dp. La géométrie est lue depuis `WindowInsets`/`DisplayCutout` (aucune coordonnée codée en dur) et le layout standard sert de repli. Mesures, agencement et checklist : **[`android/docs/flip7-cover.md`](./android/docs/flip7-cover.md)**.

### Récupérer les fichiers APK

1. **Avec Docker (sans rien installer sur la machine)** :
   ```bash
   cd android
   DOCKER_BUILDKIT=1 docker build --output type=local,dest=./dist .
   ```
   *(Docker 23+ avec BuildKit, activé par défaut : le cache Gradle est conservé entre deux builds.)*
   → Les deux APK sont générés dans **`android/dist/`** :
   `mes-arrets-standard.apk` et `mes-arrets-flip7.apk`.

2. **Avec Android Studio** :
   - Ouvre le dossier `android/` dans Android Studio.
   - Menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Récupère les APK dans `android/app/build/outputs/apk/standard/debug/` et
     `android/app/build/outputs/apk/flip7Cover/debug/`.

3. **En ligne de commande (JDK 17 + Android SDK)** :
   ```bash
   cd android
   ./gradlew assembleStandardDebug assembleFlip7CoverDebug
   ```
   → APK générés dans `app/build/outputs/apk/standard/debug/` et
   `app/build/outputs/apk/flip7Cover/debug/`.

Les releases GitHub publient les deux mêmes APK sous les noms
`mes-arrets-standard-vX.Y.Z.apk` et `mes-arrets-flip7-vX.Y.Z.apk`.

### Installer sur le Galaxy Z Flip 7 et ajouter le widget

1. Sur le Galaxy Z Flip 7 (One UI 7/8), désactive temporairement **Paramètres → Sécurité et confidentialité → Bloqueur automatique** (*Auto Blocker*) pour autoriser l'installation d'un APK hors Play Store.
2. Copie les APK sur le téléphone et ouvre-les depuis **Mes fichiers**, ou installe-les par USB :
   ```bash
   adb install -r android/dist/mes-arrets-standard.apk
   adb install -r android/dist/mes-arrets-flip7.apk
   ```
   Les deux applications ont des `applicationId` différents : elles coexistent sans conflit, mais ont des préférences séparées (clé PRIM et arrêts à configurer dans chacune).
3. Ouvre **Mes arrêts**, enregistre ta clé API PRIM, puis appuie sur **📌** sur la carte d'un arrêt (ou fais un appui long sur l'écran d'accueil → **Widgets → Mes arrêts**) pour poser le widget.
4. Pour l’application plein écran sur le FlexWindow, ouvre **Mes arrêts — Flip7**, configure-la, puis autorise-la dans **MultiStar → Applications autorisées sur l’écran externe** et lance-la depuis le widget **Applications / MultiStar**.

Consulte **[`android/README.md`](./android/README.md)** pour la documentation complète (dont l'ajout du widget sur l'écran externe *Flex Window* du Galaxy Z Flip 7 et la migration de signature).
