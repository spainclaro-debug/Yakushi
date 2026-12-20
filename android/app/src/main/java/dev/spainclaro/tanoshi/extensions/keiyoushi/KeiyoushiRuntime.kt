package dev.spainclaro.tanoshi.extensions.keiyoushi

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dalvik.system.DexClassLoader
import org.json.JSONArray
import org.json.JSONObject
import dev.spainclaro.tanoshi.CrashLogger
import dev.spainclaro.tanoshi.server.AppPaths
import eu.kanade.tachiyomi.runtime.TachiyomiRuntime
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import java.io.File
import java.util.Locale

/** A Keiyoushi/Tachiyomi extension loaded into this process with DexClassLoader. */
data class LoadedKeiyoushiExtension(
    val packageName: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val extensionLib: String,
    val apk: File,
    val entryClass: String,
    val iconUrl: String?,
    val nsfw: Boolean,
    val isRuntime: Boolean,
    val sources: List<Source>,
)

/**
 * Loads installed Keiyoushi/Tachiyomi extension APKs using Android's
 * DexClassLoader and the Tachiyomi extension API compatibility layer.
 */
class KeiyoushiRuntime(context: Context) {

    private val appContext: Context = context.applicationContext

    fun loadExtension(apk: File): Result<LoadedKeiyoushiExtension> {
        return try {
            TachiyomiRuntime.initialize(appContext)
            val metadata = readMetadata(apk)
            if (metadata.isRuntime) {
                // Keiyoushi Runtime is a shared-code extension with no sources.
                // Instantiate its entry point so RuntimeFactory registers its
                // modules in process-wide state for other extensions to bind.
                runtimeClassLoader()
                return Result.success(
                    LoadedKeiyoushiExtension(
                        packageName = metadata.packageName,
                        displayName = metadata.name ?: "Keiyoushi Runtime",
                        versionName = metadata.versionName,
                        versionCode = metadata.versionCode,
                        extensionLib = metadata.extensionLib,
                        apk = apk,
                        entryClass = metadata.entryClass ?: "",
                        iconUrl = metadata.iconUrl,
                        nsfw = metadata.nsfw,
                        isRuntime = true,
                        sources = emptyList(),
                    ),
                )
            }
            val entryClass = metadata.entryClass
                ?: throw KeiyoushiLoadException(
                    "The extension APK does not declare tachiyomi.extension.class",
                )
            ensureReadOnly(apk)
            val optimizedDir = File(appContext.codeCacheDir, "keiyoushi_dex").apply { mkdirs() }
            val classLoader = DexClassLoader(
                apk.absolutePath,
                optimizedDir.absolutePath,
                null,
                runtimeClassLoader() ?: javaClass.classLoader,
            )
            val factoryClass = Class.forName(entryClass, true, classLoader)
            val sources: List<Source> = when {
                SourceFactory::class.java.isAssignableFrom(factoryClass) -> {
                    val factory = factoryClass.getDeclaredConstructor().newInstance() as SourceFactory
                    factory.createSources()
                }
                Source::class.java.isAssignableFrom(factoryClass) -> {
                    // Single-source extensions expose the Source implementation
                    // directly as the entry class (no SourceFactory wrapper).
                    val source = factoryClass.getDeclaredConstructor().newInstance() as Source
                    listOf(source)
                }
                else -> throw KeiyoushiLoadException(
                    "$entryClass does not implement Tachiyomi Source or SourceFactory",
                )
            }
            Log.i(TAG, "Loaded ${metadata.name ?: apk.name} with ${sources.size} sources")
            updateSidecarSourceInfo(apk, sources)
            Result.success(
                LoadedKeiyoushiExtension(
                    packageName = metadata.packageName,
                    displayName = metadata.name ?: apk.name,
                    versionName = metadata.versionName,
                    versionCode = metadata.versionCode,
                    extensionLib = metadata.extensionLib,
                    apk = apk,
                    entryClass = entryClass,
                    iconUrl = metadata.iconUrl,
                    nsfw = metadata.nsfw,
                    isRuntime = false,
                    sources = sources,
                ),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Could not load extension ${apk.name}", t)
            CrashLogger.recordEvent("RUNTIME", "load failed for ${apk.name}", t)
            Result.failure(
                if (t is KeiyoushiLoadException) t
                else KeiyoushiLoadException(t.message ?: t.javaClass.simpleName),
            )
        }
    }

    fun installedApks(): List<File> {
        val files = AppPaths.keiyoushi(appContext).listFiles { file ->
            file.isFile && file.name.lowercase().endsWith(".apk") && !file.name.startsWith(".")
        } ?: return emptyList()
        // If an older version failed to clean up, keep only the newest APK
        // per package so one extension cannot expose duplicate sources.
        data class Installed(val file: File, val version: Long)
        val newest = HashMap<String, Installed>()
        for (file in files) {
            val sidecar = readSidecar(file)
            val packageName: String
            val versionCode: Long
            if (sidecar != null) {
                packageName = sidecar.optString("packageName").takeIf { it.isNotBlank() }
                    ?: file.name
                versionCode = sidecar.optLong("versionCode", 0L)
            } else {
                val metadata = runCatching { readMetadata(file) }.getOrNull()
                packageName = metadata?.packageName?.takeIf { it.isNotBlank() } ?: file.name
                versionCode = metadata?.versionCode ?: 0L
            }
            val candidate = Installed(file, versionCode)
            val current = newest[packageName]
            if (current == null || candidate.version > current.version) {
                newest[packageName] = candidate
            }
        }
        return newest.values.map { it.file }.sortedBy { it.name }
    }

    fun loadAll(): List<LoadedKeiyoushiExtension> {
        val apks = installedApks()
        // Load the Runtime extension first so its modules are registered before
        // any other extension is instantiated.
        val (runtime, others) = apks.partition { apk ->
            runCatching { readMetadata(apk).isRuntime }.getOrDefault(false)
        }
        return (runtime + others).mapNotNull { apk ->
            val result = loadExtension(apk)
            result.exceptionOrNull()?.let { error ->
                CrashLogger.recordEvent("RUNTIME", "could not load ${apk.name}", error)
            }
            result.getOrNull()
        }
    }

    data class ApkMetadata(
        val packageName: String,
        val entryClass: String?,
        val name: String?,
        val versionName: String,
        val versionCode: Long,
        val extensionLib: String,
        val iconUrl: String? = null,
        val nsfw: Boolean = false,
        val isRuntime: Boolean = false,
        val sources: List<String>? = null,
        val languages: List<String>? = null,
    )

    @Volatile private var runtimeLoader: ClassLoader? = null
    @Volatile private var runtimeLoaderKey: String? = null
    @Volatile private var runtimeApkStamp: Long = Long.MIN_VALUE
    @Volatile private var runtimeApkResolved: Boolean = false
    @Volatile private var runtimeApkFile: File? = null

    private fun findRuntimeApk(): File? {
        val dir = AppPaths.keiyoushi(appContext)
        val stamp = dir.lastModified()
        if (runtimeApkResolved && stamp == runtimeApkStamp) {
            return runtimeApkFile
        }
        val apk = installedApks().firstOrNull { candidate ->
            val sidecar = readSidecar(candidate)
            if (sidecar != null) {
                sidecar.optString("packageName") == "keiyoushi.runtime" ||
                    sidecar.optString("entryClass").contains("RuntimeFactory")
            } else {
                runCatching { readMetadata(candidate).isRuntime }.getOrDefault(false)
            }
        }
        runtimeApkFile = apk
        runtimeApkStamp = stamp
        runtimeApkResolved = true
        return apk
    }

    /** Keiyoushi Runtime APK classes are visible to every loaded extension. */
    @Synchronized
    private fun runtimeClassLoader(): ClassLoader? {
        val runtimeApk = findRuntimeApk()
        if (runtimeApk == null) {
            runtimeLoader = null
            runtimeLoaderKey = null
            return null
        }
        val key = "${runtimeApk.absolutePath}|${runtimeApk.lastModified()}|${runtimeApk.length()}"
        if (runtimeLoader != null && runtimeLoaderKey == key) return runtimeLoader
        return runCatching {
            val metadata = readMetadata(runtimeApk)
            ensureReadOnly(runtimeApk)
            val optimizedDir = File(appContext.codeCacheDir, "keiyoushi_runtime_dex").apply { mkdirs() }
            val loader = DexClassLoader(
                runtimeApk.absolutePath,
                optimizedDir.absolutePath,
                null,
                javaClass.classLoader,
            )
            val entryClass = metadata.entryClass
            if (!entryClass.isNullOrBlank()) {
                val entry = Class.forName(entryClass, true, loader)
                    .getDeclaredConstructor()
                    .newInstance()
                if (entry is SourceFactory) {
                    // RuntimeFactory.createSources() returns an empty list, but
                    // calling it mirrors the normal factory lifecycle.
                    runCatching { entry.createSources() }
                }
            }
            loader
        }.onFailure { Log.w(TAG, "Could not load Keiyoushi Runtime classes", it) }.getOrNull()?.also { loader ->
            runtimeLoader = loader
            runtimeLoaderKey = key
            Log.i(TAG, "Initialized Keiyoushi Runtime modules")
        }
    }

    /** Persists source names/languages so later refreshes skip class loading. */
    private fun updateSidecarSourceInfo(apk: File, sources: List<Source>) {
        runCatching {
            val file = File(apk.absolutePath + ".meta.json")
            val json = if (file.isFile) JSONObject(file.readText()) else JSONObject()
            val names = JSONArray()
            sources.forEach { source -> names.put(source.name) }
            val languages = JSONArray()
            sources
                .map { it.lang.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { language -> languages.put(language) }
            json.put("sources", names)
            json.put("languages", languages)
            file.writeText(json.toString())
        }
    }

    private fun readSidecar(apk: File): JSONObject? = runCatching {
        val file = File(apk.absolutePath + ".meta.json")
        if (file.isFile) JSONObject(file.readText()) else null
    }.getOrNull()

    /**
     * Reads installed-list metadata straight from the `.meta.json` sidecar,
     * avoiding a full PackageManager APK parse for every installed extension.
     * Returns null for legacy sidecars that lack source/language metadata.
     */
    fun readSidecarMetadata(apk: File): ApkMetadata? {
        val sidecar = readSidecar(apk) ?: return null
        val packageName = sidecar.optString("packageName").takeIf { it.isNotBlank() } ?: return null
        val sourcesArray = sidecar.optJSONArray("sources")
        val languagesArray = sidecar.optJSONArray("languages")
        val sources = sourcesArray?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val languages = languagesArray?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val entryClass = sidecar.optString("entryClass").takeIf { it.isNotBlank() }
        return ApkMetadata(
            packageName = packageName,
            entryClass = entryClass,
            name = sidecar.optString("name").takeIf { it.isNotBlank() },
            versionName = sidecar.optString("versionName"),
            versionCode = sidecar.optLong("versionCode", 0L),
            extensionLib = sidecar.optString("extensionLib"),
            iconUrl = sidecar.optString("iconUrl").takeIf { it.isNotBlank() && it != "null" },
            nsfw = sidecar.optBoolean("nsfw", false),
            isRuntime = packageName == "keiyoushi.runtime" ||
                entryClass.orEmpty().contains("RuntimeFactory"),
            sources = sources,
            languages = languages,
        )
    }

    fun readMetadata(apk: File): ApkMetadata {
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_META_DATA or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
        val info = appContext.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw KeiyoushiLoadException("Could not parse extension APK ${apk.name}")
        val meta = info.applicationInfo?.metaData
        val rawNsfw = meta?.get("tachiyomi.extension.nsfw")
        val metaNsfw = when (rawNsfw) {
            is Boolean -> rawNsfw
            is Number -> rawNsfw.toInt() != 0
            is String -> rawNsfw == "1" || rawNsfw.equals("true", ignoreCase = true)
            else -> false
        }
        val sidecar = readSidecar(apk)
        val sourcesArray = sidecar?.optJSONArray("sources")
        val languagesArray = sidecar?.optJSONArray("languages")
        val sidecarSources = sourcesArray?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val sidecarLanguages = languagesArray?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        val entryClass = sidecar?.optString("entryClass")?.takeIf { it.isNotBlank() }
            ?: meta?.getString("tachiyomi.extension.class")
        val isRuntime = info.packageName == "keiyoushi.runtime" ||
            entryClass.orEmpty().contains("RuntimeFactory")
        return ApkMetadata(
            packageName = info.packageName,
            entryClass = entryClass,
            name = sidecar?.optString("name")?.takeIf { it.isNotBlank() }
                ?: meta?.getString("tachiyomix.name")
                ?: meta?.getString("tachiyomi.extension.name"),
            versionName = sidecar?.optString("versionName")?.takeIf { it.isNotBlank() }
                ?: info.versionName.orEmpty(),
            versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            },
            extensionLib = sidecar?.optString("extensionLib")?.takeIf { it.isNotBlank() }
                ?: meta?.getString("tachiyomix.extensionLib").orEmpty(),
            iconUrl = sidecar?.optString("iconUrl")?.takeIf { it.isNotBlank() && it != "null" },
            nsfw = sidecar?.optBoolean("nsfw", metaNsfw) ?: metaNsfw,
            isRuntime = isRuntime,
            sources = sidecarSources,
            languages = sidecarLanguages,
        )
    }

    class KeiyoushiLoadException(message: String) : Exception(message)

    /**
     * Android 14+ rejects dynamic code loaded from writable app storage.
     * Mark APKs read-only before handing them to DexClassLoader.
     */
    private fun ensureReadOnly(apk: File) {
        runCatching {
            if (!apk.canRead()) error("Extension APK is not readable: ${apk.name}")
            if (!apk.setReadOnly()) {
                // Already read-only is fine; otherwise try Java's writable flag.
                apk.setWritable(false, false)
            }
        }.onFailure { Log.w(TAG, "Could not mark extension APK read-only", it) }
    }

    companion object {
        private const val TAG = "KeiyoushiRuntime"
    }
}
