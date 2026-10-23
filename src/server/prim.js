// Client de l'API temps réel PRIM « Prochains passages » (stop-monitoring).
// La clé reste côté serveur : ce module n'est jamais envoyé au navigateur.
const { PRIM_BASE_URL } = require('./constants');
const { cached } = require('./cache');

// Appel brut PRIM (cache 30 s pour économiser le quota)
async function visitsOf(ref, key) {
  const url = `${PRIM_BASE_URL}?MonitoringRef=${encodeURIComponent(ref)}`;
  const j = await cached(url, 30000, async () => {
    const r = await fetch(url, { headers: { apikey: key, Accept: 'application/json' } });
    if (r.status === 401 || r.status === 403) throw new Error('Clé refusée par PRIM');
    if (!r.ok) throw new Error('Erreur API PRIM (' + r.status + ')');
    return r.json();
  });
  return (j?.Siri?.ServiceDelivery?.StopMonitoringDelivery?.[0]?.MonitoredStopVisit || [])
    .map(v => v.MonitoredVehicleJourney || {});
}

// RER/Transilien : les données sont souvent sur la zone d'arrêt (StopArea)
// plutôt que sur le quai (StopPoint)
function altRef(ref) {
  const m = ref.match(/^STIF:StopPoint:Q:(\d+):$/);
  return m ? `STIF:StopArea:SP:${m[1]}:` : null;
}

// Sens de circulation d'un passage (Aller/Retour…) et destination
const dirKey = m => m.DirectionRef?.value || m.DirectionName?.[0]?.value || '';
const destOf = m => m.DestinationName?.[0]?.value || m.MonitoredCall?.DestinationDisplay?.[0]?.value || '';

module.exports = { visitsOf, altRef, dirKey, destOf };
