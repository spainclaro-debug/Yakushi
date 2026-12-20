package eu.kanade.tachiyomi.network

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * WebView-backed JavaScript evaluator for Tachiyomi extensions.
 * Runs on the main thread because Android WebView requires it.
 */
class JavaScriptEngine(private val context: Context) {
    suspend fun <T> evaluate(script: String): T = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val webView = WebView(context)
            try {
                webView.settings.javaScriptEnabled = true
                webView.settings.domStorageEnabled = true
                webView.webViewClient = object : WebViewClient() {
                    private var evaluated = false

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (evaluated) return
                        evaluated = true
                        try {
                            webView.evaluateJavascript(script) { raw ->
                                val value = parseResult(raw)
                                runCatching { webView.destroy() }
                                if (continuation.isActive) {
                                    @Suppress("UNCHECKED_CAST")
                                    continuation.resume(value as T)
                                }
                            }
                        } catch (t: Throwable) {
                            runCatching { webView.destroy() }
                            if (continuation.isActive) continuation.resumeWithException(t)
                        }
                    }
                }
                continuation.invokeOnCancellation {
                    runCatching { webView.destroy() }
                }
                webView.loadDataWithBaseURL(
                    "https://localhost/",
                    "<!doctype html><html><body></body></html>",
                    "text/html",
                    "utf-8",
                    null,
                )
            } catch (t: Throwable) {
                runCatching { webView.destroy() }
                if (continuation.isActive) continuation.resumeWithException(t)
            }
        }
    }

    private fun parseResult(raw: String?): Any? {
        if (raw == null || raw == "null" || raw == "undefined") return null
        return runCatching {
            val parsed = JSONTokener(raw).nextValue()
            convert(parsed)
        }.getOrElse { raw.trim('"') }
    }

    private fun convert(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONObject -> {
            val map = LinkedHashMap<String, Any?>()
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = convert(value.opt(key))
            }
            map
        }
        is JSONArray -> (0 until value.length()).map { convert(value.opt(it)) }
        else -> value
    }
}
