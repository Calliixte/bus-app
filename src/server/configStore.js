// Persistance de la configuration (clé API + arrêts suivis) dans data/config.json.
const fs = require('fs');
const path = require('path');
const { CONFIG_PATH } = require('./constants');

function load() {
  try {
    return JSON.parse(fs.readFileSync(CONFIG_PATH, 'utf8'));
  } catch {
    return { apiKey: process.env.PRIM_API_KEY || '', stops: [] };
  }
}

function save(c) {
  fs.mkdirSync(path.dirname(CONFIG_PATH), { recursive: true });
  fs.writeFileSync(CONFIG_PATH, JSON.stringify(c, null, 2));
}

module.exports = { load, save };
