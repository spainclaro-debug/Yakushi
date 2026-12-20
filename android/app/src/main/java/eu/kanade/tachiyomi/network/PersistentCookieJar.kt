package eu.kanade.tachiyomi.network

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * OkHttp cookie jar backed by [PersistentCookieStore], kept in sync with
 * Android's WebView [CookieManager]. Extensions that solve challenges or load
 * pages in their own WebView therefore share cookies with OkHttp requests.
 */
class PersistentCookieJar(
    private val store: PersistentCookieStore,
) : CookieJar {
    private val webViewCookies by lazy {
        runCatching { CookieManager.getInstance() }.getOrNull()
    }

    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>,
    ) {
        store.addAll(url, cookies)
        val manager = webViewCookies ?: return
        val urlString = url.toString()
        for (cookie in cookies) {
            runCatching { manager.setCookie(urlString, cookie.toString()) }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val manager = webViewCookies
        if (manager != null) {
            val header = runCatching { manager.getCookie(url.toString()) }.getOrNull()
            if (!header.isNullOrBlank()) {
                val webCookies = header
                    .split(';')
                    .mapNotNull { pair -> Cookie.parse(url, pair.trim()) }
                if (webCookies.isNotEmpty()) {
                    store.addAll(url, webCookies)
                }
            }
        }
        return store.get(url)
    }
}
