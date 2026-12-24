package tachiyomi.core.common.util.system.panel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Orders detected panels into reading order. Pure Kotlin, no Android dependencies. */
object PanelOrder {

    /** Minimum overlap, as a fraction of the smaller extent, for two panels to share a row or a column. */
    private const val OVERLAP_RATIO = 0.5f

    /** A column of a strip block is at least this wide, as a share of the block. */
    private const val MIN_COLUMN_SHARE = 0.12f

    /** Panels with less than this share of the block's median panel area are strays, not cells. */
    private const val STRAY_SHARE = 0.3f

    /** A column is a piece beside the cells when it is narrower than this share of the widest one. */
    private const val BESIDE_SHARE = 0.5f

    /** A row of panels covering at least this share of the block's width separates the blocks above and below it. */
    private const val DIVIDER_SHARE = 0.9f

    /** Cells of a size differ by at most this share of the median cell's width and height. */
    private const val SAME_SIZE_SHARE = 0.15f

    /**
     * Sorts [panels] into reading order.
     *
     * Layout rule, applied recursively to a block of panels:
     * 1. The block is cut into rows: panels are sorted by `top` and grouped greedily, a panel joining the
     *    current row when its vertical overlap with the row's union span is at least 50% of the smaller of
     *    the two heights. Several rows are read top to bottom, each one as a block of its own.
     * 2. A block that is a single row is cut into columns with the same 50% rule applied horizontally.
     *    Columns follow reading direction (`left` ascending for LTR, `right` descending for RTL) and each
     *    one is read as a block of its own. This keeps a tall panel next to a stack of panels in order:
     *    LTR gives tall, then the stack; RTL gives the stack, then tall.
     * 3. Neighbouring columns that line up as a grid (every row holds exactly one panel of each column)
     *    are read together, row by row. A tall panel next to a grid then gives tall, then the grid's first
     *    row, and so on, instead of running down the grid's first column.
     *
     * Spreads: when [isSpread] is true (an unsplit double page), panels are assigned to the left or right
     * half by `centerX < 0.5`. The half that comes first in reading direction (left for LTR, right for RTL)
     * is sorted with the rules above and emitted completely before the other half.
     *
 * Strips: before a block is cut into rows, it is checked for the layout of 4-koma pages, columns of
 * stacked cells separated by a gutter that no panel reaches across. Such a block is read down one
 * column and then the next, in reading direction. Which blocks count is up to [strips]; the rest of
 * the page, such as an illustration above the cells, keeps the rules above. [middleGutter] finds the
 * paper gutter across a block for [StripMode.ALWAYS] and may be null without it. In
 * [StripMode.AUTO], two rows of cells count only when all of them are of a size and a picture
 * printed across the page lies beside them, as on the pages of 4-koma collections that print one
 * above two rows: picture, right column, left column.
 *
 * Margin notes: a column at either side of a block narrower than [MIN_COLUMN_SHARE] of it holds no
 * cells but the author's notes printed beside them, as on 4-koma pages. Its panels are read one by
 * one, before the block when they lie on the side read first and after it otherwise, so that they
 * neither pass for cells nor join the rows of the block.
 *
 * Grids: a page printed as a grid of equal cells is put back on that grid first, see [PanelGrid];
 * [profile], the ink of the page per row and per column of a region, is what lets it find a row of
 * cells under a picture and may be null.
 */
    fun sort(
        panels: List<PanelRect>,
        rightToLeft: Boolean,
        isSpread: Boolean = false,
        strips: StripMode = StripMode.OFF,
        middleGutter: ((block: PanelRect) -> Float?)? = null,
        profile: ((region: PanelRect, byColumn: Boolean) -> FloatArray)? = null,
    ): List<PanelRect> {
        val fitted = PanelGrid.fit(panels, profile)
        if (fitted.size < 2) return fitted
        if (!isSpread) return sortBlock(fitted, rightToLeft, strips, middleGutter)
        val (left, right) = fitted.partition { it.centerX < 0.5f }
        val first = if (rightToLeft) right else left
        val second = if (rightToLeft) left else right
        return sortBlock(first, rightToLeft, strips, middleGutter) +
            sortBlock(second, rightToLeft, strips, middleGutter)
    }

