package tachiyomi.core.common.util.system.panel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Finds the pages printed as a grid of equal cells, as 4-koma collections are, and puts every
 * region back on that grid. Pure Kotlin, no Android dependencies; used by [PanelOrder].
 *
 * Most cells of such a page are the same size, so the grid they lie on is found from them. A
 * region the detector lost to a speech bubble or a sound effect crossing a gutter, or to the
 * picture printed above it, is found again from its neighbours: every region is snapped to the
 * slots it lies on, one covering several slots of a row is cut into them, an empty slot gets its
 * cell, and a picture with a row of cells hiding under it, which [profile] tells by the paper
 * gutters of the columns running up into it, is cut where that row begins. A cell joined to the art
 * under it by something crossing its frame is cut off at the frame line [profile] finds there, and
 * the last cell of a strip printed beside an illustration at their gutter of paper.
 * Cells that already lie on the grid are left as they are.
 */
internal object PanelGrid {

    /** Cells within this fraction of the usual cell's width and height are of the usual size. */
    private const val SIZE_TOLERANCE = 0.15f

    /** Lines of the grid within this fraction of the usual cell's size are as long as it. */
    private const val GRID_TOLERANCE = 0.2f

    /** A region covering at least this share of a slot lies on that slot. */
    private const val SLOT_OVERLAP = 0.5f

    /**
     * An edge of a cell of the usual size further off its slot's line than this share of the cell,
     * and past the line next door, is not its frame: cells share a frame line or two of jitter.
     */
    private const val ENTERS_SHARE = 0.08f

    /** Edges further than this share of the cell from a line of the grid don't pull the line. */
    private const val LINE_TOLERANCE = 0.1f

    /** An edge of a region reaching past its slot's line by more than the gutter and this share of the cell is art, not a spill. */
    private const val SPILL_SHARE = 0.15f

    /** Regions with less than this share of the usual cell's area are lettering and the like, not cells. */
    private const val STRAY_SHARE = 0.3f

    /** A region this wide, as a share of the page's width, is a picture printed across it. */
    private const val FULL_WIDTH_SHARE = 0.85f

    /** Neighbouring lines of the grid are at most this far apart, as a share of the cell's size. */
    private const val MAX_GUTTER_SHARE = 0.6f

    /** Neighbouring lines of the grid overlap by at most this share of the cell's size. */
    private const val MAX_OVERLAP_SHARE = 0.15f

    /** At least this share of the slots hold a cell of the usual size, two at the very least. */
    private const val MIN_USUAL_SHARE = 0.5f

    private const val MAX_PICTURE_CUTS = 3

    /** A gutter may carry ink on this share of its rows and still be paper. */
    private const val MAX_GUTTER_INK = 0.25f

    /** Paper on at least this share of a gutter's rows marks a row of cells under a picture. */
    private const val MIN_PAPER_ROWS = 0.7f

    /** ...and on this share of a strip's gutters the strip is a row of cells joined by a bubble over them. */
    private const val MIN_JOINED_PAPER = 0.4f

    /** The frame under a cell is looked for this share of the cell's height around the end of its row. */
    private const val FRAME_SEARCH = 0.1f

    /** ...and the frame a cell beside a picture's art begins with, this share of the cell's height from the picture's edge. */
    private const val FRAME_REACH = 0.25f

    /** A picture with a cell beside its art is at least this share of a cell tall. */
    private const val MIN_BESIDE_HEIGHT = 0.75f

    /** Paper on at least this share of a picture's rows in the gutter beside a column marks the column a cell cut off from art. */
    private const val MIN_BESIDE_PAPER = 0.5f

    /** Ink across at least this share of the cells' width marks the frame line a row of cells begins with. */
    private const val MIN_FRAME_INK = 0.5f

    private typealias Profile = (region: PanelRect, byColumn: Boolean) -> FloatArray

    /** A band between two grid lines, across or down the page. */
    private class Line(var start: Float, var end: Float) {
        val length get() = end - start
        val centre get() = (start + end) / 2
        fun flipped() = Line(1f - end, 1f - start)
    }

    private class Slot(val rect: PanelRect, val column: Int, val row: Int) {
        var used = false
    }

