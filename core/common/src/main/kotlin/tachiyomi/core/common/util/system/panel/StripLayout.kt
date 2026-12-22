package tachiyomi.core.common.util.system.panel

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Max luminance distance from the paper colour that still counts as paper; same as the detector's. */
internal const val INK_THRESHOLD = 40

/**
 * Tells the columns of panels apart on pages laid out as stacks of cells, the way 4-koma and
 * newspaper strips are printed. Pure Kotlin, no Android dependencies; used by [PanelOrder].
 */
internal object StripLayout {

    /** A panel overlapping a column's width by less than this fraction of the page lies in another column. */
    private const val MIN_COLUMN_OVERLAP = 0.05f

    /** A gutter forced through a block may hold this fraction of ink across the block's height. */
    private const val MAX_GUTTER_INK = 0.08f

    /**
     * Groups [panels] into columns from left to right. A panel starts a new column when it shares
     * less than [MIN_COLUMN_OVERLAP] of the page's width with the columns before it, so a gutter
     * with nothing but lettering spilling into it separates two columns, and a panel spanning the
     * page leaves a single one.
     */
    fun columns(panels: List<PanelRect>): List<List<PanelRect>> {
        val columns = ArrayList<MutableList<PanelRect>>()
        for (panel in panels.sortedWith(compareBy({ it.left }, { it.top }))) {
            val last = columns.lastOrNull()
            if (last != null && panel.left < last.maxOf { it.right } - MIN_COLUMN_OVERLAP) {
                last += panel
            } else {
                columns += mutableListOf(panel)
            }
        }
        return columns
    }

    /** [panels] with each one crossing the vertical line [line] (normalised to the page) replaced by its two parts. */
    fun cut(panels: List<PanelRect>, line: Float): List<PanelRect> = panels.flatMap { panel ->
        if (line <= panel.left || line >= panel.right) {
            listOf(panel)
        } else {
            listOf(PanelRect(panel.left, panel.top, line, panel.bottom), PanelRect(line, panel.top, panel.right, panel.bottom))
        }
    }

    /**
     * The middle of the strip of paper nearest the middle of [block] (normalised to the page), or
     * null when no column there is paper for almost the whole height of the block. Only the middle
     * third of the block is searched.
     */
    fun middleGutter(image: GrayImage, background: Int, block: PanelRect): Float? {
        val width = image.width
        val height = image.height
        val from = max(0, (block.left * width).toInt() + ((block.right - block.left) * width).toInt() / 3)
        val to = min(width, (block.left * width).toInt() + ((block.right - block.left) * width).toInt() * 2 / 3)
        val top = (block.top * height).toInt().coerceIn(0, height - 1)
        val bottom = (block.bottom * height).toInt().coerceIn(top + 1, height)
        if (to - from < 2 || bottom - top < 2) return null

        val ink = inkMask(image, background)
        val paper = (bottom - top) * MAX_GUTTER_INK
        val centre = (from + to) / 2f
        var bestDistance = Float.MAX_VALUE
        var best: Pair<Int, Int>? = null
        var runFrom = -1
        for (x in from..to) {
            var count = 0f
            var i = top * width + x
            for (y in top until bottom) {
                if (ink[i]) count++
                i += width
            }
            if (x < to && count <= paper) {
                if (runFrom < 0) runFrom = x
            } else if (runFrom >= 0) {
                val distance = abs((runFrom + x) / 2f - centre)
                val widest = best?.let { x - runFrom > it.second - it.first } ?: true
                if (best == null || distance < bestDistance || (distance == bestDistance && widest)) {
                    bestDistance = distance
                    best = runFrom to x
                }
                runFrom = -1
            }
        }
        return best?.let { (first, last) -> (first + last) / 2f / width }
    }
}

/**
 * True where the page is drawn on, i.e. the pixel differs from the paper colour [background] by
 * more than [INK_THRESHOLD].
 */
internal fun inkMask(image: GrayImage, background: Int): BooleanArray {
    val pixels = image.pixels
    return BooleanArray(pixels.size) { i -> abs((pixels[i].toInt() and 0xFF) - background) > INK_THRESHOLD }
}
