package tachiyomi.core.common.util.system.panel

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PanelOrderTest {

    private val a = PanelRect(0.05f, 0.05f, 0.45f, 0.45f)
    private val b = PanelRect(0.55f, 0.05f, 0.95f, 0.45f)
    private val c = PanelRect(0.05f, 0.55f, 0.45f, 0.95f)
    private val d = PanelRect(0.55f, 0.55f, 0.95f, 0.95f)

    @Test
    fun `2x2 grid left to right`() {
        assertEquals(listOf(a, b, c, d), PanelOrder.sort(listOf(d, b, c, a), rightToLeft = false))
    }

    @Test
    fun `2x2 grid right to left`() {
        assertEquals(listOf(b, a, d, c), PanelOrder.sort(listOf(d, a, c, b), rightToLeft = true))
    }

    @Test
    fun `stacked strips are the same in both directions`() {
        val s1 = PanelRect(0f, 0f, 1f, 0.3f)
        val s2 = PanelRect(0f, 0.33f, 1f, 0.63f)
        val s3 = PanelRect(0f, 0.66f, 1f, 1f)
        val expected = listOf(s1, s2, s3)
        assertEquals(expected, PanelOrder.sort(listOf(s3, s1, s2), rightToLeft = false))
        assertEquals(expected, PanelOrder.sort(listOf(s2, s3, s1), rightToLeft = true))
    }

    private val tall = PanelRect(0.05f, 0.05f, 0.45f, 0.95f)
    private val topRight = PanelRect(0.5f, 0.05f, 0.95f, 0.48f)
    private val bottomRight = PanelRect(0.5f, 0.52f, 0.95f, 0.95f)

    @Test
    fun `tall left panel next to two stacked panels left to right`() {
        assertEquals(
            listOf(tall, topRight, bottomRight),
            PanelOrder.sort(listOf(bottomRight, tall, topRight), rightToLeft = false),
        )
    }

    @Test
    fun `tall left panel next to two stacked panels right to left`() {
        assertEquals(
            listOf(topRight, bottomRight, tall),
            PanelOrder.sort(listOf(bottomRight, tall, topRight), rightToLeft = true),
        )
    }

    @Test
    fun `tall panel next to a grid with misaligned gutters reads the grid row by row`() {
        // Coordinates from a real album page: a tall panel left of a 2x3 grid, above a row of three.
        val tallLeft = PanelRect(0.078f, 0.043f, 0.417f, 0.651f)
        val g1 = PanelRect(0.427f, 0.044f, 0.677f, 0.284f)
        val g2 = PanelRect(0.683f, 0.044f, 0.931f, 0.282f)
        val g3 = PanelRect(0.427f, 0.291f, 0.664f, 0.501f)
        val g4 = PanelRect(0.673f, 0.289f, 0.933f, 0.499f)
        val g5 = PanelRect(0.428f, 0.508f, 0.692f, 0.651f)
        val g6 = PanelRect(0.700f, 0.507f, 0.933f, 0.652f)
        val b1 = PanelRect(0.078f, 0.663f, 0.394f, 0.921f)
        val b2 = PanelRect(0.403f, 0.663f, 0.602f, 0.921f)
        val b3 = PanelRect(0.609f, 0.664f, 0.934f, 0.921f)
        val shuffled = listOf(b2, g5, g1, b3, g4, tallLeft, g6, g3, b1, g2)
        assertEquals(
            listOf(tallLeft, g1, g2, g3, g4, g5, g6, b1, b2, b3),
            PanelOrder.sort(shuffled, rightToLeft = false),
        )
        assertEquals(
            listOf(g2, g1, g4, g3, g6, g5, tallLeft, b3, b2, b1),
            PanelOrder.sort(shuffled, rightToLeft = true),
        )
    }

    @Test
    fun `empty list`() {
        assertTrue(PanelOrder.sort(emptyList(), rightToLeft = false).isEmpty())
        assertTrue(PanelOrder.sort(emptyList(), rightToLeft = true, isSpread = true).isEmpty())
    }

    @Test
    fun `single panel`() {
        assertEquals(listOf(a), PanelOrder.sort(listOf(a), rightToLeft = false))
        assertEquals(listOf(a), PanelOrder.sort(listOf(a), rightToLeft = true))
    }

    @Test
    fun `slightly misaligned tops stay in the same row`() {
        val p1 = PanelRect(0.02f, 0.05f, 0.30f, 0.40f)
        val p2 = PanelRect(0.35f, 0.08f, 0.65f, 0.42f)
        val p3 = PanelRect(0.70f, 0.02f, 0.98f, 0.38f)
        val below = PanelRect(0.02f, 0.55f, 0.98f, 0.95f)
        assertEquals(
            listOf(p1, p2, p3, below),
            PanelOrder.sort(listOf(below, p3, p1, p2), rightToLeft = false),
        )
        assertEquals(
            listOf(p3, p2, p1, below),
            PanelOrder.sort(listOf(below, p1, p3, p2), rightToLeft = true),
        )
    }

    private val la = PanelRect(0.02f, 0.05f, 0.23f, 0.45f)
    private val lb = PanelRect(0.27f, 0.05f, 0.48f, 0.45f)
    private val lc = PanelRect(0.02f, 0.55f, 0.23f, 0.95f)
    private val ld = PanelRect(0.27f, 0.55f, 0.48f, 0.95f)
    private val ra = PanelRect(0.52f, 0.05f, 0.73f, 0.45f)
    private val rb = PanelRect(0.77f, 0.05f, 0.98f, 0.45f)
    private val rc = PanelRect(0.52f, 0.55f, 0.73f, 0.95f)
    private val rd = PanelRect(0.77f, 0.55f, 0.98f, 0.95f)
    private val spread = listOf(rd, lc, ra, lb, rc, la, rb, ld)

    @Test
    fun `spread left to right does not interleave halves`() {
        assertEquals(
            listOf(la, lb, lc, ld, ra, rb, rc, rd),
            PanelOrder.sort(spread, rightToLeft = false, isSpread = true),
        )
    }

    @Test
    fun `spread right to left does not interleave halves`() {
        assertEquals(
            listOf(rb, ra, rd, rc, lb, la, ld, lc),
            PanelOrder.sort(spread, rightToLeft = true, isSpread = true),
        )
    }

    /** The cell in the given [column] and [row] of a page of [columns] by [rows] stacked strips below [top]. */
    private fun cell(column: Int, row: Int, rows: Int = 4, top: Float = 0.02f, columns: Int = 2): PanelRect {
        val width = (0.94f - (columns - 1) * 0.04f) / columns
        val height = (0.96f - top) / rows
        return PanelRect(0.02f + column * (width + 0.04f), top + row * height, 0.02f + column * (width + 0.04f) + width, top + (row + 1) * height - 0.02f)
    }

    private fun hull(a: PanelRect, b: PanelRect) = PanelRect(
        minOf(a.left, b.left),
        minOf(a.top, b.top),
        maxOf(a.right, b.right),
        maxOf(a.bottom, b.bottom),
    )

    private val koma = listOf(cell(0, 0), cell(1, 0), cell(1, 2), cell(0, 1), cell(1, 3), cell(0, 3), cell(1, 1), cell(0, 2))

    @Test
    fun `a 4-koma page is read down its columns`() {
        val rightToLeft = listOf(cell(1, 0), cell(1, 1), cell(1, 2), cell(1, 3), cell(0, 0), cell(0, 1), cell(0, 2), cell(0, 3))
        val leftToRight = listOf(cell(0, 0), cell(0, 1), cell(0, 2), cell(0, 3), cell(1, 0), cell(1, 1), cell(1, 2), cell(1, 3))
        for (strips in listOf(StripMode.AUTO, StripMode.ALWAYS)) {
            assertEquals(rightToLeft, PanelOrder.sort(koma, rightToLeft = true, strips = strips))
            assertEquals(leftToRight, PanelOrder.sort(koma, rightToLeft = false, strips = strips))
        }
        // Row by row is what the usual rules make of it.
        assertEquals(
            listOf(cell(1, 0), cell(0, 0), cell(1, 1), cell(0, 1), cell(1, 2), cell(0, 2), cell(1, 3), cell(0, 3)),
            PanelOrder.sort(koma, rightToLeft = true),
        )
    }

    @Test
    fun `auto leaves ordinary pages to the usual rules`() {
        val three = (0 until 3).flatMap { row ->
            (0 until 3).map { column -> cell(column, row, rows = 3, columns = 3) }
        }.reversed()
        for (panels in listOf(listOf(d, a, c, b), listOf(bottomRight, tall, topRight), three)) {
            assertEquals(PanelOrder.sort(panels, rightToLeft = true), PanelOrder.sort(panels, rightToLeft = true, strips = StripMode.AUTO))
            assertEquals(PanelOrder.sort(panels, rightToLeft = false), PanelOrder.sort(panels, rightToLeft = false, strips = StripMode.AUTO))
        }
    }

    @Test
    fun `always reads any two columns one after the other`() {
        assertEquals(listOf(b, d, a, c), PanelOrder.sort(listOf(d, a, c, b), rightToLeft = true, strips = StripMode.ALWAYS))
        assertEquals(
            listOf(topRight, bottomRight, tall),
            PanelOrder.sort(listOf(bottomRight, tall, topRight), rightToLeft = true, strips = StripMode.ALWAYS),
        )
    }

    @Test
    fun `an illustration above the cells comes first, then the cells down their columns`() {
        val illustration = PanelRect(0f, 0f, 1f, 0.4f)
        val cells = (0 until 3).flatMap { row -> listOf(cell(0, row, rows = 3, top = 0.45f), cell(1, row, rows = 3, top = 0.45f)) }
        val page = cells + illustration

        assertEquals(
            listOf(illustration, cell(1, 0, 3, 0.45f), cell(1, 1, 3, 0.45f), cell(1, 2, 3, 0.45f),
                cell(0, 0, 3, 0.45f), cell(0, 1, 3, 0.45f), cell(0, 2, 3, 0.45f)),
            PanelOrder.sort(page, rightToLeft = true, strips = StripMode.AUTO),
        )
        assertEquals(
            listOf(illustration, cell(1, 0, 3, 0.45f), cell(0, 0, 3, 0.45f), cell(1, 1, 3, 0.45f),
                cell(0, 1, 3, 0.45f), cell(1, 2, 3, 0.45f), cell(0, 2, 3, 0.45f)),
            PanelOrder.sort(page, rightToLeft = true),
        )
    }

    @Test
    fun `an illustration over two rows of cells of a size comes first, then the right column, then the left`() {
        val illustration = PanelRect(0f, 0f, 1f, 0.4f)
        val cells = (0 until 2).flatMap { row -> listOf(cell(0, row, rows = 2, top = 0.45f), cell(1, row, rows = 2, top = 0.45f)) }
        val page = cells + illustration

        assertEquals(
            listOf(illustration, cell(1, 0, 2, 0.45f), cell(1, 1, 2, 0.45f), cell(0, 0, 2, 0.45f), cell(0, 1, 2, 0.45f)),
            PanelOrder.sort(page, rightToLeft = true, strips = StripMode.AUTO),
        )
        assertEquals(
            listOf(illustration, cell(0, 0, 2, 0.45f), cell(0, 1, 2, 0.45f), cell(1, 0, 2, 0.45f), cell(1, 1, 2, 0.45f)),
            PanelOrder.sort(page, rightToLeft = false, strips = StripMode.AUTO),
        )
        // Row by row without strips.
        assertEquals(
            listOf(illustration, cell(1, 0, 2, 0.45f), cell(0, 0, 2, 0.45f), cell(1, 1, 2, 0.45f), cell(0, 1, 2, 0.45f)),
            PanelOrder.sort(page, rightToLeft = true),
        )
    }

    @Test
    fun `a title over the cells is read with the first of them`() {
        // Centred over both columns, the title would else join them into one.
        val title = PanelRect(0.4f, 0f, 0.6f, 0.015f)
        val cells = (0 until 3).flatMap { row -> listOf(cell(0, row, rows = 3, top = 0.05f), cell(1, row, rows = 3, top = 0.05f)) }
        val first = cell(1, 0, rows = 3, top = 0.05f)

        assertEquals(
            listOf(hull(first, title), cell(1, 1, rows = 3, top = 0.05f), cell(1, 2, rows = 3, top = 0.05f),
                cell(0, 0, rows = 3, top = 0.05f), cell(0, 1, rows = 3, top = 0.05f), cell(0, 2, rows = 3, top = 0.05f)),
            PanelOrder.sort(cells + title, rightToLeft = true, strips = StripMode.AUTO),
        )
    }

    /** The cells of a 4-koma page with a margin for notes on its left, as printed in manga magazines. */
    private fun marginCells() = (0 until 4).flatMap { row ->
        listOf(
            PanelRect(0.092f, 0.07f + row * 0.2213f, 0.494f, 0.2786f + row * 0.2213f),
            PanelRect(0.523f, 0.07f + row * 0.2213f, 0.925f, 0.2786f + row * 0.2213f),
        )
    }

    /** The author's notes printed down that margin: two blocks of lettering with a face each. */
    private val marginNotes = listOf(
        PanelRect(0.021f, 0.068f, 0.079f, 0.52f),
        PanelRect(0.019f, 0.634f, 0.083f, 0.852f),
    )

    @Test
    fun `notes in the margin of a 4-koma page are read after the cells and leave the columns alone`() {
        val cells = marginCells()
        val left = cells.filter { it.left < 0.5f }
        val right = cells.filter { it.left > 0.5f }
        val page = cells + marginNotes

        for (strips in listOf(StripMode.AUTO, StripMode.ALWAYS)) {
            assertEquals(right + left + marginNotes, PanelOrder.sort(page, rightToLeft = true, strips = strips))
            assertEquals(marginNotes + left + right, PanelOrder.sort(page, rightToLeft = false, strips = strips))
        }
        // Row by row, the notes neither join a row nor come between two of them.
        assertEquals(
            listOf(right[0], left[0], right[1], left[1], right[2], left[2], right[3], left[3]) + marginNotes,
            PanelOrder.sort(page, rightToLeft = true),
        )
    }

    @Test
    fun `the title over the cells still goes with the first of them when there are margin notes`() {
        val cells = marginCells()
        val left = cells.filter { it.left < 0.5f }
        val right = cells.filter { it.left > 0.5f }
        val title = PanelRect(0.092f, 0.033f, 0.317f, 0.061f)

        assertEquals(
            right + listOf(hull(left[0], title)) + left.drop(1) + marginNotes,
            PanelOrder.sort(cells + marginNotes + title, rightToLeft = true, strips = StripMode.AUTO),
        )

        // A title reaching out over the margin doesn't make the notes part of the cells.
        val wideTitle = PanelRect(0.05f, 0.033f, 0.35f, 0.061f)
        assertEquals(
            right + listOf(hull(left[0], wideTitle)) + left.drop(1) + marginNotes,
            PanelOrder.sort(cells + marginNotes + wideTitle, rightToLeft = true, strips = StripMode.AUTO),
        )
    }

    @Test
    fun `notes in the margin on the right of the cells are read first from right to left`() {
        val cells = (0 until 3).flatMap { row ->
            listOf(
                PanelRect(0.02f, 0.05f + row * 0.3f, 0.46f, 0.31f + row * 0.3f),
                PanelRect(0.5f, 0.05f + row * 0.3f, 0.94f, 0.31f + row * 0.3f),
            )
        }
        val notes = listOf(PanelRect(0.95f, 0.05f, 0.99f, 0.5f), PanelRect(0.95f, 0.55f, 0.99f, 0.95f))
        val left = cells.filter { it.left < 0.25f }
        val right = cells.filter { it.left > 0.25f }

        assertEquals(notes + right + left, PanelOrder.sort(cells + notes, rightToLeft = true, strips = StripMode.AUTO))
        assertEquals(left + right + notes, PanelOrder.sort(cells + notes, rightToLeft = false, strips = StripMode.AUTO))
    }

    @Test
    fun `a narrow column among the cells is not a margin`() {
        val left = (0 until 2).map { PanelRect(0.02f, 0.05f + it * 0.5f, 0.3f, 0.45f + it * 0.5f) }
        val narrow = (0 until 2).map { PanelRect(0.34f, 0.05f + it * 0.5f, 0.42f, 0.45f + it * 0.5f) }
        val right = (0 until 2).map { PanelRect(0.46f, 0.05f + it * 0.5f, 0.94f, 0.45f + it * 0.5f) }
        val page = narrow + right + left

        // Too small to be cells, the narrow panels go with the cells beside them; they are never read on their own.
        assertEquals(right + listOf(hull(left[0], narrow[0]), hull(left[1], narrow[1])), PanelOrder.sort(page, rightToLeft = true, strips = StripMode.ALWAYS))
        assertEquals(
            listOf(right[0], narrow[0], left[0], right[1], narrow[1], left[1]),
            PanelOrder.sort(page, rightToLeft = true, strips = StripMode.AUTO),
        )
    }

    @Test
    fun `an illustration over two rows of cells of about a size comes first, then the right column, then the left`() {
        // A page of the same kind, an effect having made the top left cell taller and a bubble the top right one lower.
        val illustration = PanelRect(0f, 0f, 1f, 0.4f)
        val topLeft = PanelRect(0.08f, 0.45f, 0.471f, 0.69f)
        val bottomLeft = PanelRect(0.08f, 0.70f, 0.48f, 0.91f)
        val topRight = PanelRect(0.52f, 0.45f, 0.938f, 0.65f)
        val bottomRight = PanelRect(0.52f, 0.70f, 0.92f, 0.91f)

        assertEquals(
            listOf(illustration, topRight, bottomRight, topLeft, bottomLeft),
            PanelOrder.sort(listOf(topRight, bottomLeft, bottomRight, topLeft, illustration), rightToLeft = true, strips = StripMode.AUTO),
        )
    }

    @Test
    fun `an illustration under two rows of cells of a size comes last, after the cells down their columns`() {
        val right = listOf(PanelRect(0.52f, 0.02f, 0.92f, 0.25f), PanelRect(0.52f, 0.27f, 0.92f, 0.5f))
        val left = listOf(PanelRect(0.08f, 0.02f, 0.48f, 0.25f), PanelRect(0.08f, 0.27f, 0.48f, 0.5f))
        val illustration = PanelRect(0f, 0.55f, 1f, 0.98f)

        for (strips in listOf(StripMode.AUTO, StripMode.ALWAYS)) {
            assertEquals(right + left + illustration, PanelOrder.sort(left + illustration + right, rightToLeft = true, strips = strips))
        }
        // Row by row without strips.
        assertEquals(
            listOf(right[0], left[0], right[1], left[1], illustration),
            PanelOrder.sort(left + illustration + right, rightToLeft = true),
        )
    }

    @Test
    fun `a piece of art beside the cells is read with the cell it lies on, not as a column`() {
        // Coordinates from a page whose bottom left cell is an illustration a gap in it cuts a figure off of.
        val right = listOf(
            PanelRect(0.52f, 0.08f, 0.90f, 0.28f), PanelRect(0.52f, 0.29f, 0.90f, 0.49f),
            PanelRect(0.52f, 0.50f, 0.90f, 0.71f), PanelRect(0.52f, 0.71f, 0.90f, 0.92f),
        )
        val left = listOf(PanelRect(0.11f, 0.06f, 0.49f, 0.28f), PanelRect(0.11f, 0.29f, 0.49f, 0.49f), PanelRect(0.10f, 0.50f, 0.49f, 0.71f))
        val illustration = PanelRect(0.103f, 0.71f, 0.49f, 1f)
        val figure = PanelRect(0f, 0.725f, 0.112f, 1f)
        val page = right + left + listOf(illustration, figure)

        for (strips in listOf(StripMode.AUTO, StripMode.ALWAYS)) {
            assertEquals(right + left + listOf(hull(illustration, figure)), PanelOrder.sort(page, rightToLeft = true, strips = strips))
        }
        // Row by row, the figure goes with the last row.
        assertEquals(
            listOf(right[0], left[0], right[1], left[1], right[2], left[2], right[3], illustration, figure),
            PanelOrder.sort(page, rightToLeft = true),
        )
    }

    @Test
    fun `a tall panel beside the cells is a column of its own`() {
        val cells = (0 until 4).flatMap { row ->
            listOf(
                PanelRect(0.3f, 0.02f + row * 0.24f, 0.6f, 0.24f + row * 0.24f),
                PanelRect(0.65f, 0.02f + row * 0.24f, 0.95f, 0.24f + row * 0.24f),
            )
        }
        val tallPanel = PanelRect(0.05f, 0.02f, 0.2f, 0.98f)
        val right = cells.filter { it.left > 0.5f }
        val left = cells.filter { it.left < 0.5f }

        for (strips in listOf(StripMode.AUTO, StripMode.ALWAYS)) {
            assertEquals(right + left + tallPanel, PanelOrder.sort(cells + tallPanel, rightToLeft = true, strips = strips))
        }
    }

    @Test
    fun `a page with a full-width panel keeps its row-by-row order in every mode`() {
        // Two panels, a strip across the page, then three panels.
        val top = PanelRect(0.5f, 0.02f, 0.98f, 0.25f)
        val topLeft = PanelRect(0.02f, 0.02f, 0.47f, 0.25f)
        val strip = PanelRect(0.02f, 0.28f, 0.98f, 0.5f)
        val bottomLeft = PanelRect(0.02f, 0.54f, 0.45f, 0.72f)
        val bottomLeftLower = PanelRect(0.02f, 0.75f, 0.45f, 0.96f)
        val bottomRight = PanelRect(0.5f, 0.54f, 0.98f, 0.96f)
        val page = listOf(bottomLeftLower, strip, bottomRight, top, topLeft, bottomLeft)
        val expected = listOf(top, topLeft, strip, bottomRight, bottomLeft, bottomLeftLower)

        for (strips in StripMode.entries) {
            assertEquals(expected, PanelOrder.sort(page, rightToLeft = true, strips = strips))
        }
    }

    @Test
    fun `always cuts panels joined across their middle at the gutter`() {
        val upper = PanelRect(0.02f, 0.02f, 0.98f, 0.49f)
        val lower = PanelRect(0.02f, 0.51f, 0.98f, 0.98f)
        val atMiddle: (PanelRect) -> Float? = { 0.5f }

        assertEquals(
            listOf(
                PanelRect(0.5f, 0.02f, 0.98f, 0.49f), PanelRect(0.5f, 0.51f, 0.98f, 0.98f),
                PanelRect(0.02f, 0.02f, 0.5f, 0.49f), PanelRect(0.02f, 0.51f, 0.5f, 0.98f),
            ),
            PanelOrder.sort(listOf(lower, upper), rightToLeft = true, strips = StripMode.ALWAYS, middleGutter = atMiddle),
        )
        // Without a gutter to cut at the block keeps its row-by-row order.
        assertEquals(listOf(upper, lower), PanelOrder.sort(listOf(lower, upper), rightToLeft = true, strips = StripMode.ALWAYS))
    }

    @Test
    fun `a line that only some panels reach across is no gutter`() {
        val across = PanelRect(0.02f, 0.02f, 0.98f, 0.4f)
        val left = PanelRect(0.02f, 0.45f, 0.4f, 0.98f)
        val right = PanelRect(0.6f, 0.45f, 0.98f, 0.98f)
        val atMiddle: (PanelRect) -> Float? = { 0.5f }

        assertEquals(
            listOf(across, right, left),
            PanelOrder.sort(listOf(left, right, across), rightToLeft = true, strips = StripMode.ALWAYS, middleGutter = atMiddle),
        )
    }

    @Test
    fun `a cut that would leave a sliver is not made`() {
        val upper = PanelRect(0.02f, 0.02f, 0.98f, 0.49f)
        val lower = PanelRect(0.02f, 0.51f, 0.98f, 0.98f)

        assertEquals(
            listOf(upper, lower),
            PanelOrder.sort(listOf(lower, upper), rightToLeft = true, strips = StripMode.ALWAYS, middleGutter = { 0.1f }),
        )
    }

    @Test
    fun `a spread of two strip pages is read down the columns of the first page, then the other`() {
        val left = (0 until 3).map { PanelRect(0.02f, 0.02f + it * 0.32f, 0.47f, 0.30f + it * 0.32f) }
        val right = (0 until 3).map { PanelRect(0.53f, 0.02f + it * 0.32f, 0.98f, 0.30f + it * 0.32f) }

        assertEquals(
            right + left,
            PanelOrder.sort(left + right, rightToLeft = true, isSpread = true, strips = StripMode.ALWAYS),
        )
    }
}
