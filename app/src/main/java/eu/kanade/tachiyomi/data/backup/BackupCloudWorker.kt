package eu.kanade.tachiyomi.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.create.BACKUP_NOW_KEY
import eu.kanade.tachiyomi.data.backup.create.BackupCreateWorker
import eu.kanade.tachiyomi.data.backup.create.IS_AUTO_BACKUP_KEY
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.i18n.MR
import java.util.concurrent.TimeUnit

/** Uploads a backup file to the cloud storage saved under remote sync. */
class BackupCloudWorker(private val context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {

    private val graph: AppGraph = context.metroGraph()

    @Inject
    private lateinit var backupCloudStorage: BackupCloudStorage

    @Inject private lateinit var backupPreferences: BackupPreferences

    @Inject private lateinit var notifier: BackupNotifier

    override suspend fun doWork(): Result {
        graph.inject(this)

        // Started by hand, or chained after a backup started from the cloud backup screen
        val notify = inputData.getBoolean(IS_MANUAL_KEY, false)

        val target = backupCloudStorage.target()
        if (target == null) {
            if (notify) notifier.showCloudBackupError(context.stringResource(MR.strings.cloud_sync_not_configured))
            return Result.success()
        }
        if (!notify && !backupPreferences.backupCloudSync.get()) return Result.success()

        val file = inputData.getString(FILE_URI_KEY)?.let { UniFile.fromUri(context, it.toUri()) }
            ?: backupCloudStorage.newestLocalBackup()
        if (file == null || !file.isFile) {
            if (notify) notifier.showCloudBackupError(context.stringResource(MR.strings.backup_cloud_no_local_backup))
            return Result.success()
        }

        return try {
            withContext(Dispatchers.IO) { backupCloudStorage.upload(target, file) }
            if (notify) notifier.showCloudBackupComplete(file.name.orEmpty())
            Result.success()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            if (notify) notifier.showCloudBackupError(e.message)
            // The network constraint already waits for a connection, so a few tries are all it gets
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        /** Uploads the newest automatic backup when the network is available. */
        fun enqueueAuto(context: Context, file: Uri? = null) {
            val request = buildRequest(file = file, manual = false)
            context.workManager.enqueueUniqueWork(TAG_AUTO, ExistingWorkPolicy.REPLACE, request)
        }

        /** Creates an automatic backup now, then uploads it. Both report how they went. */
        fun enqueueBackupNow(context: Context) {
            val backup = OneTimeWorkRequestBuilder<BackupCreateWorker>()
                .setInputData(
                    workDataOf(
                        IS_AUTO_BACKUP_KEY to true,
                        BACKUP_NOW_KEY to true,
                    ),
                )
                .build()
            context.workManager
                .beginUniqueWork(TAG_NOW, ExistingWorkPolicy.KEEP, backup)
                .then(buildRequest(file = null, manual = true))
                .enqueue()
        }

        private fun buildRequest(file: Uri?, manual: Boolean): OneTimeWorkRequest {
            return OneTimeWorkRequestBuilder<BackupCloudWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        IS_MANUAL_KEY to manual,
                        FILE_URI_KEY to file?.toString(),
                    ),
                )
                .build()
        }

        /** Whether a backup started by hand, and its upload, are still running or waiting. */
        fun workInfos(context: Context): Flow<List<WorkInfo>> =
            context.workManager.getWorkInfosForUniqueWorkFlow(TAG_NOW)

        private const val TAG_AUTO = "BackupCloud"
        private const val TAG_NOW = "$TAG_AUTO:now"
        private const val MAX_ATTEMPTS = 5

        private const val IS_MANUAL_KEY = "is_manual" // Boolean
        private const val FILE_URI_KEY = "file_uri" // String
    }
}
