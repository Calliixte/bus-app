// Serveur local sans dépendance (Node 18+). Lance : node server.js
const http = require('http'), fs = require('fs'), path = require('path');
const PORT = process.env.PORT || 3000;
const CFG = path.join(__dirname, 'data', 'config.json');
const PRIM = 'https://prim.iledefrance-mobilites.fr/marketplace/stop-monitoring';
const OD = 'https://data.iledefrance-mobilites.fr/api/explore/v2.1/catalog/datasets/';

const load = () => { try { return JSON.parse(fs.readFileSync(CFG, 'utf8')); } catch { return { apiKey: process.env.PRIM_API_KEY || '', stops: [] }; } };
const save = c => { fs.mkdirSync(path.dirname(CFG), { recursive: true }); fs.writeFileSync(CFG, JSON.stringify(c, null, 2)); };
const send = (res, code, o) => { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(JSON.stringify(o)); };
const body = req => new Promise(r => { let s = ''; req.on('data', c => s += c); req.on('end', () => { try { r(JSON.parse(s || '{}')); } catch { r({}); } }); });

const cache = new Map();
async function cached(key, ttl, fn) {
  const h = cache.get(key);
  if (h && Date.now() - h.t < ttl) return h.v;
  const v = await fn(); cache.set(key, { t: Date.now(), v }); return v;
}

// Appel brut PRIM (cache 30 s pour économiser le quota)
async function visitsOf(ref, key) {
  const url = `${PRIM}?MonitoringRef=${encodeURIComponent(ref)}`;
  const j = await cached(url, 30000, async () => {
    const r = await fetch(url, { headers: { apikey: key, Accept: 'application/json' } });
    if (r.status === 401 || r.status === 403) throw new Error('Clé refusée par PRIM');
    if (!r.ok) throw new Error('Erreur API PRIM (' + r.status + ')');
    return r.json();
  });
  return (j?.Siri?.ServiceDelivery?.StopMonitoringDelivery?.[0]?.MonitoredStopVisit || []).map(v => v.MonitoredVehicleJourney || {});
}
// RER/Transilien : les données sont souvent sur la zone d'arrêt (StopArea) plutôt que sur le quai (StopPoint)
const altRef = ref => { const m = ref.match(/^STIF:StopPoint:Q:(\d+):$/); return m ? `STIF:StopArea:SP:${m[1]}:` : null; };

// Sens de circulation d'un passage (Aller/Retour…) et destination
const dirKey = m => m.DirectionRef?.value || m.DirectionName?.[0]?.value || '';
const destOf = m => m.DestinationName?.[0]?.value || m.MonitoredCall?.DestinationDisplay?.[0]?.value || '';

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
  return { arrivals: rows.slice(0, 2), dests: [...new Set(rows.map(r => r.dest).filter(Boolean))].slice(0, 2), dirs };
}

// Nom, couleurs et logo d'une ligne (open data IDFM, sans clé)
const lineInfo = id => cached('line' + id, 864e5, async () => {
  const u = `${OD}referentiel-des-lignes/records?limit=1&where=${encodeURIComponent(`id_line="${id}"`)}`;
  const r = (await (await fetch(u)).json()).results?.[0] || {};
  return { name: r.shortname_line || id, color: r.colourweb_hexa ? '#' + r.colourweb_hexa : '#667785',
           text: r.textcolourweb_hexa ? '#' + r.textcolourweb_hexa : '#ffffff',
           mode: r.transportmode || '', picto: r.picto?.url || '' };
});

// Recherche d'arrêts par nom (open data IDFM, sans clé)
async function search(q) {
  const u = `${OD}arrets-lignes/records?limit=20&where=${encodeURIComponent(`search(stop_name,"${q.replace(/"/g, '')}")`)}`;
  const j = await (await fetch(u)).json();
  return (j.results || []).map(r => ({
    ref: (/StopPlace|StopArea|zd[ac]/i.test(r.stop_id) || /rail|train|rer/i.test(r.mode) ? 'STIF:StopArea:SP:' : 'STIF:StopPoint:Q:') + String(r.stop_id || '').split(':').pop() + ':',
    line: String(r.id || '').split(':').pop(), name: r.stop_name, lineName: r.shortname,
    mode: r.mode, town: r.nom_commune }));
}

http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://x');
  try {
    if (url.pathname === '/api/config' && req.method === 'GET') { const c = load(); return send(res, 200, { hasKey: !!c.apiKey, stops: c.stops }); }
    if (url.pathname === '/api/config' && req.method === 'PUT') {
      const b = await body(req), c = load();
      if (typeof b.apiKey === 'string') c.apiKey = b.apiKey;
      if (Array.isArray(b.stops)) c.stops = b.stops;
      save(c); return send(res, 200, { ok: true });
    }
    if (url.pathname === '/api/data') {
      const c = load(); if (!c.apiKey) return send(res, 200, { error: 'Pas de clé API' });
      const stops = {}, lines = {};
      await Promise.all(c.stops.map(async s => {
        try { stops[s.uid] = await departures(s, c.apiKey); } catch (e) { stops[s.uid] = { error: e.message }; }
        if (/^\w+$/.test(s.line || '') && !lines[s.line]) lines[s.line] = await lineInfo(s.line).catch(() => null);
      }));
      return send(res, 200, { stops, lines });
    }
    if (url.pathname === '/api/debug') { // diagnostic : http://localhost:3000/api/debug?ref=STIF:StopArea:SP:12345:
      const ref = url.searchParams.get('ref') || '', vs = await visitsOf(ref, load().apiKey);
      return send(res, 200, { ref, visites: vs.length, lignes: [...new Set(vs.map(m => m.LineRef?.value))], sens: [...new Set(vs.map(dirKey))], exemple: vs[0] });
    }
    if (url.pathname === '/api/search') return send(res, 200, await search(url.searchParams.get('q') || ''));
    if (url.pathname === '/') { res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' }); return res.end(fs.readFileSync(path.join(__dirname, 'index.html'))); }
    res.writeHead(404); res.end();
  } catch (e) { send(res, 500, { error: e.message }); }
}).listen(PORT, '127.0.0.1', () => console.log('→ http://localhost:' + PORT));
