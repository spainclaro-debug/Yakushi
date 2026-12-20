package dev.spainclaro.yashi

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val pendingServerUrl = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the normal system-bar layout: the WebView then gets the same
        // usable viewport a browser tab gets, instead of an edge-to-edge one.
        WindowCompat.setDecorFitsSystemWindows(window, true)
        pendingServerUrl.value = intent?.getStringExtra(EXTRA_SERVER_URL)
        val store = AddressStore(this)
        setContent {
            val theme by store.theme.collectAsStateWithLifecycle()
            val initialServerUrl by pendingServerUrl.collectAsState()
            val dark = theme.isDark(isSystemInDarkTheme())
            SideEffect {
                val background = if (dark) 0xFF101418.toInt() else 0xFFF7FBF8.toInt()
                @Suppress("DEPRECATION")
                window.statusBarColor = background
                @Suppress("DEPRECATION")
                window.navigationBarColor = background
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            YashiTheme(theme) {
                YashiRoot(
                    store = store,
                    theme = theme,
                    onThemeChange = store::setTheme,
                    initialServerUrl = initialServerUrl,
                    onServerUrlConsumed = { pendingServerUrl.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingServerUrl.value = intent.getStringExtra(EXTRA_SERVER_URL)
    }

    private companion object {
        const val EXTRA_SERVER_URL = "dev.spainclaro.yashi.extra.SERVER_URL"
    }
}

private fun openViewer(context: android.content.Context, address: ServerAddress) {
    context.startActivity(
        Intent(context, ViewerActivity::class.java)
            .putExtra(ViewerActivity.EXTRA_URL, address.url),
    )
}

@Composable
private fun YashiRoot(
    store: AddressStore,
    theme: YashiThemeMode,
    onThemeChange: (YashiThemeMode) -> Unit,
    initialServerUrl: String?,
    onServerUrlConsumed: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(initialServerUrl) {
        val raw = initialServerUrl ?: return@LaunchedEffect
        AddressParser.parse(raw)?.let { address ->
            store.addToHistory(address)
            openViewer(context, address)
        }
        onServerUrlConsumed()
    }
    MainScreen(
        store = store,
        theme = theme,
        onThemeChange = onThemeChange,
        onOpenServer = { address ->
            store.addToHistory(address)
            openViewer(context, address)
        },
    )
}