    /** A [sort] `middleGutter` finder: the paper gutter across [block] of a page whose paper is [background], or null. */
    fun middleGutter(image: GrayImage, background: Int, block: PanelRect): Float? =
        StripLayout.middleGutter(image, background, block)

    private fun sortBlock(
        panels: List<PanelRect>,
        rightToLeft: Boolean,
        strips: StripMode,
        middleGutter: ((block: PanelRect) -> Float?)?,
        besidePicture: Boolean = false,
    ): List<PanelRect> {
        if (panels.size < 2) return panels.toList()
        val (cells, notes) = marginNotes(panels)
        if (notes.isEmpty()) return sortCells(panels, rightToLeft, strips, middleGutter, besidePicture)

        val centre = (cells.minOf { it.left } + cells.maxOf { it.right }) / 2f
        val first = ArrayList<PanelRect>(notes.size)
        val last = ArrayList<PanelRect>(notes.size)
        for (note in notes) {
            // The right of the page is read first from right to left, the left from left to right.
            (if ((note.centerX > centre) == rightToLeft) first else last) += note
        }
        val byPlace = compareBy<PanelRect>({ it.top }, { it.left })
        first.sortWith(byPlace)
        last.sortWith(byPlace)
        first += sortCells(cells, rightToLeft, strips, middleGutter, besidePicture)
        first += last
        return first
    }

    /**
     * [panels] with the notes beside them taken out: the panels narrower than [MIN_COLUMN_SHARE] of
     * the block that lie wholly beside its cells, such as the author's notes in the margin of a
     * 4-koma page. A narrow panel among the cells is a cell; a small one over them, a title, is
     * too short to mark where the cells begin.
     */
    private fun marginNotes(panels: List<PanelRect>): Pair<List<PanelRect>, List<PanelRect>> {
        val width = panels.maxOf { it.right } - panels.minOf { it.left }
        val (wide, narrow) = panels.partition { it.width >= width * MIN_COLUMN_SHARE }
        if (wide.size < 2 || narrow.isEmpty()) return panels to emptyList()
        val areas = wide.map { it.width * it.height }.sorted()
        val body = wide.filter { it.width * it.height >= areas[areas.size / 2] * STRAY_SHARE }
        if (body.size < 2) return panels to emptyList()
        val left = body.minOf { it.left }
        val right = body.maxOf { it.right }
        val notes = narrow.filter { it.right <= left || it.left >= right }
        if (notes.isEmpty()) return panels to emptyList()
        return panels.filterNot { it in notes } to notes
    }

    private fun sortCells(
        panels: List<PanelRect>,
        rightToLeft: Boolean,
        strips: StripMode,
        middleGutter: ((block: PanelRect) -> Float?)?,
        besidePicture: Boolean,
    ): List<PanelRect> {
        if (panels.size < 2) return panels.toList()
        if (strips != StripMode.OFF) {
            sortStrips(panels, rightToLeft, strips, middleGutter, besidePicture)?.let { return it }
        }

        val rows = rows(panels)
        if (rows.size > 1) {
            if (strips != StripMode.OFF) {
                // Cells stacked below a panel that spans the block are a strip block of their own.
                val blocks = bands(rows, panels)
                if (blocks.size > 1) {
                    return blocks.flatMap { sortBlock(it, rightToLeft, strips, middleGutter, besidePicture = true) }
                }
            }
            return rows.flatMap { sortBlock(it, rightToLeft, strips, middleGutter) }
        }

        val columns = columns(panels, rightToLeft)
        if (columns.size < 2) {
            // Panels overlapping on both axes: no cut separates them.
            return panels.sortedWith(compareBy<PanelRect> { it.top }.thenBy { if (rightToLeft) -it.right else it.left })
        }
        val result = ArrayList<PanelRect>(panels.size)
        var start = 0
        while (start < columns.size) {
            var end = start + 1
            while (end < columns.size && isGrid(columns.subList(start, end + 1))) end++
            result += sortBlock(columns.subList(start, end).flatten(), rightToLeft, strips, middleGutter)
            start = end
        }
        return result
    }

