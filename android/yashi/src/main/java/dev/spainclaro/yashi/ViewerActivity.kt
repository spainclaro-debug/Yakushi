package dev.spainclaro.yashi

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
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
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import org.json.JSONArray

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
    private var pendingPdfUrls: List<String>? = null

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
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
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
                    val accept = params?.acceptTypes
                        ?.firstOrNull { it.isNotBlank() && it != "*/*" }
                        ?: "*/*"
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
        if (requestCode == PDF_SAVE_REQUEST) {
            val urls = pendingPdfUrls
            pendingPdfUrls = null
            if (resultCode == RESULT_OK && data?.data != null && urls != null) {
                val uri = data.data!!
                Thread {
                    generatePdf(uri, urls)
                }.start()
            }
            return
        }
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
                runOnUiThread {
                    pendingPdfUrls = urls
                    val name = fileName
                        ?.substringAfterLast('/')
                        ?.takeIf { it.isNotBlank() }
                        ?: "manga-export.pdf"
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/pdf"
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
                        startActivityForResult(intent, PDF_SAVE_REQUEST)
                    } catch (t: RuntimeException) {
                        pendingPdfUrls = null
                        Toast.makeText(
                            this@ViewerActivity,
                            "Could not open the PDF save picker",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                "OK|started"
            } catch (t: Throwable) {
                "ERROR|${t.message ?: "unknown error"}"
            }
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

    private fun generatePdf(uri: Uri, urls: List<String>) {
        var document: PdfDocument? = null
        try {
            val pdf = PdfDocument()
            document = pdf
            urls.forEachIndexed { index, url ->
                val bitmap = downloadBitmap(url) ?: error("Could not load page ${index + 1}")
                try {
                    val page = pdf.startPage(
                        PdfDocument.PageInfo.Builder(595, 842, index + 1).create(),
                    )
                    val scale = minOf(
                        595f / bitmap.width.toFloat(),
                        842f / bitmap.height.toFloat(),
                    )
                    val width = bitmap.width * scale
                    val height = bitmap.height * scale
                    page.canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(
                            (595f - width) / 2f,
                            (842f - height) / 2f,
                            (595f + width) / 2f,
                            (842f + height) / 2f,
                        ),
                        Paint(Paint.FILTER_BITMAP_FLAG),
                    )
                    pdf.finishPage(page)
                } finally {
                    bitmap.recycle()
                }
            }
            contentResolver.openOutputStream(uri)?.use { output ->
                pdf.writeTo(output)
            } ?: error("Could not open the selected file")
            pdf.close()
            document = null
            Toast.makeText(this, "PDF saved", Toast.LENGTH_SHORT).show()
            dispatchPdfResult(true, uri.toString())
        } catch (t: Throwable) {
            runCatching { document?.close() }
            Toast.makeText(
                this,
                "Could not create PDF: ${t.message ?: "unknown error"}",
                Toast.LENGTH_LONG,
            ).show()
            dispatchPdfResult(false, t.message ?: "unknown error")
        }
    }

    private fun downloadBitmap(rawUrl: String): Bitmap? {
        val url = runCatching { URI.create(rawUrl).toURL() }.getOrNull() ?: return null
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 20_000
            connection.readTimeout = 120_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Yashi-Android")
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun dispatchPdfResult(ok: Boolean, detail: String) {
        val safe = detail.replace("\\", "\\\\").replace("'", "\\'")
        val script = "window.dispatchEvent(new CustomEvent('yakushi-pdf-done',{detail:{ok:$ok,${if (ok) "path" else "error"}:'$safe'}}));"
        webView.post { runCatching { webView.evaluateJavascript(script, null) } }
    }

    companion object {
        private const val FILE_CHOOSER_REQUEST = 4201
        private const val SAVE_DOCUMENT_REQUEST = 4202
        private const val PDF_SAVE_REQUEST = 4203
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
                  .then(function (response) { return response.text(); })
                  .then(function (text) {
                    if (window.YashiAndroid && window.YashiAndroid.saveText) {
                      window.YashiAndroid.saveText(
                        anchor.getAttribute('download') || 'yakushi-backup.json',
                        text
                      );
                    }
                  })
                  .catch(function () {});
              }, true);
            })();
        """.trimIndent()
    }
}
