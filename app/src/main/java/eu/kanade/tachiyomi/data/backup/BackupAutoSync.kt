package eu.kanade.tachiyomi.data.backup

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.data.backup.create.BackupCreateWorker
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.BackupRestoreWorker
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.data.download.CloudSyncFile
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.core.common.util.system.logcat
import tachiyomi.data.backup.BackupChanges
import tachiyomi.domain.backup.service.BackupPreferences
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the library and the reading progress of this device and of the others that use the same
 * cloud storage alike: a backup is uploaded when the reader is left and shortly after anything else
 * it keeps changes, and backups that other devices uploaded are merged when the app comes to the
 * foreground and every few minutes while it stays there.
 *
 * Merging never moves progress back, so devices that were apart for a while catch up in any order.
 * Only the library, its categories and the progress are merged; the settings stay each device's own.
 */
@Inject
@SingleIn(AppScope::class)
internal class BackupAutoSync(
    private val context: Context,
    @AppCoroutineScope private val scope: CoroutineScope,
    private val backupChanges: BackupChanges,
    private val backupPreferences: BackupPreferences,
    private val backupCloudStorage: BackupCloudStorage,
    private val notifier: BackupNotifier,
    private val backupRestorerFactory: BackupRestorer.Factory,
) {
    // Set from just before a merge writes to the database until shortly after, so that it doesn't
    // count as a change and get uploaded, which the other devices would merge and upload in turn
    private val pulling = AtomicBoolean(false)

    // True while a delayed call to pullIfDue is waiting, so that they don't pile up
    private val pullScheduled = AtomicBoolean(false)

    // A backup was asked for while a merge was running
    private val pushDeferred = AtomicBoolean(false)

    // Read on any thread
    @Volatile
    private var lastChangeAt = 0L

    @Volatile
    private var lastPushAt = 0L

    // Main thread
    private var lastPullAt = 0L

    // True while the reader is in front: its writes are uploaded when it isn't, not as they come
    @Volatile
    private var readerShown = false

    // Changes until then don't count: they are a merge's own or the reader's last save
    @Volatile
    private var ignoreChangesUntil = 0L

    /** Watches the library and checks the cloud storage once. Call once, when the app starts. */
    fun start() {
        backupChanges.changes
            // The query tells its state when it is first watched; that isn't a change
            .drop(1)
            .onEach {
                // The database keeps notifying while a merge runs and until its last write is done
                if (!pulling.get() && SystemClock.elapsedRealtime() >= ignoreChangesUntil) {
                    lastChangeAt = SystemClock.elapsedRealtime()
                }
            }
            .debounce(PUSH_DELAY)
            .onEach { pushIfChanged() }
            .launchIn(scope)
        pullIfDue()
    }

    /** Uploads a backup of the library and progress as it is now, unless one is already being made. */
    private fun push(): Boolean {
        if (pulling.get()) {
            // Made before the merge has written, the backup would carry only half of it
            pushDeferred.set(true)
            return true
        }
        if (!backupPreferences.backupCloudSync.get() || backupCloudStorage.target() == null) return false
        lastPushAt = SystemClock.elapsedRealtime()
        BackupCreateWorker.enqueueAutomatic(context)
        return true
    }

    /** The reader is in front; the changes it makes are uploaded when it isn't. */
    fun onReaderShown() {
        readerShown = true
    }

    /**
     * The reader isn't in front any more (home screen, another app, screen off): what it has read
     * is shared now, for the device that is picked up next, rather than when it closes.
     */
    fun onReaderHidden() {
        readerShown = false
        pushWhatTheReaderSaved()
    }

    /** The reader is closed and has saved its progress. */
    fun onReaderStopped() {
        readerShown = false
        pushWhatTheReaderSaved()
    }

    private fun pushIfChanged(): Boolean {
        // A backup made since the change already has it
        if (lastPushAt >= lastChangeAt || readerShown) return false
        return push()
    }

    /**
     * The reader saves what it read as it pauses, and the database may tell about that a moment
     * after the reader is left. A backup asked for now includes it all the same, so what the
     * database tells in the next seconds doesn't count; when there is nothing to share yet, the
     * database is looked at once more shortly.
     */
    private fun pushWhatTheReaderSaved() {
        if (pushIfChanged()) {
            ignoreChangesUntil = maxOf(ignoreChangesUntil, SystemClock.elapsedRealtime() + PUSH_QUIET)
            return
        }
        scope.launch {
            delay(READER_SAVE_GRACE)
            pushIfChanged()
        }
    }

    /**
     * Merges what the other devices uploaded since the last time, at most every [PULL_INTERVAL];
     * when it's too soon for that, once the interval is over if the app is in the foreground then.
     */
    fun pullIfDue() {
        val now = SystemClock.elapsedRealtime()
        val wait = PULL_INTERVAL - (now - lastPullAt)
        if (wait > 0) {
            schedulePull(wait)
            return
        }
        lastPullAt = now
        scope.launch(Dispatchers.IO) { pull() }
        schedulePull(PULL_INTERVAL)
    }

    private fun schedulePull(delayMillis: Long) {
        if (!pullScheduled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.Main) {
            try {
                delay(delayMillis)
                pullScheduled.set(false)
                // In the background the app looks when it comes back instead
                if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    pullIfDue()
                }
            } finally {
                pullScheduled.set(false)
            }
        }
    }

    private suspend fun pull() {
        if (!backupPreferences.backupCloudSync.get() || !backupPreferences.backupCloudAutoRestore.get()) return
        if (BackupRestoreWorker.isRunning(context.workManager)) return
        if (!pulling.compareAndSet(false, true)) return
        try {
            val target = backupCloudStorage.target() ?: return
            // Oldest first, so that where two backups differ the newer one is merged last
            val pending = backupCloudStorage.unapplied(target)
            var missingExtensions = 0
            for (file in pending) {
                // A backup that isn't one is left alone from now on; one that couldn't be downloaded is tried again
                val outcome = merge(target, file) { markKnown(file.name) } ?: continue
                markKnown(file.name)
                missingExtensions += outcome.missingExtensions
            }
            if (pending.isNotEmpty()) {
                runCatching { backupCloudStorage.forgetRemoved(target) }
            }
            if (missingExtensions > 0) {
                // Manga came in that can't be read until their extensions are
                notifier.showRestoreComplete(0, 0, null, null, sync = true, missingExtensions = missingExtensions)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not sync the library from the cloud storage" }
        } finally {
            ignoreChangesUntil = SystemClock.elapsedRealtime() + PULL_QUIET
            pulling.set(false)
            if (pushDeferred.getAndSet(false)) push()
        }
    }

    private fun markKnown(name: String) {
        backupPreferences.backupCloudKnown.getAndSet { it + name }
    }

    /**
     * Downloads and merges one backup. Returns null, after logging why, when it couldn't be
     * downloaded; [onUnusable] is called instead when what came down can't be merged.
     */
    private suspend fun merge(
        target: BackupCloudStorage.Target,
        file: CloudSyncFile,
        onUnusable: () -> Unit,
    ): BackupRestorer.Outcome? {
        val local = try {
            backupCloudStorage.download(target, file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not download the cloud backup ${file.name}" }
            return null
        }
        return try {
            backupRestorerFactory.create(notifier, isSync = true, silent = true)
                .restore(Uri.fromFile(local), SYNC_OPTIONS)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not merge the cloud backup ${file.name}" }
            onUnusable()
            null
        } finally {
            local.delete()
        }
    }

    companion object {
        /** How long after the last change to the library or progress a backup is made for the cloud. */
        val PUSH_DELAY: Duration = 45.seconds
        private const val PULL_INTERVAL: Long = 2 * 60_000L
        private const val PULL_QUIET: Long = 5_000L
        private const val PUSH_QUIET: Long = 5_000L
        private val READER_SAVE_GRACE: Duration = 2.seconds

        // The settings are each device's own; the library and how far it is read are shared
        private val SYNC_OPTIONS = RestoreOptions(
            libraryEntries = true,
            categories = true,
            appSettings = false,
            extensionStores = false,
            sourceSettings = false,
        )
    }
}