    fun fit(panels: List<PanelRect>, profile: Profile?): List<PanelRect> {
        if (panels.size < 3) return panels
        val left = panels.minOf { it.left }
        val right = panels.maxOf { it.right }
        val (pictures, others) = panels.partition { it.width >= (right - left) * FULL_WIDTH_SHARE }
        if (others.size < 2) return panels
        val areas = others.map { it.width * it.height }.sorted()
        val (loose, cells) = others.partition { it.width * it.height < areas[areas.size / 2] * STRAY_SHARE }
        val usual = usualCells(cells) ?: return panels
        val cellWidth = median(usual.map { it.width })
        val cellHeight = median(usual.map { it.height })
        val columns = tidy(bands(cells.filter { close(it.width, cellWidth) }, cellWidth, { it.left }, { it.right }, { it.centerX }), cellWidth)
            ?: return panels
        if (columns.size < 2) return panels
        // A strip across the page one cell tall may be a row of cells joined together, so it lines
        // up a row like a cell does.
        val rowCells = cells + pictures.filter { close(it.height, cellHeight) }
        var rows = tidy(bands(rowCells.filter { close(it.height, cellHeight) }, cellHeight, { it.top }, { it.bottom }, { it.centerY }), cellHeight)
            ?: return panels
        if (rows.isEmpty()) return panels

        // A picture ending just above the grid, or beginning just below it, may keep rows of cells
        // under itself. Both cases are one test with the page turned over.
        val kept = ArrayList<PanelRect>()
        val joined = ArrayList<PanelRect>()
        val hiddenRows = ArrayList<Line>()
        val sideCells = ArrayList<PanelRect>()
        for (picture in pictures) {
            // A strip across the page that is one row of the grid is a row of cells joined together
            // where the gutters between the columns run through it as paper, a bubble drawn over part
            // of them aside; else a panel of its own.
            val row = rows.firstOrNull {
                abs(picture.top - it.start) <= cellHeight * SIZE_TOLERANCE && abs(picture.bottom - it.end) <= cellHeight * SIZE_TOLERANCE
            }
            if (row != null) {
                val gutters = profile != null && columns.zipWithNext().all { (left, right) ->
                    isPaper(PanelRect(left.end, row.start, right.start, row.end), profile, MIN_JOINED_PAPER)
                }
                if (gutters) joined += picture else kept += picture
                continue
            }
            val above = picture.bottom <= rows.first().start + cellHeight * MAX_GUTTER_SHARE
            val below = picture.top >= rows.last().end - cellHeight * MAX_GUTTER_SHARE
            if (!above && !below) {
                kept += picture
                continue
            }
            // The page turned over is asked about its ink at the place it is turned over from, row by
            // row from what is its top now.
            val ink = if (above) profile else profile?.let { ofPage ->
                val mirrored: Profile = { region, byColumn ->
                    val rows = ofPage(region.flipped(), byColumn)
                    if (byColumn) rows else rows.reversedArray()
                }
                mirrored
            }
            var rest: PanelRect? = if (above) picture else picture.flipped()
            var anchor = if (above) rows.first() else rows.last().flipped()
            var cuts = 0
            while (cuts < MAX_PICTURE_CUTS) {
                val part = rest ?: break
                val found = hiddenRow(part, anchor, columns, ink) ?: break
                rest = found.first
                anchor = Line(found.second.first().top, found.second.first().bottom)
                hiddenRows += if (above) anchor else anchor.flipped()
                cuts++
            }
            // What is left of the picture may be art with the last cell of a strip beside it.
            var sides = 0
            while (sides < MAX_PICTURE_CUTS) {
                val part = rest ?: break
                val found = cellBeside(part, columns, ink, cellWidth, cellHeight) ?: break
                rest = found.first
                sideCells += if (above) found.second else found.second.flipped()
                sides++
            }
            rest?.let { kept += if (above) it else it.flipped() }
        }
        if (hiddenRows.isNotEmpty()) {
            rows = tidy((rows + hiddenRows).sortedBy { it.start }, cellHeight) ?: return panels
        }
        if (rows.size < 2) return panels

        val slots = rows.flatMapIndexed { r, row ->
            columns.mapIndexed { c, column -> Slot(PanelRect(column.start, row.start, column.end, row.end), c, r) }
        }
        val top = kept.filter { it.bottom <= rows.first().start }.maxOfOrNull { it.bottom } ?: 0f
        val bottom = kept.filter { it.top >= rows.last().end }.minOfOrNull { it.top } ?: 1f
        val placed = ArrayList<Pair<PanelRect, List<Int>>>()
        val out = ArrayList<PanelRect>(panels.size + slots.size)
        out += loose
        out += kept
        out += sideCells
        for (panel in cells + joined) {
            var covered = coveredBy(panel, slots)
            // A cell of the usual size is one cell, wherever the detector saw it.
            if (covered.size > 1 && panel in usual) covered = listOf(covered.maxBy { overlap(slots[it].rect, panel) })
            if (covered.isEmpty()) out += panel else placed += panel to covered
        }
        var usualSlots = 0
        fun place(panel: PanelRect, covered: List<Int>, usualCell: Boolean) {
            val first = slots[covered.first()]
            when {
                usualCell -> {
                    out += onItsSlot(first, panel, columns, rows, cellWidth, cellHeight)
                    usualSlots++
                }
                // Joined to its neighbour by something drawn across the gutter: one cell per slot again.
                covered.size > 1 && covered.all { slots[it].row == first.row } ->
                    covered.forEach { out += cellOn(slots[it], panel, columns, rows, top, bottom, cellWidth, cellHeight, strict = true) }
                // A cell the detector saw too large: its slot, keeping what reaches outside the page's cells.
                covered.size == 1 -> out += cellOn(first, panel, columns, rows, top, bottom, cellWidth, cellHeight, strict = false)
                else -> {
                    // Down one column: a cell with the art under it, joined by something crossing its frame.
                    val under = if (covered.all { slots[it].column == first.column }) {
                        underFrame(first, panel, profile, rows, cellHeight)
                    } else {
                        null
                    }
                    if (under != null) {
                        out += cellOn(first, panel, columns, rows, top, bottom, cellWidth, cellHeight, strict = true)
                        place(under, covered.filter { slots[it].row > first.row }, usualCell = false)
                        return
                    }
                    // A cell spanning several slots: whole, as far as the slots go.
                    val last = slots[covered.last()]
                    out += PanelRect(
                        left = if (first.column == 0) min(first.rect.left, panel.left) else first.rect.left,
                        top = if (first.row == 0) max(top, min(first.rect.top, panel.top)) else first.rect.top,
                        right = if (last.column == columns.lastIndex) max(last.rect.right, panel.right) else last.rect.right,
                        bottom = if (last.row == rows.lastIndex) min(bottom, max(last.rect.bottom, panel.bottom)) else last.rect.bottom,
                    )
                }
            }
        }
        for ((panel, covered) in placed) place(panel, covered, panel in usual)
        // Not such a page after all when fewer than half its slots hold a cell of the usual size.
        if (usualSlots < max(2, (slots.size * MIN_USUAL_SHARE).toInt())) return panels
        placed.forEach { (_, covered) -> covered.forEach { slots[it].used = true } }
        // A picture kept whole lies on the slots under it, be it a row of the grid drawn across.
        kept.forEach { picture -> coveredBy(picture, slots).forEach { slots[it].used = true } }
        slots.filterNot { it.used }.forEach { out += it.rect }
        return out
    }

