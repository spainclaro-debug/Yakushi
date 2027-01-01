package dev.spainclaro.tanoshi.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.util.Base64
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.spainclaro.tanoshi.MainActivity
import dev.spainclaro.tanoshi.R
import dev.spainclaro.tanoshi.extensions.ExtensionManager
import dev.spainclaro.tanoshi.server.TanhoshiService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Bridge exposed to the embedded Tanoshi web UI as `window.TanoshiApp`.
 *
 * The web UI is served from the loopback server and cannot reach Android APIs
 * on its own. The backup/restore page uses this bridge to save a backup file in
 * the phone's Downloads folder and to install missing sources through the app's
 * extension catalog (which restarts the server so the new plugins load).
 */
class WebAppBridge(
    context: Context,
    private val webViewProvider: () -> WebView?,
) {
    private val appContext: Context = context.applicationContext

    /** True only while the top-level page is the local server. */
    @Volatile
    var trusted = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pdfJobs = ConcurrentHashMap<String, AtomicBoolean>()
    private val notificationIds = AtomicInteger(2000)

    /**
     * Shows a native Android notification for the web UI. Browser Notification
     * API is unavailable in Android WebView / insecure LAN origins, so the
     * notification test and chapter-update alerts call this bridge instead.
     */
    @JavascriptInterface
    fun showNotification(title: String, body: String): Boolean {
        if (!trusted) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(appContext, android.Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "yakushi_updates"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Yakushi updates",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "New chapter and test notifications from Yakushi."
                    },
                )
            }
            val intent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.yakushi_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(appContext).notify(notificationIds.incrementAndGet(), notification)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Could not show notification", t)
            false
        }
    }

    @JavascriptInterface
    fun haptic(): Boolean {
        if (!trusted) return false
        return try {
            val vibrator = appContext.getSystemService(Vibrator::class.java)
            vibrator?.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
            vibrator != null
        } catch (t: Throwable) {
            false
        }
    }

    @JavascriptInterface
    fun isSystemDark(): Boolean =
        (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /**
     * Writes the backup JSON to the shared Downloads folder (MediaStore on
     * Android 10+, the app's external Downloads folder on older releases) and
     * returns `OK|<location>` or `ERROR|<message>`.
     */
    @JavascriptInterface
    fun saveBackup(fileName: String, json: String): String {
        if (!trusted) return ""
        val safeName = sanitizeFileName(fileName)
        return try {
            val location = writeToDownloads(safeName, json)
            Log.i(TAG, "Saved backup to $location")
            "OK|$location"
        } catch (t: Throwable) {
            Log.w(TAG, "Could not save the backup", t)
            "ERROR|${t.message ?: "unknown error"}"
        }
    }

    /** Saves arbitrary exported bytes (e.g. a PDF) to Downloads. */
    @JavascriptInterface
    fun saveFile(fileName: String, mimeType: String, base64: String): String {
        if (!trusted) return ""
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val safeName = sanitizeFileName(fileName)
            // JPG chapters are stored under /sdcard/yakushi, so keep exports
            // next to them instead of mixing them into Downloads.
            val exportDir = File(Environment.getExternalStorageDirectory(), "yakushi")
            val location = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Environment.isExternalStorageManager()) {
                    if (!exportDir.isDirectory) exportDir.mkdirs()
                    val file = File(exportDir, safeName)
                    file.writeBytes(bytes)
                    file.absolutePath
                } else {
                    writeBytesToDownloads(safeName, mimeType, bytes)
                }
            } else {
                if (!exportDir.isDirectory) exportDir.mkdirs()
                val file = File(exportDir, safeName)
                file.writeBytes(bytes)
                file.absolutePath
            }
            "OK|$location"
        } catch (t: Throwable) {
            Log.w(TAG, "Could not save file", t)
            "ERROR|${t.message ?: "unknown error"}"
        }
    }

    /**
     * Builds one PDF from absolute image URLs and saves it next to the JPG
     * downloads in /sdcard/yakushi. Returns immediately; completion is sent
     * back to the web UI as the `yakushi-pdf-done` DOM event.
     */
    @JavascriptInterface
    fun savePdfFromUrls(fileName: String, urlsJson: String): String {
        if (!trusted) return ""
        return try {
            val urls = JSONArray(urlsJson).let { array ->
                (0 until array.length()).map { array.getString(it) }
            }
            if (urls.isEmpty()) return "ERROR|No pages to export"
            val cancel = AtomicBoolean(false)
            pdfJobs[fileName] = cancel
            scope.launch {
                var temp: File? = null
                try {
                    val safeName = sanitizeFileName(fileName)
                    val exportDir = File(
                        Environment.getExternalStorageDirectory(),
                        "yakushi",
                    )
                    val canWriteDirectly = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                        Environment.isExternalStorageManager()
                    val directory = if (canWriteDirectly) {
                        if (!exportDir.isDirectory) exportDir.mkdirs()
                        exportDir
                    } else {
                        appContext.cacheDir
                    }
                    temp = File(directory, ".$safeName.${UUID.randomUUID()}.tmp")
                    FileOutputStream(temp).use { output ->
                        val writer = PdfStreamWriter(output)
                        dispatchPdfProgress(fileName, 0, urls.size)
                        urls.forEachIndexed { index, rawUrl ->
                            if (cancel.get()) error("Cancelled")
                            val bitmap = runCatching { downloadBitmap(rawUrl) }
                                .getOrNull()
                                ?: error("Could not download page ${index + 1}")
                            try {
                                if (cancel.get()) error("Cancelled")
                                val jpeg = ByteArrayOutputStream().use { bytes ->
                                    if (!bitmap.compress(CompressFormat.JPEG, 86, bytes)) {
                                        error("Could not encode page ${index + 1}")
                                    }
                                    bytes.toByteArray()
                                }
                                writer.addJpegPage(jpeg, bitmap.width, bitmap.height)
                            } finally {
                                bitmap.recycle()
                            }
                            dispatchPdfProgress(fileName, index + 1, urls.size)
                        }
                        if (cancel.get()) error("Cancelled")
                        writer.finish()
                    }
                    if (cancel.get()) error("Cancelled")
                    val location = if (canWriteDirectly) {
                        val target = File(exportDir, safeName)
                        if (target.exists()) target.delete()
                        val file = temp
                        if (file == null || !file.renameTo(target)) {
                            file?.copyTo(target, overwrite = true)
                            file?.delete()
                        }
                        target.absolutePath
                    } else {
                        val saved = writeBytesToDownloads(
                            safeName,
                            "application/pdf",
                            temp.readBytes(),
                        )
                        temp.delete()
                        saved
                    }
                    temp = null
                    dispatchPdfResult(true, location, null, fileName)
                } catch (t: Throwable) {
                    val cancelled = t.message == "Cancelled" || cancel.get()
                    if (!cancelled) Log.w(TAG, "Could not export PDF", t)
                    dispatchPdfResult(
                        false,
                        null,
                        if (cancelled) "Cancelled" else (t.message ?: "unknown error"),
                        fileName,
                    )
                } finally {
                    temp?.delete()
                    pdfJobs.remove(fileName)
                }
            }
            "OK|started"
        } catch (t: Throwable) {
            pdfJobs.remove(fileName)
            Log.w(TAG, "Could not start PDF export", t)
            "ERROR|${t.message ?: "unknown error"}"
        }
    }

    @JavascriptInterface
    fun cancelPdfExport(fileName: String): String {
        if (!trusted) return ""
        pdfJobs[fileName]?.set(true)
        return "OK"
    }

    private fun downloadBitmap(rawUrl: String): Bitmap? {
        val url = runCatching { URI.create(rawUrl).toURL() }.getOrNull() ?: return null
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 20_000
                connection.readTimeout = 120_000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "Yakushi-Server-Android")
                val status = connection.responseCode
                if (status !in 200..299) error("HTTP $status")
                return connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } catch (t: Throwable) {
                lastError = t
                if (attempt < 2) Thread.sleep(750L * (attempt + 1))
            } finally {
                runCatching { connection.disconnect() }
            }
        }
        Log.w(TAG, "page image download failed: $rawUrl", lastError)
        return null
    }

    private fun dispatchPdfProgress(fileName: String, current: Int, total: Int) {
        val view = webViewProvider() ?: return
        val detail = JSONObject().apply {
            put("name", fileName)
            put("current", current)
            put("total", total)
        }
        val script = "window.dispatchEvent(new CustomEvent('yakushi-pdf-progress',{detail:$detail}));"
        view.post { runCatching { view.evaluateJavascript(script, null) } }
    }

    private fun dispatchPdfResult(ok: Boolean, path: String?, error: String?, fileName: String) {
        val view = webViewProvider() ?: return
        val detail = JSONObject().apply {
            put("ok", ok)
            put("name", fileName)
            if (path != null) put("path", path) else put("error", error ?: "unknown error")
        }
        val script = "window.dispatchEvent(new CustomEvent('yakushi-pdf-done',{detail:$detail}));"
        view.post { runCatching { view.evaluateJavascript(script, null) } }
    }

    /**
     * Installs the extensions named in [sourcesJson] (`[{"id":1,"name":"..."}]`).
     * Matching uses the extension catalog's display/name fields. When anything
     * was installed the server is restarted so the plugins are loaded.
     */
    @JavascriptInterface
    fun installExtensions(sourcesJson: String) {
        if (!trusted) return
        scope.launch {
            val manager = ExtensionManager(appContext)
            val requested = runCatching { JSONArray(sourcesJson) }.getOrDefault(JSONArray())
            val requestedNames = (0 until requested.length()).mapNotNull { index ->
                requested.optJSONObject(index)
                    ?.optString("name")
                    ?.takeIf { it.isNotBlank() }
            }.distinct()
            if (requestedNames.isEmpty()) {
                return@launch
            }

            val installed = ArrayList<String>()
            val failed = ArrayList<String>()
            val catalog = runCatching { manager.fetchCatalogs() }.getOrNull()
            if (catalog == null) {
                dispatch(installed, requestedNames)
                return@launch
            }

            for (name in requestedNames) {
                val wanted = normalizeSourceName(name)
                val entry = catalog.entries.firstOrNull {
                    normalizeSourceName(it.name) == wanted ||
                        normalizeSourceName(it.displayName) == wanted
                }
                if (entry == null) {
                    failed.add(name)
                    continue
                }
                val result = manager.install(entry) { _, _ -> }
                result.fold(
                    onSuccess = { installed.add(entry.displayName) },
                    onFailure = {
                        Log.w(TAG, "Could not install ${entry.displayName}", it)
                        failed.add(entry.displayName)
                    },
                )
            }

            if (installed.isNotEmpty()) {
                runCatching { TanhoshiService.restart(appContext) }
                    .onFailure { Log.w(TAG, "Could not restart the server after installs", it) }
            }
            dispatch(installed, failed)
        }
    }

    private fun dispatch(installed: List<String>, failed: List<String>) {
        val detail = JSONObject().apply {
            put("installed", JSONArray(installed))
            put("failed", JSONArray(failed))
        }
        val script =
            "window.dispatchEvent(new CustomEvent('tanoshi-extensions-changed',{detail:$detail}));"
        val view = webViewProvider() ?: return
        view.post {
            runCatching { view.evaluateJavascript(script, null) }
        }
    }

    private fun writeToDownloads(name: String, json: String): String =
        writeBytesToDownloads(name, MIME_TYPE, json.toByteArray(Charsets.UTF_8))

    private fun writeBytesToDownloads(name: String, mimeType: String, bytes: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = resolver.insert(collection, values)
                ?: error("could not create the download entry")
            try {
                resolver.openOutputStream(uri)?.use { stream ->
                    stream.write(bytes)
                } ?: error("could not open the download file")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            return "${Environment.DIRECTORY_DOWNLOADS}/$name"
        }

        // Android 7-9: no scoped MediaStore.Downloads yet and writing the shared
        // Downloads folder would need the storage permission; the app's external
        // downloads folder is visible from a file manager without it.
        val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        if (!directory.isDirectory && !directory.mkdirs()) {
            error("could not create the download folder")
        }
        val file = File(directory, name)
        file.writeBytes(bytes)
        return file.absolutePath
    }

    private fun sanitizeFileName(name: String): String {
        // Keep spaces so exported files match the manga title, e.g.
        // "Eleceed ch-1 to 5.pdf", while removing path separators.
        val cleaned = name.replace(Regex("[^A-Za-z0-9 ._-]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('_', '.')
        return if (cleaned.isBlank()) "tanoshi-backup.json" else cleaned
    }

    private fun normalizeSourceName(name: String): String =
        name.lowercase(Locale.US).filter { it.isLetterOrDigit() }

    private companion object {
        const val TAG = "WebAppBridge"
        const val MIME_TYPE = "application/json"
    }
}
