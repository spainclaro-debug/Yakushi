package dev.spainclaro.tanoshi.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spainclaro.tanoshi.R
import dev.spainclaro.tanoshi.extensions.CatalogExtension
import dev.spainclaro.tanoshi.extensions.ExtensionRepository
import dev.spainclaro.tanoshi.extensions.ExtensionRepositoryKind
import dev.spainclaro.tanoshi.extensions.InstalledExtension
import dev.spainclaro.tanoshi.extensions.RepositoryFailure
import dev.spainclaro.tanoshi.ui.ExtensionsUiState
import dev.spainclaro.tanoshi.ui.KeiyoushiCatalogItem
import dev.spainclaro.tanoshi.ui.KeiyoushiFailure
import dev.spainclaro.tanoshi.ui.KeiyoushiInstalledItem
import dev.spainclaro.tanoshi.ui.components.GlassPillButton
import dev.spainclaro.tanoshi.ui.components.GlassPillColors
import dev.spainclaro.tanoshi.ui.components.GlassPillVariant
import dev.spainclaro.tanoshi.ui.ExtensionsViewModel
import dev.spainclaro.tanoshi.ui.SOURCE_UNTAGGED_TAG
import dev.spainclaro.tanoshi.ui.installedKeiyoushiTags
import dev.spainclaro.tanoshi.ui.installedTanoshiTags
import dev.spainclaro.tanoshi.ui.keiyoushiExtensionTags
import dev.spainclaro.tanoshi.ui.sourceLanguageTags
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Sources / Extensions screen (Suwayomi-style extension manager).
 *
 * It manages extension repositories (default + custom), lists the merged
 * catalog from all of them with per-repository failure reporting, and lets the
 * user install/update/remove/enable/disable extensions. Every mutation only
 * takes effect after a server restart, so all of them raise the shared restart
 * banner/snackbar. Network/disk work is done by [ExtensionsViewModel] off the
 * main thread; this file is UI only.
 */