    /** The slots [panel] lies on: those it covers at least half of. */
    private fun coveredBy(panel: PanelRect, slots: List<Slot>) =
        slots.indices.filter { overlap(slots[it].rect, panel) >= slots[it].rect.width * slots[it].rect.height * SLOT_OVERLAP }

    /**
     * [panel], a cell of the usual size lying on [slot], as it was seen; but across a dimension in
     * which an edge lies well off the slot's line and past the line next door, it takes the slot's
     * lines there: what reaches that far is art drawn over the gutter, or an effect the detector
     * took for part of the cell, and its frame is where the other cells have it.
     */
    private fun onItsSlot(
        slot: Slot,
        panel: PanelRect,
        columns: List<Line>,
        rows: List<Line>,
        cellWidth: Float,
        cellHeight: Float,
    ): PanelRect {
        val rect = slot.rect
        val across = (slot.column > 0 && panel.left < min(columns[slot.column - 1].end, rect.left - cellWidth * ENTERS_SHARE)) ||
            (slot.column < columns.lastIndex && panel.right > max(columns[slot.column + 1].start, rect.right + cellWidth * ENTERS_SHARE))
        val down = (slot.row > 0 && panel.top < min(rows[slot.row - 1].end, rect.top - cellHeight * ENTERS_SHARE)) ||
            (slot.row < rows.lastIndex && panel.bottom > max(rows[slot.row + 1].start, rect.bottom + cellHeight * ENTERS_SHARE))
        return PanelRect(
            left = if (across) rect.left else panel.left,
            right = if (across) rect.right else panel.right,
            top = if (down) rect.top else panel.top,
            bottom = if (down) rect.bottom else panel.bottom,
        )
    }

