package tachiyomi.core.common.util.system.panel

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class PanelStepsTest {

    private val panel = PanelRect(0f, 0.4f, 1f, 0.6f)

    @Test
    fun `a page-wide strip is read in slices left to right`() {
        // As wide as the page: zooming to it shows it no larger than the page.
        val parts = PanelSteps.split(panel, widthGain = 0.8f, heightGain = 5f)

        assertEquals(
            listOf(
                PanelRect(0f, 0.4f, 1f / 3, 0.6f),
                PanelRect(1f / 3, 0.4f, 2f / 3, 0.6f),
                PanelRect(2f / 3, 0.4f, 1f, 0.6f),
            ),
            parts,
        )
    }

    @Test
    fun `right to left strips start at the right`() {
        val parts = PanelSteps.split(panel, widthGain = 0.8f, heightGain = 5f, rightToLeft = true)

        assertEquals(listOf(2f / 3, 1f / 3, 0f), parts.map { it.left })
    }

    @Test
    fun `a tall panel is read from top to bottom`() {
        val tall = PanelRect(0f, 0f, 0.35f, 1f)
        val parts = PanelSteps.split(tall, widthGain = 2.3f, heightGain = 1f)

        assertEquals(listOf(0f, 1f / 3, 2f / 3), parts.map { it.top })
        assertTrue(parts.all { it.left == 0f && it.right == 0.35f })
    }

    @Test
    fun `a panel already enlarged enough stays whole`() {
        val small = PanelRect(0f, 0f, 0.3f, 0.2f)

        assertEquals(listOf(small), PanelSteps.split(small, widthGain = 2.5f, heightGain = 6f))
    }

    @Test
    fun `a panel large in both directions becomes a grid read row by row`() {
        val parts = PanelSteps.split(PanelRect(0f, 0f, 1f, 1f), widthGain = 1f, heightGain = 1f, rightToLeft = true)

        assertEquals(
            listOf(
                PanelRect(0.5f, 0f, 1f, 0.5f),
                PanelRect(0f, 0f, 0.5f, 0.5f),
                PanelRect(0.5f, 0.5f, 1f, 1f),
                PanelRect(0f, 0.5f, 0.5f, 1f),
            ),
            parts,
        )
    }

    @Test
    fun `a split that barely enlarges the panel is skipped`() {
        assertEquals(
            listOf(panel),
            PanelSteps.split(panel, widthGain = 1f, heightGain = 1f, maxParts = 2),
        )
    }

    @Test
    fun `cuts move to the gaps between drawings`() {
        // Three figures across a strip; the ideal cuts at a third and two thirds would hit them.
        val canvas = Canvas(400, 300, WHITE)
        for (x in intArrayOf(20, 160, 300)) {
            canvas.fill(x, 60, x + 120, 240, BLACK)
        }
        val strip = PanelRect(0f, 0.2f, 1f, 0.8f)

        val parts = PanelSteps.split(
            strip,
            widthGain = 1f,
            heightGain = 5f,
            profile = { region, byColumn -> PanelSteps.inkProfile(canvas.toImage(), WHITE, region, byColumn) },
        )

        // Empty columns are 140..159 and 280..299, nearest to the ideal cuts.
        assertEquals(listOf(150f / 400, 290f / 400), parts.dropLast(1).map { it.right })
        assertEquals(listOf(150f / 400, 290f / 400), parts.drop(1).map { it.left })
    }

    @Test
    fun `ink profile ignores the frame of a panel`() {
        val canvas = Canvas(400, 300, WHITE)
        canvas.fill(100, 0, 300, 300, BLACK)
        canvas.fill(0, 0, 400, 8, BLACK)
        canvas.fill(0, 292, 400, 300, BLACK)
        val framed = PanelRect(0f, 0f, 1f, 1f)

        val byColumn = PanelSteps.inkProfile(canvas.toImage(), WHITE, framed, byColumn = true)
        val byRow = PanelSteps.inkProfile(canvas.toImage(), WHITE, framed, byColumn = false)

        assertEquals(400, byColumn.size)
        assertTrue(byColumn[50] == 0f, "frame rows are skipped, so a blank column is blank")
        assertTrue(abs(byColumn[200] - 1f) < 0.01f)
        assertEquals(300, byRow.size)
        // The frame columns are skipped: 376 of 400 count, 200 of which are inked.
        assertTrue(abs(byRow[150] - 200f / 376f) < 0.01f)
    }

    @Test
    fun `page and view aspects decide the gains`() {
        // A page 1.6 times taller than wide on a view twice as tall as wide is fitted by its width:
        // a page-wide strip is no larger than the page and takes three slices.
        val parts = PanelSteps.splitAll(
            panels = listOf(panel, PanelRect(0f, 0f, 0.3f, 0.15f)),
            pageAspect = 1.6f,
            viewAspect = 2f,
            rightToLeft = false,
        )

        assertEquals(3, parts[0].size)
        assertEquals(1, parts[1].size)
        assertEquals(listOf(listOf(panel)), PanelSteps.splitAll(listOf(panel), 0f, 2f, rightToLeft = false))

        // A page twice as tall as a square view is fitted by its height: the strip is enlarged
        // twice over already, and a half-page-wide panel as tall as the page is cut into three.
        val tall = PanelRect(0f, 0f, 0.5f, 1f)
        val fitted = PanelSteps.splitAll(listOf(panel, tall), pageAspect = 2f, viewAspect = 1f, rightToLeft = false)

        assertEquals(listOf(panel), fitted[0])
        assertEquals(listOf(0f, 1f / 3, 2f / 3), fitted[1].map { it.top })
    }

    @Test
    fun `a panel just under the target is left whole`() {
        val parts = PanelSteps.split(panel, widthGain = 2f, heightGain = 5f)

        assertEquals(listOf(panel), parts)
    }

    private class Canvas(val width: Int, val height: Int, background: Int) {
        private val pixels = ByteArray(width * height) { background.toByte() }

        fun fill(left: Int, top: Int, right: Int, bottom: Int, color: Int) {
            for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(height)) {
                for (x in left.coerceAtLeast(0) until right.coerceAtMost(width)) {
                    pixels[y * width + x] = color.toByte()
                }
            }
        }

        fun toImage() = GrayImage(width, height, pixels.copyOf())
    }

    private companion object {
        const val WHITE = 255
        const val BLACK = 0
    }
}