    /**
     * [panels] read down their columns when they are laid out as stacks of cells, else null and the
     * caller falls back to the row-by-row rules. A cell is a row of a column; it is read with the
     * row-by-row rules of its own. Panels much smaller than the cells (a title, a page number) would
     * bridge the columns, so they are left out of the layout and read with the cell they lie closest to.
     * So is a lone piece beside the cells, a figure of an illustration cut off by a gap in it.
     * [besidePicture] tells that a picture printed across the page lies above or below the block.
     */
    private fun sortStrips(
        panels: List<PanelRect>,
        rightToLeft: Boolean,
        strips: StripMode,
        middleGutter: ((block: PanelRect) -> Float?)?,
        besidePicture: Boolean,
    ): List<PanelRect>? {
        val strict = strips == StripMode.AUTO
        val areas = panels.map { it.width * it.height }.sorted()
        val (small, body) = panels.partition { it.width * it.height < areas[areas.size / 2] * STRAY_SHARE }
        if (body.size < 2) return null
        // A lone panel much narrower than the widest column and shorter than half the block is a
        // piece of art or lettering beside the cells. As a column of its own it would pass the
        // block for no strip layout.
        val laid = StripLayout.columns(body)
        val widest = laid.maxOf { it.width() }
        val tall = body.maxOf { it.bottom } - body.minOf { it.top }
        val pieces = laid.filter {
            it.size == 1 && it.width() < widest * BESIDE_SHARE && it.single().height < tall * BESIDE_SHARE
        }.flatten()
        val strays = small + pieces
        val cells = body.filterNot { it in pieces }
        if (cells.size < 2) return null
        val block = PanelRect(
            left = cells.minOf { it.left },
            top = cells.minOf { it.top },
            right = cells.maxOf { it.right },
            bottom = cells.maxOf { it.bottom },
        )
        var columns = StripLayout.columns(cells)

        if (columns.size < 2 && middleGutter != null) {
            // Every gutter has a panel reaching across it: cut them all at the paper line nearest
            // the middle of the block. A line that only some panels reach across is no gutter.
            val line = middleGutter(block)
            if (line != null && cells.all { it.left < line && it.right > line }) {
                columns = StripLayout.columns(StripLayout.cut(cells, line))
            }
        }
        if (columns.size < 2) return null
        if (columns.any { it.width() < block.width * MIN_COLUMN_SHARE }) return null

        val rows = columns.map(::rows)
        // Two rows of cells are a 4-koma page only under a picture and all of a size; on their own
        // they are as likely an ordinary page.
        val twoRows = rows.maxOf { it.size } == 2 && besidePicture && cellsOfASize(columns)
        if (strict && (columns.size != 2 || rows.any { it.size < 2 } || (rows.maxOf { it.size } < 3 && !twoRows))) return null

        val ordered = if (rightToLeft) columns.asReversed() else columns
        val result = ordered.flatMap { column ->
            rows(column).flatMap { sortBlock(it, rightToLeft, StripMode.OFF, null) }
        }.toMutableList()
        for (stray in strays) {
            // The cell the stray lies most on, else the nearest one, the first read among equals.
            val target = result.indices.minWithOrNull(
                compareBy<Int> { -overlap(result[it], stray) }.thenBy { distance(result[it], stray) }.thenBy { it },
            ) ?: continue
            result[target] = hull(result[target], stray)
        }
        return result
    }

    /**
     * Groups consecutive rows of [panels] into blocks separated by rows that span the block's width
     * without a gutter of its own, such as a panel across the page or a row of touching panels; such
     * a row is a block of its own. A row of separate panels across the page separates nothing: it is
     * the start of a layout, not the end of one.
     */
    private fun bands(rows: List<List<PanelRect>>, panels: List<PanelRect>): List<List<PanelRect>> {
        val fullWidth = (panels.maxOf { it.right } - panels.minOf { it.left }) * DIVIDER_SHARE
        val result = ArrayList<List<PanelRect>>()
        var band = ArrayList<PanelRect>()
        for (row in rows) {
            if (row.width() >= fullWidth && StripLayout.columns(row).size < 2) {
                if (band.isNotEmpty()) result += band
                result += row
                band = ArrayList()
            } else {
                band += row
            }
        }
        if (band.isNotEmpty()) result += band
        return result
    }