@Composable
fun ExtensionsScreen(
    viewModel: ExtensionsViewModel,
    serverRunning: Boolean,
    onStartServer: () -> Unit,
    onRestartServer: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var sourceFilter by rememberSaveable { mutableStateOf("") }
    var showTanoshiSources by rememberSaveable { mutableStateOf(true) }
    var showKeiyoushiSources by rememberSaveable { mutableStateOf(true) }
    var addRepositoryVisible by rememberSaveable { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<InstalledExtension?>(null) }
    var pendingRepositoryRemoval by remember { mutableStateOf<ExtensionRepository?>(null) }
    var pendingKeiyoushiRemoval by remember { mutableStateOf<KeiyoushiInstalledItem?>(null) }
    var installAllDialogOrigin by remember { mutableStateOf<SourceOrigin?>(null) }
    var uninstallAllDialogOrigin by remember { mutableStateOf<SourceOrigin?>(null) }

    LaunchedEffect(Unit) {
        viewModel.onScreenVisible()
    }
    LaunchedEffect(selectedTab) {
        if (selectedTab == 1) {
            viewModel.loadCatalog()
            viewModel.refreshKeiyoushi()
        }
    }

    val installedTanoshiNames = remember(state.installed) {
        state.installed.map { it.name }.toSet()
    }
    val installedKeiyoushiPackages = remember(state.keiyoushiInstalled) {
        state.keiyoushiInstalled.map { it.packageName }.toSet()
    }
    val installedEntries = remember(state.installed, state.keiyoushiInstalled) {
        buildList<InstalledSourceEntry> {
            state.installed.forEach { add(InstalledSourceEntry.Tanoshi(it)) }
            state.keiyoushiInstalled.forEach { add(InstalledSourceEntry.Keiyoushi(it)) }
        }.sortedWith(
            compareBy(
                { it.sortName.lowercase(Locale.US) },
                { it.origin.ordinal },
            ),
        )
    }
    val availableEntries = remember(
        state.catalog,
        state.installed,
        state.keiyoushiCatalog,
        state.keiyoushiInstalled,
    ) {
        val tanoshi = state.catalog
            .filter { it.name !in installedTanoshiNames }
            .map { AvailableSourceEntry.Tanoshi(it) }
        val keiyoushi = state.keiyoushiCatalog
            .distinctBy { it.extension.packageName }
            .filter { it.extension.packageName !in installedKeiyoushiPackages }
            .map { AvailableSourceEntry.Keiyoushi(it) }
        (tanoshi + keiyoushi).sortedWith(
            compareBy(
                { it.sortName.lowercase(Locale.US) },
                { it.origin.ordinal },
            ),
        )
    }
    val query = sourceFilter.trim().lowercase(Locale.US)
    val filteredAvailable = remember(
        availableEntries,
        query,
        showTanoshiSources,
        showKeiyoushiSources,
    ) {
        availableEntries
            .filter { entry ->
                when (entry.origin) {
                    SourceOrigin.TANOSHI -> showTanoshiSources
                    SourceOrigin.KEIYOUSHI -> showKeiyoushiSources
                }
            }
            .let { visible ->
                if (query.isEmpty()) visible else visible.filter { it.matches(query) }
            }
    }
    val keiyoushiUpdateCount = state.keiyoushiInstalled.count { installed ->
        state.keiyoushiCatalog.any {
            it.extension.packageName == installed.packageName &&
                it.extension.versionCode > installed.versionCode
        }
    }
    val updatesAvailable = state.installed.count { it.updateAvailable } + keiyoushiUpdateCount
    val installTanoshiTagOptions = remember(state.catalog, state.installed) {
        state.catalog
            .filter { it.name !in installedTanoshiNames }
            .flatMap { entry -> sourceLanguageTags(entry.description) }
            .distinct()
            .sorted()
    }
    val installKeiyoushiTagOptions = remember(state.keiyoushiCatalog, state.keiyoushiInstalled) {
        state.keiyoushiCatalog
            .distinctBy { it.extension.packageName }
            .filter { it.extension.packageName !in installedKeiyoushiPackages }
            .flatMap { item -> keiyoushiExtensionTags(item.extension) }
            .distinct()
            .sorted()
    }
    val uninstallTanoshiTagOptions = remember(state.installed) {
        val tags = state.installed
            .flatMap { extension -> installedTanoshiTags(extension) }
            .toSet()
        tags.filter { it != SOURCE_UNTAGGED_TAG }.sorted() + SOURCE_UNTAGGED_TAG
    }
    val uninstallKeiyoushiTagOptions = remember(state.keiyoushiInstalled) {
        val tags = state.keiyoushiInstalled
            .flatMap { item -> installedKeiyoushiTags(item) }
            .toSet()
        tags.filter { it != SOURCE_UNTAGGED_TAG }.sorted() + SOURCE_UNTAGGED_TAG
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_server),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.extensions_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.extensions_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GlassPillButton(
                    text = if (updatesAvailable > 0) {
                        "${stringResource(R.string.extensions_update_all)} ($updatesAvailable)"
                    } else {
                        stringResource(R.string.extensions_update_all)
                    },
                    onClick = { viewModel.updateAll() },
                    modifier = Modifier.width(92.dp),
                    enabled = !state.busy && updatesAvailable > 0,
                    pillHeight = 30.dp,
                    reflectionHeight = 0.dp,
                    showReflection = false,
                )
                IconButton(
                    onClick = { viewModel.refreshAll() },
                    enabled = !state.catalogLoading,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.extensions_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassPillButton(
                    text = stringResource(R.string.extensions_tab_installed),
                    onClick = { selectedTab = 0 },
                    variant = if (selectedTab == 0) {
                        GlassPillVariant.Primary
                    } else {
                        GlassPillVariant.Secondary
                    },
                    modifier = Modifier.weight(1f),
                    pillHeight = 42.dp,
                )
                GlassPillButton(
                    text = stringResource(R.string.extensions_tab_add),
                    onClick = { selectedTab = 1 },
                    variant = if (selectedTab == 1) {
                        GlassPillVariant.Primary
                    } else {
                        GlassPillVariant.Secondary
                    },
                    modifier = Modifier.weight(1f),
                    pillHeight = 42.dp,
                )
            }
            val bulk = state.bulkProgress
            if (bulk != null) {
                Spacer(Modifier.height(8.dp))
                val total = bulk.total.coerceAtLeast(1)
                val fraction = ((bulk.current - 1).coerceAtLeast(0).toFloat() / total.toFloat())
                    .coerceIn(0f, 1f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(
                            R.string.extensions_bulk_installing,
                            bulk.current.coerceIn(1, total),
                            bulk.total,
                            bulk.label,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.restartRequired) {
                item {
                    RestartRequiredBanner(
                        serverRunning = serverRunning,
                        onStartServer = onStartServer,
                        onRestartServer = onRestartServer,
                    )
                }
            }

            val installError = state.installError
            if (installError != null) {
                item {
                    ErrorBanner(
                        message = installError,
                        onDismiss = viewModel::dismissInstallError,
                    )
                }
            }

            if (selectedTab == 0) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.extensions_section_installed),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.extensions_installed_count,
                                installedEntries.size,
                                installedEntries.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassPillButton(
                            text = stringResource(R.string.extensions_uninstall_all_tanoshi),
                            icon = Icons.Filled.Delete,
                            variant = GlassPillVariant.Secondary,
                            enabled = !state.busy && state.installed.isNotEmpty(),
                            onClick = { uninstallAllDialogOrigin = SourceOrigin.TANOSHI },
                            modifier = Modifier.weight(1f),
                            pillHeight = 46.dp,
                        )
                        GlassPillButton(
                            text = stringResource(R.string.extensions_uninstall_all_keiyoushi),
                            icon = Icons.Filled.Delete,
                            variant = GlassPillVariant.Secondary,
                            enabled = !state.busy && state.keiyoushiInstalled.isNotEmpty(),
                            onClick = { uninstallAllDialogOrigin = SourceOrigin.KEIYOUSHI },
                            modifier = Modifier.weight(1f),
                            pillHeight = 46.dp,
                        )
                    }
                }
                if (installedEntries.isEmpty()) {
                    item {
                        EmptySourcesCard(stringResource(R.string.extensions_installed_empty))
                    }
                } else {
                    items(
                        items = installedEntries,
                        key = { entry -> entry.key },
                    ) { entry ->
                        when (entry) {
                            is InstalledSourceEntry.Tanoshi -> UnifiedTanoshiInstalledCard(
                                extension = entry.extension,
                                busy = state.busy,
                                installing = state.installingName == entry.extension.name,
                                installProgress = if (state.installingName == entry.extension.name) {
                                    state.installProgress
                                } else {
                                    null
                                },
                                removing = state.removingName == entry.extension.name,
                                toggling = state.togglingName == entry.extension.name,
                                onInstall = viewModel::install,
                                onRemove = { pendingRemoval = entry.extension },
                                onSetEnabled = { enabled ->
                                    viewModel.setExtensionEnabled(entry.extension, enabled)
                                },
                            )

                            is InstalledSourceEntry.Keiyoushi -> {
                                val update = state.keiyoushiCatalog.firstOrNull {
                                    it.extension.packageName == entry.item.packageName &&
                                        it.extension.versionCode > entry.item.versionCode
                                }
                                UnifiedKeiyoushiInstalledCard(
                                    item = entry.item,
                                    busy = state.busy,
                                    installing = state.keiyoushiInstalling == entry.item.packageName,
                                    update = update,
                                    onUpdate = { viewModel.installKeiyoushi(it) },
                                    onRemove = { pendingKeiyoushiRemoval = entry.item },
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.extensions_section_repositories),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { addRepositoryVisible = true }) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.extensions_repositories_add))
                        }
                    }
                }
                item {
                    RepositoriesCard(
                        repositories = state.repositories,
                        loaded = state.repositoriesLoaded,
                        onRemove = { repository -> pendingRepositoryRemoval = repository },
                    )
                }
                if (state.repositoryFailures.isNotEmpty()) {
                    item {
                        RepositoryFailuresCard(
                            failures = state.repositoryFailures,
                            onRetry = { viewModel.loadCatalog(force = true) },
                        )
                    }
                }
                if (state.catalogLoading || state.keiyoushiLoading) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                if (state.keiyoushiFailures.isNotEmpty()) {
                    item {
                        KeiyoushiFailuresCard(
                            failures = state.keiyoushiFailures,
                            onRetry = { viewModel.refreshKeiyoushi(force = true) },
                        )
                    }
                }
                val catalogError = state.catalogError
                if (catalogError != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.extensions_add_error, catalogError),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                TextButton(onClick = { viewModel.loadCatalog(force = true) }) {
                                    Text(
                                        text = stringResource(R.string.extensions_add_retry),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.extensions_section_add_sources),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.extensions_installed_count,
                                filteredAvailable.size,
                                filteredAvailable.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = sourceFilter,
                        onValueChange = { sourceFilter = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.extensions_sources_filter)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassPillButton(
                            text = stringResource(
                                if (showTanoshiSources) {
                                    R.string.extensions_toggle_hide_tanoshi
                                } else {
                                    R.string.extensions_toggle_show_tanoshi
                                },
                            ),
                            onClick = { showTanoshiSources = !showTanoshiSources },
                            variant = if (showTanoshiSources) {
                                GlassPillVariant.Primary
                            } else {
                                GlassPillVariant.Secondary
                            },
                            modifier = Modifier.weight(1f),
                            pillHeight = 36.dp,
                        )
                        GlassPillButton(
                            text = stringResource(
                                if (showKeiyoushiSources) {
                                    R.string.extensions_toggle_hide_keiyoushi
                                } else {
                                    R.string.extensions_toggle_show_keiyoushi
                                },
                            ),
                            onClick = { showKeiyoushiSources = !showKeiyoushiSources },
                            variant = if (showKeiyoushiSources) {
                                GlassPillVariant.Primary
                            } else {
                                GlassPillVariant.Secondary
                            },
                            modifier = Modifier.weight(1f),
                            pillHeight = 36.dp,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassPillButton(
                            text = stringResource(R.string.extensions_install_all_tanoshi),
                            icon = Icons.Filled.Download,
                            variant = GlassPillVariant.Primary,
                            enabled = !state.busy && state.catalogLoaded &&
                                state.catalog.any { it.name !in installedTanoshiNames },
                            onClick = { installAllDialogOrigin = SourceOrigin.TANOSHI },
                            modifier = Modifier.weight(1f),
                            pillHeight = 46.dp,
                        )
                        GlassPillButton(
                            text = stringResource(R.string.extensions_install_all_keiyoushi),
                            icon = Icons.Filled.Download,
                            variant = GlassPillVariant.Primary,
                            enabled = !state.busy && state.keiyoushiCatalog.any {
                                it.extension.packageName !in installedKeiyoushiPackages
                            },
                            onClick = { installAllDialogOrigin = SourceOrigin.KEIYOUSHI },
                            modifier = Modifier.weight(1f),
                            pillHeight = 46.dp,
                        )
                    }
                }
                if (filteredAvailable.isEmpty() && !state.catalogLoading && !state.keiyoushiLoading) {
                    item {
                        EmptySourcesCard(
                            stringResource(
                                when {
                                    availableEntries.isEmpty() -> R.string.extensions_available_empty
                                    !showTanoshiSources && !showKeiyoushiSources ->
                                        R.string.extensions_available_hidden
                                    else -> R.string.extensions_available_no_match
                                },
                            ),
                        )
                    }
                } else {
                    items(
                        items = filteredAvailable,
                        key = { entry -> entry.key },
                    ) { entry ->
                        when (entry) {
                            is AvailableSourceEntry.Tanoshi -> UnifiedTanoshiAvailableCard(
                                entry = entry.entry,
                                busy = state.busy,
                                installing = state.installingName == entry.entry.name,
                                installProgress = if (state.installingName == entry.entry.name) {
                                    state.installProgress
                                } else {
                                    null
                                },
                                onInstall = { viewModel.install(entry.entry) },
                            )

                            is AvailableSourceEntry.Keiyoushi -> UnifiedKeiyoushiAvailableCard(
                                item = entry.item,
                                busy = state.busy,
                                installing = state.keiyoushiInstalling == entry.item.extension.packageName,
                                onInstall = { viewModel.installKeiyoushi(entry.item) },
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (addRepositoryVisible) {
        AddRepositoryDialog(
            viewModel = viewModel,
            onDismiss = { addRepositoryVisible = false },
        )
    }

    val removal = pendingRemoval
    if (removal != null) {
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text(stringResource(R.string.extensions_remove_title)) },
            text = { Text(stringResource(R.string.extensions_remove_body, removal.displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.remove(removal)
                        pendingRemoval = null
                    },
                    enabled = !state.busy,
                ) {
                    Text(
                        text = stringResource(R.string.extensions_remove_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoval = null }) {
                    Text(stringResource(R.string.extensions_remove_cancel))
                }
            },
        )
    }

    val repositoryRemoval = pendingRepositoryRemoval
    if (repositoryRemoval != null) {
        AlertDialog(
            onDismissRequest = { pendingRepositoryRemoval = null },
            title = { Text(stringResource(R.string.extensions_repositories_remove_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.extensions_repositories_remove_body,
                        repositoryRemoval.label,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeRepository(repositoryRemoval)
                        pendingRepositoryRemoval = null
                    },
                ) {
                    Text(
                        text = stringResource(R.string.extensions_repositories_remove_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRepositoryRemoval = null }) {
                    Text(stringResource(R.string.extensions_repositories_remove_cancel))
                }
            },
        )
    }

    installAllDialogOrigin?.let { origin ->
        val allTags = if (origin == SourceOrigin.TANOSHI) {
            installTanoshiTagOptions
        } else {
            installKeiyoushiTagOptions
        }
        InstallAllTagsDialog(
            title = stringResource(
                if (origin == SourceOrigin.TANOSHI) {
                    R.string.extensions_install_all_title
                } else {
                    R.string.extensions_install_all_keiyoushi_title
                },
            ),
            allTags = allTags,
            busy = state.busy,
            onDismiss = { installAllDialogOrigin = null },
            onConfirm = { selectedTags ->
                installAllDialogOrigin = null
                if (origin == SourceOrigin.TANOSHI) {
                    viewModel.installAllTanoshi(selectedTags)
                } else {
                    viewModel.installAllKeiyoushi(selectedTags)
                }
            },
        )
    }

    uninstallAllDialogOrigin?.let { origin ->
        val allTags = if (origin == SourceOrigin.TANOSHI) {
            uninstallTanoshiTagOptions
        } else {
            uninstallKeiyoushiTagOptions
        }
        UninstallAllTagsDialog(
            title = stringResource(
                if (origin == SourceOrigin.TANOSHI) {
                    R.string.extensions_uninstall_all_tanoshi_title
                } else {
                    R.string.extensions_uninstall_all_keiyoushi_title
                },
            ),
            allTags = allTags,
            busy = state.busy,
            onDismiss = { uninstallAllDialogOrigin = null },
            onConfirm = { selectedTags ->
                uninstallAllDialogOrigin = null
                if (origin == SourceOrigin.TANOSHI) {
                    viewModel.uninstallAllTanoshi(selectedTags)
                } else {
                    viewModel.uninstallAllKeiyoushi(selectedTags)
                }
            },
        )
    }

    val keiyoushiRemoval = pendingKeiyoushiRemoval
    if (keiyoushiRemoval != null) {
        AlertDialog(
            onDismissRequest = { pendingKeiyoushiRemoval = null },
            title = { Text(stringResource(R.string.extensions_remove_title)) },
            text = { Text(stringResource(R.string.extensions_remove_body, keiyoushiRemoval.displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeKeiyoushi(keiyoushiRemoval)
                        pendingKeiyoushiRemoval = null
                    },
                    enabled = !state.busy,
                ) {
                    Text(
                        text = stringResource(R.string.extensions_action_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingKeiyoushiRemoval = null }) {
                    Text(stringResource(R.string.extensions_remove_cancel))
                }
            },
        )
    }
}

private enum class SourceOrigin {
    TANOSHI,
    KEIYOUSHI,
}

private sealed interface InstalledSourceEntry {
    val key: String
    val sortName: String
    val origin: SourceOrigin

    data class Tanoshi(val extension: InstalledExtension) : InstalledSourceEntry {
        override val key: String = "installed-tanoshi-${extension.name}"
        override val sortName: String = extension.displayName
        override val origin: SourceOrigin = SourceOrigin.TANOSHI
    }

    data class Keiyoushi(val item: KeiyoushiInstalledItem) : InstalledSourceEntry {
        override val key: String = "installed-keiyoushi-${item.packageName}-${item.file.absolutePath}"
        override val sortName: String = item.displayName
        override val origin: SourceOrigin = SourceOrigin.KEIYOUSHI
    }
}

private sealed interface AvailableSourceEntry {
    val key: String
    val sortName: String
    val origin: SourceOrigin

    fun matches(query: String): Boolean

    data class Tanoshi(val entry: CatalogExtension) : AvailableSourceEntry {
        override val key: String = "available-tanoshi-${entry.name}"
        override val sortName: String = entry.displayName
        override val origin: SourceOrigin = SourceOrigin.TANOSHI

        override fun matches(query: String): Boolean = buildString {
            append(entry.displayName).append(' ')
            append(entry.name).append(' ')
            append(entry.description.orEmpty()).append(' ')
            append(entry.repoLabel).append(" tanoshi")
        }.lowercase(Locale.US).contains(query)
    }

    data class Keiyoushi(val item: KeiyoushiCatalogItem) : AvailableSourceEntry {
        override val key: String = "available-keiyoushi-${item.extension.packageName}"
        override val sortName: String = item.extension.name
        override val origin: SourceOrigin = SourceOrigin.KEIYOUSHI

        override fun matches(query: String): Boolean = buildString {
            val extension = item.extension
            append(extension.name).append(' ')
            append(extension.packageName).append(' ')
            extension.sources.forEach { source ->
                append(source.name).append(' ')
                append(source.language).append(' ')
            }
            append("keiyoushi")
        }.lowercase(Locale.US).contains(query)
    }
}

@Composable
private fun EmptySourcesCard(message: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp),
        )
    }
}

@Composable
private fun SourceOriginBadge(origin: SourceOrigin) {
    ExtensionBadge(
        label = when (origin) {
            SourceOrigin.TANOSHI -> stringResource(R.string.extensions_origin_tanoshi)
            SourceOrigin.KEIYOUSHI -> stringResource(R.string.extensions_origin_keiyoushi)
        },
    )
}

@Composable
private fun UnifiedSourceCard(
    title: String,
    origin: SourceOrigin,
    meta: String,
    description: String?,
    badges: @Composable () -> Unit = {},
    footer: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    SourceOriginBadge(origin)
                }
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            badges()
            footer()
        }
    }
}

