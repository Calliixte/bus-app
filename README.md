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

L’application est publiée dans **un seul APK**, paquet `fr.mesarrets.app`. Il conserve les deux widgets : le format 4×2 pour l’écran d’accueil et le widget cover 4×4 pour le FlexWindow. Le widget cover reste une carte de la page Widgets Samsung ; le mode application plein écran via MultiStar est abandonné.

Le widget est identique sur l’écran d’accueil (**4×2**) et sur le cover (**4×4**), dans les quatre apparences : un seul layout partagé et un seul code de structure. L’en-tête F1 commun affiche le badge du prochain départ, un grand compte à rebours avec la **Virgule tracée écho** animée à la place de l’apostrophe, et **trois actions vectorielles One UI** de 48 dp en haut à droite : **⇄** (changer d’arrêt), **⇅** (changer de sens ou de quai) et **↻** (rafraîchir). L’arrêt est en surtitre majuscules, la destination juste dessous, puis la liste 2 h commence au second passage (secondaire 50 dp) et enchaîne les lignes 50 dp : le prochain passage n’est jamais répété dans la liste. Sur l’accueil 4×2, seules les tailles typographiques du compte à rebours sont réduites pour tenir à côté des trois actions ; les marges verticales diffèrent (8 dp en haut et en bas sur l’accueil, plein cadre sur le cover). Tous les textes utilisent la famille système `sans-serif` et le thème blanc gras à ombre. Seuls les éléments esthétiques varient : chaque widget propose **Transparent (par défaut)**, **Classique opaque**, **Verre fumé (78 %)** ou **Verre fin (60 %)**. Le fond de la racine change (opaque, voile translucide, ou fond réellement transparent avec, sur l’accueil, une teinte sombre 30 % qui active le flou natif du wallpaper One UI 7+ via `widgetStyle="colorful"`, `widgetSize` et l’overlay dépoli brume/grain/liseré) ; sur le cover, le thème transparent reste réellement transparent et l’overlay d’accueil est masqué. `RemoteViews` ne floute pas lui-même le wallpaper : le flou est fourni par le lanceur. La [prévisualisation](./preview-liquid-glass-widget.html) distingue bien transparence réelle et flou CSS de démonstration. La [maquette seamless](./preview-widget-seamless.html) permet en outre de comparer trois propositions sur des wallpapers prédéfinis ou importés. Le bouton **⇄** ouvre un sélecteur intégré d’arrêts qui met en avant le **nom de l’arrêt et toutes ses lignes** (la direction ne reste qu’une sous-ligne discrète pour les sens RER/train). Ses carrés utilisent un voile local translucide sans fond opaque ni flou dans tous les thèmes. Tu peux afficher **toutes les lignes d’un arrêt sur un même widget** ou une ligne précise.

### Récupérer les fichiers APK

1. **Avec Docker (sans rien installer sur la machine)** :
   ```bash
   cd android
   DOCKER_BUILDKIT=1 docker build --output type=local,dest=./dist .
   ```
   *(Docker 23+ avec BuildKit, activé par défaut : le cache Gradle est conservé entre deux builds.)*
   → L’APK est généré dans **`android/dist/mes-arrets-standard.apk`**.

2. **Avec Android Studio** :
   - Ouvre le dossier `android/` dans Android Studio.
   - Menu **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Récupère l’APK dans `android/app/build/outputs/apk/debug/`.

3. **En ligne de commande (JDK 17 + Android SDK)** :
   ```bash
   cd android
   ./gradlew assembleDebug
   ```
   → APK généré dans `app/build/outputs/apk/debug/app-debug.apk`.

Les releases GitHub publient uniquement `mes-arrets-standard-vX.Y.Z.apk`.

Au lancement, l’application recherche aussi une nouvelle release GitHub et télécharge automatiquement l’APK standard si nécessaire. Réglages affiche la version, la progression, les notes et permet de choisir le Wi‑Fi uniquement. L’installateur Android s’ouvre ensuite : la première utilisation nécessite d’autoriser l’installation d’applications inconnues, et **une confirmation Android reste obligatoire** (aucune installation réellement silencieuse sans privilège système/root). Les dernières données de transport restent visibles hors ligne, avec leur heure de mise à jour.

### Installer sur le Galaxy Z Flip 7 et ajouter le widget

1. Sur le Galaxy Z Flip 7 (One UI 7/8), désactive temporairement **Paramètres → Sécurité et confidentialité → Bloqueur automatique** (*Auto Blocker*) pour autoriser l'installation d'un APK hors Play Store.
2. Copie l’APK sur le téléphone et ouvre-le depuis **Mes fichiers**, ou installe-le par USB :
    ```bash
    adb install -r android/dist/mes-arrets-standard.apk
    ```
3. Ouvre **Mes arrêts**, enregistre ta clé API PRIM, puis appuie sur **📌** sur la carte d'un arrêt (ou fais un appui long sur l'écran d'accueil → **Widgets → Mes arrêts**) pour poser le widget.
4. Pour le widget cover, ajoute **Mes arrêts (Écran externe Z Flip)** depuis les widgets de l’écran externe. Le mode application plein écran MultiStar n’est plus fourni.

Consulte **[`android/README.md`](./android/README.md)** pour la documentation complète et l’ajout du widget sur le FlexWindow.
