package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import io.kotest.matchers.shouldBe
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class BackupSourceTest {

    private val parser = ProtoBuf

    @Test
    fun `the language is kept`() {
        val source = BackupSource(name = "One", sourceId = 1L, lang = "zh")

        val bytes = parser.encodeToByteArray(BackupSource.serializer(), source)

        parser.decodeFromByteArray(BackupSource.serializer(), bytes) shouldBe source
    }

    @Test
    fun `an app that doesn't know the language field still reads the source`() {
        val bytes = parser.encodeToByteArray(BackupSource.serializer(), BackupSource("One", 1L, "zh"))

        parser.decodeFromByteArray(BackupSourceWithoutLanguage.serializer(), bytes) shouldBe
            BackupSourceWithoutLanguage("One", 1L)
    }

    @Test
    fun `sources from backups made before the language was kept have none`() {
        val bytes = parser.encodeToByteArray(BackupSourceWithoutLanguage.serializer(), BackupSourceWithoutLanguage("One", 1L))

        parser.decodeFromByteArray(BackupSource.serializer(), bytes) shouldBe BackupSource("One", 1L, "")
    }

    @Test
    fun `only this app's own automatic backups are recognised`() {
        val own = BackupCreator.getFilename()

        BackupCreator.isAutomaticBackupName(own) shouldBe true
        listOf(
            "app.mihon_2026-12-22_10-00.tachibk",
            "manual.tachibk",
            "$own.bak",
            own.removeSuffix(".tachibk"),
        ).forEach { BackupCreator.isAutomaticBackupName(it) shouldBe false }
    }
}

/** The source as backups made before its language was kept have it. */
@Serializable
private data class BackupSourceWithoutLanguage(
    @ProtoNumber(1) var name: String = "",
    @ProtoNumber(2) var sourceId: Long,
)
