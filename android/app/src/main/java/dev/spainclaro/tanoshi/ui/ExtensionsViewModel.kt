package dev.spainclaro.tanoshi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.spainclaro.tanoshi.R
import dev.spainclaro.tanoshi.extensions.CatalogExtension
import dev.spainclaro.tanoshi.extensions.CatalogFetchResult
import dev.spainclaro.tanoshi.extensions.ExtensionManager
import dev.spainclaro.tanoshi.extensions.ExtensionRepository
import dev.spainclaro.tanoshi.extensions.ExtensionRepositoryKind
import dev.spainclaro.tanoshi.extensions.InstalledExtension
import dev.spainclaro.tanoshi.extensions.RepositoryFailure
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiExtension
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiRepository
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiBridgeServer
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiRuntime
import dev.spainclaro.tanoshi.extensions.keiyoushi.KeiyoushiStore
import dev.spainclaro.tanoshi.server.RunState
import dev.spainclaro.tanoshi.server.ServerStateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Snapshot of the Sources/Extensions screen: configured repositories, the
 * merged catalog (with per-repository failures), what is installed on the
 * device, the enable/disable markers and any in-flight operation.
 *
 * After a mutation the app asks the running server to hot-reload its plugins;
 * [restartRequired] is only set when that call fails (e.g. the server is
 * stopped) so the user can start/restart it to apply the change.
 */
private val LANGUAGE_TAG_REGEX = Regex("""\(([A-Za-z]{2,3})\)""")

/** Lowercase language tags found in a catalog description, e.g. `(en)` -> `"en"`. */
fun sourceLanguageTags(description: String?): List<String> = LANGUAGE_TAG_REGEX
    .findAll(description.orEmpty())
    .map { it.groupValues[1].lowercase(Locale.US) }
    .distinct()
    .toList()

const val SOURCE_UNTAGGED_TAG = "notags"

/** Language tags of an installed Tanoshi source; untagged sources use `notags`. */
fun installedTanoshiTags(extension: InstalledExtension): List<String> =
    sourceLanguageTags(extension.catalog?.description).ifEmpty { listOf(SOURCE_UNTAGGED_TAG) }

/** Language tags of an installed Keiyoushi extension; untagged ones use `notags`. */
fun installedKeiyoushiTags(item: KeiyoushiInstalledItem): List<String> = item.languages
    .map { it.lowercase(Locale.US) }
    .filter { it.isNotBlank() }
    .distinct()
    .ifEmpty { listOf(SOURCE_UNTAGGED_TAG) }

/** Language tags advertised by a Keiyoushi catalog extension's sources. */
fun keiyoushiExtensionTags(extension: KeiyoushiExtension): List<String> = extension.sources
    .map { it.language.trim().lowercase(Locale.US) }
    .filter { it.isNotEmpty() }
    .distinct()

data class KeiyoushiCatalogItem(
    val extension: KeiyoushiExtension,
    val repository: KeiyoushiRepository,
)

data class KeiyoushiFailure(
    val label: String,
    val message: String,
)

data class KeiyoushiInstalledItem(
    val file: File,
    val packageName: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val sources: List<String>,
    val languages: List<String> = emptyList(),
    val error: String?,
    val sourcesLoaded: Boolean = true,
)

/** Progress of a bulk install/uninstall batch (1-based current item). */
data class BulkProgress(
    val current: Int,
    val total: Int,
    val label: String,
)

data class ExtensionsUiState(
    val repositories: List<ExtensionRepository> = emptyList(),
    val repositoriesLoaded: Boolean = false,
    val catalog: List<CatalogExtension> = emptyList(),
    val repositoryFailures: List<RepositoryFailure> = emptyList(),
    val installed: List<InstalledExtension> = emptyList(),
    val catalogLoading: Boolean = false,
    val catalogLoaded: Boolean = false,
    val catalogError: String? = null,
    val installingName: String? = null,
    val installProgress: Float? = null,
    val removingName: String? = null,
    val togglingName: String? = null,
    val installError: String? = null,
    val restartRequired: Boolean = false,
    val keiyoushiCatalog: List<KeiyoushiCatalogItem> = emptyList(),
    val keiyoushiFailures: List<KeiyoushiFailure> = emptyList(),
    val keiyoushiInstalled: List<KeiyoushiInstalledItem> = emptyList(),
    val keiyoushiLoading: Boolean = false,
    val keiyoushiLoaded: Boolean = false,
    val keiyoushiInstalling: String? = null,
    val bulkProgress: BulkProgress? = null,
) {
    val busy: Boolean
        get() = installingName != null || removingName != null || togglingName != null ||
            keiyoushiInstalling != null
}

