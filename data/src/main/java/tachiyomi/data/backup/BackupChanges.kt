package tachiyomi.data.backup

import app.cash.sqldelight.coroutines.asFlow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import tachiyomi.data.Database

/** Tells when anything a backup keeps is written to the library database. */
@Inject
@SingleIn(AppScope::class)
class BackupChanges(
    database: Database,
) {
    /**
     * Emits whenever the library, its categories, the chapters' state or the history is written.
     * Nothing is read from the tables; the query only exists to be told.
     */
    val changes: Flow<Unit> = database.historyQueries.backupChanged().asFlow()
        .map { Unit }
        .flowOn(Dispatchers.IO)
}
