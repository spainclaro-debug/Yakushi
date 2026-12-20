package dev.spainclaro.tanoshi.extensions.keiyoushi

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dev.spainclaro.tanoshi.extensions.ExtensionException
import dev.spainclaro.tanoshi.server.AppPaths
import dev.spainclaro.tanoshi.settings.AppSettings
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keiyoushi/Tachiyomi repository manager.
 *
 * Keiyoushi repositories publish Tachiyomi/Mihon extensions (APK/JAR) using
 * either the protobuf `index.pb` (current Mihon store format) or `index.json`.
 * This class owns their repository list, catalog parsing, and verified APK
 * installation into [AppPaths.keiyoushi]. Source execution lives in the
 * Android Tachiyomi extension runtime.
 */
class KeiyoushiStore(context: Context) {

    private val appContext: Context = context.applicationContext

    private data class CachedCatalog(val index: KeiyoushiIndex, val fetchedAt: Long)
    private val catalogCache = ConcurrentHashMap<String, CachedCatalog>()
    private val catalogCacheTtlMs = 10 * 60_000L

    fun fetchCatalogCached(repository: KeiyoushiRepository): KeiyoushiIndex {
        val now = System.currentTimeMillis()
        catalogCache[repository.catalogUrl]
            ?.takeIf { now - it.fetchedAt < catalogCacheTtlMs }
            ?.let { return it.index }
        val index = fetchCatalog(repository)
        catalogCache[repository.catalogUrl] = CachedCatalog(index, now)
        return index
    }

    // ---------------------------------------------------------------------
    // Repositories (persisted as catalog URLs in AppSettings)
    // ---------------------------------------------------------------------

    fun repositories(): List<KeiyoushiRepository> =
        storedRepositoryUrls().map { url ->
            KeiyoushiRepository(
                catalogUrl = url,
                label = repositoryLabel(url),
            )
        }

