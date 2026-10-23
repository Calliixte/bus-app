// Table de routage HTTP : une fonction par endpoint, aucune logique métier ici.
// Toute erreur remonte au serveur qui répond 500 { error }.
const fs = require('fs');
const { INDEX_PATH } = require('./constants');
const { sendJson, readJsonBody } = require('./httpUtils');
const { load, save } = require('./configStore');
const { visitsOf, dirKey } = require('./prim');
const { lineInfo, search } = require('./openData');
const { departures } = require('./stops');
const { cached } = require('./cache');

async function getConfig(_req, res) {
  const c = load();
  return sendJson(res, 200, { hasKey: !!c.apiKey, stops: c.stops });
}

async function putConfig(req, res) {
  const b = await readJsonBody(req), c = load();
  if (typeof b.apiKey === 'string') c.apiKey = b.apiKey;
  if (Array.isArray(b.stops)) c.stops = b.stops;
  save(c);
  return sendJson(res, 200, { ok: true });
}

async function getData(_req, res) {
  const c = load();
  if (!c.apiKey) return sendJson(res, 200, { error: 'Pas de clé API' });
  const stops = {}, lines = {};
  await Promise.all(c.stops.map(async s => {
    try { stops[s.uid] = await departures(s, c.apiKey); } catch (e) { stops[s.uid] = { error: e.message }; }
  }));
  const ids = [...new Set(c.stops.map(s => s.line).filter(l => /^\w+$/.test(l || '')))];
  await Promise.all(ids.map(async id => { lines[id] = await lineInfo(id).catch(() => null); }));
  return sendJson(res, 200, { stops, lines });
}

// Diagnostic : http://localhost:3000/api/debug?ref=STIF:StopArea:SP:12345:
async function getDebug(req, res, url) {
  const ref = url.searchParams.get('ref') || '', vs = await visitsOf(ref, load().apiKey);
  return sendJson(res, 200, { ref, visites: vs.length, lignes: [...new Set(vs.map(m => m.LineRef?.value))], sens: [...new Set(vs.map(dirKey))], exemple: vs[0] });
}

async function getSearch(_req, res, url) {
  const q = String(url.searchParams.get('q') || '');
  if (!q.trim() || q.trim().length < 3 || q.trim().length > 50) return sendJson(res, 200, []);
  let flat;
  try { flat = await search(q); }
  catch { return sendJson(res, 200, []); }
  // Regroupe par (arrêt, ligne) : chaque groupe = une ligne, chaque partie = un quai/sens.
  const groups = [];
  const seen = new Map();
  for (const r of flat) {
    const k = r.name + '|' + r.line;
    if (!seen.has(k)) {
      seen.set(k, groups.length);
      groups.push({ name: r.name, line: r.line, lineName: r.lineName, mode: r.mode, town: r.town, parts: [] });
    }
    const g = groups[seen.get(k)];
    if (!g.parts.some(p => p.ref === r.ref)) g.parts.push({ ref: r.ref, stopCode: r.stopCode, dirs: [], dests: [] });
  }
  // Logo du mode/ligne pour l'interface de recherche (cache 24 h via lineInfo).
  const ids = [...new Set(groups.map(g => g.line).filter(l => /^\w+$/.test(l || '')))];
  const infos = {};
  await Promise.all(ids.map(async id => { try { infos[id] = await lineInfo(id); } catch { /* sans logo */ } }));
  for (const g of groups) {
    const li = infos[g.line] || {};
    g.color = li.color || null; g.text = li.text || null; g.picto = li.picto || null;
    if (li.mode) g.lineMode = li.mode;
  }
  // Ordre de priorité : RER/trains > Métro > Tram > Bus > autres.
  const prio = m => { m = String(m || '').toLowerCase();
    if (/rapid|rer|rail|train/.test(m)) return 0;
    if (/metro/.test(m)) return 1;
    if (/tram/.test(m)) return 2;
    if (/bus/.test(m)) return 3;
    return 4; };
  groups.sort((a, b) => prio(a.lineMode || a.mode) - prio(b.lineMode || b.mode));
  // Précise la direction de chaque partie via les destinations temps réel PRIM (si clé dispo).
  // Plafonné à 6 parties + cache 60 s (y compris vide/erreur) pour protéger le quota.
  const key = load().apiKey;
  if (key) {
    const jobs = [];
    for (const g of groups) for (const p of g.parts) jobs.push({ g, p });
    await Promise.all(jobs.slice(0, 6).map(async ({ g, p }) => {
      try {
        const d = await cached('dirs|' + p.ref + '|' + g.line, 60000, async () => {
          try { const r = await departures({ ref: p.ref, line: g.line }, key); return { dirs: r.dirs || [], dests: r.dests || [], byDir: r.byDir || [] }; }
          catch { return { dirs: [], dests: [], byDir: [] }; }
        });
        p.dirs = d.dirs; p.dests = d.dests; p.byDir = d.byDir;
      } catch { /* garde le libellé quai */ }
    }));
  }
  return sendJson(res, 200, groups);
}

function getIndex(_req, res) {
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  return res.end(fs.readFileSync(INDEX_PATH));
}

// Retourne true si la requête a été prise en charge, false sinon (404).
async function handleRequest(req, res, url) {
  if (url.pathname === '/api/config' && req.method === 'GET') return getConfig(req, res), true;
  if (url.pathname === '/api/config' && req.method === 'PUT') return await putConfig(req, res), true;
  if (url.pathname === '/api/data') return await getData(req, res), true;
  if (url.pathname === '/api/debug') return await getDebug(req, res, url), true;
  if (url.pathname === '/api/search') return await getSearch(req, res, url), true;
  if (url.pathname === '/') return getIndex(req, res), true;
  return false;
}

module.exports = { handleRequest };
