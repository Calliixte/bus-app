// Utilitaires HTTP génériques (sans dépendance) : envoi JSON et lecture du corps.
function sendJson(res, code, o) {
  res.writeHead(code, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(o));
}

function readJsonBody(req) {
  return new Promise(resolve => {
    let s = '';
    req.on('data', c => { s += c; });
    req.on('end', () => {
      try { resolve(JSON.parse(s || '{}')); }
      catch { resolve({}); }
    });
  });
}

module.exports = { sendJson, readJsonBody };