    /**
     * [slot] as the cell lying on it. [panel] is kept where it reaches past the edge of the page's
     * cells, and otherwise cut back to the slot's lines. Not [strict], an edge reaching past the
     * line next door is kept when it reaches further than a spill over the gutter would: that is
     * art of its own, not a bubble or an effect that straddled the gutter.
     */
    private fun cellOn(
        slot: Slot,
        panel: PanelRect,
        columns: List<Line>,
        rows: List<Line>,
        top: Float,
        bottom: Float,
        cellWidth: Float,
        cellHeight: Float,
        strict: Boolean,
    ): PanelRect {
        val rect = slot.rect
        fun kept(edge: Float, line: Float, neighbour: Float, size: Float) =
            !strict && !spill(edge, line, neighbour, size)
        return PanelRect(
            left = when {
                slot.column == 0 -> min(rect.left, panel.left)
                kept(panel.left, rect.left, columns[slot.column - 1].end, cellWidth) -> panel.left
                else -> rect.left
            },
            right = when {
                slot.column == columns.lastIndex -> max(rect.right, panel.right)
                kept(panel.right, rect.right, columns[slot.column + 1].start, cellWidth) -> panel.right
                else -> rect.right
            },
            top = when {
                slot.row == 0 -> max(top, min(rect.top, panel.top))
                kept(panel.top, rect.top, rows[slot.row - 1].end, cellHeight) -> panel.top
                else -> rect.top
            },
            bottom = when {
                slot.row == rows.lastIndex -> min(bottom, max(rect.bottom, panel.bottom))
                kept(panel.bottom, rect.bottom, rows[slot.row + 1].start, cellHeight) -> panel.bottom
                else -> rect.bottom
            },
        )
    }

    /** True if an edge at [edge], past its slot's line at [line], reaches no further than over the gutter as far as [neighbour]. */
    private fun spill(edge: Float, line: Float, neighbour: Float, size: Float) =
        abs(edge - line) <= abs(neighbour - line) + SPILL_SHARE * size

    /**
     * The row of cells hiding at the bottom of [picture], right above [row]: [picture] without
     * that row, or nothing when it is only that row, to the cells of the row, one per column.
     * Null when the picture doesn't end a gutter above [row] or is shorter than a row, and when
     * [profile] doesn't show paper all along the gutters between the columns there.
     */
    private fun hiddenRow(picture: PanelRect, row: Line, columns: List<Line>, profile: Profile?): Pair<PanelRect?, List<PanelRect>>? {
        if (profile == null) return null
        val gap = row.start - picture.bottom
        if (gap < -row.length * SIZE_TOLERANCE || gap > row.length * MAX_GUTTER_SHARE) return null
        val bottom = min(picture.bottom, row.start)
        val top = bottom - row.length
        if (picture.top > top + row.length * SIZE_TOLERANCE) return null
        if (!columns.zipWithNext().all { (left, right) -> isPaper(PanelRect(left.end, top, right.start, bottom), profile) }) {
            return null
        }
        // The line the row begins with is where the picture ends; above the estimate it is looked
        // for over a quarter of a row, since the row may be a little taller than the cells.
        val search = PanelRect(columns.first().start, top - row.length * 0.25f, columns.last().end, top + row.length * 0.25f)
        val cut = frameEnd(search, profile)?.coerceIn(picture.top, bottom) ?: top
        val rest = if (picture.top < cut) PanelRect(picture.left, picture.top, picture.right, cut) else null
        return rest to columns.map { PanelRect(it.start, cut, it.end, bottom) }
    }

