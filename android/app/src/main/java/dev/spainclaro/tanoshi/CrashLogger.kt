package dev.spainclaro.tanoshi

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes uncaught exceptions and extension-runtime failures to a readable
 * external log (/sdcard/yakushi/crash.log and /sdcard/yakushi/keiyoushi.log)
 * in addition to logcat, so crashes can be diagnosed even when the app process
 * is gone. Falls back to app-private storage when external storage is not
 * writable.
 */
object CrashLogger {
    private const val TAG = "YakushiCrash"
    private const val MAX_LOG_BYTES = 512 * 1024L
    @Volatile private var appFilesDir: File? = null

    fun init(context: Context) {
        appFilesDir = context.applicationContext.filesDir
    }

    fun recordCrash(thread: Thread, throwable: Throwable) {
        val header = buildString {
            append("=== CRASH ")
            append(timestamp())
            append(" thread=").append(thread.name)
            append(" main=").append(thread == android.os.Looper.getMainLooper().thread)
            append(" sdk=").append(Build.VERSION.SDK_INT)
            append(" device=").append(Build.MODEL)
            append(" ===\n")
        }
        appendLog("crash.log", header + Log.getStackTraceString(throwable) + "\n")
        runCatching { Log.e(TAG, header, throwable) }
    }

    fun recordEvent(tag: String, message: String, throwable: Throwable? = null) {
        val entry = buildString {
            append(timestamp()).append(' ').append(tag).append(": ").append(message)
            if (throwable != null) {
                append('\n').append(Log.getStackTraceString(throwable))
            }
            append("\n")
        }
        appendLog("keiyoushi.log", entry)
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())

    private fun appendLog(name: String, text: String) {
        val externalDir = runCatching {
            File(Environment.getExternalStorageDirectory(), "yakushi")
        }.getOrNull()
        val targets = ArrayList<File>()
        if (externalDir != null) {
            runCatching {
                if (!externalDir.exists()) externalDir.mkdirs()
                if (externalDir.isDirectory) targets.add(File(externalDir, name))
            }
        }
        appFilesDir?.let { targets.add(File(it, name)) }
        for (target in targets) {
            runCatching {
                if (target.exists() && target.length() > MAX_LOG_BYTES) {
                    val backup = File(target.parentFile, target.name + ".old")
                    if (backup.exists()) backup.delete()
                    target.renameTo(backup)
                }
                FileWriter(target, true).use { writer -> writer.append(text) }
            }
        }
    }
}
