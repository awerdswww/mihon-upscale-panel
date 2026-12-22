package eu.kanade.presentation.more.settings.screen.data

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.screen.CloudSyncDestinationScreen
import eu.kanade.presentation.more.settings.screen.SettingsRemoteSyncScreen
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.data.backup.BackupCloudStorage
import eu.kanade.tachiyomi.data.backup.BackupCloudWorker
import eu.kanade.tachiyomi.data.download.CloudSyncFile
import eu.kanade.tachiyomi.data.download.OneDriveConfig
import eu.kanade.tachiyomi.data.download.WebDavConfig
import eu.kanade.tachiyomi.data.download.cloudSyncSettingsChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Settings
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LazyColumnWithAction
import tachiyomi.presentation.core.components.ListGroupHeader
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TextButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.collectAsState
import java.text.DateFormat
import java.util.Date
import kotlin.time.Duration.Companion.seconds

/** The backup files on the cloud storage saved under remote sync: upload, restore and remove them. */
class CloudBackupScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<CloudBackupViewModel>()
        val target by viewModel.target.collectAsState()
        val targetRead by viewModel.targetIsRead.collectAsState()
        val state by viewModel.state.collectAsState()
        val directory by viewModel.directory.collectAsState()
        val lastUpload by viewModel.lastUpload.collectAsState()
        val cloudSync by viewModel.cloudSync.collectAsState()
        val autoRestore by viewModel.autoRestore.collectAsState()
        var pendingDelete by remember { mutableStateOf<CloudSyncFile?>(null) }

        // Each time the storage or the directory changes the files there are read again
        LaunchedEffect(target) {
            if (target != null) viewModel.load()
        }

        pendingDelete?.let { file ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(text = stringResource(MR.strings.backup_cloud_delete_title)) },
                text = { Text(text = backupDisplayName(file.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingDelete = null
                        viewModel.delete(file)
                    }) {
                        Text(text = stringResource(MR.strings.action_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(text = stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }

        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(MR.strings.backup_cloud),
                    navigateUp = navigator::pop,
                    actions = {
                        if (target != null) {
                            IconButton(onClick = viewModel::load) {
                                Icon(
                                    imageVector = MaterialSymbols.Rounded.Refresh,
                                    contentDescription = stringResource(MR.strings.action_webview_refresh),
                                )
                            }
                        }
                    },
                    scrollBehavior = it,
                )
            },
        ) { contentPadding ->
            if (!targetRead) {
                LoadingScreen(Modifier.padding(contentPadding))
                return@Scaffold
            }
            val currentTarget = target
            if (currentTarget == null) {
                EmptyScreen(
                    stringRes = MR.strings.backup_cloud_not_configured,
                    modifier = Modifier.padding(contentPadding),
                    actions = listOf(
                        EmptyScreenAction(
                            stringRes = MR.strings.backup_cloud_setup,
                            icon = MaterialSymbols.Rounded.Settings,
                            onClick = { navigator.push(SettingsRemoteSyncScreen) },
                        ),
                    ),
                )
                return@Scaffold
            }

            val context = LocalContext.current
            val idle = state.busyFile == null && !state.backingUp

            LazyColumnWithAction(
                contentPadding = contentPadding,
                actionLabel = stringResource(MR.strings.backup_cloud_backup_now),
                actionEnabled = idle,
                onClickAction = viewModel::backupNow,
            ) {
                item {
                    Column(modifier = Modifier.padding(vertical = MaterialTheme.padding.small)) {
                        val storageName = when (currentTarget.config) {
                            is WebDavConfig -> "WebDAV"
                            is OneDriveConfig -> "OneDrive"
                        }
                        SettingRow(
                            title = stringResource(MR.strings.backup_cloud_directory),
                            subtitle = "$storageName \u2022 $directory",
                            onClick = {
                                navigator.push(CloudSyncDestinationScreen(CloudSyncDestinationScreen.Target.Backup))
                            },
                        )
                        SettingRow(
                            title = stringResource(MR.strings.backup_cloud_auto),
                            subtitle = stringResource(MR.strings.backup_cloud_auto_summary),
                            onClick = { viewModel.cloudSync.set(!cloudSync) },
                        ) {
                            Switch(checked = cloudSync, onCheckedChange = null)
                        }
                        SettingRow(
                            title = stringResource(MR.strings.backup_cloud_auto_restore),
                            subtitle = stringResource(MR.strings.backup_cloud_auto_restore_summary),
                            onClick = { viewModel.autoRestore.set(!autoRestore) },
                        ) {
                            Switch(checked = autoRestore, onCheckedChange = null)
                        }
                        Text(
                            text = stringResource(
                                MR.strings.backup_cloud_last_upload,
                                relativeTimeSpanString(lastUpload),
                            ),
                            modifier = Modifier.padding(horizontal = MaterialTheme.padding.large),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                state.error?.let { error ->
                    item {
                        Text(
                            text = error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(MaterialTheme.padding.medium),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                when {
                    state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

                    !state.backingUp && state.files.isEmpty() && state.error == null -> item {
                        Text(
                            text = stringResource(MR.strings.backup_cloud_empty),
                            modifier = Modifier.padding(MaterialTheme.padding.large),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (state.files.isNotEmpty()) {
                    item { ListGroupHeader(stringResource(MR.strings.backup_cloud_files, state.files.size)) }
                    items(state.files, key = { it.name }) { file ->
                        CloudBackupFileRow(
                            file = file,
                            busy = !idle,
                            downloading = state.busyFile == file.name,
                            onRestore = {
                                viewModel.restore(currentTarget, file) { uri ->
                                    navigator.push(RestoreBackupScreen(uri))
                                }
                            },
                            onDelete = { pendingDelete = file },
                        )
                    }
                }
            }
        }
    }
}

/** One titled row with an explanatory line, and an optional widget at its end. */
@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.large, vertical = MaterialTheme.padding.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
    }
}

@Composable
private fun CloudBackupFileRow(
    file: CloudSyncFile,
    busy: Boolean,
    downloading: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = MaterialTheme.padding.large, top = MaterialTheme.padding.small, bottom = MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = backupDisplayName(file.name),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOfNotNull(
                file.size?.coerceAtLeast(0)?.let { Formatter.formatShortFileSize(context, it) },
                file.lastModified?.takeIf { it > 0 }?.let {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
                },
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" \u2022 "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onRestore, enabled = !busy) {
            Text(
                text = stringResource(
                    if (downloading) MR.strings.backup_cloud_downloading else MR.strings.action_restore,
                ),
            )
        }
        IconButton(onClick = onDelete, enabled = !busy) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Delete,
                contentDescription = stringResource(MR.strings.action_delete),
            )
        }
    }
}

/** The time in the name of an automatic backup, or the name as it is for any other file. */
internal fun backupDisplayName(name: String): String {
    val match = BACKUP_NAME.find(name) ?: return name
    val (date, hour, minute) = match.destructured
    return "$date $hour:$minute"
}

private val BACKUP_NAME = Regex("""_(\d{4}-\d{2}-\d{2})_(\d{2})-(\d{2})\.tachibk$""")

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
internal class CloudBackupViewModel(
    private val context: Context,
    private val backupCloudStorage: BackupCloudStorage,
    private val downloadPreferences: DownloadPreferences,
    backupPreferences: BackupPreferences,
) : ViewModel() {

    val cloudSync: Preference<Boolean> = backupPreferences.backupCloudSync

    val autoRestore: Preference<Boolean> = backupPreferences.backupCloudAutoRestore

    val directory: Preference<String> = backupPreferences.backupCloudDirectory

    val lastUpload: Preference<Long> = backupPreferences.backupCloudLastUpload

    // Whether the target below has been read at all; until then null means "not yet"
    private val targetRead = MutableStateFlow(false)

    /** Null once [targetRead] is true and no cloud storage is set up. */
    val target: StateFlow<BackupCloudStorage.Target?> = merge(
        flowOf(Unit),
        downloadPreferences.cloudSyncSettingsChanges(),
        backupPreferences.backupCloudDirectory.changes().map { Unit },
    )
        .map { backupCloudStorage.target() }
        .distinctUntilChanged()
        .onEach { targetRead.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val targetIsRead: StateFlow<Boolean> = targetRead

    // Null until the directory is read
    private val files = MutableStateFlow<List<CloudSyncFile>?>(null)

    private val error = MutableStateFlow<String?>(null)

    // The name of the file being downloaded or removed, if any
    private val busyFile = MutableStateFlow<String?>(null)

    private val backingUp = BackupCloudWorker.workInfos(context)
        .map { infos -> infos.any { !it.state.isFinished } }
        .distinctUntilChanged()

    val state: StateFlow<State> = combine(files, error, busyFile, backingUp) { files, error, busyFile, backingUp ->
        State(
            loading = files == null,
            files = files.orEmpty(),
            error = error,
            busyFile = busyFile,
            backingUp = backingUp,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State(loading = true))

    init {
        // Show the backup a backup started from here put there
        viewModelScope.launch {
            var wasBackingUp = false
            backingUp.collect { running ->
                if (wasBackingUp && !running) load()
                wasBackingUp = running
            }
        }
    }

    fun load() {
        val current = target.value ?: return
        if (busyFile.value != null) return
        files.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                files.value = backupCloudStorage.list(current)
                error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                files.value = emptyList()
                error.value = e.message ?: e.javaClass.simpleName
            }
        }
    }

    fun backupNow() {
        BackupCloudWorker.enqueueBackupNow(context)
    }

    fun delete(file: CloudSyncFile) {
        val current = target.value ?: return
        busyFile.value = file.name
        viewModelScope.launch(Dispatchers.IO) {
            try {
                backupCloudStorage.delete(current, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = e.message ?: e.javaClass.simpleName
            } finally {
                busyFile.value = null
            }
            load()
        }
    }

    /** Downloads the file for a restore and hands its local uri to [onReady] on the main thread. */
    fun restore(target: BackupCloudStorage.Target, file: CloudSyncFile, onReady: (String) -> Unit) {
        if (!busyFile.compareAndSet(expect = null, update = file.name)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val local = backupCloudStorage.download(target, file)
                error.value = null
                withContext(Dispatchers.Main) { onReady(Uri.fromFile(local).toString()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = e.message ?: e.javaClass.simpleName
            } finally {
                busyFile.value = null
            }
        }
    }

    @Immutable
    data class State(
        val loading: Boolean = false,
        val files: List<CloudSyncFile> = emptyList(),
        val error: String? = null,
        val busyFile: String? = null,
        val backingUp: Boolean = false,
    )
}
