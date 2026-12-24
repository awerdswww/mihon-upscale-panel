package tachiyomi.core.common.util.system.panel

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class PanelGridTest {

    // Coordinates from the pages of a 4-koma collection: two columns of four cells and a note in the margin.
    private val tops = floatArrayOf(0.080f, 0.292f, 0.502f, 0.717f)
    private val bottoms = floatArrayOf(0.278f, 0.500f, 0.702f, 0.915f)

    private fun cell(column: Int, row: Int) = PanelRect(
        if (column == 0) 0.108f else 0.523f,
        tops[row],
        if (column == 0) 0.485f else 0.899f,
        bottoms[row],
    )

    private val note = PanelRect(0.068f, 0.298f, 0.101f, 0.482f)

    private val cells = listOf(cell(1, 0), cell(0, 0), cell(1, 2), cell(0, 2), cell(1, 3), cell(0, 3))

    /** The row the detector saw as one strip, the note in its margin. */
    private val joined = PanelRect(0.108f, 0.292f, 0.899f, 0.500f)

    /** The ink of a page that is paper everywhere it is asked about. */
    private val paper: (PanelRect, Boolean) -> FloatArray = { _, _ -> FloatArray(16) }

    /** The ink of a page that is drawn on everywhere it is asked about. */
    private val drawn: (PanelRect, Boolean) -> FloatArray = { _, _ -> FloatArray(16) { 0.6f } }

    /**
     * The ink by row of a page with art above the frame line at [frame] and paper under it, a
     * thousandth of the page to a row.
     */
    private fun artAbove(frame: Float, mirrored: Boolean = false): (PanelRect, Boolean) -> FloatArray = { region, _ ->
        val rows = (region.height * 1000f).roundToInt().coerceAtLeast(2)
        FloatArray(rows) {
            val y = region.top + (it + 0.5f) / rows * region.height
            when {
                abs(y - frame) < 0.002f -> 1f
                (y < frame) != mirrored -> 0.8f
                else -> 0f
            }
        }
    }

    /** [region] as it is among [regions], on the same lines to within a thousandth of the page, else null. */
    private fun List<PanelRect>.like(region: PanelRect) = singleOrNull { other ->
        listOf(other.left - region.left, other.top - region.top, other.right - region.right, other.bottom - region.bottom)
            .all { abs(it) < 0.001f }
    }

    /** Every region of [expected] is among [regions], and nothing else is. */
    private fun assertSameRegions(expected: List<PanelRect>, regions: List<PanelRect>) {
        assertEquals(expected.size, regions.size, "$regions")
        expected.forEach { assertNotNull(regions.like(it), "$it among $regions") }
    }

    /** Every region of [expected] is among [regions], whatever else is. */
    private fun assertAllIn(expected: List<PanelRect>, regions: List<PanelRect>) {
        expected.forEach { assertNotNull(regions.like(it), "$it among $regions") }
    }

    @Test
    fun `a row of cells the detector saw as one strip is cut at the line between the columns`() {
        val fitted = PanelGrid.fit(cells + listOf(joined, note), paper)

        assertSameRegions(cells + note + listOf(cell(1, 1), cell(0, 1)), fitted)
    }

    @Test
    fun `a strip across the page stays whole without the page's ink to tell its gutters`() {
        val page = cells + listOf(joined, note)

        assertSameRegions(page, PanelGrid.fit(page, profile = null))
    }

    @Test
    fun `a strip across the page with drawing in its gutters is a panel of its own`() {
        val page = cells + listOf(joined, note)

        assertSameRegions(page, PanelGrid.fit(page, drawn))
    }

    @Test
    fun `cells the detector saw too large are put back on their slots`() {
        // Coordinates from a page where a sound effect and bubbles reach out of their cells.
        val rightColumn = 0.523f..0.899f
        val leftColumn = 0.108f..0.485f
        fun on(x: ClosedFloatingPointRange<Float>, y: ClosedFloatingPointRange<Float>) = PanelRect(x.start, y.start, x.endInclusive, y.endInclusive)
        val tooLarge = listOf(
            on(0.435f..0.901f, 0.039f..0.292f), // top right: effect lines over the gutter and the row below
            on(leftColumn, 0.292f..0.490f),
            on(rightColumn, 0.292f..0.490f),
            on(rightColumn, 0.494f..0.713f),
            on(leftColumn, 0.504f..0.702f),
            on(rightColumn, 0.702f..0.967f), // bottom right: a bubble hanging under it
            on(leftColumn, 0.704f..0.926f),
            on(leftColumn, 0.082f..0.278f),
        )

        val fitted = PanelGrid.fit(tooLarge, paper)

        assertEquals(8, fitted.size)
        // What reaches out of the page's cells is kept, what reaches into its neighbours is not.
        assertNotNull(fitted.like(PanelRect(0.523f, 0.039f, 0.901f, 0.278f)), "$fitted")
        assertNotNull(fitted.like(PanelRect(0.523f, 0.7057f, 0.899f, 0.967f)), "$fitted")
        assertNotNull(fitted.like(PanelRect(0.108f, 0.082f, 0.485f, 0.278f)), "$fitted")
        // The other five lay on their slots' lines already, give or take a pixel or two.
        assertAllIn(tooLarge.filterIndexed { index, _ -> index in 1..4 || index == 6 }, fitted)
    }

    @Test
    fun `a cell of the usual size is left as it was seen`() {
        val leaning = PanelRect(0.108f, 0.292f, 0.519f, 0.490f) // the usual size, its right edge over the gutter

        assertSameRegions(
            cells + listOf(cell(1, 1), leaning, note),
            PanelGrid.fit(cells + listOf(leaning, cell(1, 1), note), paper),
        )
    }

    @Test
    fun `a cell of the usual size seen over two slots is put back on the one it lies most on`() {
        val straddling = PanelRect(0.40f, 0.292f, 0.78f, 0.500f) // the usual size, half over each column

        assertSameRegions(cells + listOf(cell(1, 1), cell(0, 1)), PanelGrid.fit(cells + straddling, paper))
    }

    @Test
    fun `a cell of the usual size that reaches into the next column is put back on its column`() {
        // Coordinates from a page where an effect reaches from the top right cell over the gutter.
        val reaching = PanelRect(0.466f, 0.039f, 0.901f, 0.281f)
        val others = listOf(cell(0, 0), cell(1, 1), cell(0, 1), cell(1, 2), cell(0, 2), cell(1, 3), cell(0, 3))

        val fitted = PanelGrid.fit(listOf(reaching) + others, paper)

        // The lines of the column it lies in; up and down the page it is as it was seen.
        assertSameRegions(listOf(PanelRect(0.523f, 0.039f, 0.899f, 0.281f)) + others, fitted)
    }

    @Test
    fun `an empty slot gets its cell`() {
        val page = listOf(cell(1, 0), cell(0, 1), cell(1, 1))

        assertSameRegions(page + cell(0, 0), PanelGrid.fit(page, paper))
    }

    @Test
    fun `a cell twice as tall as the others over two slots stays whole`() {
        val tall = PanelRect(0.108f, 0.080f, 0.485f, 0.500f)

        val page = listOf(tall, cell(1, 1)) + cells

        assertSameRegions(page, PanelGrid.fit(page, paper))
    }

    // Coordinates from a page with an illustration printed over two rows of cells; the detector lost the upper row in it.
    private val picture = PanelRect(0f, 0f, 1f, 0.702f)
    private val lowerLeft = PanelRect(0.099f, 0.717f, 0.477f, 0.915f)
    private val lowerRight = PanelRect(0.517f, 0.717f, 0.892f, 0.915f)

    @Test
    fun `a picture with a row of cells under it is cut where the row begins`() {
        val fitted = PanelGrid.fit(listOf(picture, lowerLeft, lowerRight), artAbove(frame = 0.508f))

        assertEquals(5, fitted.size)
        val cut = fitted.single { it.left == 0f }.bottom
        assertTrue(abs(cut - 0.5105f) < 0.002f, "cut at $cut in $fitted")
        assertAllIn(
            listOf(lowerLeft, lowerRight, PanelRect(0.099f, cut, 0.477f, 0.702f), PanelRect(0.517f, cut, 0.892f, 0.702f)),
            fitted,
        )
    }

    @Test
    fun `a picture with a row of cells over it is cut where the row ends`() {
        // The same page the other way up: the cells' frame line is now at 0.49.
        val overPicture = PanelRect(0f, 0.298f, 1f, 1f)
        val upperLeft = PanelRect(0.099f, 0.085f, 0.477f, 0.283f)
        val upperRight = PanelRect(0.517f, 0.085f, 0.892f, 0.283f)

        val fitted = PanelGrid.fit(listOf(overPicture, upperLeft, upperRight), artAbove(frame = 0.49f, mirrored = true))

        assertEquals(5, fitted.size)
        val cut = fitted.single { it.left == 0f }.top
        assertTrue(abs(cut - 0.4885f) < 0.002f, "cut at $cut in $fitted")
        assertAllIn(
            listOf(upperLeft, upperRight, PanelRect(0.099f, 0.298f, 0.477f, cut), PanelRect(0.517f, 0.298f, 0.892f, cut)),
            fitted,
        )
    }

    @Test
    fun `a picture that is only a picture stays whole`() {
        val page = listOf(picture, lowerLeft, lowerRight)

        assertSameRegions(page, PanelGrid.fit(page, drawn))
        assertSameRegions(page, PanelGrid.fit(page, profile = null))
    }

    @Test
    fun `a picture over cells of different sizes is left to them`() {
        val otherPicture = PanelRect(0f, 0f, 1f, 0.4f)
        val page = listOf(PanelRect(0.05f, 0.45f, 0.45f, 0.7f), PanelRect(0.5f, 0.45f, 0.95f, 0.95f), PanelRect(0.05f, 0.75f, 0.45f, 0.95f), otherPicture)

        assertEquals(page, PanelGrid.fit(page, artAbove(frame = 0.4f)))
    }

    @Test
    fun `a page of panels of all sizes is left alone`() {
        val page = listOf(
            PanelRect(0.05f, 0.05f, 0.95f, 0.3f),
            PanelRect(0.05f, 0.33f, 0.6f, 0.6f),
            PanelRect(0.63f, 0.33f, 0.95f, 0.6f),
            PanelRect(0.05f, 0.63f, 0.95f, 0.95f),
        )

        assertEquals(page, PanelGrid.fit(page, paper))
    }

    @Test
    fun `a page of two cells is left alone`() {
        val page = listOf(PanelRect(0.1f, 0.1f, 0.48f, 0.5f), PanelRect(0.52f, 0.1f, 0.9f, 0.5f))

        assertEquals(page, PanelGrid.fit(page, paper))
    }

    /** The ink of a page with paper on every other row of a gutter and a bubble on the rest. */
    private val halfPaper: (PanelRect, Boolean) -> FloatArray = { _, _ -> FloatArray(16) { if (it % 2 == 0) 0f else 0.6f } }

    @Test
    fun `a strip the gutters of which are half paper is a row of joined cells`() {
        val page = cells + listOf(joined, note)

        assertSameRegions(cells + note + listOf(cell(1, 1), cell(0, 1)), PanelGrid.fit(page, halfPaper))
    }

    @Test
    fun `a cell joined to the art under it by something crossing its frame is cut off at the frame line`() {
        // Coordinates from a page where the bottom left cell runs down into the illustration under it.
        val blob = PanelRect(0.103f, 0.502f, 0.527f, 1f)
        val others = listOf(cell(1, 0), cell(0, 0), cell(1, 1), cell(0, 1), cell(1, 2), cell(1, 3))

        assertSameRegions(
            others + listOf(PanelRect(0.103f, 0.502f, 0.485f, 0.702f), PanelRect(0.103f, 0.717f, 0.485f, 1f)),
            PanelGrid.fit(others + blob, artAbove(frame = 0.702f)),
        )
        // With no frame line to be found there, it is one cell over two slots and stays whole.
        assertSameRegions(others + listOf(PanelRect(0.103f, 0.502f, 0.485f, 1f)), PanelGrid.fit(others + blob, paper))
    }

    @Test
    fun `a panel reaching from above the grid is not cut at a row line`() {
        // As wide as the cells and over their rows, but it begins at the top of the page, where no row does.
        val tall = PanelRect(0.103f, 0f, 0.485f, 1f)
        val others = listOf(cell(1, 0), cell(1, 1), cell(1, 2), cell(1, 3))

        assertSameRegions(others + tall, PanelGrid.fit(others + tall, artAbove(frame = 0.278f)))
    }

    /**
     * The ink of a page made of [patches], rectangles at a level of ink of their own, the rest being
     * paper: over a region, by row or by column, the mean level of the part of the page it lies on.
     */
    private fun pageInk(vararg patches: Pair<PanelRect, Float>): (PanelRect, Boolean) -> FloatArray = { region, byColumn ->
        val along = if (byColumn) region.width else region.height
        val slices = max(2, (along * 1000f).roundToInt())
        FloatArray(slices) { i ->
            var sum = 0f
            for (s in 0 until 16) {
                val f = (s + 0.5f) / 16
                val g = (i + 0.5f) / slices
                val x = region.left + (if (byColumn) g else f) * region.width
                val y = region.top + (if (byColumn) f else g) * region.height
                sum += patches.filter { x >= it.first.left && x < it.first.right && y >= it.first.top && y < it.first.bottom }
                    .maxOfOrNull { it.second } ?: 0f
            }
            sum / 16
        }
    }

    private fun flip(r: PanelRect) = PanelRect(r.left, 1f - r.bottom, r.right, 1f - r.top)

    @Test
    fun `the last cell of a strip printed beside an illustration is cut off from it`() {
        // Coordinates from a page whose lower half the detector saw as one region: a row of cells, then
        // the illustration reaching the page's edge with the strip's last cell beside it.
        fun on(x: ClosedFloatingPointRange<Float>, y: ClosedFloatingPointRange<Float>) = PanelRect(x.start, y.start, x.endInclusive, y.endInclusive)
        val cells = listOf(
            PanelRect(0.523f, 0.049f, 0.93f, 0.278f), PanelRect(0.108f, 0.08f, 0.485f, 0.278f),
            PanelRect(0.523f, 0.293f, 0.899f, 0.49f), PanelRect(0.108f, 0.293f, 0.485f, 0.49f),
        )
        val lower = PanelRect(0f, 0.491f, 0.899f, 1f)
        val patches = listOf(
            on(0.108f..0.485f, 0.698f..0.702f) to 1f, on(0.523f..0.93f, 0.698f..0.702f) to 1f, // the frames the row of cells ends with
            on(0.45f..0.55f, 0.695f..0.716f) to 1f, // a bubble over the gutter
            on(0.523f..0.899f, 0.717f..0.722f) to 1f, // the frame the last cell begins with
            on(0.487f..0.521f, 0.824f..0.871f) to 1f, // and its lettering, over the gutter too
        )
        val cut = listOf(
            PanelRect(0.108f, 0.491f, 0.485f, 0.698f), PanelRect(0.523f, 0.491f, 0.9145f, 0.698f), // the row of cells
            PanelRect(0f, 0.698f, 0.523f, 1f), PanelRect(0.523f, 0.717f, 0.899f, 1f), // the illustration, the cell
        )

        assertSameRegions(cells + cut, PanelGrid.fit(cells + lower, pageInk(*patches.toTypedArray())))
        // The same page the other way up.
        assertSameRegions(
            (cells + cut).map(::flip),
            PanelGrid.fit((cells + lower).map(::flip), pageInk(*patches.map { flip(it.first) to it.second }.toTypedArray())),
        )
        // A panel across the page that keeps to the grid is a panel: the row of cells comes out of it, the rest stays whole.
        assertSameRegions(
            cells + cut.take(2) + PanelRect(0.108f, 0.698f, 0.899f, 1f),
            PanelGrid.fit(cells + PanelRect(0.108f, 0.491f, 0.899f, 1f), pageInk(*patches.toTypedArray())),
        )
    }

    @Test
    fun `a strip under a page of cells, from edge to edge, is left whole`() {
        // The lettering across the foot of a page: level with the grid on one side and past it on the other.
        fun on(x: ClosedFloatingPointRange<Float>, y: ClosedFloatingPointRange<Float>) = PanelRect(x.start, y.start, x.endInclusive, y.endInclusive)
        val left = (0 until 4).map { PanelRect(0f, it * 0.232f, 0.428f, 0.217f + it * 0.232f) }
        val right = (0 until 4).map { PanelRect(0.456f, it * 0.232f, 0.899f, 0.218f + it * 0.232f) }
        val strip = PanelRect(0f, 0.986f, 1f, 1f)
        val ink = pageInk(on(0f..1f, 0.986f..0.99f) to 1f, on(0f..0.428f, 0.995f..0.997f) to 1f)

        assertSameRegions(left + right + strip, PanelGrid.fit(left + right + strip, ink))
    }
}
