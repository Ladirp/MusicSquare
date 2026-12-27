package cz.musicsquare.update

import cz.musicsquare.R
import cz.musicsquare.str

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import cz.musicsquare.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Novější verze nalezená na GitHubu. */
data class UpdateInfo(val versionCode: Int, val versionName: String, val apkUrl: String)

sealed interface DownloadState {
    data class Running(val fraction: Float?) : DownloadState
    data object Done : DownloadState
    data object Failed : DownloadState
}

enum class InstallResult { Started, NeedsPermission, Failed }

/**
 * Kontrola aktualizací přes průběžné vydání na GitHubu (BuildConfig.UPDATE_TAG).
 * Číslo verze se čte z poznámek k vydání (řádek "versionCode=N", zapisuje ho workflow).
 */
object AppUpdater {
    private const val APK_MIME = "application/vnd.android.package-archive"
    private const val FILE_NAME = "MusicSquare-update.apk"
    private const val MAX_JSON_BYTES = 512 * 1024
    private val versionCodeRegex = Regex("""versionCode\s*[:=]\s*(\d+)""")
    private val versionNameRegex = Regex("""versionName\s*[:=]\s*([\w.\-]+)""")

    // Proces aplikace často přežije zavření okna (běží v něm přehrávací služba),
    // proto se kontroluje při každém otevření, nejvýš jednou za CHECK_INTERVAL_MS.
    private const val CHECK_INTERVAL_MS = 2 * 60_000L
    private var lastSuccessfulCheck = 0L
    private var cached: UpdateInfo? = null

    /** Verze, kterou uživatel odmítl tlačítkem Později (do dalšího spuštění procesu). */
    private var dismissedCode = -1

    fun dismiss(info: UpdateInfo) {
        dismissedCode = info.versionCode
    }

    /** Zkontroluje GitHub (s krátkou mezipamětí); vrací novější verzi, nebo null. */
    suspend fun check(): UpdateInfo? {
        val now = System.currentTimeMillis()
        if (lastSuccessfulCheck == 0L || now - lastSuccessfulCheck > CHECK_INTERVAL_MS) {
            val result = fetchLatest()
            // Neúspěšný dotaz (bez sítě) se neukládá, zkusí se při dalším otevření znovu.
            if (result.isSuccess) {
                cached = result.getOrNull()
                lastSuccessfulCheck = now
            }
        }
        return cached?.takeIf { it.versionCode != dismissedCode }
    }

    private suspend fun fetchLatest(): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val tag = URLEncoder.encode(BuildConfig.UPDATE_TAG, "UTF-8")
            val url = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/$tag")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MusicSquare-Android")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) error("HTTP ${conn.responseCode}")
                val raw = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_JSON_BYTES) error("Release response too large")
                        out.write(buf, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
                val json = JSONObject(raw)
                val body = json.optString("body")
                val code = versionCodeRegex.find(body)?.groupValues?.get(1)?.toIntOrNull()
                    ?: return@runCatching null
                if (code <= BuildConfig.VERSION_CODE) return@runCatching null
                val assets = json.optJSONArray("assets") ?: return@runCatching null
                val apkUrl = (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    ?.optString("browser_download_url")
                    ?.trim()
                    ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                    ?: return@runCatching null
                val name = versionNameRegex.find(body)?.groupValues?.get(1) ?: "build $code"
                UpdateInfo(code, name, apkUrl)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun apkFile(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FILE_NAME)

    /** Spustí stahování APK přes systémový DownloadManager, vrací id stahování. */
    fun startDownload(context: Context, info: UpdateInfo): Long {
        require(info.apkUrl.startsWith("https://", ignoreCase = true)) { "Update URL must use HTTPS" }
        apkFile(context).delete()
        val request = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("SquarePlayer ${info.versionName}")
            .setDescription(str(R.string.upd_notif_desc))
            .setMimeType(APK_MIME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, FILE_NAME)
        return context.getSystemService(DownloadManager::class.java).enqueue(request)
    }

    fun downloadState(context: Context, id: Long): DownloadState {
        val dm = context.getSystemService(DownloadManager::class.java)
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return DownloadState.Failed
            return when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done
                DownloadManager.STATUS_FAILED -> DownloadState.Failed
                else -> {
                    val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    DownloadState.Running(if (total > 0) done.toFloat() / total else null)
                }
            }
        }
        return DownloadState.Failed
    }

    /** Předá stažené APK systémovému instalátoru (případně nejdřív otevře povolení instalace). */
    fun install(context: Context): InstallResult {
        val file = apkFile(context)
        if (!file.exists()) return InstallResult.Failed
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return InstallResult.NeedsPermission
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { context.startActivity(intent) }.isSuccess) InstallResult.Started
        else InstallResult.Failed
    }
}
