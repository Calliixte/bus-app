// Client open data IDFM (sans clé) : référentiel des lignes et recherche d'arrêts.
const { OPEN_DATA_BASE_URL } = require('./constants');
const { cached } = require('./cache');

// Nom, couleurs et logo d'une ligne (open data IDFM, sans clé)
const hexOk = v => /^#[0-9a-f]{3,8}$/i.test(v || '');
const lineInfo = id => cached('line' + id, 864e5, async () => {
  const u = `${OPEN_DATA_BASE_URL}referentiel-des-lignes/records?limit=1&where=${encodeURIComponent(`id_line="${String(id).slice(0, 20).replace(/["(),\\]/g, '')}"`)}`;
  const r = (await (await fetch(u)).json()).results?.[0] || {};
  const color = r.colourweb_hexa ? '#' + r.colourweb_hexa : '#667785';
  const text = r.textcolourweb_hexa ? '#' + r.textcolourweb_hexa : '#ffffff';
  return { name: r.shortname_line || id, color: hexOk(color) ? color : '#667785',
           text: hexOk(text) ? text : '#ffffff',
           mode: r.transportmode || '', picto: r.picto?.url || '' };
});

// Recherche d'arrêts par nom (open data IDFM, sans clé)
// Chaque enregistrement = un couple (arrêt, ligne) ; un même arrêt/ligne
// revient souvent en 2 exemplaires (un quai par sens) distingués par stop_id.
async function search(q) {
  const clean = String(q || '').slice(0, 50).replace(/["(),\\]/g, '').trim();
  if (clean.length < 3) return [];
  const u = `${OPEN_DATA_BASE_URL}arrets-lignes/records?limit=20&where=${encodeURIComponent(`search(stop_name,"${clean}")`)}`;
  const j = await (await fetch(u)).json();
  return (j.results || []).map(r => {
    const code = String(r.stop_id || '').split(':').pop();
    return {
      ref: (/StopPlace|StopArea|zd[ac]/i.test(r.stop_id) || /rail|train|rer/i.test(r.mode) ? 'STIF:StopArea:SP:' : 'STIF:StopPoint:Q:') + code + ':',
      stopCode: code,
      line: String(r.id || '').split(':').pop(), name: r.stop_name, lineName: r.shortname,
      mode: r.mode, town: r.nom_commune };
  });
}

module.exports = { lineInfo, search };