/** One-shot events the app shell turns into snackbars. */
sealed interface ExtensionsEvent {
    /** The on-disk extensions changed; offer a Restart server / Start server action. */
    data object RestartRequired : ExtensionsEvent

    /** Plain message snackbar (repository added/removed, failures). */
    data class ShowMessage(val text: String) : ExtensionsEvent
}

/**
 * All extension work happens here so it survives tab switches: repositories are
 * loaded from [ExtensionManager], the merged catalog is fetched once
 * (retryable) and every mutation (install/update/remove/enable/disable) runs
 * off the main thread. UI state is exposed as an immutable snapshot; one-shot
 * messages go through [events].
 */
class ExtensionsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext get() = getApplication<Application>().applicationContext

    // Constructed lazily so the manager is first touched on Dispatchers.IO.
    private val manager: ExtensionManager by lazy { ExtensionManager(appContext) }
    private val keiyoushiStore: KeiyoushiStore by lazy { KeiyoushiStore(appContext) }
    private val keiyoushiRuntime: KeiyoushiRuntime by lazy { KeiyoushiRuntime(appContext) }

    private val _uiState = MutableStateFlow(ExtensionsUiState())
    val uiState: StateFlow<ExtensionsUiState> = _uiState.asStateFlow()

    private val _events = Channel<ExtensionsEvent>(Channel.BUFFERED)
    val events: Flow<ExtensionsEvent> = _events.receiveAsFlow()

    init {
        refreshRepositories()
        refreshInstalled()
        refreshKeiyoushi()
        // A (re)started server reloads the plugins, so the on-disk state matches
        // the running process again and the restart banner can go away.
        viewModelScope.launch {
            ServerStateRepository.state.collect { snapshot ->
                if (snapshot.state == RunState.STARTING) {
                    _uiState.update { state ->
                        if (state.restartRequired) state.copy(restartRequired = false) else state
                    }
                }
            }
        }
    }

    /** Called whenever the Sources screen becomes visible. */
    fun onScreenVisible() {
        refreshRepositories()
        refreshInstalled()
        loadCatalog()
        refreshKeiyoushi()
    }

    /** Pull-to-refresh equivalent for the header button: re-reads everything. */
    fun refreshAll() {
        viewModelScope.launch {
            refreshRepositoriesSuspend()
            loadCatalogSuspend(force = true)
            refreshKeiyoushiSuspend(force = true)
        }
    }

    fun refreshKeiyoushi(force: Boolean = false) {
        viewModelScope.launch { refreshKeiyoushiSuspend(force) }
    }

    /** Loads the merged catalog unless already present; [force] retries failures. */
    fun loadCatalog(force: Boolean = false) {
        viewModelScope.launch { loadCatalogSuspend(force) }
    }

    fun refreshInstalled() {
        viewModelScope.launch { refreshInstalledSuspend() }
    }

    fun refreshRepositories() {
        viewModelScope.launch { refreshRepositoriesSuspend() }
    }

    /**
     * Adds a custom repository from a direct HTTPS `index.json` URL or a GitHub
     * repository link. The backend resolves/normalises it and persists it.
     * Failures are returned so the dialog can show them inline.
     */
    suspend fun addRepository(input: String): Result<Unit> {
        val result: Result<Unit> = withContext(Dispatchers.IO) {
            try {
                manager.addRepository(input.trim())
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                Result.failure(throwable)
            }
        }.map { }
        result.fold(
            onSuccess = {
                refreshRepositoriesSuspend()
                loadCatalogSuspend(force = true)
                refreshKeiyoushiSuspend(force = true)
                _events.trySend(ExtensionsEvent.ShowMessage(string(R.string.extensions_repositories_added)))
            },
            onFailure = {
                // Rendered inline in the "Add repository" dialog.
            },
        )
        return result
    }

    /** Removes a custom repository and refreshes the catalog around it. */
    fun removeRepository(repository: ExtensionRepository) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    manager.removeRepository(repository.catalogUrl)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Result.failure(throwable)
                }
            }
            result.fold(
                onSuccess = {
                    refreshRepositoriesSuspend()
                    loadCatalogSuspend(force = true)
                    refreshKeiyoushiSuspend(force = true)
                    _events.trySend(
                        ExtensionsEvent.ShowMessage(string(R.string.extensions_repositories_removed)),
                    )
                },
                onFailure = { error ->
                    _events.trySend(
                        ExtensionsEvent.ShowMessage(
                            string(
                                R.string.extensions_repositories_remove_failed,
                                error.message ?: string(R.string.extensions_error_generic),
                            ),
                        ),
                    )
                },
            )
        }
    }

    private suspend fun applyMutation(clearState: () -> Unit): Boolean {
        clearState()
        refreshInstalledSuspend()
        return if (manager.reloadRunningServer().isSuccess) {
            _uiState.update { it.copy(restartRequired = false) }
            _events.trySend(ExtensionsEvent.ShowMessage(string(R.string.extensions_reloaded)))
            true
        } else {
            _uiState.update { it.copy(restartRequired = true) }
            _events.trySend(ExtensionsEvent.RestartRequired)
            false
        }
    }

    /** Downloads and installs (or replaces) the catalog entry; clears disabled. */
    fun install(entry: CatalogExtension) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    installingName = entry.name,
                    installProgress = 0f,
                    installError = null,
                )
            }
            val result = withContext(Dispatchers.IO) {
                try {
                    manager.install(entry) { downloaded, total ->
                        val progress = if (total > 0L) {
                            (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        _uiState.update { current -> current.copy(installProgress = progress) }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Result.failure(throwable)
                }
            }
            result.fold(
                onSuccess = {
                    applyMutation {
                        _uiState.update {
                            it.copy(installingName = null, installProgress = null)
                        }
                    }
                },
                onFailure = { error ->
                    val message = string(
                        R.string.extensions_install_failed,
                        entry.displayName,
                        error.message ?: string(R.string.extensions_error_generic),
                    )
                    _uiState.update {
                        it.copy(
                            installingName = null,
                            installProgress = null,
                            installError = message,
                        )
                    }
                },
            )
        }
    }

    /**
     * Installs every installed source that has an available catalog update,
     * sequentially, then reloads the running server once.
     */
    fun updateAll() {
        val snapshot = _uiState.value
        if (snapshot.busy) return
        val updates = snapshot.installed
            .filter { it.updateAvailable }
            .mapNotNull { it.catalog }
        val keiyoushiUpdates = snapshot.keiyoushiInstalled.mapNotNull { installed ->
            snapshot.keiyoushiCatalog
                .filter {
                    it.extension.packageName == installed.packageName &&
                        it.extension.versionCode > installed.versionCode
                }
                .maxByOrNull { it.extension.versionCode }
                ?.let { installed to it }
        }
        if (updates.isEmpty() && keiyoushiUpdates.isEmpty()) {
            _events.trySend(ExtensionsEvent.ShowMessage(string(R.string.extensions_update_none)))
            return
        }
        viewModelScope.launch {
            var succeeded = 0
            val failed = mutableListOf<String>()
            for (entry in updates) {
                _uiState.update {
                    it.copy(installingName = entry.name, installProgress = 0f, installError = null)
                }
                val result = withContext(Dispatchers.IO) {
                    try {
                        manager.install(entry) { downloaded, total ->
                            val progress = if (total > 0L) {
                                (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            _uiState.update { current -> current.copy(installProgress = progress) }
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = { succeeded += 1 },
                    onFailure = { error -> failed.add(entry.displayName) },
                )
            }

            for ((installed, item) in keiyoushiUpdates) {
                _uiState.update {
                    it.copy(
                        keiyoushiInstalling = item.extension.packageName,
                        installError = null,
                    )
                }
                val result = withContext(Dispatchers.IO) {
                    try {
                        keiyoushiStore.installExtension(item.extension, item.repository)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = {
                        succeeded += 1
                        withContext(Dispatchers.IO) {
                            runCatching { KeiyoushiBridgeServer.refresh(appContext) }
                        }
                    },
                    onFailure = { failed.add(installed.displayName) },
                )
            }
            if (keiyoushiUpdates.isNotEmpty()) {
                refreshKeiyoushiInstalledSuspend()
            }
            applyMutation {
                _uiState.update {
                    it.copy(
                        installingName = null,
                        installProgress = null,
                        keiyoushiInstalling = null,
                    )
                }
            }
            if (failed.isEmpty()) {
                _events.trySend(
                    ExtensionsEvent.ShowMessage(
                        string(R.string.extensions_update_done, succeeded),
                    ),
                )
            } else {
                val message = string(
                    R.string.extensions_update_partial,
                    succeeded,
                    failed.size,
                )
                _uiState.update { it.copy(installError = message) }
                _events.trySend(ExtensionsEvent.ShowMessage(message))
            }
        }
    }

    /** Removes the user-installed copy; bundled copies are only disabled. */
    fun remove(extension: InstalledExtension) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(removingName = extension.name, installError = null) }
            val result = withContext(Dispatchers.IO) {
                try {
                    manager.remove(extension.name)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Result.failure(throwable)
                }
            }
            result.fold(
                onSuccess = {
                    applyMutation {
                        _uiState.update { it.copy(removingName = null) }
                    }
                },
                onFailure = { error ->
                    val message = string(
                        R.string.extensions_remove_failed,
                        extension.displayName,
                        error.message ?: string(R.string.extensions_error_generic),
                    )
                    _uiState.update {
                        it.copy(removingName = null, installError = message)
                    }
                },
            )
        }
    }

    /**
     * Enables/disables an extension without deleting it (the backend writes or
     * removes a marker for bundled and user copies alike).
     */
    fun setExtensionEnabled(extension: InstalledExtension, enabled: Boolean) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update { it.copy(togglingName = extension.name, installError = null) }
            val result = withContext(Dispatchers.IO) {
                try {
                    manager.setExtensionEnabled(extension.name, enabled)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Result.failure(throwable)
                }
            }
            result.fold(
                onSuccess = {
                    applyMutation {
                        _uiState.update { it.copy(togglingName = null) }
                    }
                },
                onFailure = { error ->
                    val message = string(
                        R.string.extensions_toggle_failed,
                        extension.displayName,
                        error.message ?: string(R.string.extensions_error_generic),
                    )
                    _uiState.update {
                        it.copy(togglingName = null, installError = message)
                    }
                },
            )
        }
    }


    /**
     * Installs every Tanoshi catalog source that is not currently active and
     * either has no language tag (always included) or has at least one tag in
     * [includedTags] (e.g. `en`, `all`, `ja`).
     */
    fun installAllTanoshi(includedTags: Set<String>) {
        val snapshot = _uiState.value
        if (snapshot.busy) return
        val active = snapshot.installed
            .filterNot { it.disabled }
            .map { it.name.lowercase(Locale.US) }
            .toSet()
        val wantedTags = includedTags.map { it.lowercase(Locale.US) }.toSet()
        val targets = snapshot.catalog.filter { entry ->
            if (entry.name.lowercase(Locale.US) in active) {
                false
            } else {
                val tags = sourceLanguageTags(entry.description)
                tags.isEmpty() || tags.any { it in wantedTags }
            }
        }
        if (targets.isEmpty()) {
            _events.trySend(
                ExtensionsEvent.ShowMessage(
                    string(R.string.extensions_install_all_none_tags),
                ),
            )
            return
        }
        viewModelScope.launch {
            var succeeded = 0
            val failed = mutableListOf<String>()
            for ((index, entry) in targets.withIndex()) {
                _uiState.update {
                    it.copy(
                        installingName = entry.name,
                        installProgress = 0f,
                        installError = null,
                        bulkProgress = BulkProgress(
                            current = index + 1,
                            total = targets.size,
                            label = entry.displayName,
                        ),
                    )
                }
                val result = withContext(Dispatchers.IO) {
                    try {
                        manager.install(entry) { downloaded, total ->
                            val progress = if (total > 0L) {
                                (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            } else {
                                null
                            }
                            _uiState.update { current -> current.copy(installProgress = progress) }
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = { succeeded += 1 },
                    onFailure = { error ->
                        failed.add("${entry.displayName} (${error.message ?: string(R.string.extensions_error_generic)})")
                    },
                )
            }

            applyMutation {
                _uiState.update {
                    it.copy(
                        installingName = null,
                        installProgress = null,
                        bulkProgress = null,
                    )
                }
            }
            val message = if (failed.isEmpty()) {
                string(R.string.extensions_install_all_done, succeeded)
            } else {
                string(R.string.extensions_install_all_partial, succeeded, failed.size)
            }
            if (failed.isNotEmpty()) _uiState.update { it.copy(installError = message) }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
        }
    }

    /**
     * Installs every uninstalled Keiyoushi catalog extension that either has
     * no language tag (always included) or has a source tag in [includedTags].
     */
    fun installAllKeiyoushi(includedTags: Set<String>) {
        val snapshot = _uiState.value
        if (snapshot.busy) return
        val active = snapshot.keiyoushiInstalled.map { it.packageName }.toSet()
        val wantedTags = includedTags.map { it.lowercase(Locale.US) }.toSet()
        val targets = snapshot.keiyoushiCatalog
            .distinctBy { it.extension.packageName }
            .filter { item ->
                val extension = item.extension
                if (extension.packageName in active) {
                    false
                } else {
                    val tags = keiyoushiExtensionTags(extension)
                    tags.isEmpty() || tags.any { it in wantedTags }
                }
            }
        if (targets.isEmpty()) {
            _events.trySend(
                ExtensionsEvent.ShowMessage(
                    string(R.string.extensions_install_all_none_keiyoushi_tags),
                ),
            )
            return
        }
        viewModelScope.launch {
            var succeeded = 0
            val failed = mutableListOf<String>()
            for ((index, item) in targets.withIndex()) {
                val extension = item.extension
                _uiState.update {
                    it.copy(
                        keiyoushiInstalling = extension.packageName,
                        installError = null,
                        bulkProgress = BulkProgress(
                            current = index + 1,
                            total = targets.size,
                            label = extension.name,
                        ),
                    )
                }
                val result = withContext(Dispatchers.IO) {
                    try {
                        keiyoushiStore.installExtension(extension, item.repository)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = { apkFile ->
                        succeeded += 1
                        val installedItem = KeiyoushiInstalledItem(
                            file = apkFile,
                            packageName = extension.packageName,
                            displayName = extension.name,
                            versionName = extension.versionName,
                            versionCode = extension.versionCode,
                            sources = extension.sources.map { it.name },
                            languages = keiyoushiExtensionTags(extension),
                            error = null,
                        )
                        // Add it to the Installed list right away instead of
                        // waiting for the whole batch to finish.
                        _uiState.update { current ->
                            val remaining = current.keiyoushiInstalled.filterNot {
                                it.packageName == installedItem.packageName
                            }
                            current.copy(keiyoushiInstalled = remaining + installedItem)
                        }
                    },
                    onFailure = { failed.add(extension.name) },
                )
            }
            // Clear the batch bar before the bridge/server refresh so it
            // doesn't sit frozen on the last item.
            _uiState.update {
                it.copy(
                    keiyoushiInstalling = null,
                    bulkProgress = null,
                )
            }
            withContext(Dispatchers.IO) {
                runCatching { KeiyoushiBridgeServer.refresh(appContext) }
            }
            refreshKeiyoushiInstalledSuspend()
            applyMutation {
                _uiState.update {
                    it.copy(
                        keiyoushiInstalling = null,
                        bulkProgress = null,
                    )
                }
            }
            val message = if (failed.isEmpty()) {
                string(R.string.extensions_install_all_done, succeeded)
            } else {
                string(R.string.extensions_install_all_partial, succeeded, failed.size)
            }
            if (failed.isNotEmpty()) _uiState.update { it.copy(installError = message) }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
        }
    }

    /**
     * Removes user-installed Tanoshi sources and disables bundled Tanoshi
     * sources whose language tags intersect [selectedTags]. `notags` selects
     * installed Tanoshi sources with no language tag.
     */
    fun uninstallAllTanoshi(selectedTags: Set<String>) {
        val snapshot = _uiState.value
        if (snapshot.busy) return
        val wanted = selectedTags.map { it.lowercase(Locale.US) }.toSet()
        if (wanted.isEmpty()) {
            _events.trySend(
                ExtensionsEvent.ShowMessage(string(R.string.extensions_uninstall_all_select_one)),
            )
            return
        }
        val installed = snapshot.installed.filter { extension ->
            installedTanoshiTags(extension).any { it in wanted }
        }
        if (installed.isEmpty()) {
            val message = if (snapshot.installed.isEmpty()) {
                string(R.string.extensions_uninstall_all_none)
            } else {
                string(R.string.extensions_uninstall_all_none_selected)
            }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
            return
        }
        viewModelScope.launch {
            var succeeded = 0
            var failed = 0
            for (extension in installed) {
                _uiState.update { it.copy(removingName = extension.name, installError = null) }
                val result = withContext(Dispatchers.IO) {
                    try {
                        if (extension.userInstalled) {
                            manager.remove(extension.name).getOrThrow()
                        }
                        if (extension.bundled) {
                            manager.setExtensionEnabled(extension.name, false).getOrThrow()
                        }
                        Result.success(Unit)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = { succeeded += 1 },
                    onFailure = { failed += 1 },
                )
            }
            applyMutation {
                _uiState.update { it.copy(removingName = null) }
            }
            val message = if (failed == 0) {
                string(R.string.extensions_uninstall_all_done, succeeded)
            } else {
                string(R.string.extensions_uninstall_all_partial, succeeded, failed)
            }
            if (failed > 0) _uiState.update { it.copy(installError = message) }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
        }
    }

    /**
     * Removes installed Keiyoushi extensions whose source language tags
     * intersect [selectedTags]. `notags` selects untagged extensions.
     */
    fun uninstallAllKeiyoushi(selectedTags: Set<String>) {
        val snapshot = _uiState.value
        if (snapshot.busy) return
        val wanted = selectedTags.map { it.lowercase(Locale.US) }.toSet()
        if (wanted.isEmpty()) {
            _events.trySend(
                ExtensionsEvent.ShowMessage(string(R.string.extensions_uninstall_all_select_one)),
            )
            return
        }
        val keiyoushi = snapshot.keiyoushiInstalled.filter { item ->
            installedKeiyoushiTags(item).any { it in wanted }
        }
        if (keiyoushi.isEmpty()) {
            val message = if (snapshot.keiyoushiInstalled.isEmpty()) {
                string(R.string.extensions_uninstall_all_none)
            } else {
                string(R.string.extensions_uninstall_all_none_selected)
            }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
            return
        }
        viewModelScope.launch {
            var succeeded = 0
            var failed = 0
            for (item in keiyoushi) {
                _uiState.update {
                    it.copy(keiyoushiInstalling = item.packageName, installError = null)
                }
                val result = withContext(Dispatchers.IO) {
                    try {
                        item.file.delete()
                        File(item.file.absolutePath + ".meta.json").delete()
                        Result.success(Unit)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (throwable: Throwable) {
                        Result.failure(throwable)
                    }
                }
                result.fold(
                    onSuccess = {
                        succeeded += 1
                        withContext(Dispatchers.IO) {
                            runCatching { KeiyoushiBridgeServer.refresh(appContext) }
                        }
                    },
                    onFailure = { failed += 1 },
                )
            }
            refreshKeiyoushiInstalledSuspend()
            applyMutation {
                _uiState.update { it.copy(keiyoushiInstalling = null) }
            }
            val message = if (failed == 0) {
                string(R.string.extensions_uninstall_all_done, succeeded)
            } else {
                string(R.string.extensions_uninstall_all_partial, succeeded, failed)
            }
            if (failed > 0) _uiState.update { it.copy(installError = message) }
            _events.trySend(ExtensionsEvent.ShowMessage(message))
        }
    }

    fun installKeiyoushi(item: KeiyoushiCatalogItem) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    keiyoushiInstalling = item.extension.packageName,
                    installError = null,
                )
            }
            val result = withContext(Dispatchers.IO) {
                try {
                    keiyoushiStore.installExtension(item.extension, item.repository)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Result.failure(throwable)
                }
            }
            result.fold(
                onSuccess = {
                    refreshKeiyoushiInstalledSuspend()
                    withContext(Dispatchers.IO) {
                        runCatching { KeiyoushiBridgeServer.refresh(appContext) }
                    }
                    val reloaded = manager.reloadRunningServer().isSuccess
                    _uiState.update {
                        it.copy(
                            keiyoushiInstalling = null,
                            restartRequired = !reloaded,
                        )
                    }
                    _events.trySend(
                        ExtensionsEvent.ShowMessage(
                            string(R.string.extensions_keiyoushi_installed_done, item.extension.name),
                        ),
                    )
                    if (!reloaded) _events.trySend(ExtensionsEvent.RestartRequired)
                },
                onFailure = { error ->
                    val message = string(
                        R.string.extensions_keiyoushi_install_failed,
                        item.extension.name,
                        error.message ?: string(R.string.extensions_error_generic),
                    )
                    _uiState.update {
                        it.copy(keiyoushiInstalling = null, installError = message)
                    }
                },
            )
        }
    }

    fun removeKeiyoushi(item: KeiyoushiInstalledItem) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { item.file.delete() }
                runCatching { File(item.file.absolutePath + ".meta.json").delete() }
            }
            refreshKeiyoushiInstalledSuspend()
            withContext(Dispatchers.IO) {
                runCatching { KeiyoushiBridgeServer.refresh(appContext) }
            }
            val reloaded = manager.reloadRunningServer().isSuccess
            _uiState.update { it.copy(restartRequired = !reloaded) }
            _events.trySend(
                ExtensionsEvent.ShowMessage(
                    string(R.string.extensions_keiyoushi_removed, item.displayName),
                ),
            )
            if (!reloaded) _events.trySend(ExtensionsEvent.RestartRequired)
        }
    }

    private suspend fun refreshKeiyoushiSuspend(force: Boolean) {
        // On a fresh app start this can run before `refreshRepositories()`
        // finishes. Wait for the saved repositories first, otherwise the
        // Keiyoushi catalog is marked loaded while still empty and the saved
        // Keiyoushi repository never gets fetched.
        if (!_uiState.value.repositoriesLoaded) {
            refreshRepositoriesSuspend()
        }
        val snapshot = _uiState.value
        if (snapshot.keiyoushiLoading) return
        if (!force && snapshot.keiyoushiLoaded && snapshot.repositoriesLoaded) return
        _uiState.update { it.copy(keiyoushiLoading = true) }
        val repos = snapshot.repositories
            .filter { it.kind == ExtensionRepositoryKind.KEIYOUSHI }
            .map { KeiyoushiRepository(it.catalogUrl, it.label) }
        val result = withContext(Dispatchers.IO) {
            val entries = ArrayList<KeiyoushiCatalogItem>()
            val failures = ArrayList<KeiyoushiFailure>()
            for (repo in repos) {
                try {
                    val index = keiyoushiStore.fetchCatalog(repo)
                    index.extensions.forEach { extension ->
                        entries.add(KeiyoushiCatalogItem(extension, repo))
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    failures.add(
                        KeiyoushiFailure(
                            repo.label,
                            throwable.message ?: "Could not load this repository",
                        ),
                    )
                }
            }
            entries.sortBy { it.extension.name.lowercase(Locale.US) }
            Pair(entries, failures)
        }
        refreshKeiyoushiInstalledSuspend()
        _uiState.update {
            it.copy(
                keiyoushiCatalog = result.first,
                keiyoushiFailures = result.second,
                keiyoushiLoading = false,
                keiyoushiLoaded = true,
            )
        }
    }

    private suspend fun refreshKeiyoushiInstalledSuspend() {
        val (installed, pendingLoad) = withContext(Dispatchers.IO) {
            val items = ArrayList<KeiyoushiInstalledItem>()
            val pending = ArrayList<File>()
            for (apk in keiyoushiRuntime.installedApks()) {
                // Fast path: metadata sidecar avoids PackageManager/Dex parsing
                // for hundreds of installed APKs.
                val sidecar = runCatching { keiyoushiRuntime.readSidecarMetadata(apk) }.getOrNull()
                val metadata = sidecar ?: runCatching { keiyoushiRuntime.readMetadata(apk) }.getOrNull()
                val sources = sidecar?.sources
                if (sidecar != null && sources != null) {
                    items.add(
                        KeiyoushiInstalledItem(
                            file = apk,
                            packageName = sidecar.packageName,
                            displayName = sidecar.name ?: apk.name.removeSuffix(".apk"),
                            versionName = sidecar.versionName,
                            versionCode = sidecar.versionCode,
                            sources = sources,
                            languages = sidecar.languages.orEmpty(),
                            error = null,
                            sourcesLoaded = true,
                        ),
                    )
                } else {
                    items.add(
                        KeiyoushiInstalledItem(
                            file = apk,
                            packageName = metadata?.packageName ?: apk.name,
                            displayName = metadata?.name ?: apk.name.removeSuffix(".apk"),
                            versionName = metadata?.versionName ?: "",
                            versionCode = metadata?.versionCode ?: 0L,
                            sources = emptyList(),
                            languages = emptyList(),
                            error = null,
                            sourcesLoaded = false,
                        ),
                    )
                    pending.add(apk)
                }
            }
            Pair(items, pending)
        }
        _uiState.update { it.copy(keiyoushiInstalled = installed) }

        // Legacy APKs have sidecars without source/language info. Load those
        // one by one after the list is already visible, updating cards as each
        // finishes (loadExtension also enriches the sidecar for next time).
        for (apk in pendingLoad) {
            val updated = withContext(Dispatchers.IO) {
                val loadResult = runCatching { keiyoushiRuntime.loadExtension(apk) }.getOrNull()
                val failure = loadResult?.exceptionOrNull()
                val extension = loadResult?.getOrNull()
                val metadata = runCatching { keiyoushiRuntime.readMetadata(apk) }.getOrNull()
                KeiyoushiInstalledItem(
                    file = apk,
                    packageName = metadata?.packageName ?: apk.name,
                    displayName = extension?.displayName
                        ?: metadata?.name
                        ?: apk.name.removeSuffix(".apk"),
                    versionName = metadata?.versionName ?: "",
                    versionCode = metadata?.versionCode ?: 0L,
                    sources = extension?.sources?.map { it.name } ?: emptyList(),
                    languages = extension?.sources
                        ?.map { it.lang.trim().lowercase(Locale.US) }
                        ?.filter { it.isNotEmpty() }
                        ?.distinct()
                        .orEmpty(),
                    error = failure?.message,
                    sourcesLoaded = true,
                )
            }
            _uiState.update { state ->
                state.copy(
                    keiyoushiInstalled = state.keiyoushiInstalled.map { item ->
                        if (item.file == apk) updated else item
                    },
                )
            }
        }
    }

    fun dismissInstallError() {
        _uiState.update { it.copy(installError = null) }
    }

    // --- Internals ---------------------------------------------------------

    private suspend fun refreshRepositoriesSuspend() {
        val repositories = withContext(Dispatchers.IO) {
            try {
                manager.repositories()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                _uiState.value.repositories
            }
        }
        _uiState.update { it.copy(repositories = repositories, repositoriesLoaded = true) }
    }

    private suspend fun refreshInstalledSuspend() {
        val catalog = _uiState.value.catalog
        val installed = withContext(Dispatchers.IO) {
            try {
                manager.listInstalled(catalog)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                _uiState.value.installed
            }
        }
        _uiState.update { it.copy(installed = installed) }
    }

    private suspend fun loadCatalogSuspend(force: Boolean) {
        val snapshot = _uiState.value
        if (snapshot.catalogLoading) return
        if (!force && snapshot.catalogLoaded) return
        _uiState.update { it.copy(catalogLoading = true, catalogError = null) }
        val fetched: CatalogFetchResult? = withContext(Dispatchers.IO) {
            try {
                manager.fetchCatalogs()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                null
            }
        }
        if (fetched == null) {
            _uiState.update {
                it.copy(catalogLoading = false, catalogError = string(R.string.extensions_error_generic))
            }
            return
        }
        val installed = withContext(Dispatchers.IO) {
            try {
                manager.listInstalled(fetched.entries)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                _uiState.value.installed
            }
        }
        _uiState.update {
            it.copy(
                catalog = fetched.entries,
                repositoryFailures = fetched.failures,
                installed = installed,
                catalogLoading = false,
                catalogLoaded = true,
                catalogError = null,
            )
        }
    }

    private fun string(resId: Int, vararg args: Any): String =
        getApplication<Application>().getString(resId, *args)
}
