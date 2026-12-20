package eu.kanade.tachiyomi.runtime

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt

/**
 * Process-wide services required by loaded Tachiyomi/Mihon extensions.
 * Initialized once before the first DexClassLoader extension is touched.
 */
object TachiyomiRuntime {
    lateinit var application: Application
        private set
    lateinit var network: NetworkHelper
        private set
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        isLenient = true
    }

    @Synchronized
    fun initialize(context: Context) {
        if (::application.isInitialized) return
        application = context.applicationContext as? Application
            ?: error("TachiyomiRuntime requires an Application context")
        Injekt.register(Application::class.java, application)
        network = NetworkHelper(application)
        Injekt.register(NetworkHelper::class.java, network)
        Injekt.register(Json::class.java, json)
    }
}
