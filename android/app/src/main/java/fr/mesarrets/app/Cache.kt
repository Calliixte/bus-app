package fr.mesarrets.app

import java.util.concurrent.ConcurrentHashMap

/**
 * Cache mémoire thread-safe clé -> (timestamp, valeur) avec TTL en millisecondes
 * (équivalent de src/server/cache.js).
 * Économise le quota PRIM (30 s sur les passages) et évite de recharger le
 * référentiel des lignes à chaque rafraîchissement (24 h).
 */
object Cache {
    private data class Entry(val t: Long, val v: Any?)

    private val store = ConcurrentHashMap<String, Entry>()

    @Suppress("UNCHECKED_CAST")
    fun <T> cached(key: String, ttlMs: Long, fn: () -> T): T {
        val now = System.currentTimeMillis()
        val hit = store[key]
        if (hit != null && now - hit.t < ttlMs) {
            return hit.v as T
        }
        val v = fn()
        store[key] = Entry(System.currentTimeMillis(), v)
        return v
    }

    /**
     * Lecture non bloquante d'une entrée déjà en cache (sans appel réseau).
     */
    @Suppress("UNCHECKED_CAST")
    fun <T> peek(key: String, maxAgeMs: Long = Long.MAX_VALUE): T? {
        val hit = store[key] ?: return null
        if (System.currentTimeMillis() - hit.t > maxAgeMs) return null
        return hit.v as? T
    }

    /**
     * Efface uniquement les passages temps réel PRIM (conserve le cache 24 h des couleurs/noms de lignes).
     */
    fun clearPrim() {
        val keysToRemove = store.keys().toList().filter { !it.startsWith("line") }
        for (k in keysToRemove) {
            store.remove(k)
        }
    }

    fun clear() {
        store.clear()
    }
}
