// Constantes partagées du serveur : aucun secret n'est exposé au navigateur,
// la clé PRIM reste confinée aux modules serveur (configStore, prim).
const path = require('path');

const ROOT_DIR = path.join(__dirname, '..', '..');
const PORT = process.env.PORT || 3000;
const CONFIG_PATH = path.join(ROOT_DIR, 'data', 'config.json');
const INDEX_PATH = path.join(ROOT_DIR, 'index.html');

const PRIM_BASE_URL = 'https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring';
const OPEN_DATA_BASE_URL = 'https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/';

module.exports = { ROOT_DIR, PORT, CONFIG_PATH, INDEX_PATH, PRIM_BASE_URL, OPEN_DATA_BASE_URL };
