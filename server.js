// Point d'entrée : serveur local sans dépendance (Node 18+). Lance : node server.js
// Agencement : le câblage HTTP vit ici, la config dans configStore,
// les appels PRIM/open data dans prim.js et openData.js, la logique des
// passages dans stops.js, les endpoints dans routes.js.
const http = require('http');
const { PORT } = require('./src/server/constants');
const { sendJson } = require('./src/server/httpUtils');
const { handleRequest } = require('./src/server/routes');
const HOST = process.env.HOST || '127.0.0.1';

http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://x');
  try {
    if (await handleRequest(req, res, url)) return;
    res.writeHead(404); res.end();
  } catch (e) { sendJson(res, 500, { error: e.message }); }
}).listen(PORT, HOST, () => console.log('→ http://localhost:' + PORT));
