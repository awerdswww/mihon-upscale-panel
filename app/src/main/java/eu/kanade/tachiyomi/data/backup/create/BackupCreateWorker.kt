package eu.kanade.tachiyomi.data.backup.create

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.backup.BackupCloudWorker
import eu.kanade.tachiyomi.data.backup.BackupNotifier
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreWorker
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.isRunning
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.app.di.appGraph
import mihon.core.metro.metroGraph
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.storage.service.StorageManager
import java.util.concurrent.TimeUnit

class BackupCreateWorker(private val context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {

    private val graph: AppGraph = context.metroGraph()

    @Inject
    private lateinit var backupCreatorFactory: BackupCreator.Factory

    @Inject
    private lateinit var storageManager: StorageManager

    @Inject private lateinit var notifier: BackupNotifier

    override suspend fun doWork(): Result {
        graph.inject(this)

        val isAutoBackup = inputData.getBoolean(IS_AUTO_BACKUP_KEY, true)
        // One started from the cloud backup screen is automatic in every way but that it reports its result
        val backupNow = inputData.getBoolean(BACKUP_NOW_KEY, false)
        val notify = !isAutoBackup || backupNow

        if (isAutoBackup && BackupRestoreWorker.isRunning(context.workManager)) return Result.retry()

        val uri = inputData.getString(LOCATION_URI_KEY)?.toUri()
            ?: withContext(Dispatchers.IO) { getAutomaticBackupLocation() }
            ?: return Result.failure()

        setForegroundSafely()

        val options = inputData.getBooleanArray(OPTIONS_KEY)?.let { BackupOptions.fromBooleanArray(it) }
            ?: BackupOptions()

        return try {
            val location =
                withContext(Dispatchers.IO) {
                    backupCreatorFactory.create(isAutoBackup = isAutoBackup).backup(uri, options)
                }
            if (notify) {
                notifier.showBackupComplete(UniFile.fromUri(context, location.toUri())!!)
            }
            // One started from the cloud backup screen is uploaded by the worker chained after it
            if (isAutoBackup && !backupNow && graph.backupPreferences.backupCloudSync.get()) {
                BackupCloudWorker.enqueueAuto(context, location.toUri())
            }
            Result.success(workDataOf(OUT_FILE_URI_KEY to location))
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            if (notify) notifier.showBackupError(e.message)
            Result.failure()
        } finally {
            context.cancelNotification(Notifications.ID_BACKUP_PROGRESS)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return ForegroundInfo(
            Notifications.ID_BACKUP_PROGRESS,
            notifier.showBackupProgress().build(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    private fun getAutomaticBackupLocation(): Uri? {
        return storageManager.getAutomaticBackupsDirectory()?.uri
    }

    companion object {
        suspend fun isManualJobRunning(context: Context): Boolean {
            return context.workManager.isRunning(TAG_MANUAL)
        }

        fun setupTask(context: Context, prefInterval: Int? = null) {
            val backupPreferences = context.appGraph.backupPreferences
            val interval = prefInterval ?: backupPreferences.backupInterval.get()
            if (interval > 0) {
                val constraints = Constraints(
                    requiresBatteryNotLow = true,
                )

                val request = PeriodicWorkRequestBuilder<BackupCreateWorker>(
                    interval.toLong(),
                    TimeUnit.HOURS,
                    10,
                    TimeUnit.MINUTES,
                )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                    .addTag(TAG_AUTO)
                    .setConstraints(constraints)
                    .setInputData(workDataOf(IS_AUTO_BACKUP_KEY to true))
                    .build()

                context.workManager.enqueueUniquePeriodicWork(TAG_AUTO, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else {
                context.workManager.cancelUniqueWork(TAG_AUTO)
            }

            // Set up again at every start, so this catches up on a backup an earlier upload left behind
            if (backupPreferences.backupCloudSync.get()) {
                BackupCloudWorker.enqueueAuto(context)
            }
        }

        /**
         * Makes an automatic backup now, without reporting anything. One asked for while another is
         * still being made runs after it instead of replacing it, so nothing read in between is lost.
         */
        fun enqueueAutomatic(context: Context) {
            val request = OneTimeWorkRequestBuilder<BackupCreateWorker>()
                .setInputData(workDataOf(IS_AUTO_BACKUP_KEY to true))
                .build()
            context.workManager.enqueueUniqueWork(TAG_ON_DEMAND, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun startNow(context: Context, uri: Uri, options: BackupOptions) {
            val inputData = workDataOf(
                IS_AUTO_BACKUP_KEY to false,
                LOCATION_URI_KEY to uri.toString(),
                OPTIONS_KEY to options.asBooleanArray(),
            )
            val request = OneTimeWorkRequestBuilder<BackupCreateWorker>()
                .addTag(TAG_MANUAL)
                .setInputData(inputData)
                .build()
            context.workManager.enqueueUniqueWork(TAG_MANUAL, ExistingWorkPolicy.KEEP, request)
        }
    }
}

private const val TAG_AUTO = "BackupCreator"
private const val TAG_MANUAL = "$TAG_AUTO:manual"
private const val TAG_ON_DEMAND = "$TAG_AUTO:onDemand"

internal const val IS_AUTO_BACKUP_KEY = "is_auto_backup" // Boolean
internal const val BACKUP_NOW_KEY = "backup_now" // Boolean
private const val OUT_FILE_URI_KEY = "out_file_uri" // String
private const val LOCATION_URI_KEY = "location_uri" // String
private const val OPTIONS_KEY = "options" // BooleanArray
