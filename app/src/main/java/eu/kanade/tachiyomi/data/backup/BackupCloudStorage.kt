package eu.kanade.tachiyomi.data.backup

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.download.CloudStorageConfig
import eu.kanade.tachiyomi.data.download.CloudSyncFile
import eu.kanade.tachiyomi.data.download.CloudSyncService
import eu.kanade.tachiyomi.data.download.cloudStorageConfig
import eu.kanade.tachiyomi.data.download.normalizePath
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.domain.download.service.DownloadPreferences
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import java.io.File
import kotlin.time.Clock

/**
 * Keeps the backup files of [BackupCreator] on the cloud storage saved under remote sync. Only the
 * backup files go there; the manga themselves are synced by the remote sync of the library.
 */
@Inject
@SingleIn(AppScope::class)
internal class BackupCloudStorage(
    private val context: Context,
    private val cloudSyncService: CloudSyncService,
    private val downloadPreferences: DownloadPreferences,
    private val backupPreferences: BackupPreferences,
    private val storageManager: StorageManager,
) {
    /** A cloud storage and a directory on it. Equal targets are the same place, whatever connects to it. */
    data class Target(val config: CloudStorageConfig, val directory: String)

    /** The cloud storage and directory to use, or null while no cloud storage is set up. */
    fun target(): Target? {
        val config = downloadPreferences.cloudStorageConfig(downloadPreferences.cloudSyncStorage().get())
            ?: return null
        return Target(config, normalizePath(backupPreferences.backupCloudDirectory.get()))
    }

    /** The backup files in the target directory, newest first. */
    suspend fun list(target: Target): List<CloudSyncFile> {
        val files = cloudSyncService.storage(target.config).listFiles(target.directory)
            ?: throw IllegalStateException(context.stringResource(MR.strings.backup_cloud_listing_unsupported))
        return files
            .filter { it.name.endsWith(BACKUP_EXTENSION, ignoreCase = true) }
            .sortedByDescending { it.name }
    }

    /**
     * Uploads [file] unless the same file is already there, then removes the oldest automatic backups
     * beyond [MAX_REMOTE_BACKUPS].
     */
    suspend fun upload(target: Target, file: UniFile) {
        val name = file.name ?: throw IllegalStateException("The backup file has no name")
        // An upload tried again after it had already arrived doesn't need to be made a second time
        val uploaded = list(target).any { it.name == name && it.size == file.length() }
        if (!uploaded) {
            cloudSyncService.storage(target.config).uploadFile(target.directory, file, name, overwrite = true) {}
            backupPreferences.backupCloudLastUpload.set(Clock.System.now().toEpochMilliseconds())
        }
        // Nothing of it is unknown here, so it is never downloaded to be merged
        backupPreferences.backupCloudKnown.getAndSet { it + name }
        prune(target)
    }

    private suspend fun prune(target: Target) {
        list(target)
            .asSequence()
            // Files placed there by hand are never removed
            .filter { BackupCreator.isAutomaticBackupName(it.name) }
            .drop(MAX_REMOTE_BACKUPS)
            .forEach { file ->
                runCatching { delete(target, file) }
                    .onFailure {
                        logcat(LogPriority.WARN) {
                            "Could not remove the old cloud backup ${file.name}: ${it.message}"
                        }
                    }
            }
    }

    /** The automatic backups on the target that this device neither made nor merged, oldest first. */
    suspend fun unapplied(target: Target): List<CloudSyncFile> {
        val known = backupPreferences.backupCloudKnown.get()
        return list(target)
            .filter { it.name !in known && BackupCreator.isAutomaticBackupName(it.name) }
            .sortedBy { it.name }
    }

    /** Forgets the backups that aren't on the target anymore, so that the set of known ones stays small. */
    suspend fun forgetRemoved(target: Target) {
        val present = list(target).map { it.name }.toSet()
        backupPreferences.backupCloudKnown.getAndSet { known -> known.filter { it in present }.toSet() }
    }

    suspend fun delete(target: Target, file: CloudSyncFile) {
        cloudSyncService.storage(target.config).removeFile(target.directory, file.name)
    }

    /** Downloads [file] for a restore. The files of earlier downloads are removed first. */
    suspend fun download(target: Target, file: CloudSyncFile): File {
        require(file.name.isNotBlank() && File(file.name).name == file.name) { "Invalid backup file name" }
        val directory = File(context.cacheDir, RESTORE_DIRECTORY)
        directory.deleteRecursively()
        check(directory.mkdirs() || directory.isDirectory)
        val output = File(directory, file.name)
        try {
            val downloaded = cloudSyncService.storage(target.config)
                .downloadArchive(target.directory, file.name, checkNotNull(UniFile.fromFile(output)))
            check(downloaded) { context.stringResource(MR.strings.backup_cloud_file_gone) }
        } catch (e: Exception) {
            output.delete()
            throw e
        }
        return output
    }

    /** The newest automatic backup on this device, if any. */
    fun newestLocalBackup(): UniFile? {
        return storageManager.getAutomaticBackupsDirectory()
            ?.listFiles { _, name -> BackupCreator.isAutomaticBackupName(name) }
            ?.maxByOrNull { it.name.orEmpty() }
    }

    companion object {
        /** How many automatic backups are kept on the cloud storage. */
        const val MAX_REMOTE_BACKUPS = 10

        private const val BACKUP_EXTENSION = ".tachibk"

        /** Where a backup downloaded from the cloud storage is kept while it is restored. */
        const val RESTORE_DIRECTORY = "backup_restore"
    }
}
