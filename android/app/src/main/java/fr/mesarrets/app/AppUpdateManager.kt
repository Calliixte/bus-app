package fr.mesarrets.app

import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Recherche GitHub au lancement, télécharge via DownloadManager puis ouvre
 * l'installateur Android. Android impose toujours sa confirmation et, au
 * premier essai, l'autorisation « applications inconnues » : aucune installation
 * silencieuse n'est possible pour cette application sideloadée non système.
 */
class AppUpdateManager(private val activity: Activity) {

    private data class AvailableUpdate(val tag: String, val downloadUrl: String)

    private val downloadManager = activity.getSystemService(DownloadManager::class.java)
    private val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var active = false
    private var checkInFlight = false
    private var lastCheckElapsed = 0L
    private var permissionRequestInFlight = false
    private var installLaunched = false

    fun onResume() {
        val returnedFromInstaller = installLaunched
        active = true
        installLaunched = false
        if (returnedFromInstaller || prefs.getString(KEY_STATUS, null) == STATE_INSTALLING) {
            val tag = pendingTag()
            if (tag != null && !UpdateVersion.isNewer(tag, currentVersionName())) {
                clearPendingDownload()
                setStatus(STATE_UP_TO_DATE, "Mise à jour installée · merci !")
            } else if (tag != null) {
                setStatus(STATE_READY, "APK prêt · l’installation a été annulée")
            }
        }
        if (permissionRequestInFlight) {
            permissionRequestInFlight = false
            if (!canRequestPackageInstalls()) {
                markOffered(pendingTag())
                setStatus(STATE_PERMISSION, "Autorisation d’installation requise")
            } else {
                prefs.edit().remove(KEY_OFFERED_TAG).apply()
            }
        }
        if (prefs.getString(KEY_STATUS, null) == STATE_PERMISSION && canRequestPackageInstalls()) {
            prefs.edit().remove(KEY_OFFERED_TAG).apply()
        }
        evaluate()
    }

    fun checkNow() {
        lastCheckElapsed = 0L
        checkLatestReleaseIfDue(force = true)
    }

    fun cancelDownload() {
        val id = prefs.getLong(KEY_DOWNLOAD_ID, NO_DOWNLOAD)
        if (id != NO_DOWNLOAD) {
            downloadManager.remove(id)
            pendingFile()?.delete()
            clearPendingKeys()
            setStatus(STATE_CANCELLED, "Téléchargement annulé")
        }
    }

    fun installDownloadedUpdate() {
        val id = prefs.getLong(KEY_DOWNLOAD_ID, NO_DOWNLOAD)
        val tag = pendingTag()
        if (id == NO_DOWNLOAD || tag == null || !active) return
        activity.runOnUiThread { openInstallerWhenAllowed(id, tag) }
    }

    fun statusJson(): JSONObject = JSONObject().apply {
        put("version", currentVersionName())
        put("state", prefs.getString(KEY_STATUS, STATE_IDLE) ?: STATE_IDLE)
        put("message", prefs.getString(KEY_STATUS_MESSAGE, "") ?: "")
        put("progress", prefs.getInt(KEY_PROGRESS, 0))
        put("tag", prefs.getString(KEY_AVAILABLE_TAG, "") ?: "")
        put("lastCheck", prefs.getLong(KEY_LAST_CHECK, 0L))
    }

    fun onPause() {
        active = false
        handler.removeCallbacksAndMessages(null)
    }

    fun close() {
        onPause()
        executor.shutdown()
    }

    private fun evaluate() {
        if (!active || permissionRequestInFlight) return
        val id = prefs.getLong(KEY_DOWNLOAD_ID, NO_DOWNLOAD)
        val tag = pendingTag()
        if (id != NO_DOWNLOAD && tag != null) {
            if (!UpdateVersion.isNewer(tag, currentVersionName())) {
                clearPendingDownload()
                checkLatestReleaseIfDue()
            } else if (prefs.getString(KEY_STATUS, null) == STATE_READY) {
                return
            } else if (shouldOffer(tag)) {
                monitorDownload(id, tag)
            }
        } else {
            clearPendingKeys()
            checkLatestReleaseIfDue()
        }
    }

