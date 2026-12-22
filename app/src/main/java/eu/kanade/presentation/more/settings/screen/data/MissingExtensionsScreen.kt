package eu.kanade.presentation.more.settings.screen.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.WarningBanner
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.util.system.LocaleHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Refresh
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LazyColumnWithAction
import tachiyomi.presentation.core.components.ListGroupHeader
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import kotlin.time.Duration.Companion.seconds

/** The extensions the library needs and this device doesn't have, with a way to install them. */
class MissingExtensionsScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<MissingExtensionsViewModel>()
        val state by viewModel.state.collectAsState()
        val installingAll by viewModel.installingAll.collectAsState()

        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.missing_extensions),
                    navigateUp = navigator::pop,
                    actions = {
                        IconButton(onClick = viewModel::findAvailableExtensions) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Refresh,
                                contentDescription = stringResource(MR.strings.action_webview_refresh),
                            )
                        }
                    },
                    scrollBehavior = it,
                )
            },
        ) { contentPadding ->
            when {
                state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))

                state.items.isEmpty() -> EmptyScreen(
                    stringRes = MR.strings.missing_extensions_none,
                    modifier = Modifier.padding(contentPadding),
                )

                else -> LazyColumnWithAction(
                    contentPadding = contentPadding,
                    actionLabel = stringResource(MR.strings.missing_extensions_install_all),
                    actionEnabled = state.installable.isNotEmpty() && !installingAll,
                    onClickAction = viewModel::installAll,
                ) {
                    if (state.listingUnavailable) {
                        item { WarningBanner(MR.strings.missing_extensions_listing_failed) }
                    }
                    section(MR.strings.missing_extensions_found, state.items, state.installSteps, viewModel::install) {
                        it.extension != null
                    }
                    section(MR.strings.missing_extensions_not_found, state.items, state.installSteps, viewModel::install) {
                        it.extension == null
                    }
                }
            }
        }
    }

    private fun LazyListScope.section(
        title: StringResource,
        list: List<MissingExtensionsViewModel.Item>,
        steps: Map<String, InstallStep>,
        onInstall: (Extension.Available) -> Unit,
        filter: (MissingExtensionsViewModel.Item) -> Boolean,
    ) {
        val shown = list.filter(filter)
        if (shown.isEmpty()) return
        item { ListGroupHeader(stringResource(title)) }
        items(shown, key = { it.key }) { MissingExtensionItem(it, steps, onInstall) }
    }
}

