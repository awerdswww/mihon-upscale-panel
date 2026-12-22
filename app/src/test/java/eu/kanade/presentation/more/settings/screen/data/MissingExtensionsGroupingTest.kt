package eu.kanade.presentation.more.settings.screen.data

import eu.kanade.tachiyomi.extension.model.Extension
import io.kotest.matchers.shouldBe
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.StubSource

class MissingExtensionsGroupingTest {

    private val store = ExtensionStore(
        indexUrl = "https://example.org/index.min.json",
        name = "Store",
        badgeLabel = "",
        signingKey = "key",
        contact = ExtensionStore.Contact(website = "https://example.org", discord = null),
        isLegacy = false,
        extensionListUrl = null,
    )

    private fun listing(pkgName: String, name: String, vararg sources: Pair<Long, String>) = Extension.Available(
        name = name,
        pkgName = pkgName,
        versionName = "1.0",
        versionCode = 1,
        libVersion = 1.4,
        lang = "zh",
        contentWarning = ContentWarning.SAFE,
        sources = sources.map { (id, sourceName) ->
            Extension.Available.Source(id = id, lang = "zh", name = sourceName, baseUrl = "")
        },
        apkUrl = "https://example.org/$pkgName.apk",
        iconUrl = "",
        store = store,
    )

    private fun stub(id: Long, name: String, lang: String = "zh") = StubSource(id = id, lang = lang, name = name)

    @Test
    fun `sources are grouped by the extension listed as providing them, the installable ones first`() {
        val missing = listOf(
            stub(3, "C", "en"),
            stub(1, "A"),
            stub(2, "A2"),
        )
        val available = listOf(
            listing("eu.kanade.test.one", "One", 1L to "A", 2L to "A2"),
        )

        val items = MissingExtensionsViewModel.groupMissing(missing, available)

        items.map { it.title } shouldBe listOf("One", "C (EN)")
        items.map { it.key } shouldBe listOf("eu.kanade.test.one", "3")
        items[0].extension?.pkgName shouldBe "eu.kanade.test.one"
        items[0].sources.map { it.id } shouldBe listOf(1L, 2L)
        items[1].extension shouldBe null
        items[1].sources.map { it.id } shouldBe listOf(3L)
    }

    @Test
    fun `sources that no store lists each stand alone, in their own order`() {
        val missing = listOf(
            stub(3, "测试图源"),
            stub(4, "旧图源", lang = ""),
            stub(5, "", lang = ""),
        )

        val items = MissingExtensionsViewModel.groupMissing(missing, emptyList())

        items.map { it.title } shouldBe listOf("5", "旧图源", "测试图源 (ZH)")
        items.map { it.key } shouldBe listOf("5", "4", "3")
        items.forEach { it.extension shouldBe null }
    }

    @Test
    fun `a source that was never named shows its id`() {
        val items = MissingExtensionsViewModel.groupMissing(listOf(stub(42, "", "")), emptyList())

        items.single().title shouldBe "42"
    }

    @Test
    fun `a restored source without a language shows its name rather than its id`() {
        stub(42, "Missing", lang = "").toString() shouldBe "Missing"
        stub(42, "Missing", lang = "zh").toString() shouldBe "Missing (ZH)"
        stub(42, "", lang = "zh").toString() shouldBe "42"
    }

    @Test
    fun `backup names show the time they were made at`() {
        backupDisplayName("app.mihon.upscale.panel_2026-12-22_10-05.tachibk") shouldBe "2026-12-22 10:05"
        backupDisplayName("manual.tachibk") shouldBe "manual.tachibk"
        backupDisplayName("app.mihon_2026-12-22_10-05.tachibk.bak") shouldBe "app.mihon_2026-12-22_10-05.tachibk.bak"
    }
}
