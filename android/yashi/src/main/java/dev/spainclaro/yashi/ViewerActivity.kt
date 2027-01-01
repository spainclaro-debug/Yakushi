package dev.spainclaro.yashi

import android.app.Activity
import android.content.ContentValues
import android.content.res.Configuration
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean
import java.net.URI
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/**
 * Full-screen, edge-to-edge viewer for a Yakushi server.
 *
 * Deliberately a plain Activity with a plain default WebView, no Compose wrapper
 * and no injected CSS/JS. The entire display is used (system bars hidden), so
 * there is no browser/Custom Tabs toolbar; the system Back gesture/button
 * returns to Yashi.
 */
class ViewerActivity : Activity() {
    private lateinit var webView: WebView
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pendingSaveContent: String? = null
    private var pendingSaveBytes: ByteArray? = null
    @Volatile private var lastPdfName: String = "manga-export.pdf"
    private val pdfCancelled = AtomicBoolean(false)
    @Volatile private var webViewUserAgent: String = "Yashi-Android"
    private val libraryTabFix: String by lazy {
        runCatching {
            assets.open("library_tab_url.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) {
            finish()
            return
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            clearCache(true)
            if (Build.VERSION.SDK_INT >= 33) {
                settings.setAlgorithmicDarkeningAllowed(false)
            }
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewUserAgent = settings.userAgentString
                ?.takeIf { it.isNotBlank() }
                ?: "Yashi-Android"
            addJavascriptInterface(BackupBridge(), "YashiAndroid")
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView?,
                    callback: ValueCallback<Array<Uri>>?,
                    params: FileChooserParams?,
                ): Boolean {
                    fileChooserCallback?.onReceiveValue(null)
                    fileChooserCallback = callback
                    if (callback == null) return false
                    val rawAccept = params?.acceptTypes
                        ?.firstOrNull { it.isNotBlank() && it != "*/*" }
                    val accept = rawAccept?.takeIf { it.contains('/') } ?: "*/*"
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = accept
                        if (params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        }
                    }
                    return try {
                        startActivityForResult(
                            Intent.createChooser(intent, "Select file"),
                            FILE_CHOOSER_REQUEST,
                        )
                        true
                    } catch (t: RuntimeException) {
                        fileChooserCallback = null
                        callback.onReceiveValue(null)
                        false
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(DOWNLOAD_BRIDGE_JS, null)
                    if (libraryTabFix.isNotEmpty()) {
                        view?.evaluateJavascript(libraryTabFix, null)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    super.onReceivedError(view, request, error)
                    // Keep the browser-level error page; system Back still
                    // returns to Yashi.
                }
            }
            loadUrl(url)
        }
        root.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        setContentView(root)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == SAVE_DOCUMENT_REQUEST) {
            val content = pendingSaveContent
            val bytes = pendingSaveBytes
            pendingSaveContent = null
            pendingSaveBytes = null
            if (resultCode == RESULT_OK && data?.data != null && (content != null || bytes != null)) {
                val uri = data.data!!
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        if (bytes != null) output.write(bytes) else output.write(content!!.toByteArray(Charsets.UTF_8))
                    } ?: error("could not open the selected file")
                }.onSuccess {
                    Toast.makeText(this, "File saved", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    Toast.makeText(
                        this,
                        "Could not save file: ${error.message ?: "unknown error"}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            return
        }
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val callback = fileChooserCallback
            fileChooserCallback = null
            if (resultCode == RESULT_OK && data != null) {
                val clip = data.clipData
                val uris = if (clip != null && clip.itemCount > 0) {
                    Array(clip.itemCount) { index -> clip.getItemAt(index).uri }
                } else {
                    data.data?.let { arrayOf(it) }
                }
                callback?.onReceiveValue(uris)
            } else {
                callback?.onReceiveValue(null)
            }
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        pdfCancelled.set(true)
        fileChooserCallback?.onReceiveValue(null)
        fileChooserCallback = null
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    /** Receives a backup Blob's contents from the web UI and saves it via SAF. */
    inner class BackupBridge {
        @JavascriptInterface
        fun saveText(fileName: String?, content: String?) {
            if (content == null) return
            runOnUiThread {
                pendingSaveContent = content
                val name = fileName
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "yakushi-backup.json"
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, name)
                }
                try {
                    startActivityForResult(intent, SAVE_DOCUMENT_REQUEST)
                } catch (t: RuntimeException) {
                    pendingSaveContent = null
                    Toast.makeText(
                        this@ViewerActivity,
                        "Could not open the save picker",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun savePdfFromUrls(fileName: String?, urlsJson: String?): String {
            return try {
                val urls = JSONArray(urlsJson ?: "[]").let { array ->
                    (0 until array.length()).map { array.getString(it) }
                }
                if (urls.isEmpty()) return "ERROR|No pages to export"
                val name = fileName
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "manga-export.pdf"
                pdfCancelled.set(false)
                runOnUiThread {
                    lastPdfName = name
                    Thread { generatePdfToDownloads(name, urls) }.start()
                }
                "OK|started"
            } catch (t: Throwable) {
                "ERROR|${t.message ?: "unknown error"}"
            }
        }

        @JavascriptInterface
        fun haptic() {
            try {
                getSystemService(Vibrator::class.java)?.vibrate(
                    VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } catch (_: Throwable) {
            }
        }

        @JavascriptInterface
        fun isSystemDark(): Boolean =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        @JavascriptInterface
        fun cancelPdfExport() {
            pdfCancelled.set(true)
        }

        @JavascriptInterface
        fun saveBinary(base64: String?, fileName: String?, mimeType: String?) {
            if (base64 == null) return
            val bytes = runCatching { android.util.Base64.decode(base64, android.util.Base64.DEFAULT) }
                .getOrNull() ?: return
            runOnUiThread {
                pendingSaveBytes = bytes
                pendingSaveContent = null
                val name = fileName
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "yakushi-export.pdf"
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, name)
                    val exportDir = File(Environment.getExternalStorageDirectory(), "yakushi")
                    if (exportDir.isDirectory) {
                        runCatching {
                            putExtra(
                                DocumentsContract.EXTRA_INITIAL_URI,
                                DocumentsContract.buildDocumentUri(
                                    "com.android.externalstorage.documents",
                                    "primary:yakushi",
                                ),
                            )
                        }
                    }
                }
                try {
                    startActivityForResult(intent, SAVE_DOCUMENT_REQUEST)
                } catch (t: RuntimeException) {
                    pendingSaveBytes = null
                    Toast.makeText(
                        this@ViewerActivity,
                        "Could not open the save picker",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    private fun generatePdfToDownloads(fileName: String, urls: List<String>) {
        val temp = File(cacheDir, "pdf-export.tmp")
        try {
            FileOutputStream(temp).use { output ->
                val writer = PdfStreamWriter(output)
                dispatchPdfProgress(0, urls.size)
                urls.forEachIndexed { index, url ->
                    if (pdfCancelled.get()) error("Cancelled")
                    val bitmap = runCatching { downloadBitmap(url) }
                        .getOrNull()
                        ?: error("Could not download page ${index + 1}")
                    try {
                        if (pdfCancelled.get()) error("Cancelled")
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
                    dispatchPdfProgress(index + 1, urls.size)
                }
                if (pdfCancelled.get()) error("Cancelled")
                writer.finish()
            }
            if (pdfCancelled.get()) error("Cancelled")
            // Save directly into the public Downloads collection; no
            // ACTION_CREATE_DOCUMENT and no location/overwrite prompt.
            val location = savePdfToDownloads(fileName, temp)
            runOnUiThread {
                Toast.makeText(this, "PDF saved to $location", Toast.LENGTH_SHORT).show()
            }
            dispatchPdfResult(true, location)
        } catch (t: Throwable) {
            val cancelled = t.message == "Cancelled" || pdfCancelled.get()
            if (!cancelled) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Could not create PDF: ${t.message ?: "unknown error"}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            dispatchPdfResult(false, if (cancelled) "Cancelled" else (t.message ?: "unknown error"))
        } finally {
            temp.delete()
            pdfCancelled.set(false)
        }
    }

    private fun savePdfToDownloads(fileName: String, source: File): String {
        val safeName = fileName.replace(Regex("[^A-Za-z0-9 ._-]"), "_").trim('_', '.')
            .ifBlank { "manga-export.pdf" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = contentResolver.insert(collection, values)
                ?: error("Could not create the Downloads entry")
            try {
                contentResolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                } ?: error("Could not open the Downloads file")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                runCatching { contentResolver.delete(uri, null, null) }
                throw t
            }
            return "${Environment.DIRECTORY_DOWNLOADS}/$safeName"
        }
        val directory = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: cacheDir
        if (!directory.isDirectory) directory.mkdirs()
        val target = File(directory, safeName)
        source.copyTo(target, overwrite = true)
        return target.absolutePath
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
                connection.setRequestProperty("User-Agent", webViewUserAgent)
                val cookies = runCatching { CookieManager.getInstance().getCookie(rawUrl) }.getOrNull()
                if (!cookies.isNullOrBlank()) {
                    connection.setRequestProperty("Cookie", cookies)
                }
                val status = connection.responseCode
                if (status !in 200..299) error("HTTP $status")
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.isEmpty()) error("Empty image")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Invalid image")
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 2400 || bounds.outHeight / sampleSize > 2400) {
                    sampleSize *= 2
                }
                return BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize },
                )
            } catch (t: Throwable) {
                lastError = t
                if (attempt < 2) Thread.sleep(750L * (attempt + 1))
            } finally {
                runCatching { connection.disconnect() }
            }
        }
        android.util.Log.w("YashiPdf", "page image download failed: $rawUrl", lastError)
        return null
    }

    private fun dispatchPdfProgress(current: Int, total: Int) {
        if (!::webView.isInitialized) return
        val detail = JSONObject().apply {
            put("name", lastPdfName)
            put("current", current)
            put("total", total)
        }
        val script = "window.dispatchEvent(new CustomEvent('yakushi-pdf-progress',{detail:$detail}));"
        webView.post {
            if (!isFinishing && !isDestroyed) {
                runCatching { webView.evaluateJavascript(script, null) }
            }
        }
    }

    private fun dispatchPdfResult(ok: Boolean, detail: String) {
        if (!::webView.isInitialized) return
        val payload = JSONObject().apply {
            put("ok", ok)
            put("name", lastPdfName)
            if (ok) put("path", detail) else put("error", detail)
        }
        val script = "window.dispatchEvent(new CustomEvent('yakushi-pdf-done',{detail:$payload}));"
        webView.post {
            if (!isFinishing && !isDestroyed) {
                runCatching { webView.evaluateJavascript(script, null) }
            }
        }
    }

    companion object {
        private const val FILE_CHOOSER_REQUEST = 4201
        private const val SAVE_DOCUMENT_REQUEST = 4202
        const val EXTRA_URL = "dev.spainclaro.yashi.extra.VIEWER_URL"

        private val DOWNLOAD_BRIDGE_JS = """
            (function () {
              if (window.__yashiDownloadBridge) return;
              window.__yashiDownloadBridge = true;
              document.addEventListener('click', function (event) {
                var anchor = event.target && event.target.closest
                  ? event.target.closest('a[download]')
                  : null;
                if (!anchor) return;
                var href = anchor.href || '';
                if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return;
                event.preventDefault();
                event.stopPropagation();
                fetch(href)
                  .then(function (response) { return response.blob(); })
                  .then(function (blob) {
                    var name = anchor.getAttribute('download') || 'yakushi-download';
                    var type = (blob && blob.type) || '';
                    if (/json|text/i.test(type)) {
                      return blob.text().then(function (text) {
                        if (window.YashiAndroid && window.YashiAndroid.saveText) {
                          window.YashiAndroid.saveText(name, text);
                        }
                      });
                    }
                    return new Promise(function (resolve, reject) {
                      var reader = new FileReader();
                      reader.onload = function () {
                        var result = String(reader.result || '');
                        var base64 = result.substring(result.indexOf(',') + 1);
                        if (window.YashiAndroid && window.YashiAndroid.saveBinary) {
                          window.YashiAndroid.saveBinary(base64, name, type || 'application/octet-stream');
                        }
                        resolve();
                      };
                      reader.onerror = function () { reject(reader.error); };
                      reader.readAsDataURL(blob);
                    });
                  })
                  .catch(function () {});
              }, true);
            })();
        """.trimIndent()
    }
}