    private fun checkLatestReleaseIfDue(force: Boolean = false) {
        if (!active || checkInFlight) return
        val elapsed = SystemClock.elapsedRealtime()
        if (!force && lastCheckElapsed != 0L && elapsed - lastCheckElapsed < RECHECK_INTERVAL_MS) return
        checkInFlight = true
        lastCheckElapsed = elapsed
        setStatus(STATE_CHECKING, "Recherche d’une mise à jour…")
        val currentVersion = currentVersionName()
        executor.execute {
            try {
                val update = fetchLatestRelease(currentVersion)
                activity.runOnUiThread {
                    checkInFlight = false
                    if (active && update != null) {
                        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                        prefs.edit().putString(KEY_AVAILABLE_TAG, update.tag).apply()
                        startDownload(update)
                    } else if (active) {
                        prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
                        setStatus(STATE_UP_TO_DATE, "Application à jour")
                    } else if (update != null) {
                        // Ne pas perdre une release trouvée pendant une courte pause.
                        lastCheckElapsed = 0L
                    }
                }
            } catch (error: Exception) {
                Log.w(TAG, "Recherche de mise à jour impossible", error)
                activity.runOnUiThread {
                    checkInFlight = false
                    if (active) setStatus(STATE_ERROR, "Vérification indisponible · Réessaie")
                }
            }
        }
    }

