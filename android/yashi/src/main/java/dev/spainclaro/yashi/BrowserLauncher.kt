package dev.spainclaro.yashi

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import android.util.Log

/**
 * Opens a Yakushi server in the device's real browser (Chrome Custom Tabs when
 * available, otherwise the default browser). This intentionally replaces the
 * in-app WebView: the web frontend then behaves exactly as it does in a browser,
 * while Yashi keeps its address history, saved servers, QR/LAN discovery,
 * themes and settings.
 */
object BrowserLauncher {
    private const val TAG = "YashiBrowser"

    fun open(context: Context, address: ServerAddress) {
        val uri = Uri.parse(address.url)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(false)
                .build()
                .launchUrl(context, uri)
        } catch (t: Throwable) {
            if (t is ActivityNotFoundException) {
                Log.w(TAG, "No Custom Tabs browser; falling back to ACTION_VIEW", t)
            } else {
                Log.w(TAG, "Custom Tabs failed; falling back to ACTION_VIEW", t)
            }
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.onFailure { Log.w(TAG, "No browser available", it) }
        }
    }
}