    /** True if ink covers few enough rows of [region] for it to be the paper of a gutter. */
    private fun isPaper(region: PanelRect, profile: Profile, minPaper: Float = MIN_PAPER_ROWS): Boolean {
        val ink = profile(region, false)
        return ink.size >= 2 && ink.count { it <= MAX_GUTTER_INK } >= ink.size * minPaper
    }

    /**
     * [panel] covers the slots of one column from [slot] on. When a frame line runs along the end of
     * [slot]'s row over its width, [panel] is the cell of that row joined to the art under it by
     * something crossing the frame: what lies under the frame line then, else nothing.
     */
    private fun underFrame(slot: Slot, panel: PanelRect, profile: Profile?, rows: List<Line>, cellHeight: Float): PanelRect? {
        if (profile == null) return null
        // Only a cell of that row begins where the row does: a panel reaching from above the grid is
        // one of its own that happens to be as wide as the cells.
        if (abs(panel.top - slot.rect.top) > cellHeight * SIZE_TOLERANCE) return null
        val line = rows[slot.row].end
        if (panel.bottom < line + cellHeight * SIZE_TOLERANCE) return null
        val search = PanelRect(
            left = max(panel.left, slot.rect.left),
            top = line - cellHeight * FRAME_SEARCH,
            right = min(panel.right, slot.rect.right),
            bottom = min(line + cellHeight * FRAME_SEARCH, panel.bottom),
        )
        if (search.right <= search.left || search.bottom <= search.top || frameEnd(search, profile) == null) return null
        return PanelRect(panel.left, line, panel.right, panel.bottom)
    }

    /**
     * The cell the art of [picture] was printed beside, cut off from it by a gutter of paper: the
     * art without the cell to the cell, or nothing. The picture is read with the edge next to the
     * grid at its bottom. The art reaches out past the grid on one side and the cell keeps to the
     * outer column on the other, beginning with a frame line within [FRAME_REACH] of a cell of that
     * edge, past a gutter of paper; and paper shows beside it on half the rows of the picture. As
     * the last cell of a strip printed beside the illustration that ends a page.
     */
    private fun cellBeside(
        picture: PanelRect,
        columns: List<Line>,
        profile: Profile?,
        cellWidth: Float,
        cellHeight: Float,
    ): Pair<PanelRect, PanelRect>? {
        if (profile == null) return null
        // A strip of lettering under the page is no picture with a cell in it.
        if (picture.height < cellHeight * MIN_BESIDE_HEIGHT) return null
        val reach = cellWidth * LINE_TOLERANCE
        val first = columns.first()
        val last = columns.last()
        val column = when {
            abs(picture.right - last.end) <= reach && picture.left < first.start - reach -> last
            abs(picture.left - first.start) <= reach && picture.right > last.end + reach -> first
            else -> return null
        }
        val gutter = if (column === last) {
            PanelRect(columns[columns.lastIndex - 1].end, picture.top, last.start, picture.bottom)
        } else {
            PanelRect(first.end, picture.top, columns[1].start, picture.bottom)
        }
        if (!isPaper(gutter, profile, MIN_BESIDE_PAPER)) return null
        val search = PanelRect(
            left = max(column.start, picture.left),
            top = max(picture.top, picture.bottom - cellHeight * FRAME_REACH),
            right = min(column.end, picture.right),
            bottom = picture.bottom,
        )
        if (search.right <= search.left || search.bottom <= search.top) return null
        val ink = profile(search, false)
        // From the edge next to the grid: the frame line of the row there when the picture keeps
        // it, a gutter of paper, then the frame line the cell begins with.
        var at = ink.lastIndex
        while (at >= 0 && ink[at] >= MIN_FRAME_INK) at--
        val paper = at
        while (at >= 0 && ink[at] <= MAX_GUTTER_INK) at--
        if (paper - at < 2 || at < 0 || ink[at] < MIN_FRAME_INK) return null
        val cut = search.top + (at + 1) * search.height / ink.size
        val cell = PanelRect(search.left, picture.top, search.right, cut)
        val art = if (column === last) {
            PanelRect(picture.left, picture.top, search.left, picture.bottom)
        } else {
            PanelRect(search.right, picture.top, picture.right, picture.bottom)
        }
        return art to cell
    }