@Composable
private fun UnifiedTanoshiInstalledCard(
    extension: InstalledExtension,
    busy: Boolean,
    installing: Boolean,
    installProgress: Float?,
    removing: Boolean,
    toggling: Boolean,
    onInstall: (CatalogExtension) -> Unit,
    onRemove: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    val catalog = extension.catalog
    val meta = buildString {
        append(if (extension.userInstalled) "User-installed Tanoshi plugin" else "Bundled Tanoshi plugin")
        if (catalog != null) {
            append(" · ")
            append(formatSize(catalog.sizeBytes))
        }
    }
    UnifiedSourceCard(
        title = extension.displayName,
        origin = SourceOrigin.TANOSHI,
        meta = meta,
        description = catalog?.description,
        badges = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExtensionBadge(label = installationBadge(extension))
                if (catalog?.repoLabel?.isNotBlank() == true) {
                    ExtensionBadge(label = catalog.repoLabel)
                }
                if (catalog?.ported == true) {
                    ExtensionBadge(label = stringResource(R.string.extensions_badge_ported))
                }
                if (extension.updateAvailable) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_update),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (extension.disabled) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_disabled),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
        footer = {
            if (installing) {
                InstallProgress(progress = installProgress)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (catalog != null) {
                        OutlinedButton(
                            onClick = { onInstall(catalog) },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (extension.updateAvailable) {
                                        R.string.extensions_action_update
                                    } else {
                                        R.string.extensions_action_reinstall
                                    },
                                ),
                            )
                        }
                    }
                    TextButton(
                        onClick = { onSetEnabled(extension.disabled) },
                        enabled = !busy,
                    ) {
                        Text(
                            stringResource(
                                if (extension.disabled) {
                                    R.string.extensions_action_enable
                                } else {
                                    R.string.extensions_action_disable
                                },
                            ),
                        )
                    }
                    if (extension.userInstalled) {
                        TextButton(onClick = onRemove, enabled = !busy) {
                            Text(
                                text = stringResource(R.string.extensions_action_remove),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (removing || toggling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun UnifiedKeiyoushiInstalledCard(
    item: KeiyoushiInstalledItem,
    busy: Boolean,
    installing: Boolean,
    update: KeiyoushiCatalogItem?,
    onUpdate: (KeiyoushiCatalogItem) -> Unit,
    onRemove: () -> Unit,
) {
    val sourcesLabel = if (item.sourcesLoaded) {
        stringResource(R.string.extensions_keiyoushi_sources, item.sources.size)
    } else {
        stringResource(R.string.extensions_keiyoushi_loading_sources)
    }
    val meta = buildString {
        append("v")
        append(item.versionName.ifBlank { "?" })
        append(" · ")
        append(item.packageName)
        append(" · ")
        append(sourcesLabel)
    }
    val description = when {
        !item.sourcesLoaded -> null
        item.error != null -> stringResource(
            R.string.extensions_keiyoushi_source_failed,
            item.error,
        )
        item.sources.isNotEmpty() -> stringResource(
            R.string.extensions_keiyoushi_sources_loaded,
            item.sources.size,
            item.sources.joinToString(", "),
        )
        else -> null
    }
    UnifiedSourceCard(
        title = item.displayName,
        origin = SourceOrigin.KEIYOUSHI,
        meta = meta,
        description = description,
        badges = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExtensionBadge(label = stringResource(R.string.extensions_keiyoushi_installed))
                if (update != null) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_update),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (item.error != null) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_keiyoushi_load_failed_badge),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
        footer = {
            if (installing) {
                InstallProgress(progress = null)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (update != null) {
                        OutlinedButton(
                            onClick = { onUpdate(update) },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(stringResource(R.string.extensions_keiyoushi_update))
                        }
                    }
                    TextButton(onClick = onRemove, enabled = !busy) {
                        Text(
                            text = stringResource(R.string.extensions_keiyoushi_remove),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun UnifiedTanoshiAvailableCard(
    entry: CatalogExtension,
    busy: Boolean,
    installing: Boolean,
    installProgress: Float?,
    onInstall: () -> Unit,
) {
    val meta = buildString {
        append(formatSize(entry.sizeBytes))
        if (entry.repoLabel.isNotBlank()) {
            append(" · ")
            append(entry.repoLabel)
        }
    }
    UnifiedSourceCard(
        title = entry.displayName,
        origin = SourceOrigin.TANOSHI,
        meta = meta,
        description = entry.description,
        badges = {
            if (entry.ported) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExtensionBadge(label = stringResource(R.string.extensions_badge_ported))
                }
            }
        },
        footer = {
            if (installing) {
                InstallProgress(progress = installProgress)
            } else {
                Button(
                    onClick = onInstall,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.widthIn(min = 96.dp),
                ) {
                    Text(stringResource(R.string.extensions_action_install))
                }
            }
        },
    )
}

@Composable
private fun UnifiedKeiyoushiAvailableCard(
    item: KeiyoushiCatalogItem,
    busy: Boolean,
    installing: Boolean,
    onInstall: () -> Unit,
) {
    val extension = item.extension
    val languages = extension.sources
        .map { it.language.trim().lowercase(Locale.US) }
        .filter { it.isNotEmpty() }
        .distinct()
        .sorted()
        .joinToString(" ") { "($it)" }
    val sourcesLabel = stringResource(R.string.extensions_keiyoushi_sources, extension.sources.size)
    val meta = buildString {
        append("v")
        append(extension.versionName)
        if (languages.isNotEmpty()) {
            append(" ")
            append(languages)
        }
        append(" · ")
        append(sourcesLabel)
        if (extension.extensionLib.isNotBlank()) {
            append(" · ext-lib ")
            append(extension.extensionLib)
        }
    }
    val description = extension.sources
        .map { it.name }
        .distinct()
        .take(4)
        .joinToString(", ")
        .let { names ->
            if (names.isBlank()) null else {
                if (extension.sources.size > 4) "$names…" else names
            }
        }
    UnifiedSourceCard(
        title = extension.name,
        origin = SourceOrigin.KEIYOUSHI,
        meta = meta,
        description = description,
        footer = {
            if (installing) {
                InstallProgress(progress = null)
            } else {
                Button(
                    onClick = onInstall,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.widthIn(min = 96.dp),
                ) {
                    Text(stringResource(R.string.extensions_action_install))
                }
            }
        },
    )
}

@Composable
private fun InstallAllTagsDialog(
    title: String,
    allTags: List<String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    var selectedTags by remember(allTags) { mutableStateOf(allTags.toSet()) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.extensions_install_all_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (allTags.isEmpty()) {
                    Text(
                        text = stringResource(R.string.extensions_install_all_tags_none_available),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            onClick = { selectedTags = allTags.toSet() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.extensions_install_all_select_all))
                        }
                        TextButton(
                            onClick = { selectedTags = emptySet() },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.extensions_install_all_clear_tags))
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(allTags.chunked(2)) { rowTags ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowTags.forEach { tag ->
                                    GlassPillButton(
                                        text = "($tag)",
                                        onClick = {
                                            selectedTags = if (tag in selectedTags) {
                                                selectedTags - tag
                                            } else {
                                                selectedTags + tag
                                            }
                                        },
                                        variant = if (tag in selectedTags) {
                                            GlassPillVariant.Primary
                                        } else {
                                            GlassPillVariant.Secondary
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        pillHeight = 34.dp,
                                    )
                                }
                                if (rowTags.size < 2) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedTags) },
                enabled = !busy,
            ) {
                Text(stringResource(R.string.extensions_install_all_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun UninstallAllTagsDialog(
    title: String,
    allTags: List<String>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    var selectedTags by remember(allTags) { mutableStateOf(emptySet<String>()) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.extensions_uninstall_all_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = { selectedTags = allTags.toSet() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.extensions_uninstall_all_select_all))
                    }
                    TextButton(
                        onClick = { selectedTags = emptySet() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.extensions_uninstall_all_clear_tags))
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(allTags.chunked(2)) { rowTags ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowTags.forEach { tag ->
                                GlassPillButton(
                                    text = "($tag)",
                                    onClick = {
                                        selectedTags = if (tag in selectedTags) {
                                            selectedTags - tag
                                        } else {
                                            selectedTags + tag
                                        }
                                    },
                                    variant = if (tag in selectedTags) {
                                        GlassPillVariant.Primary
                                    } else {
                                        GlassPillVariant.Secondary
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.weight(1f),
                                    pillHeight = 34.dp,
                                )
                            }
                            if (rowTags.size < 2) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedTags) },
                enabled = !busy && selectedTags.isNotEmpty(),
            ) {
                Text(
                    text = stringResource(R.string.extensions_uninstall_all_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun KeiyoushiFailuresCard(
    failures: List<KeiyoushiFailure>,
    onRetry: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            failures.forEach { failure ->
                Text(
                    text = "${failure.label}: ${failure.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = onRetry) {
                Text(
                    text = stringResource(R.string.extensions_failures_retry),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun RepositoriesCard(
    repositories: List<ExtensionRepository>,
    loaded: Boolean,
    onRemove: (ExtensionRepository) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        if (repositories.isEmpty()) {
            Text(
                text = stringResource(
                    if (loaded) {
                        R.string.extensions_repositories_empty
                    } else {
                        R.string.extensions_repositories_loading
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        } else {
            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                repositories.forEachIndexed { index, repository ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = repository.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (repository.isDefault) {
                                    Spacer(Modifier.width(8.dp))
                                    ExtensionBadge(
                                        label = stringResource(
                                            R.string.extensions_repositories_default,
                                        ),
                                    )
                                } else if (repository.kind == ExtensionRepositoryKind.KEIYOUSHI) {
                                    Spacer(Modifier.width(8.dp))
                                    ExtensionBadge(
                                        label = stringResource(
                                            R.string.extensions_repositories_keiyoushi,
                                        ),
                                    )
                                }
                            }
                            Text(
                                text = repository.catalogUrl,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!repository.isDefault) {
                            TextButton(onClick = { onRemove(repository) }) {
                                Text(
                                    text = stringResource(
                                        R.string.extensions_repositories_remove,
                                    ),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    if (index != repositories.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepositoryFailuresCard(
    failures: List<RepositoryFailure>,
    onRetry: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.extensions_failures_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            failures.forEach { failure ->
                Text(
                    text = "${failure.repository.label}: ${failure.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = onRetry) {
                Text(
                    text = stringResource(R.string.extensions_failures_retry),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun InstalledExtensionCard(
    extension: InstalledExtension,
    busy: Boolean,
    installing: Boolean,
    installProgress: Float?,
    removing: Boolean,
    toggling: Boolean,
    onInstall: (CatalogExtension) -> Unit,
    onRemove: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
) {
    val catalog = extension.catalog
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = extension.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val description = catalog?.description
                    if (description != null) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (catalog != null) {
                    Text(
                        text = formatSize(catalog.sizeBytes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExtensionBadge(label = installationBadge(extension))
                if (catalog?.repoLabel?.isNotBlank() == true) {
                    ExtensionBadge(label = catalog.repoLabel)
                }
                if (catalog?.ported == true) {
                    ExtensionBadge(label = stringResource(R.string.extensions_badge_ported))
                }
                if (extension.updateAvailable) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_update),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (extension.disabled) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_disabled),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (extension.bundled && !extension.userInstalled) {
                Text(
                    text = stringResource(R.string.extensions_bundled_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (installing) {
                InstallProgress(progress = installProgress)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (catalog != null) {
                        OutlinedButton(
                            onClick = { onInstall(catalog) },
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (extension.updateAvailable) {
                                        R.string.extensions_action_update
                                    } else {
                                        R.string.extensions_action_reinstall
                                    },
                                ),
                            )
                        }
                    }
                    TextButton(
                        onClick = { onSetEnabled(extension.disabled) },
                        enabled = !busy,
                    ) {
                        Text(
                            stringResource(
                                if (extension.disabled) {
                                    R.string.extensions_action_enable
                                } else {
                                    R.string.extensions_action_disable
                                },
                            ),
                        )
                    }
                    if (extension.userInstalled) {
                        TextButton(onClick = onRemove, enabled = !busy) {
                            Text(
                                text = stringResource(R.string.extensions_action_remove),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (removing || toggling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddExtensionDialog(
    state: ExtensionsUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onInstall: (CatalogExtension) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 1f),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.extensions_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.extensions_add_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    state.catalogLoading && state.catalog.isEmpty() -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.extensions_add_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    state.catalog.isEmpty() -> {
                        if (state.repositoryFailures.isNotEmpty()) {
                            RepositoryFailuresCard(
                                failures = state.repositoryFailures,
                                onRetry = onRetry,
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        val error = state.catalogError
                        if (error != null) {
                            Text(
                                text = stringResource(R.string.extensions_add_error, error),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            OutlinedButton(
                                onClick = onRetry,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(stringResource(R.string.extensions_add_retry))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.extensions_add_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    else -> LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (state.repositoryFailures.isNotEmpty()) {
                            item {
                                RepositoryFailuresCard(
                                    failures = state.repositoryFailures,
                                    onRetry = onRetry,
                                )
                            }
                        }
                        items(items = state.catalog, key = { entry -> entry.name }) { entry ->
                            val installed = state.installed.firstOrNull { it.name == entry.name }
                            CatalogExtensionRow(
                                entry = entry,
                                installed = installed,
                                installing = state.installingName == entry.name,
                                installProgress = if (state.installingName == entry.name) {
                                    state.installProgress
                                } else {
                                    null
                                },
                                busy = state.busy,
                                onInstall = { onInstall(entry) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.extensions_add_close))
            }
        },
    )
}

@Composable
private fun CatalogExtensionRow(
    entry: CatalogExtension,
    installed: InstalledExtension?,
    installing: Boolean,
    installProgress: Float?,
    busy: Boolean,
    onInstall: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val description = entry.description
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatSize(entry.sizeBytes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Badges are stacked vertically so the long repository label and the
            // "Ported to Rust" badge do not squeeze the Install/Update button on
            // narrow dialogs.
            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (entry.repoLabel.isNotBlank()) {
                    ExtensionBadge(label = entry.repoLabel)
                }
                if (entry.ported) {
                    ExtensionBadge(label = stringResource(R.string.extensions_badge_ported))
                }
                if (installed?.disabled == true) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_disabled),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                if (installed?.updateAvailable == true) {
                    ExtensionBadge(
                        label = stringResource(R.string.extensions_badge_update),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            when {
                installing -> InstallProgress(progress = installProgress, compact = true)

                installed != null && installed.userInstalled &&
                    !installed.updateAvailable && !installed.disabled -> Text(
                    text = stringResource(R.string.extensions_action_installed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )

                else -> Button(
                    onClick = onInstall,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.widthIn(min = 96.dp),
                ) {
                    Text(
                        text = stringResource(catalogActionLabel(installed)),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (installing) {
            InstallProgressBar(progress = installProgress)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun AddRepositoryDialog(
    viewModel: ExtensionsViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val trimmed = input.trim()
    val looksLikeUrl = trimmed.isEmpty() || trimmed.startsWith("https://", ignoreCase = true)

    AlertDialog(
        onDismissRequest = { if (!adding) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 1f),
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.extensions_repositories_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        input = value
                        error = null
                    },
                    label = { Text(stringResource(R.string.extensions_repositories_add_input)) },
                    placeholder = { Text("https://github.com/owner/repo") },
                    singleLine = true,
                    enabled = !adding,
                    isError = !looksLikeUrl,
                    supportingText = {
                        Text(stringResource(R.string.extensions_repositories_add_helper))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!looksLikeUrl) {
                    Text(
                        text = stringResource(R.string.extensions_repositories_add_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = {
                            input = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.pb"
                            error = null
                        },
                        enabled = !adding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.extensions_repositories_add_keiyoushi))
                    }
                    TextButton(
                        onClick = {
                            input = "https://raw.githubusercontent.com/keiyoushi/runtime/repo/index.pb"
                            error = null
                        },
                        enabled = !adding,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.extensions_repositories_add_runtime))
                    }
                }
                val currentError = error
                if (currentError != null) {
                    Text(
                        text = currentError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (adding) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.extensions_repositories_adding),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (trimmed.isEmpty()) {
                        error = context.getString(R.string.extensions_repositories_add_empty)
                        return@TextButton
                    }
                    adding = true
                    error = null
                    scope.launch {
                        viewModel.addRepository(trimmed).fold(
                            onSuccess = {
                                adding = false
                                onDismiss()
                            },
                            onFailure = { failure ->
                                adding = false
                                error = failure.message
                                    ?: context.getString(R.string.extensions_error_generic)
                            },
                        )
                    }
                },
                enabled = !adding && trimmed.isNotEmpty() && looksLikeUrl,
            ) {
                Text(stringResource(R.string.extensions_repositories_add_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !adding) {
                Text(stringResource(R.string.extensions_repositories_add_cancel))
            }
        },
    )
}

@Composable
private fun InstallProgress(progress: Float?, compact: Boolean = false) {
    if (compact) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = progressLabel(progress),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            InstallProgressBar(progress = progress)
            Text(
                text = progressLabel(progress),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstallProgressBar(progress: Float?) {
    if (progress != null) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun progressLabel(progress: Float?): String = if (progress != null) {
    stringResource(R.string.extensions_progress, (progress * 100f).toInt())
} else {
    stringResource(R.string.extensions_installing)
}

/** Label of the install button in the catalog list, based on the local state. */
private fun catalogActionLabel(installed: InstalledExtension?): Int = when {
    installed == null -> R.string.extensions_action_install
    installed.updateAvailable -> R.string.extensions_action_update
    else -> R.string.extensions_action_reinstall
}

@Composable
private fun KeiyoushiInstalledCard(
    item: KeiyoushiInstalledItem,
    busy: Boolean,
    onRemove: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "v${item.versionName} · ${item.packageName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ExtensionBadge(label = stringResource(R.string.extensions_repositories_keiyoushi))
            }
            if (item.error != null) {
                Text(
                    text = stringResource(R.string.extensions_keiyoushi_source_failed, item.error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (item.sources.isNotEmpty()) {
                Text(
                    text = stringResource(
                        R.string.extensions_keiyoushi_sources_loaded,
                        item.sources.size,
                        item.sources.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onRemove, enabled = !busy) {
                    Text(
                        text = stringResource(R.string.extensions_keiyoushi_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeiyoushiCatalogRow(
    entry: KeiyoushiCatalogItem,
    installed: KeiyoushiInstalledItem?,
    busy: Boolean,
    installing: Boolean,
    onInstall: () -> Unit,
) {
    val extension = entry.extension
    val languages = extension.sources
        .map { it.language.trim().lowercase(Locale.US) }
        .filter { it.isNotEmpty() }
        .distinct()
        .sorted()
        .joinToString(" ") { "($it)" }
    val sourcesLabel = stringResource(
        R.string.extensions_keiyoushi_sources,
        extension.sources.size,
    )
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = extension.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append("v").append(extension.versionName)
                        if (languages.isNotEmpty()) append(" ").append(languages)
                        append(" · ").append(sourcesLabel)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (extension.extensionLib.isNotBlank()) {
                    Text(
                        text = "ext-lib ${extension.extensionLib}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                installing -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
                installed != null && installed.versionCode >= extension.versionCode -> ExtensionBadge(
                    label = stringResource(R.string.extensions_keiyoushi_installed),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                else -> OutlinedButton(
                    onClick = onInstall,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        stringResource(
                            if (installed != null) {
                                R.string.extensions_keiyoushi_update
                            } else {
                                R.string.extensions_keiyoushi_install
                            },
                        ),
                    )
                }
            }
        }
    }
}

/** Badge that states where the extension currently comes from. */
@Composable
private fun installationBadge(extension: InstalledExtension): String = when {
    extension.bundled && extension.userInstalled -> stringResource(R.string.extensions_badge_override)
    extension.userInstalled -> stringResource(R.string.extensions_badge_user)
    else -> stringResource(R.string.extensions_badge_bundled)
}

@Composable
private fun ExtensionBadge(
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun RestartRequiredBanner(
    serverRunning: Boolean,
    onStartServer: () -> Unit,
    onRestartServer: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.extensions_restart_banner_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Text(
                text = stringResource(R.string.extensions_restart_banner_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (serverRunning) {
                    Button(onClick = onRestartServer, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.extensions_restart_now))
                    }
                } else {
                    Button(onClick = onStartServer, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.extensions_start_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.extensions_dismiss),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return "?"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb.toLong() -> String.format(Locale.US, "%.1f GB", bytes / gb)
        bytes >= mb.toLong() -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb.toLong() -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