    fun addRepository(input: String): Result<KeiyoushiRepository> {
        return try {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) {
                throw ExtensionException("Enter a repository link or a catalog URL")
            }
            if (!trimmed.startsWith("https://", ignoreCase = true)) {
                throw ExtensionException("Only https:// links are supported")
            }
            val existing = repositories()
            val githubMatch = GITHUB_REPO_PATTERN.matchEntire(trimmed)
            if (githubMatch == null) {
                if (!trimmed.lowercase(Locale.US).let { it.endsWith(".json") || it.endsWith(".pb") }) {
                    throw ExtensionException(
                        "Enter a Keiyoushi/Tachiyomi catalog URL (.json or .pb) or a GitHub repository link",
                    )
                }
                val label = repositoryLabel(trimmed)
                existing.firstOrNull {
                    it.catalogUrl == trimmed || it.label.equals(label, ignoreCase = true)
                }?.let { return Result.success(it) }
                val index = fetchIndex(trimmed)
                if (index.extensions.isEmpty() && index.extensionListUrl.isNullOrBlank()) {
                    throw ExtensionException("The catalog at $trimmed does not list any extensions")
                }
                ensureCapacity(existing)
                persistRepositoryUrls(existing.map { it.catalogUrl } + trimmed)
                Result.success(KeiyoushiRepository(trimmed, label))
            } else {
                val owner = githubMatch.groupValues[1]
                val repo = githubMatch.groupValues[2].removeSuffix(".git")
                val label = "$owner/$repo"
                existing.firstOrNull { it.label.equals(label, ignoreCase = true) }?.let {
                    return Result.success(it)
                }
                val candidates = keiyoushiCandidates(owner, repo)
                var lastError: String? = null
                for (candidate in candidates) {
                    try {
                        val index = fetchIndex(candidate)
                        if (index.extensions.isEmpty() && index.extensionListUrl.isNullOrBlank()) continue
                        ensureCapacity(existing)
                        persistRepositoryUrls(existing.map { it.catalogUrl } + candidate)
                        Log.i(TAG, "Added Keiyoushi repository $label ($candidate)")
                        return Result.success(KeiyoushiRepository(candidate, label))
                    } catch (e: Throwable) {
                        lastError = e.message
                    }
                }
                throw ExtensionException(
                    "Could not find a Keiyoushi/Tachiyomi catalog for $label. " +
                        (lastError ?: "Tried: " + candidates.joinToString(", ")),
                )
            }
        } catch (e: ExtensionException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(ExtensionException("Could not reach the repository: ${e.message}"))
        } catch (t: Throwable) {
            Result.failure(ExtensionException("Could not add the repository: ${t.message}"))
        }
    }

    /** Removes a user-added Keiyoushi repository by catalog URL. */
    fun removeRepository(catalogUrl: String): Result<Unit> {
        return try {
            val target = catalogUrl.trim()
            val stored = storedRepositoryUrls()
            val remaining = stored.filterNot { it == target }
            if (remaining.size == stored.size) {
                throw ExtensionException("That repository is not in the Keiyoushi list")
            }
            persistRepositoryUrls(remaining)
            Log.i(TAG, "Removed Keiyoushi repository $target")
            Result.success(Unit)
        } catch (e: ExtensionException) {
            Result.failure(e)
        } catch (t: Throwable) {
            Result.failure(ExtensionException("Could not remove the repository: ${t.message}"))
        }
    }

    fun labels(): List<String> = repositories().map { it.label }

    private fun ensureCapacity(existing: List<KeiyoushiRepository>) {
        if (existing.size >= MAX_REPOSITORIES) {
            throw ExtensionException("You can add at most $MAX_REPOSITORIES Keiyoushi repositories")
        }
    }

    private fun storedRepositoryUrls(): List<String> {
        val raw = AppSettings.keiyoushiRepositoriesJson
        return runCatching {
            val json = JSONArray(raw)
            val urls = ArrayList<String>(json.length())
            for (index in 0 until json.length()) {
                val url = json.optString(index).trim()
                if (url.isNotEmpty()) urls.add(url)
            }
            urls
        }.getOrElse {
            Log.w(TAG, "Could not read stored Keiyoushi repositories", it)
            emptyList()
        }
    }

    private fun persistRepositoryUrls(urls: List<String>) {
        val json = JSONArray()
        for (url in urls) json.put(url)
        AppSettings.keiyoushiRepositoriesJson = json.toString()
    }

    private fun repositoryLabel(catalogUrl: String): String {
        val uri = runCatching { URI.create(catalogUrl) }.getOrNull()
        val host = uri?.host
        val segments = uri?.path?.split('/')?.filter { it.isNotEmpty() }.orEmpty()
        if (host != null && host.equals("raw.githubusercontent.com", ignoreCase = true) && segments.size >= 2) {
            return "${segments[0]}/${segments[1]}"
        }
        if (host != null) {
            val ownerRepo = GITHUB_REPO_PATTERN.matchEntire("https://github.com/${segments.take(2).joinToString("/")}")
            if (ownerRepo != null) return "${ownerRepo.groupValues[1]}/${ownerRepo.groupValues[2]}"
        }
        val fileName = segments.lastOrNull() ?: catalogUrl
        return if (host.isNullOrBlank()) fileName else "$host/$fileName"
    }

    private fun keiyoushiCandidates(owner: String, repo: String): List<String> {
        val base = "https://raw.githubusercontent.com/$owner/$repo"
        // Keiyoushi's own repo keeps the store metadata in the "repo" branch.
        val branches = if (owner.equals("keiyoushi", ignoreCase = true) && repo.equals("extensions", ignoreCase = true)) {
            listOf("repo", "main", "master")
        } else {
            listOf("main", "repo", "master")
        }
        val candidates = ArrayList<String>()
        for (branch in branches) {
            candidates.add("$base/$branch/index.pb")
            candidates.add("$base/$branch/index.json")
            candidates.add("$base/$branch/index.min.json")
        }
        return candidates.distinct()
    }

    // ---------------------------------------------------------------------
    // Catalog fetching
    // ---------------------------------------------------------------------

    fun fetchCatalog(repository: KeiyoushiRepository): KeiyoushiIndex {
        var index = fetchIndex(repository.catalogUrl)
        val listUrl = index.extensionListUrl?.takeIf { it.isNotBlank() }
        if (index.extensions.isEmpty() && listUrl != null) {
            val resolved = resolveUrl(repository.catalogUrl, listUrl)
            val bytes = httpGet(resolved)
            val extensions = KeiyoushiIndexParser.parseExtensionListBytes(bytes)
            index = index.copy(extensions = extensions)
        }
        return index
    }

    private fun fetchIndex(catalogUrl: String): KeiyoushiIndex {
        val bytes = httpGet(catalogUrl)
        val index = KeiyoushiIndexParser.parseBytes(bytes)
        if (index.name.isBlank() && index.extensions.isEmpty() && index.extensionListUrl.isNullOrBlank()) {
            throw ExtensionException("The catalog could not be parsed")
        }
        return index
    }

    private fun resolveUrl(base: String, relative: String): String {
        return runCatching { URI.create(base).resolve(relative).toString() }
            .getOrElse { relative }
    }

    private fun httpGet(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = NETWORK_TIMEOUT_MS
            connection.readTimeout = NETWORK_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json, application/x-protobuf, */*")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (status !in 200..299) {
                throw ExtensionException("Repository request failed (HTTP $status)")
            }
            return body
        } finally {
            runCatching { connection.disconnect() }
        }
    }

    // ---------------------------------------------------------------------
    // Verified APK installation
    // ---------------------------------------------------------------------

    /**
     * Downloads [extension]'s APK and installs it into [AppPaths.keiyoushi].
     * The APK's signing certificate is compared with the repository's
     * `signingKey` before the file is kept. Returns the installed APK.
     */
    fun installExtension(
        extension: KeiyoushiExtension,
        repository: KeiyoushiRepository,
    ): Result<File> {
        return try {
            if (extension.apkUrl.isBlank()) {
                throw ExtensionException("${extension.name} has no APK download URL in this repository")
            }
            val dir = AppPaths.keiyoushi(appContext).also { it.mkdirs() }
            val safeName = extension.packageName.ifBlank { extension.name }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(dir, "${safeName}-${extension.versionCode}.apk")
            val sidecarFile = File(target.absolutePath + ".meta.json")
            // Resume/retry safety: if this exact version was already downloaded,
            // refresh its metadata and skip the network request.
            if (target.isFile && target.length() > 0L && sidecarFile.isFile) {
                writeSidecar(target, extension)
                return Result.success(target)
            }
            val index = fetchCatalogCached(repository)
            val bytes = httpGet(extension.apkUrl)
            if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) {
                throw ExtensionException("The downloaded file for ${extension.name} is not a valid APK")
            }
            val temp = File(dir, ".${target.name}.tmp")
            FileOutputStream(temp).use { it.write(bytes) }
            val signingKey = index.signingKey.trim().lowercase(Locale.US)
            if (signingKey.isNotEmpty()) {
                val actual = signingCertificateSha256(temp)
                if (actual == null || !actual.equals(signingKey, ignoreCase = true)) {
                    temp.delete()
                    throw ExtensionException(
                        "The downloaded extension signature does not match the repository signing key",
                    )
                }
            }
            moveIntoPlace(temp, target)
            // Android 14+ requires dynamically loaded code to be read-only.
            if (!target.setReadOnly()) {
                target.setWritable(false, false)
            }
            writeSidecar(target, extension)
            cleanupOldVersions(dir, safeName, target)
            Log.i(TAG, "Installed Keiyoushi extension ${extension.packageName} v${extension.versionName}")
            Result.success(target)
        } catch (e: ExtensionException) {
            Result.failure(e)
        } catch (t: Throwable) {
            Result.failure(ExtensionException("Could not install ${extension.name}: ${t.message}"))
        }
    }

    /** Metadata sidecar so the runtime can show catalog icons/NSFW flags. */
    private fun writeSidecar(target: File, extension: KeiyoushiExtension) {
        runCatching {
            val nsfw = extension.contentWarning == KeiyoushiIndexParser.CONTENT_WARNING_NSFW ||
                extension.contentWarning == KeiyoushiIndexParser.CONTENT_WARNING_MIXED
            val sources = JSONArray()
            extension.sources.forEach { source -> sources.put(source.name) }
            val languages = JSONArray()
            extension.sources
                .map { it.language.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { language -> languages.put(language) }
            val sidecar = JSONObject()
                .put("name", extension.name)
                .put("packageName", extension.packageName)
                .put("versionName", extension.versionName)
                .put("versionCode", extension.versionCode)
                .put("iconUrl", extension.iconUrl ?: JSONObject.NULL)
                .put("nsfw", nsfw)
                .put("extensionLib", extension.extensionLib)
                .put("sources", sources)
                .put("languages", languages)
            File(target.absolutePath + ".meta.json").writeText(sidecar.toString())
        }.onFailure { Log.w(TAG, "Could not write extension metadata sidecar", it) }
    }

    /** Removes older installed versions (and sidecars) of the same extension. */
    private fun cleanupOldVersions(dir: File, safeName: String, keep: File) {
        runCatching {
            val prefix = "$safeName-"
            dir.listFiles()?.forEach { file ->
                if (file.name == keep.name || file.name == keep.name + ".meta.json") return@forEach
                if (file.name.startsWith(prefix) &&
                    (file.name.endsWith(".apk") || file.name.endsWith(".apk.meta.json"))
                ) {
                    file.delete()
                }
            }
        }
    }

    private fun moveIntoPlace(temp: File, target: File) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Throwable) {
            if (target.exists()) {
                runCatching { target.setWritable(true) }
                target.delete()
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun signingCertificateSha256(apk: File): String? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = appContext.packageManager.getPackageArchiveInfo(apk.absolutePath, flags) ?: return null
        val signatureBytes: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return null
            // Use the certs that signed the current APK contents (not the
            // historical rotation chain) so verification matches the repo key.
            signingInfo.apkContentsSigners.map { it.toByteArray() }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() } ?: emptyList()
        }
        val certificate = signatureBytes.firstOrNull() ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(certificate)
            .joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "KeiyoushiStore"
        private const val NETWORK_TIMEOUT_MS = 60_000
        private const val MAX_REPOSITORIES = 10
        private const val USER_AGENT = "Yakushi-Android"
        private val GITHUB_REPO_PATTERN =
            Regex("""^https://github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/?$""")
    }
}