    private fun List<PanelRect>.width() = maxOf { it.right } - minOf { it.left }

    /**
     * True if every column of [columns] holds as many cells as the first and the cells are all of a
     * size: each within [SAME_SIZE_SHARE] of the median cell, the detector having lost part of a
     * cell to a bubble or grown another by an effect.
     */
    private fun cellsOfASize(columns: List<List<PanelRect>>): Boolean {
        val cells = columns.flatten()
        val width = median(cells.map { it.width })
        val height = median(cells.map { it.height })
        return columns.all { column ->
            column.size == columns.first().size && column.all {
                abs(it.width - width) <= SAME_SIZE_SHARE * width && abs(it.height - height) <= SAME_SIZE_SHARE * height
            }
        }
    }

    private fun median(values: List<Float>): Float = values.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }

    private fun overlap(a: PanelRect, b: PanelRect): Float {
        val byX = min(a.right, b.right) - max(a.left, b.left)
        val byY = min(a.bottom, b.bottom) - max(a.top, b.top)
        return if (byX <= 0f || byY <= 0f) 0f else byX * byY
    }

    /** Distance between the closest points of the two rects; 0 when they touch or overlap. */
    private fun distance(a: PanelRect, b: PanelRect): Float {
        val byX = max(0f, max(a.left, b.left) - min(a.right, b.right))
        val byY = max(0f, max(a.top, b.top) - min(a.bottom, b.bottom))
        return byX + byY
    }

    private fun hull(a: PanelRect, b: PanelRect) = PanelRect(
        left = min(a.left, b.left),
        top = min(a.top, b.top),
        right = max(a.right, b.right),
        bottom = max(a.bottom, b.bottom),
    )

    /** True if [columns] cut into two or more rows that each hold exactly one panel of every column. */
    private fun isGrid(columns: List<List<PanelRect>>): Boolean {
        val rows = rows(columns.flatten())
        return rows.size > 1 && rows.all { row -> columns.all { column -> row.count { it in column } == 1 } }
    }

    private fun rows(panels: List<PanelRect>): List<List<PanelRect>> {
        return group(panels.sortedWith(compareBy<PanelRect> { it.top }.thenBy { it.left }), { it.top }, { it.bottom })
    }

    private fun columns(panels: List<PanelRect>, rightToLeft: Boolean): List<List<PanelRect>> {
        val ordered = if (rightToLeft) {
            panels.sortedWith(compareByDescending<PanelRect> { it.right }.thenBy { it.top })
        } else {
            panels.sortedWith(compareBy<PanelRect> { it.left }.thenBy { it.top })
        }
        return group(ordered, { it.left }, { it.right })
    }

    /** Greedily groups [ordered] panels whose `start..end` extent overlaps the current group's union extent. */
    private inline fun group(
        ordered: List<PanelRect>,
        start: (PanelRect) -> Float,
        end: (PanelRect) -> Float,
    ): List<List<PanelRect>> {
        val groups = mutableListOf<MutableList<PanelRect>>()
        var groupStart = 0f
        var groupEnd = 0f
        for (panel in ordered) {
            val current = groups.lastOrNull()
            if (current != null && overlaps(start(panel), end(panel), groupStart, groupEnd)) {
                current += panel
                groupStart = min(groupStart, start(panel))
                groupEnd = max(groupEnd, end(panel))
            } else {
                groups += mutableListOf(panel)
                groupStart = start(panel)
                groupEnd = end(panel)
            }
        }
        return groups
    }

    private fun overlaps(aStart: Float, aEnd: Float, bStart: Float, bEnd: Float): Boolean {
        val overlap = min(aEnd, bEnd) - max(aStart, bStart)
        if (overlap <= 0f) return false
        return overlap >= OVERLAP_RATIO * min(aEnd - aStart, bEnd - bStart)
    }
}