    /** Where the frame line of [region], the strongest run of inked rows, ends, as `y` of the page. */
    private fun frameEnd(region: PanelRect, profile: Profile): Float? {
        val ink = profile(region, false)
        if (ink.size < 2) return null
        var at = 0
        for (i in 1 until ink.size) {
            if (ink[i] > ink[at]) at = i
        }
        if (ink[at] < MIN_FRAME_INK) return null
        val half = ink[at] / 2
        while (at < ink.lastIndex && ink[at + 1] >= half) at++
        return region.top + (at + 1) * region.height / ink.size
    }

    /** The largest group of panels of nearly the same size, when it has two members at least. */
    private fun usualCells(panels: List<PanelRect>): List<PanelRect>? {
        var best: List<PanelRect>? = null
        for (panel in panels) {
            val group = panels.filter { close(it.width, panel.width) && close(it.height, panel.height) }
            if (group.size >= 2 && group.size > (best?.size ?: 0)) best = group
        }
        return best
    }

    private fun close(a: Float, b: Float) = abs(a - b) <= SIZE_TOLERANCE * max(a, b)

    /**
     * [panels] grouped by their centre into the bands they line up in, each from the median of
     * their starts to the median of their ends. Panels less than [size] apart on their centres
     * share a band.
     */
    private fun bands(
        panels: List<PanelRect>,
        size: Float,
        start: (PanelRect) -> Float,
        end: (PanelRect) -> Float,
        centre: (PanelRect) -> Float,
    ): List<Line> {
        val groups = ArrayList<MutableList<PanelRect>>()
        for (panel in panels.sortedBy(centre)) {
            val last = groups.lastOrNull()
            if (last != null && abs(centre(panel) - centre(last.first())) < size / 2) last += panel else groups += mutableListOf(panel)
        }
        return groups.map { group ->
            var line = Line(median(group.map(start)), median(group.map(end)))
            // An edge far off the line, of a cell drawn over the gutter, doesn't pull the line along.
            val near = group.filter {
                abs(start(it) - line.start) <= size * LINE_TOLERANCE && abs(end(it) - line.end) <= size * LINE_TOLERANCE
            }
            if (near.isNotEmpty()) line = Line(median(near.map(start)), median(near.map(end)))
            line
        }.sortedBy { it.start }
    }

    /**
     * [lines] as the lines of a grid of cells [size] long: every band about that long and neither
     * far from nor much under its neighbour, a slight overlap split between the two. Null else.
     */
    private fun tidy(lines: List<Line>, size: Float): List<Line>? {
        val result = lines.map { Line(it.start, it.end) }
        if (result.any { abs(it.length - size) > GRID_TOLERANCE * size }) return null
        for (i in 1 until result.size) {
            val overlap = result[i - 1].end - result[i].start
            if (overlap > MAX_OVERLAP_SHARE * size) return null
            if (overlap > 0f) {
                result[i - 1].end = (result[i - 1].end + result[i].start) / 2
                result[i].start = result[i - 1].end
            }
            if (result[i].start - result[i - 1].end > MAX_GUTTER_SHARE * size) return null
        }
        return result
    }

    private fun overlap(a: PanelRect, b: PanelRect): Float {
        val byX = min(a.right, b.right) - max(a.left, b.left)
        val byY = min(a.bottom, b.bottom) - max(a.top, b.top)
        return if (byX <= 0f || byY <= 0f) 0f else byX * byY
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        if (sorted.size % 2 != 0) return sorted[middle]
        return (sorted[middle - 1] + sorted[middle]) / 2
    }

    private fun PanelRect.flipped() = PanelRect(left, 1f - bottom, right, 1f - top)
}
