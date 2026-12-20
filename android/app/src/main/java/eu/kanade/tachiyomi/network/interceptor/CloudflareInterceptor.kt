package eu.kanade.tachiyomi.network.interceptor

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import eu.kanade.tachiyomi.network.PersistentCookieStore
import java.io.IOException
import keiyoushi.lib.runtime.RuntimeModule
import keiyoushi.lib.webviewpatch.WebViewPatches
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.Cookie
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * Solves Cloudflare JS challenges with Android WebView. When a response is a
 * Cloudflare challenge, the request URL is loaded in a hidden WebView on the
 * main thread, the resulting `cf_clearance` cookie is copied into the shared
 * cookie store and the request is retried with that cookie and WebView UA.
 */
class CloudflareInterceptor(
    private val context: Context,
    private val cookieStore: PersistentCookieStore,
    private val userAgentProvider: () -> String,
    private val setUserAgent: (String) -> Unit = {},
) : Interceptor {

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var runtimeWebViewPatchApplied = false

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val originalResponse = chain.proceed(request)
        if (!shouldIntercept(originalResponse)) {
            return originalResponse
        }
        return try {
            resolveWithWebView(chain, request, originalResponse)
        } catch (t: Throwable) {
            if (t is IOException) throw t
            throw IOException(t)
        }
    }

    private fun shouldIntercept(response: Response): Boolean {
        val server = response.header("Server")?.lowercase().orEmpty()
        val cloudflareServer = server.contains("cloudflare")
        val mitigated = response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true
        return mitigated && cloudflareServer || response.code in CHALLENGE_CODES && cloudflareServer
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun resolveWithWebView(
        chain: Interceptor.Chain,
        request: Request,
        originalResponse: Response,
    ): Response {
        originalResponse.close()
        applyRuntimeWebViewPatchOnce()
        val url = request.url.toString()
        val requestUserAgent = request.header("User-Agent") ?: userAgentProvider()
        val previousClearance = cfClearance(
            runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull(),
        )
        val webViewUserAgent = java.util.concurrent.atomic.AtomicReference(requestUserAgent)
        val createFailed = java.util.concurrent.atomic.AtomicBoolean(false)
        val webViewRef = java.util.concurrent.atomic.AtomicReference<WebView?>(null)

        mainHandler.post {
            try {
                val view = WebView(context)
                webViewRef.set(view)
                val settings = view.settings
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.userAgentString = requestUserAgent
                webViewUserAgent.set(settings.userAgentString ?: requestUserAgent)
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(view, true)
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) = Unit
                }
                view.loadUrl(url)
            } catch (t: Throwable) {
                Log.w(TAG, "Could not initialize Cloudflare WebView", t)
                createFailed.set(true)
            }
        }

        var cookieHeader: String? = null
        val deadline = System.currentTimeMillis() + CHALLENGE_TIMEOUT_MS
        try {
            while (System.currentTimeMillis() < deadline) {
                if (createFailed.get()) break
                val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                val clearance = cfClearance(cookie)
                // An expired/stale cf_clearance must not be mistaken for a
                // freshly solved challenge; wait until WebView sets a new token.
                if (clearance != null && clearance != previousClearance) {
                    cookieHeader = cookie
                    break
                }
                try {
                    Thread.sleep(250)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        } finally {
            val view = webViewRef.getAndSet(null)
            if (view != null) {
                mainHandler.post { runCatching { view.destroy() } }
            }
        }

        if (cookieHeader.isNullOrBlank()) {
            throw IOException("Cloudflare challenge was not solved in time")
        }

        // Cloudflare binds cf_clearance to the User-Agent used by the WebView.
        val effectiveUserAgent = webViewUserAgent.get().takeIf { it.isNotBlank() } ?: requestUserAgent
        if (effectiveUserAgent.isNotBlank()) {
            runCatching { setUserAgent(effectiveUserAgent) }
        }
        runCatching {
            val cookies = cookieHeader
                .split(';')
                .mapNotNull { Cookie.parse(request.url, it.trim()) }
            cookieStore.addAll(request.url, cookies)
        }

        val retry = request.newBuilder()
            .header("Cookie", cookieHeader)
            .apply {
                if (effectiveUserAgent.isNotBlank()) header("User-Agent", effectiveUserAgent)
            }
            .build()
        return chain.proceed(retry)
    }

    /**
     * Apply the Keiyoushi Runtime "requested-with" WebView patch when the
     * runtime extension is installed. Failure simply means the runtime is
     * absent or this WebView build is unsupported, so continue normally.
     */
    private fun applyRuntimeWebViewPatchOnce() {
        if (runtimeWebViewPatchApplied) return
        runCatching {
            val patches = RuntimeModule("webviewpatch", 1)
                .bind(WebViewPatches::class.java)
            val status = runBlocking { patches.apply("requested-with", context, null) }
            Log.i(TAG, "Keiyoushi Runtime WebView patch: $status")
            if (status == "applied") runtimeWebViewPatchApplied = true
        }.onFailure {
            Log.d(TAG, "Keiyoushi Runtime WebView patch unavailable: ${it.message}")
        }
    }

    private fun cfClearance(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        for (part in cookieHeader.split(';')) {
            val trimmed = part.trim()
            val separator = trimmed.indexOf('=')
            if (separator > 0 && trimmed.substring(0, separator).trim() == "cf_clearance") {
                return trimmed.substring(separator + 1).trim()
            }
        }
        return null
    }

    companion object {
        private const val TAG = "CloudflareInterceptor"
        private val CHALLENGE_CODES = listOf(403, 503)
        private const val CHALLENGE_TIMEOUT_MS = 30_000L
    }
}
