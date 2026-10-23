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
