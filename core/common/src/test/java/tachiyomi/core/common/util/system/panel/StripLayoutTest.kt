package tachiyomi.core.common.util.system.panel

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class StripLayoutTest {

    private val left = listOf(
        PanelRect(0.02f, 0.02f, 0.47f, 0.25f, corners = listOf(0f)),
        PanelRect(0.02f, 0.28f, 0.47f, 0.5f),
    )
    private val right = listOf(
        PanelRect(0.51f, 0.02f, 0.96f, 0.25f),
        // Lettering spilling into the gutter.
        PanelRect(0.49f, 0.28f, 0.96f, 0.5f),
    )

    @Test
    fun `panels are grouped into the columns between their gutters`() {
        val columns = StripLayout.columns(right + left)

        // Left to right, and inside a column by `left` then `top`.
        assertEquals(listOf(left, listOf(right[1], right[0])), columns)
    }

    @Test
    fun `a panel spanning the gutter leaves a single column`() {
        val across = PanelRect(0.02f, 0.55f, 0.96f, 0.9f)

        assertEquals(listOf(listOf(left[0], left[1], across, right[1], right[0])), StripLayout.columns(left + across + right))
    }

    @Test
    fun `a narrow panel beside the others is a column of its own`() {
        val margin = PanelRect(0.98f, 0.02f, 1f, 0.9f)

        assertEquals(
            listOf(left, listOf(right[1], right[0]), listOf(margin)),
            StripLayout.columns(right + margin + left),
        )
    }

    @Test
    fun `panels crossing a line are cut there and the others left alone`() {
        val across = PanelRect(0.02f, 0.55f, 0.96f, 0.9f, corners = listOf(0f))

        assertEquals(
            left + right + listOf(PanelRect(0.02f, 0.55f, 0.49f, 0.9f), PanelRect(0.49f, 0.55f, 0.96f, 0.9f)),
            StripLayout.cut(left + right + across, line = 0.49f),
        )
    }

    @Test
    fun `the paper gutter nearest the middle of a block`() {
        val canvas = Canvas(600, 900)
        canvas.fill(0, 100, 290, 800, BLACK)
        canvas.fill(310, 100, 600, 800, BLACK)
        val page = PanelRect(0f, 0.1f, 1f, 0.9f)
        val image = canvas.toImage()

        assertEquals(0.5f, StripLayout.middleGutter(image, WHITE, page))
        assertEquals(0.5f, PanelOrder.middleGutter(image, WHITE, page))

        // A wider blank area beside the gutter doesn't tempt the cut away from it.
        canvas.fill(100, 100, 250, 800, WHITE)
        assertEquals(0.5f, StripLayout.middleGutter(canvas.toImage(), WHITE, page))

        // Only the rows of the block count.
        canvas.fill(290, 0, 310, 100, BLACK)
        assertEquals(0.5f, StripLayout.middleGutter(canvas.toImage(), WHITE, page))

        // Art all the way across: nothing to cut at.
        val solid = Canvas(600, 900)
        solid.fill(0, 100, 600, 800, BLACK)
        assertNull(StripLayout.middleGutter(solid.toImage(), WHITE, page))
    }

    private class Canvas(val width: Int, val height: Int) {
        private val pixels = ByteArray(width * height) { WHITE.toByte() }

        fun fill(left: Int, top: Int, right: Int, bottom: Int, color: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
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
