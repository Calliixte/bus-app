// Petit cache mémoire clé -> { t, v } avec TTL en millisecondes.
// Sert à économiser le quota PRIM (30 s sur les passages) et à éviter de
// recharger le référentiel des lignes à chaque requête (24 h).
const store = new Map();

async function cached(key, ttlMs, fn) {
  const hit = store.get(key);
  if (hit && Date.now() - hit.t < ttlMs) return hit.v;
  const v = await fn();
  store.set(key, { t: Date.now(), v });
  return v;
}

module.exports = { cached };
