// Logique métier : prochains passages d'un arrêt suivi.
// Filtre par ligne, gère le repli StopPoint -> StopArea et détecte les sens
// de circulation (sert au client à scinder une carte par sens).
const { visitsOf, altRef, dirKey, destOf } = require('./prim');

async function departures(stop, key) {
  let vs = await visitsOf(stop.ref, key);
  if (!vs.length && altRef(stop.ref)) vs = await visitsOf(altRef(stop.ref), key);
  const mine = vs.filter(m => !stop.line || (m.LineRef?.value || '').includes(':' + stop.line + ':'));
  if (vs.length && !mine.length) throw new Error('Aucun passage pour cette ligne. Lignes vues : ' + [...new Set(vs.map(m => m.LineRef?.value))].join(', '));
  const dirs = [...new Set(mine.map(dirKey).filter(Boolean))].sort();   // sens détectés (sert à scinder les cartes)
  const rows = (stop.dir ? mine.filter(m => dirKey(m) === stop.dir) : mine)
    .map(m => { const c = m.MonitoredCall || {};
      return { t: c.ExpectedDepartureTime || c.ExpectedArrivalTime || c.AimedDepartureTime || c.AimedArrivalTime, dest: destOf(m) }; })
    .filter(a => a.t && new Date(a.t) > Date.now() - 60000)
    .sort((a, b) => new Date(a.t) - new Date(b.t));
  // Destinations par sens (sert à la recherche : proposer un bouton par direction,
  // indispensable pour les RER/Transilien où un seul quai StopArea couvre les 2 sens).
  const byDir = dirs.map(d => ({ dir: d,
    dests: [...new Set(mine.filter(m => dirKey(m) === d).map(destOf).filter(Boolean))].slice(0, 2) }));
  return { arrivals: rows.slice(0, 2), dests: [...new Set(rows.map(r => r.dest).filter(Boolean))].slice(0, 2), dirs, byDir };
}

module.exports = { departures };
