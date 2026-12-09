package fr.mesarrets.app

/** Versions de release GitHub au format vX.Y.Z, comparées numériquement. */
object UpdateVersion {
    private val pattern = Regex("^v(\\d+)\\.(\\d+)\\.(\\d+)$")

    private fun parts(tag: String): IntArray? {
        val match = pattern.matchEntire(tag.trim()) ?: return null
        return try {
            intArrayOf(
                match.groupValues[1].toInt(),
                match.groupValues[2].toInt(),
                match.groupValues[3].toInt()
            )
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun isNewer(candidateTag: String, currentVersionName: String): Boolean {
        val candidate = parts(candidateTag) ?: return false
        val current = parts("v" + currentVersionName.removePrefix("v")) ?: return false
        for (index in 0 until 3) {
            if (candidate[index] != current[index]) return candidate[index] > current[index]
        }
        return false
    }

    fun assetName(tag: String): String? =
        if (parts(tag) == null) null else "mes-arrets-standard-${tag.trim()}.apk"
}