    private fun fetchLatestRelease(currentVersion: String): AvailableUpdate? {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MesArrets-Android/$currentVersion")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("GitHub HTTP ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val release = JSONObject(body)
            val tag = release.optString("tag_name")
            if (!UpdateVersion.isNewer(tag, currentVersion)) return null
            val expectedAsset = UpdateVersion.assetName(tag) ?: return null
            val assets = release.optJSONArray("assets") ?: return null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                if (asset.optString("name") != expectedAsset) continue
                val url = asset.optString("browser_download_url")
                val expectedPrefix = "$RELEASE_DOWNLOAD_PREFIX$tag/$expectedAsset"
                if (url == expectedPrefix) return AvailableUpdate(tag, url)
            }
            Log.w(TAG, "Asset APK standard absent pour $tag")
            return null
        } finally {
            connection.disconnect()
        }
    }

    private fun startDownload(update: AvailableUpdate) {
        if (!active || !shouldOffer(update.tag)) return
        try {
            val destination = apkFile(update.tag)
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Ancien APK impossible à supprimer")
            }
            val request = DownloadManager.Request(Uri.parse(update.downloadUrl)).apply {
                setTitle("Mes arrêts ${update.tag}")
                setDescription("Téléchargement de la mise à jour")
                setMimeType(APK_MIME)
                setAllowedNetworkTypes(
                    if (ConfigStore.isUpdateWifiOnly(activity)) {
                        DownloadManager.Request.NETWORK_WIFI
                    } else {
                        DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
                    }
                )
                setAllowedOverMetered(!ConfigStore.isUpdateWifiOnly(activity))
                setAllowedOverRoaming(false)
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalFilesDir(
                    activity,
                    Environment.DIRECTORY_DOWNLOADS,
                    destination.name
                )
            }
            val id = downloadManager.enqueue(request)
            prefs.edit()
                .putLong(KEY_DOWNLOAD_ID, id)
                .putString(KEY_TAG, update.tag)
                .putString(KEY_PATH, destination.absolutePath)
                .putString(KEY_AVAILABLE_TAG, update.tag)
                .apply()
            setStatus(STATE_DOWNLOADING, "Téléchargement de ${update.tag}…", 0)
            Toast.makeText(
                activity,
                "Mise à jour ${update.tag} : téléchargement…",
                Toast.LENGTH_LONG
            ).show()
            monitorDownload(id, update.tag)
        } catch (error: Exception) {
            Log.w(TAG, "Téléchargement impossible", error)
            Toast.makeText(activity, "Téléchargement de la mise à jour impossible", Toast.LENGTH_LONG).show()
        }
    }

    private fun monitorDownload(id: Long, tag: String, attempts: Int = 0) {
        if (!active || installLaunched || permissionRequestInFlight || !shouldOffer(tag)) return
        val query = DownloadManager.Query().setFilterById(id)
        val cursor = downloadManager.query(query)
        cursor.use {
            if (!it.moveToFirst()) {
                // DownloadManager peut ne pas encore avoir créé la ligne juste après enqueue().
                if (attempts < DOWNLOAD_QUERY_RETRIES) {
                    handler.postDelayed(
                        { monitorDownload(id, tag, attempts + 1) },
                        DOWNLOAD_POLL_MS
                    )
                } else {
                    clearPendingDownload()
                    setStatus(STATE_ERROR, "Téléchargement indisponible · Réessaie")
                }
                return
            }
            when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    setStatus(STATE_INSTALLING, "Téléchargement terminé · ouverture de l’installateur", 100)
                    openInstallerWhenAllowed(id, tag)
                }
                DownloadManager.STATUS_FAILED -> {
                    val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    Log.w(TAG, "Échec du téléchargement $tag : $reason")
                    clearPendingDownload()
                    setStatus(STATE_ERROR, "Téléchargement échoué · Réessaie")
                    Toast.makeText(activity, "Échec du téléchargement de $tag", Toast.LENGTH_LONG).show()
                }
                else -> {
                    val downloaded = it.getLong(
                        it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    )
                    val total = it.getLong(
                        it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    )
                    val progress = if (total > 0) ((downloaded * 100) / total).toInt() else 0
                    setStatus(STATE_DOWNLOADING, "Téléchargement de $tag…", progress)
                    handler.postDelayed({ monitorDownload(id, tag) }, DOWNLOAD_POLL_MS)
                }
            }
        }
    }

    private fun openInstallerWhenAllowed(id: Long, tag: String) {
        val file = pendingFile()
        if (file == null || !isValidNewApk(file)) {
            Log.w(TAG, "APK téléchargé invalide pour $tag")
            clearPendingDownload()
            Toast.makeText(activity, "APK de mise à jour invalide", Toast.LENGTH_LONG).show()
            return
        }
        if (!canRequestPackageInstalls()) {
            setStatus(STATE_PERMISSION, "Autorisation d’installation requise")
            requestUnknownSourcesPermission()
            return
        }
        val uri = downloadManager.getUriForDownloadedFile(id)
        if (uri == null) {
            Toast.makeText(activity, "APK téléchargé introuvable", Toast.LENGTH_LONG).show()
            return
        }
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            installLaunched = true
            activity.startActivity(install)
            markOffered(tag)
            setStatus(STATE_INSTALLING, "Confirme l’installation dans Android", 100)
        } catch (_: ActivityNotFoundException) {
            installLaunched = false
            setStatus(STATE_ERROR, "Installateur Android introuvable")
            Toast.makeText(activity, "Aucun installateur Android disponible", Toast.LENGTH_LONG).show()
        } catch (error: SecurityException) {
            installLaunched = false
            Log.w(TAG, "Installation refusée par Android", error)
            setStatus(STATE_PERMISSION, "Autorise l’installation pour continuer")
            Toast.makeText(activity, "Autorise l’installation pour continuer", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestUnknownSourcesPermission() {
        try {
            permissionRequestInFlight = true
            Toast.makeText(
                activity,
                "Autorise « Mes arrêts » à installer des applications pour terminer la mise à jour",
                Toast.LENGTH_LONG
            ).show()
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            )
        } catch (error: Exception) {
            permissionRequestInFlight = false
            markOffered(pendingTag())
            Log.w(TAG, "Réglage applications inconnues indisponible", error)
        }
    }

    private fun isValidNewApk(file: File): Boolean {
        if (!file.isFile || file.length() < MIN_APK_BYTES) return false
        val manager = activity.packageManager
        val archive = manager.getPackageArchiveInfo(file.absolutePath, 0) ?: return false
        if (archive.packageName != activity.packageName) return false
        val current = manager.getPackageInfo(activity.packageName, 0)
        val archiveCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode
        } else {
            @Suppress("DEPRECATION") archive.versionCode.toLong()
        }
        val currentCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            current.longVersionCode
        } else {
            @Suppress("DEPRECATION") current.versionCode.toLong()
        }
        return archiveCode > currentCode
    }

    private fun canRequestPackageInstalls(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity.packageManager.canRequestPackageInstalls()

    private fun shouldOffer(tag: String): Boolean {
        if (prefs.getString(KEY_OFFERED_TAG, null) != tag) return true
        return System.currentTimeMillis() - prefs.getLong(KEY_OFFERED_AT, 0L) >= OFFER_INTERVAL_MS
    }

    private fun markOffered(tag: String?) {
        if (tag == null) return
        prefs.edit()
            .putString(KEY_OFFERED_TAG, tag)
            .putLong(KEY_OFFERED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun setStatus(state: String, message: String, progress: Int = 0) {
        prefs.edit()
            .putString(KEY_STATUS, state)
            .putString(KEY_STATUS_MESSAGE, message)
            .putInt(KEY_PROGRESS, progress.coerceIn(0, 100))
            .apply()
    }

    private fun pendingTag(): String? = prefs.getString(KEY_TAG, null)

    private fun pendingFile(): File? {
        val path = prefs.getString(KEY_PATH, null) ?: return null
        return File(path)
    }

    private fun apkFile(tag: String): File {
        val directory = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IllegalStateException("Stockage indisponible")
        return File(directory, "mes-arrets-$tag.apk")
    }

    private fun clearPendingDownload() {
        val id = prefs.getLong(KEY_DOWNLOAD_ID, NO_DOWNLOAD)
        if (id != NO_DOWNLOAD) downloadManager.remove(id)
        pendingFile()?.delete()
        clearPendingKeys()
    }

    private fun clearPendingKeys() {
        prefs.edit()
            .remove(KEY_DOWNLOAD_ID)
            .remove(KEY_TAG)
            .remove(KEY_PATH)
            .apply()
    }

    private fun currentVersionName(): String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"

    companion object {
        private const val TAG = "AppUpdate"
        private const val PREFS = "app_update"
        private const val RELEASE_API =
            "https://api.github.com/repos/Calliixte/bus-app/releases/latest"
        private const val RELEASE_DOWNLOAD_PREFIX =
            "https://github.com/Calliixte/bus-app/releases/download/"
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val KEY_DOWNLOAD_ID = "download_id"
        private const val KEY_TAG = "tag"
        private const val KEY_PATH = "path"
        private const val KEY_OFFERED_TAG = "offered_tag"
        private const val KEY_OFFERED_AT = "offered_at"
        private const val KEY_STATUS = "status"
        private const val KEY_STATUS_MESSAGE = "status_message"
        private const val KEY_PROGRESS = "progress"
        private const val KEY_AVAILABLE_TAG = "available_tag"
        private const val KEY_LAST_CHECK = "last_check"
        private const val STATE_IDLE = "idle"
        private const val STATE_CHECKING = "checking"
        private const val STATE_UP_TO_DATE = "up_to_date"
        private const val STATE_DOWNLOADING = "downloading"
        private const val STATE_INSTALLING = "installing"
        private const val STATE_READY = "ready"
        private const val STATE_PERMISSION = "permission"
        private const val STATE_CANCELLED = "cancelled"
        private const val STATE_ERROR = "error"
        private const val NO_DOWNLOAD = -1L
        private const val MIN_APK_BYTES = 100_000L
        private const val DOWNLOAD_POLL_MS = 1_500L
        private const val DOWNLOAD_QUERY_RETRIES = 10
        private const val RECHECK_INTERVAL_MS = 10 * 60 * 1000L
        private const val OFFER_INTERVAL_MS = 24 * 60 * 60 * 1000L
    }
}
