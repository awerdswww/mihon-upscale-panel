package tachiyomi.domain.backup.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class BackupPreferences(
    private val preferenceStore: PreferenceStore,
) {

    val backupInterval: Preference<Int> = preferenceStore.getInt("backup_interval", 12)

    val lastAutoBackupTimestamp: Preference<Long> = preferenceStore.getLong(
        Preference.appStateKey("last_auto_backup_timestamp"),
        0L,
    )

    /** Uploads every automatic backup to the cloud storage saved under remote sync. */
    val backupCloudSync: Preference<Boolean> = preferenceStore.getBoolean("backup_cloud_sync", false)

    /** Where the backups go on the cloud storage, as a path from its root. */
    val backupCloudDirectory: Preference<String> = preferenceStore.getString(
        "backup_cloud_directory",
        DEFAULT_CLOUD_DIRECTORY,
    )

    /** Merges the library and reading progress of backups that other devices uploaded, at every start. */
    val backupCloudAutoRestore: Preference<Boolean> = preferenceStore.getBoolean("backup_cloud_auto_restore", true)

    /** The backups on the cloud storage that this device made or merged already, by file name. */
    val backupCloudKnown: Preference<Set<String>> = preferenceStore.getStringSet(
        Preference.appStateKey("backup_cloud_known"),
        emptySet(),
    )

    val backupCloudLastUpload: Preference<Long> = preferenceStore.getLong(
        Preference.appStateKey("backup_cloud_last_upload"),
        0L,
    )
}

const val DEFAULT_CLOUD_DIRECTORY = "/apps/mihon/backups"
