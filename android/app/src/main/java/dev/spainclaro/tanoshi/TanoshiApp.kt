package dev.spainclaro.tanoshi

import android.app.Application
import android.os.Looper
import android.util.Log
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiBridgeServer
import dev.spainclaro.tanoshi.settings.AppSettings

class TanoshiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        CrashLogger.init(this)
        installCrashHandler()
        runCatching { KeiyoushiBridgeServer.ensureStarted(this) }
            .onFailure {
                Log.w("TanoshiApp", "Could not start Keiyoushi bridge", it)
                CrashLogger.recordEvent("STARTUP", "Could not start Keiyoushi bridge", it)
            }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            CrashLogger.recordCrash(thread, throwable)
            val isMain = thread == Looper.getMainLooper().thread
            if (isMain) {
                // A dead main thread cannot safely continue; preserve the
                // normal crash/restart path after logging.
                previous?.uncaughtException(thread, throwable)
                    ?: android.os.Process.killProcess(android.os.Process.myPid())
            } else {
                // Extension/OkHttp/coroutine workers can throw outside the
                // bridge's try/catch. Log and keep the server/bridge alive.
                CrashLogger.recordEvent(
                    "UNCAUGHT",
                    "background thread ${thread.name} kept alive",
                    throwable,
                )
            }
        }
    }
}
