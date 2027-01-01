package dev.spainclaro.tanoshi.extensions.keiyoushi

import android.content.Context
import android.util.Log
import android.os.Handler
import android.os.Looper
import androidx.preference.CheckBoxPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import eu.kanade.tachiyomi.runtime.TachiyomiRuntime
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import dev.spainclaro.tanoshi.CrashLogger
import dev.spainclaro.tanoshi.server.AppPaths
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request as OkRequest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Loopback HTTP bridge between the Android Tachiyomi/Keiyoushi extension
 * runtime and the bundled Rust server. The Rust server registers each exposed
 * source as a proxied Tanoshi extension and calls these endpoints for
 * catalogue/search/filter/detail/chapter/page/image operations.
 */
class KeiyoushiBridgeServer private constructor(
    private val context: Context,
    private val sourceLoaderOverride: (() -> List<LoadedSource>)? = null,
) {
    private val runtime = KeiyoushiRuntime(context)
    private val serverSocket = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
    private val workers = Executors.newFixedThreadPool(8) { runnable ->
        Thread(runnable, "keiyoushi-bridge-worker").apply { isDaemon = true }
    }

    val port: Int = serverSocket.localPort

    @Volatile private var sourcesCache: List<LoadedSource>? = null
    @Volatile private var closed = false

    private val mangaCache = ConcurrentHashMap<String, SManga>()
    private val chapterCache = ConcurrentHashMap<String, SChapter>()
    private val updateCache = ConcurrentHashMap<String, CachedUpdate>()
    private val pageCache = ConcurrentHashMap<String, Page>()

    data class LoadedSource(val extension: LoadedKeiyoushiExtension, val source: Source)
    data class CachedUpdate(val manga: SManga, val chapters: List<SChapter>, val at: Long)

    fun start() {
        writeManifest()
        Thread({
            while (!closed) {
                try {
                    val socket = serverSocket.accept()
                    workers.execute { handle(socket) }
                } catch (t: Throwable) {
                    if (!closed) Log.w(TAG, "Bridge accept failed", t)
                }
            }
        }, "keiyoushi-bridge-accept").apply {
            isDaemon = true
            start()
        }
    }

    /** Reloads all installed extensions and clears cached manga/chapter data. */
    @Synchronized
    fun refresh() {
        sourcesCache = null
        mangaCache.clear()
        chapterCache.clear()
        updateCache.clear()
        pageCache.clear()
        writeManifest()
        Log.i(TAG, "Keiyoushi bridge refreshed")
    }

    private fun writeManifest() {
        try {
            val home = AppPaths.home(context)
            home.mkdirs()
            val manifest = File(home, MANIFEST_NAME)
            val temp = File(home, ".$MANIFEST_NAME.tmp")
            temp.writeText(JSONObject().put("port", port).toString())
            if (!temp.renameTo(manifest)) {
                manifest.writeText(temp.readText())
                temp.delete()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Could not write bridge manifest", t)
        }
    }

    private fun loadSources(): List<LoadedSource> {
        sourceLoaderOverride?.let { return it() }
        sourcesCache?.let { return it }
        synchronized(this) {
            sourcesCache?.let { return it }
            val loaded = ArrayList<LoadedSource>()
            for (extension in runtime.loadAll()) {
                for (source in extension.sources) {
                    loaded.add(LoadedSource(extension, source))
                }
            }
            sourcesCache = loaded
            Log.i(TAG, "Bridge loaded ${loaded.size} Keiyoushi source(s)")
            return loaded
        }
    }

    private fun sourceById(sourceId: Long): LoadedSource? =
        loadSources().firstOrNull { it.source.id == sourceId }

    // ---------------------------------------------------------------------
    // HTTP server
    // ---------------------------------------------------------------------

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private fun handle(socket: Socket) {
        try {
            socket.use { client ->
                client.soTimeout = 30_000
                val input = BufferedInputStream(client.getInputStream())
                val request = readRequest(input) ?: return
                val response = try {
                    when {
                        // Refuse web pages (CSRF) and DNS-rebinding requests.
                        "origin" in request.headers ||
                            request.headers["host"]?.substringBefore(':') !in
                            listOf(null, "127.0.0.1", "localhost") ->
                            HttpResponse(403, "application/json", "{\"error\":\"forbidden\"}".toByteArray())
                        request.method == "GET" && request.path == "/health" ->
                            HttpResponse(200, "application/json", "{\"ok\":true}".toByteArray())
                        request.method == "GET" && request.path == "/sources" -> {
                            val array = JSONArray()
                            for (loaded in loadSources()) {
                                array.put(sourceDescriptor(loaded))
                            }
                            HttpResponse(200, "application/json", array.toString().toByteArray())
                        }
                        request.method == "POST" && request.path == "/reload" -> {
                            refresh()
                            HttpResponse(200, "application/json", "{\"ok\":true}".toByteArray())
                        }
                        request.method == "POST" -> handlePost(request)
                        else -> HttpResponse(404, "application/json", "{\"error\":\"not found\"}".toByteArray())
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Bridge request ${request.method} ${request.path} failed", t)
                    CrashLogger.recordEvent(
                        "BRIDGE",
                        "request ${request.method} ${request.path} failed",
                        t,
                    )
                    HttpResponse(
                        500,
                        "application/json",
                        JSONObject().put("error", t.message ?: t.javaClass.simpleName).toString().toByteArray(),
                    )
                }
                writeResponse(client, response)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Bridge connection failed", t)
            CrashLogger.recordEvent("BRIDGE", "connection failed", t)
        }
    }

    private fun sourceDescriptor(loaded: LoadedSource): JSONObject {
        val source = loaded.source
        val extension = loaded.extension
        return JSONObject()
            .put("id", source.id)
            .put("name", source.name)
            .put("lang", source.lang)
            .put("version", extension.versionName)
            .put("icon", extension.iconUrl ?: "")
            .put("url", (source as? HttpSource)?.getHomeUrl().orEmpty())
            .put("package", extension.packageName)
            .put("nsfw", extension.nsfw)
    }

    private fun handlePost(request: HttpRequest): HttpResponse {
        val body = JSONObject(String(request.body, Charsets.UTF_8))
        if (request.path == "/installSourceByName") return installSourceByName(body)
        if (request.path == "/uninstallSource") return uninstallSource(body)
        val sourceId = body.optLong("sourceId", 0L)
        val loaded = sourceById(sourceId)
            ?: return HttpResponse(404, "application/json", "{\"error\":\"source not found\"}".toByteArray())
        val source = loaded.source
        return runBlocking {
            when (request.path) {
                "/filters" -> jsonResponse(JSONArray().also { array ->
                    for (input in filtersToInputs(source.getFilterList())) array.put(input)
                })
                "/preferences" -> jsonResponse(
                    JSONArray().also { array ->
                        for (input in preferencesToInputs(source)) array.put(input)
                    },
                )
                "/setPreferences" -> {
                    applyInputsToPreferences(source, body.optJSONArray("preferences"))
                    HttpResponse(200, "application/json", "{\"ok\":true}".toByteArray())
                }
                "/popular" -> {
                    val page = body.optInt("page", 1)
                    jsonResponse(mangasPageToJson(sourceId, source, source.getPopularManga(page)))
                }
                "/latest" -> {
                    val page = body.optInt("page", 1)
                    val result = if (source.supportsLatest) {
                        source.getLatestUpdates(page)
                    } else {
                        source.getPopularManga(page)
                    }
                    jsonResponse(mangasPageToJson(sourceId, source, result))
                }
                "/search" -> {
                    val page = body.optInt("page", 1)
                    val query = body.optString("query", "")
                    val filterList = source.getFilterList()
                    applyInputsToFilters(filterList, body.optJSONArray("filters"))
                    jsonResponse(mangasPageToJson(sourceId, source, source.getSearchManga(page, query, filterList)))
                }
                "/manga" -> {
                    val path = body.optString("path", "")
                    val update = getUpdate(sourceId, source, path)
                    jsonResponse(mangaToJson(sourceId, source, update.manga))
                }
                "/chapters" -> {
                    val path = body.optString("path", "")
                    val update = getUpdate(sourceId, source, path)
                    val array = JSONArray()
                    for (chapter in update.chapters) array.put(chapterToJson(sourceId, chapter))
                    jsonResponse(array)
                }
                "/pages" -> {
                    val path = body.optString("path", "")
                    val chapter = chapterCache[chapterKey(sourceId, path)]
                        ?: SChapter.create().apply {
                            url = path
                            name = path
                        }
                    val pages = source.getPageList(chapter)
                    val urls = JSONArray()
                    for (page in pages) {
                        var imageUrl = page.imageUrl
                        if (imageUrl.isNullOrBlank()) {
                            imageUrl = runCatching {
                                if (source is HttpSource) source.getImageUrl(page) else page.url
                            }.getOrNull() ?: page.url
                            page.imageUrl = imageUrl
                        }
                        val resolvedUrl = resolveImageUrl(source, page, imageUrl)
                        pageCache["$sourceId|$resolvedUrl"] = page
                        urls.put(resolvedUrl)
                    }
                    jsonResponse(urls)
                }
                "/image" -> {
                    val url = body.optString("url", "")
                    fetchImage(sourceId, source, url)
                }
                else -> HttpResponse(404, "application/json", "{\"error\":\"not found\"}".toByteArray())
            }
        }
    }

    /**
     * Resolves relative page image URLs (e.g. MangaDex `/data/...`) through the
     * extension's own `imageRequest` so the Rust server receives a valid
     * absolute URL while the cached Page keeps its original fields for fetching.
     */
    private fun resolveImageUrl(source: Source, page: Page, rawUrl: String): String {
        if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) return rawUrl
        runCatching {
            var type: Class<*>? = source.javaClass
            while (type != null) {
                val method = runCatching {
                    type.getDeclaredMethod("imageRequest", Page::class.java)
                }.getOrNull()
                if (method != null) {
                    method.isAccessible = true
                    val request = method.invoke(source, page) as? OkRequest
                    val url = request?.url?.toString()
                    if (!url.isNullOrBlank()) return url
                    break
                }
                type = type.superclass
            }
        }
        val base = page.url
            .split(',', ' ', '\n', '\t')
            .map { it.trim() }
            .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
        if (base != null) {
            runCatching {
                base.toHttpUrlOrNull()?.resolve(rawUrl)?.toString()
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return rawUrl
    }

    private fun normalizeSourceName(name: String): String = buildString {
        for (character in name) {
            if (character.code < 128 && character.isLetterOrDigit()) {
                append(character.lowercaseChar())
            }
        }
    }

    private fun uninstallSource(body: JSONObject): HttpResponse {
        val sourceId = body.optLong("sourceId", 0L)
        if (sourceId == 0L) {
            return HttpResponse(400, "application/json", "{\"error\":\"sourceId is required\"}".toByteArray())
        }
        val loaded = sourceById(sourceId)
            ?: return HttpResponse(
                404,
                "application/json",
                JSONObject().put("error", "source not found").toString().toByteArray(),
            )
        val extension = loaded.extension
        val apk = extension.apk
        val directory = apk.parentFile
        val safeName = extension.packageName.ifBlank { extension.displayName }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val prefix = "$safeName-"
        var removed = !apk.exists()
        runCatching {
            directory?.listFiles()?.forEach { file ->
                val matchesPackage = file.name == apk.name ||
                    file.name == apk.name + ".meta.json" ||
                    file.name.startsWith(prefix) &&
                    (file.name.endsWith(".apk") || file.name.endsWith(".apk.meta.json"))
                if (matchesPackage && file.delete()) {
                    if (file.name == apk.name) removed = true
                }
            }
        }.onFailure { Log.w(TAG, "Could not delete extension APK", it) }
        if (!removed) {
            return HttpResponse(
                500,
                "application/json",
                JSONObject().put("error", "could not delete extension APK").toString().toByteArray(),
            )
        }
        refresh()
        return jsonResponse(
            JSONObject()
                .put("ok", true)
                .put("extension", extension.displayName)
                .put("package", extension.packageName),
        )
    }

    /**
     * Called by the Rust server when Backup Restore asks to install a missing
     * source by name. Searches every configured Keiyoushi repository and
     * installs the extension that provides a matching source.
     */
    private fun installSourceByName(body: JSONObject): HttpResponse {
        val wanted = normalizeSourceName(body.optString("name", ""))
        if (wanted.isEmpty()) {
            return HttpResponse(400, "application/json", "{\"error\":\"name is required\"}".toByteArray())
        }
        val store = KeiyoushiStore(context)
        var lastError: String? = null
        for (repository in store.repositories()) {
            val catalog = try {
                store.fetchCatalogCached(repository)
            } catch (t: Throwable) {
                lastError = t.message
                continue
            }
            val extension = catalog.extensions.firstOrNull { candidate ->
                candidate.sources.any { source -> normalizeSourceName(source.name) == wanted }
            } ?: continue
            val result = store.installExtension(extension, repository)
            if (result.isSuccess) {
                refresh()
                return jsonResponse(
                    JSONObject()
                        .put("ok", true)
                        .put("extension", extension.name)
                        .put("package", extension.packageName),
                )
            }
            lastError = result.exceptionOrNull()?.message
        }
        val message = lastError ?: "source not found in configured Keiyoushi repositories"
        return HttpResponse(
            404,
            "application/json",
            JSONObject().put("error", message).toString().toByteArray(),
        )
    }

    private suspend fun fetchImage(sourceId: Long, source: Source, url: String): HttpResponse {
        // Chapter pages need the extension's own imageRequest (it may add
        // headers, referer, or resolve page-specific tokens). Covers and other
        // non-page images are fetched directly with the source's client/headers.
        val page = pageCache["$sourceId|$url"]
        if (page != null && source is HttpSource) {
            val pageResponse = runCatching {
                source.getImage(page).use { response ->
                    HttpResponse(
                        if (response.isSuccessful) 200 else response.code,
                        response.header("Content-Type") ?: "image/jpeg",
                        response.body?.bytes() ?: ByteArray(0),
                    )
                }
            }.onFailure { Log.w(TAG, "Page image request failed for source $sourceId", it) }.getOrNull()
            if (pageResponse != null && pageResponse.code in 200..299) return pageResponse
        }
        val requestBuilder = OkRequest.Builder().url(url)
        val client = if (source is HttpSource) {
            requestBuilder.headers(source.headers)
            source.client
        } else {
            TachiyomiRuntime.network.client
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            return HttpResponse(
                if (response.isSuccessful) 200 else response.code,
                response.header("Content-Type") ?: "image/jpeg",
                bytes,
            )
        }
    }

    private suspend fun getUpdate(sourceId: Long, source: Source, path: String): CachedUpdate {
        val key = "$sourceId|$path"
        val cached = updateCache[key]
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.at < UPDATE_TTL_MS) return cached
        val manga = mangaCache[key] ?: SManga.create().apply {
            url = path
            title = path
        }
        val update = source.getMangaUpdate(manga, emptyList(), true, true)
        val updatedManga = update.manga()
        val updatedChapters = update.chapters()
        mangaCache[key] = updatedManga
        for (chapter in updatedChapters) {
            chapterCache[chapterKey(sourceId, chapter.url)] = chapter
        }
        val result = CachedUpdate(updatedManga, updatedChapters, now)
        updateCache[key] = result
        return result
    }

    private fun chapterKey(sourceId: Long, path: String): String = "$sourceId|$path"

    private fun mangasPageToJson(sourceId: Long, source: Source, page: MangasPage): JSONArray {
        val array = JSONArray()
        for (manga in page.mangas) {
            mangaCache["$sourceId|${manga.url}"] = manga
            array.put(mangaToJson(sourceId, source, manga))
        }
        return array
    }

    private fun resolveCoverUrl(source: Source, raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return ""
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        if (value.startsWith("//")) return "https:$value"
        return runCatching {
            val base = (source as? HttpSource)?.baseUrl
            base?.toHttpUrlOrNull()?.resolve(value)?.toString()
        }.getOrNull() ?: value
    }

    private fun mangaToJson(sourceId: Long, source: Source, manga: SManga): JSONObject {
        val authors = ArrayList<String>()
        manga.author?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.let(authors::addAll)
        manga.artist?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { artist ->
            if (!authors.contains(artist)) authors.add(artist)
        }
        val genres = manga.genres
        return JSONObject()
            .put("source_id", sourceId)
            .put("title", manga.title ?: "")
            .put("author", JSONArray(authors))
            .put("genre", JSONArray(genres))
            .put("status", statusName(manga.status) ?: JSONObject.NULL)
            .put("description", manga.description ?: JSONObject.NULL)
            .put("path", manga.url ?: "")
            .put("cover_url", resolveCoverUrl(source, manga.thumbnail_url))
    }

    private fun statusName(status: Int): String? = when (status) {
        SManga.ONGOING -> "Ongoing"
        SManga.COMPLETED -> "Completed"
        SManga.LICENSED -> "Licensed"
        SManga.PUBLISHING_FINISHED -> "Publishing finished"
        SManga.CANCELLED -> "Cancelled"
        SManga.ON_HIATUS -> "On hiatus"
        else -> null
    }

    private fun chapterToJson(sourceId: Long, chapter: SChapter): JSONObject = JSONObject()
        .put("source_id", sourceId)
        .put("title", chapter.name)
        .put("path", chapter.url)
        .put("number", chapter.chapter_number.toDouble())
        .put("scanlator", chapter.scanlator ?: JSONObject.NULL)
        .put("uploaded", chapter.date_upload)

    // ---------------------------------------------------------------------
    // Source preferences (ConfigurableSource -> Tanoshi InputList)
    // ---------------------------------------------------------------------

    private fun <T> runOnMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: T? = null
        var failure: Throwable? = null
        Handler(Looper.getMainLooper()).post {
            try {
                result = block()
            } catch (t: Throwable) {
                failure = t
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) {
            throw IllegalStateException("Timed out preparing source preferences")
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun buildPreferenceScreen(source: Source): PreferenceScreenBox? {
        if (source !is ConfigurableSource) return null
        return runOnMain {
            val manager = PreferenceManager(context)
            manager.sharedPreferencesName = "source_${source.id}"
            val screen = manager.createPreferenceScreen(context)
            source.setupPreferenceScreen(screen)
            PreferenceScreenBox(screen, source.getSourcePreferences())
        }
    }

    private data class PreferenceScreenBox(
        val screen: androidx.preference.PreferenceScreen,
        val preferences: android.content.SharedPreferences,
    )

    private fun preferencesToInputs(source: Source): List<JSONObject> {
        val box = runCatching { buildPreferenceScreen(source) }
            .onFailure { Log.w(TAG, "Could not build source preferences", it) }
            .getOrNull() ?: return emptyList()
        val inputs = ArrayList<JSONObject>()
        for (index in 0 until box.screen.preferenceCount) {
            val child = box.screen.getPreference(index)
            preferenceToInput(child, box.preferences)?.let(inputs::add)
        }
        return inputs
    }

    private fun preferenceToInput(pref: Preference, prefs: android.content.SharedPreferences): JSONObject? {
        val key = pref.key
        val title = pref.title?.toString()?.takeIf { it.isNotBlank() }
            ?: key
            ?: pref.javaClass.simpleName
        return when (pref) {
            is PreferenceGroup -> {
                val children = JSONArray()
                for (index in 0 until pref.preferenceCount) {
                    val child = pref.getPreference(index)
                    preferenceToInput(child, prefs)?.let(children::put)
                }
                if (children.length() == 0 && pref !is androidx.preference.PreferenceScreen) {
                    // Plain headers/categories with no children are still kept as
                    // empty groups so tree indexes stay aligned when applying.
                    JSONObject().put(
                        "Group",
                        JSONObject().put("name", title).put("state", JSONArray()),
                    )
                } else {
                    JSONObject().put(
                        "Group",
                        JSONObject().put("name", title).put("state", children),
                    )
                }
            }
            is EditTextPreference -> {
                val stored = if (key != null && prefs.contains(key)) prefs.getString(key, "") else pref.text
                JSONObject().put(
                    "Text",
                    JSONObject().put("name", title).put("state", stored ?: ""),
                )
            }
            is SwitchPreferenceCompat -> {
                val checked = if (key != null && prefs.contains(key)) {
                    prefs.getBoolean(key, false)
                } else {
                    pref.isChecked
                }
                JSONObject().put(
                    "Checkbox",
                    JSONObject().put("name", title).put("state", checked),
                )
            }
            is CheckBoxPreference -> {
                val checked = if (key != null && prefs.contains(key)) {
                    prefs.getBoolean(key, false)
                } else {
                    pref.isChecked
                }
                JSONObject().put(
                    "Checkbox",
                    JSONObject().put("name", title).put("state", checked),
                )
            }
            is ListPreference -> {
                val entries = pref.entries ?: emptyArray()
                val entryValues = pref.entryValues ?: emptyArray()
                val stored = if (key != null && prefs.contains(key)) {
                    prefs.getString(key, pref.value)
                } else {
                    pref.value
                }
                val index = entryValues.indexOfFirst { it?.toString() == stored }.coerceAtLeast(0)
                val values = JSONArray()
                for (entry in entries) values.put(JSONObject().put("String", entry?.toString() ?: ""))
                JSONObject().put(
                    "Select",
                    JSONObject().put("name", title).put("values", values).put("state", index.toLong()),
                )
            }
            is MultiSelectListPreference -> {
                val entries = pref.entries ?: emptyArray()
                val entryValues = pref.entryValues ?: emptyArray()
                val stored = if (key != null && prefs.contains(key)) {
                    prefs.getStringSet(key, emptySet()).orEmpty()
                } else {
                    pref.values
                }
                val children = JSONArray()
                entries.forEachIndexed { index, entry ->
                    val value = entryValues.getOrNull(index)?.toString() ?: entry?.toString() ?: ""
                    children.put(
                        JSONObject().put(
                            "Checkbox",
                            JSONObject().put("name", entry?.toString() ?: "").put(
                                "state",
                                stored.contains(value),
                            ),
                        ),
                    )
                }
                JSONObject().put(
                    "Group",
                    JSONObject().put("name", title).put("state", children),
                )
            }
            else -> JSONObject().put(
                "Group",
                JSONObject().put("name", title).put("state", JSONArray()),
            )
        }
    }

    private fun applyInputsToPreferences(source: Source, inputs: JSONArray?) {
        if (inputs == null) return
        val box = runCatching { buildPreferenceScreen(source) }.getOrNull() ?: return
        val editor = box.preferences.edit()
        applyInputsToGroup(box.screen, inputs, box.preferences, editor)
        editor.commit()
    }

    private fun applyInputsToGroup(
        group: PreferenceGroup,
        inputs: JSONArray,
        prefs: android.content.SharedPreferences,
        editor: android.content.SharedPreferences.Editor,
    ) {
        for (index in 0 until group.preferenceCount) {
            val pref = group.getPreference(index)
            val input = inputs.optJSONObject(index) ?: continue
            applyInputToPreference(pref, input, prefs, editor)
        }
    }

    private fun applyInputToPreference(
        pref: Preference,
        input: JSONObject,
        prefs: android.content.SharedPreferences,
        editor: android.content.SharedPreferences.Editor,
    ) {
        when (pref) {
            is PreferenceGroup -> input.optJSONObject("Group")?.optJSONArray("state")?.let { children ->
                applyInputsToGroup(pref, children, prefs, editor)
            }
            is EditTextPreference -> input.optJSONObject("Text")?.let { value ->
                val key = pref.key ?: return@let
                if (value.has("state")) {
                    editor.putString(key, value.optString("state", ""))
                }
            }
            is SwitchPreferenceCompat -> input.optJSONObject("Checkbox")?.let { value ->
                val key = pref.key ?: return@let
                if (value.has("state")) {
                    editor.putBoolean(key, value.optBoolean("state", false))
                }
            }
            is CheckBoxPreference -> input.optJSONObject("Checkbox")?.let { value ->
                val key = pref.key ?: return@let
                if (value.has("state")) {
                    editor.putBoolean(key, value.optBoolean("state", false))
                }
            }
            is ListPreference -> input.optJSONObject("Select")?.let { value ->
                val key = pref.key ?: return@let
                if (value.has("state")) {
                    val selection = value.optInt("state", 0)
                    val entryValue = pref.entryValues?.getOrNull(selection)?.toString()
                    if (entryValue != null) editor.putString(key, entryValue)
                }
            }
            is MultiSelectListPreference -> input.optJSONObject("Group")?.optJSONArray("state")?.let { children ->
                val key = pref.key ?: return@let
                val entryValues = pref.entryValues ?: emptyArray()
                val selected = HashSet<String>()
                for (childIndex in 0 until children.length()) {
                    val child = children.optJSONObject(childIndex) ?: continue
                    val checked = child.optJSONObject("Checkbox")?.optBoolean("state", false) ?: false
                    if (checked) {
                        entryValues.getOrNull(childIndex)?.toString()?.let(selected::add)
                    }
                }
                editor.putStringSet(key, selected)
            }
            else -> Unit
        }
    }

    private fun filtersToInputs(filters: FilterList): List<JSONObject> =
        filters.map { filterToInput(it) }

    private fun filterToInput(filter: Filter<*>): JSONObject = when (filter) {
        is Filter.Text -> JSONObject().put(
            "Text",
            JSONObject().put("name", filter.name).put("state", filter.state ?: JSONObject.NULL),
        )
        is Filter.CheckBox -> JSONObject().put(
            "Checkbox",
            JSONObject().put("name", filter.name).put("state", filter.state),
        )
        is Filter.Select<*> -> {
            val values = JSONArray()
            for (value in filter.values) values.put(JSONObject().put("String", value.toString()))
            JSONObject().put(
                "Select",
                JSONObject()
                    .put("name", filter.name)
                    .put("values", values)
                    .put("state", filter.state.toLong()),
            )
        }
        is Filter.TriState -> JSONObject().put(
            "State",
            JSONObject().put("name", filter.name).put(
                "selected",
                when (filter.state) {
                    1 -> "Included"
                    2 -> "Excluded"
                    else -> "Ignored"
                },
            ),
        )
        is Filter.Sort -> {
            val values = JSONArray()
            for (value in filter.values) values.put(JSONObject().put("String", value))
            val selection = filter.state?.let { state ->
                JSONArray().put(state.index.toLong()).put(state.ascending)
            } ?: JSONObject.NULL
            JSONObject().put(
                "Sort",
                JSONObject()
                    .put("name", filter.name)
                    .put("values", values)
                    .put("selection", selection),
            )
        }
        is Filter.Group<*> -> {
            val children = JSONArray()
            val list = (filter.state as? List<*>)?.filterIsInstance<Filter<*>>().orEmpty()
            for (child in list) children.put(filterToInput(child))
            JSONObject().put(
                "Group",
                JSONObject().put("name", filter.name).put("state", children),
            )
        }
        is Filter.Header, is Filter.Separator -> JSONObject().put(
            "Group",
            JSONObject().put("name", filter.name).put("state", JSONArray()),
        )
        else -> JSONObject().put(
            "Group",
            JSONObject().put("name", filter.name).put("state", JSONArray()),
        )
    }

    private fun applyInputsToFilters(filters: FilterList, inputs: JSONArray?) {
        if (inputs == null) return
        filters.forEachIndexed { index, filter ->
            val input = inputs.optJSONObject(index) ?: return@forEachIndexed
            applyInputToFilter(filter, input)
        }
    }

    private fun applyInputToFilter(filter: Filter<*>, input: JSONObject) {
        when (filter) {
            is Filter.Text -> input.optJSONObject("Text")?.let { value ->
                if (value.has("state") && !value.isNull("state")) {
                    filter.state = value.optString("state", "")
                }
            }
            is Filter.CheckBox -> input.optJSONObject("Checkbox")?.let { value ->
                if (value.has("state") && !value.isNull("state")) {
                    filter.state = value.optBoolean("state", false)
                }
            }
            is Filter.TriState -> input.optJSONObject("State")?.let { value ->
                if (value.has("selected") && !value.isNull("selected")) {
                    filter.state = when (value.optString("selected", "Ignored")) {
                        "Included" -> Filter.TriState.STATE_INCLUDE
                        "Excluded" -> Filter.TriState.STATE_EXCLUDE
                        else -> Filter.TriState.STATE_IGNORE
                    }
                }
            }
            is Filter.Select<*> -> input.optJSONObject("Select")?.let { value ->
                if (value.has("state") && !value.isNull("state")) {
                    filter.state = value.optInt("state", filter.state)
                }
            }
            is Filter.Sort -> input.optJSONObject("Sort")?.let { value ->
                val selection = value.optJSONArray("selection")
                if (selection != null && selection.length() >= 2) {
                    filter.state = Filter.Sort.Selection(
                        selection.optInt(0, 0),
                        selection.optBoolean(1, true),
                    )
                }
            }
            is Filter.Group<*> -> input.optJSONObject("Group")?.let { value ->
                val children = value.optJSONArray("state") ?: return@let
                val filters = (filter.state as? List<*>)?.filterIsInstance<Filter<*>>().orEmpty()
                filters.forEachIndexed { index, child ->
                    val childInput = children.optJSONObject(index) ?: return@forEachIndexed
                    applyInputToFilter(child, childInput)
                }
            }
            else -> Unit
        }
    }

    private fun jsonResponse(value: Any): HttpResponse =
        HttpResponse(200, "application/json", value.toString().toByteArray())

    private data class HttpResponse(val code: Int, val contentType: String, val body: ByteArray)

    private fun readRequest(input: InputStream): HttpRequest? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                headers[line.substring(0, separator).trim().lowercase()] =
                    line.substring(separator + 1).trim()
            }
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(body, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return HttpRequest(
            method = parts[0].uppercase(),
            path = parts[1].substringBefore('?'),
            headers = headers,
            body = if (offset == length) body else body.copyOf(offset),
        )
    }

    private fun readLine(input: InputStream): String? {
        val bytes = ArrayList<Byte>()
        while (true) {
            val value = input.read()
            if (value < 0) return if (bytes.isEmpty()) null else String(bytes.toByteArray(), Charsets.UTF_8)
            if (value == '\n'.code) {
                while (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) {
                    bytes.removeAt(bytes.size - 1)
                }
                return String(bytes.toByteArray(), Charsets.UTF_8)
            }
            bytes.add(value.toByte())
            if (bytes.size > 16 * 1024) return String(bytes.toByteArray(), Charsets.UTF_8)
        }
    }

    private fun writeResponse(socket: Socket, response: HttpResponse) {
        val output = socket.getOutputStream()
        val reason = when (response.code) {
            200 -> "OK"
            404 -> "Not Found"
            500 -> "Internal Server Error"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 ").append(response.code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(response.contentType).append("\r\n")
            append("Content-Length: ").append(response.body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray())
        output.write(response.body)
        output.flush()
    }

    companion object {
        private const val TAG = "KeiyoushiBridge"
        private const val MANIFEST_NAME = "keiyoushi-bridge.json"
        private const val UPDATE_TTL_MS = 5 * 60 * 1000L

        @Volatile private var instance: KeiyoushiBridgeServer? = null

        @Synchronized
        fun ensureStarted(context: Context): KeiyoushiBridgeServer {
            instance?.let { return it }
            val appContext = context.applicationContext
            TachiyomiRuntime.initialize(appContext)
            val server = KeiyoushiBridgeServer(appContext)
            server.start()
            instance = server
            return server
        }

        fun refresh(context: Context) {
            ensureStarted(context).refresh()
        }

        /** Test hook: serve an injected source list without Android Dex loading. */
        fun startForTest(
            context: Context,
            loader: () -> List<LoadedSource>,
        ): KeiyoushiBridgeServer {
            TachiyomiRuntime.initialize(context.applicationContext)
            val server = KeiyoushiBridgeServer(context.applicationContext, loader)
            server.start()
            return server
        }
    }
}