@Composable
private fun MissingExtensionItem(
    item: MissingExtensionsViewModel.Item,
    steps: Map<String, InstallStep>,
    onInstall: (Extension.Available) -> Unit,
) {
    val context = LocalContext.current
    val extension = item.extension
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = if (extension == null) {
                stringResource(MR.strings.missing_extensions_not_listed)
            } else {
                val providedBy = item.sources.map(StubSource::name)
                    .filter { it != extension.name }
                    .distinct()
                    .joinToString(prefix = stringResource(MR.strings.missing_extensions_provides) + " ")
                listOfNotNull(
                    LocaleHelper.getSourceDisplayName(extension.lang, context),
                    extension.versionName.takeIf(String::isNotEmpty),
                    providedBy.takeIf { it.isNotBlank() },
                ).joinToString(" \u2022 ")
            }
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (extension != null) {
            val step = steps[extension.pkgName]
            OutlinedButton(onClick = { onInstall(extension) }, enabled = step == null) {
                Text(
                    text = stringResource(
                        when (step) {
                            InstallStep.Pending -> MR.strings.ext_pending
                            InstallStep.Downloading -> MR.strings.ext_downloading
                            InstallStep.Installing -> MR.strings.ext_installing
                            else -> MR.strings.ext_install
                        },
                    ),
                )
            }
        }
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class MissingExtensionsViewModel(
    private val extensionManager: ExtensionManager,
    private val sourceManager: SourceManager,
    private val getFavorites: GetFavorites,
) : ViewModel() {

    // The sources the library reads from; null until they are read
    private val librarySourceIds = MutableStateFlow<Set<Long>?>(null)

    private val listing = MutableStateFlow(Listing())

    val installingAll = MutableStateFlow(false)

    private val currentDownloads = MutableStateFlow<Map<String, InstallStep>>(emptyMap())

    val state: StateFlow<State> = combine(
        sourceManager.sources,
        extensionManager.availableExtensionsFlow,
        librarySourceIds,
        currentDownloads,
        listing,
    ) { _, available, librarySources, downloads, listing ->
        val items = librarySources?.let { sources ->
            groupMissing(sourceManager.getStubSources().filter { it.id in sources }, available)
        }.orEmpty()
        State(
            isLoading = librarySources == null || (!listing.checked && available.isEmpty()),
            items = items,
            installSteps = downloads,
            listingUnavailable = listing.unavailable,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State(isLoading = true))

    init {
        viewModelScope.launch(Dispatchers.IO) {
            librarySourceIds.value = getFavorites.await().map { it.source }.toSet()
        }
        // The listings of the stores are what matches a missing source to its extension
        findAvailableExtensions()
    }

    fun findAvailableExtensions() {
        if (listing.value.refreshing) return
        listing.update { it.copy(refreshing = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                extensionManager.findAvailableExtensions()
            } finally {
                listing.value = Listing(
                    checked = true,
                    unavailable = extensionManager.availableExtensionsFlow.value.isEmpty(),
                )
            }
        }
    }

    fun install(extension: Extension.Available) {
        viewModelScope.launch(Dispatchers.IO) { installUntilFinished(extension) }
    }

    /** Installs them one after another, so that the system's install prompts don't overlap. */
    fun installAll() {
        val extensions = state.value.items
            .mapNotNull { item -> item.extension?.let { it to item.sources.map(StubSource::id) } }
            .distinctBy { it.first.pkgName }
        if (extensions.isEmpty() || !installingAll.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                extensions.forEach { (extension, sourceIds) ->
                    // One of the earlier ones may have provided it too
                    if (sourceIds.none { extensionManager.getExtensionPackage(it) != null }) {
                        installUntilFinished(extension)
                    }
                }
            } finally {
                installingAll.value = false
            }
        }
    }

    private suspend fun installUntilFinished(extension: Extension.Available) {
        try {
            extensionManager.installExtension(extension)
                .onEach { step -> currentDownloads.update { it + (extension.pkgName to step) } }
                .first(InstallStep::isCompleted)
        } finally {
            currentDownloads.update { it - extension.pkgName }
        }
    }

    private data class Listing(
        val checked: Boolean = false,
        val refreshing: Boolean = false,
        val unavailable: Boolean = false,
    )

    @Immutable
    data class State(
        val isLoading: Boolean = false,
        val items: List<Item> = emptyList(),
        val installSteps: Map<String, InstallStep> = emptyMap(),
        val listingUnavailable: Boolean = false,
    ) {
        /** The groups that can be installed, the extension being known. */
        val installable: List<Item> = items.filter { it.extension != null }
    }

    data class Item(
        /** The missing sources that the extension provides. */
        val sources: List<StubSource>,
        /** The listing that provides them, or null when none of the stores has it. */
        val extension: Extension.Available?,
    ) {
        val key: String get() = extension?.pkgName ?: sources.first().id.toString()
        val title: String get() = extension?.name ?: sources.first().toString()
    }

    companion object {
        /** Groups the sources that aren't installed by the extension listed as providing them. */
        fun groupMissing(
            missing: List<StubSource>,
            available: List<Extension.Available>,
        ): List<Item> {
            val extensionsByKey = mutableMapOf<String, Extension.Available>()
            val sourcesByKey = missing
                .sortedWith(compareBy({ it.lang }, { it.name }, { it.id }))
                .groupBy { stub ->
                    available.findExtension(stub.id)
                        ?.let { extension ->
                            extensionsByKey["extension:${extension.pkgName}"] = extension
                            "extension:${extension.pkgName}"
                        }
                        ?: "source:${stub.id}"
                }
            return sourcesByKey
                .map { (key, sources) -> Item(sources, extensionsByKey[key]) }
                // The ones that can be installed go first
                .sortedWith(compareBy({ it.extension == null }, { it.title.lowercase() }))
        }

        private fun List<Extension.Available>.findExtension(sourceId: Long): Extension.Available? =
            find { extension -> extension.sources.any { it.id == sourceId } }
    }
}
