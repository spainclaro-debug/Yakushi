package dev.spainclaro.yashi

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URI

/**
 * Embedded browser-like viewer for the Yakushi web frontend.
 *
 * This deliberately uses a plain WebView with default layout/zoom/viewport
 * settings and no injected CSS or JavaScript, inside a normal (non edge-to-edge)
 * window. The frontend therefore behaves the same as it does in a browser,
 * without Chrome's own Custom Tabs toolbar.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(url: String, onExit: () -> Unit) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var showBack by remember { mutableStateOf(!isImmersivePage(url)) }

    BackHandler {
        val view = webView
        if (view?.canGoBack() == true) {
            view.goBack()
        } else {
            onExit()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val currentWebView = remember(url) {
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.loadsImagesAutomatically = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webChromeClient = WebChromeClient()

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        loading = true
                        showBack = !isImmersivePage(url)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        loading = false
                        showBack = !isImmersivePage(url)
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        showBack = !isImmersivePage(url)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean = false

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request?.isForMainFrame == true) {
                            Toast.makeText(
                                context,
                                "Could not reach this server. Check that Yakushi is running and LAN mode is enabled.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                }
                loadUrl(url)
                webView = this
            }
        }

        DisposableEffect(currentWebView) {
            onDispose { currentWebView.destroy() }
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { currentWebView },
            update = {},
        )

        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            )
        }

        if (showBack) {
            SmallFloatingActionButton(
                onClick = onExit,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 96.dp, top = 16.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Yashi")
            }
        }
    }
}

private fun isImmersivePage(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val path = runCatching { URI(url).path }.getOrNull() ?: return false
    return path.startsWith("/catalogue") ||
        path.startsWith("/manga") ||
        path.startsWith("/chapter")
}
