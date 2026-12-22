package tachiyomi.core.common.util.system.panel

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Splits panels into zoom targets small enough to be worth zooming to. A panel as wide as the page
 * is shown no larger than the page itself, so its lettering stays as small as it was; read in two or
 * three slices it is enlarged like any other panel. Pure Kotlin, no Android dependencies.
 */
object PanelSteps {

    /** Parts aim to be enlarged at least this many times relative to the full page. */
    const val DEFAULT_TARGET = 2.2f

    /** A panel already enlarged this many times is left whole; only clearly small text is worth extra steps. */
    private const val SPLIT_BELOW = 1.85f

    /** A panel is cut into at most this many parts. */
    const val DEFAULT_MAX_PARTS = 4

    /** Cuts move at most this fraction of a part's length towards a gap. */
    private const val CUT_TOLERANCE = 0.25f

    /** A grid of parts is accepted when it reaches this share of the target; a single row or column must reach it in full. */
    private const val GRID_TARGET_SHARE = 0.9f

    /** A split must enlarge the panel by at least this factor to be worth extra steps. */
    private const val MIN_GAIN = 1.3f

    /** Ink profiles skip this fraction of a region at both ends across the cut axis, where the frame runs. */
    private const val FRAME_MARGIN_FRACTION = 0.03f

    /** Ink fractions closer than this are the same to a cut. */
    private const val INK_EPSILON = 1e-4f

    /**
     * [panels] with each split by [split]. [pageAspect] is the page's height divided by its width
     * and [viewAspect] the same for the view the page is fitted to; together they tell how much of
     * the page each panel covers on screen. Returns one list of parts per panel, in reading order.
     */
    fun splitAll(
        panels: List<PanelRect>,
        pageAspect: Float,
        viewAspect: Float,
        rightToLeft: Boolean,
        target: Float = DEFAULT_TARGET,
        maxParts: Int = DEFAULT_MAX_PARTS,
        profile: ((region: PanelRect, byColumn: Boolean) -> FloatArray)? = null,
    ): List<List<PanelRect>> {
        if (panels.isEmpty()) return emptyList()
        if (pageAspect <= 0f || viewAspect <= 0f) return panels.map { listOf(it) }
        // Fitting the page to the view shows one axis exactly as wide or tall as the view and the
        // other smaller; a panel spanning that axis is enlarged by how much smaller.
        val fitX = max(1f, pageAspect / viewAspect)
        val fitY = max(1f, viewAspect / pageAspect)
        return panels.map { panel ->
            split(panel, fitX / panel.width, fitY / panel.height, target, maxParts, rightToLeft, profile)
        }
    }

    /**
     * Splits [panel] into parts when zooming to it would not enlarge it enough.
     *
     * [widthGain] is how many view widths the panel spans when the page is fitted to the view, and
     * [heightGain] the same in view heights. Cutting it into `nx` by `ny` parts enlarges each
     * `min(nx * widthGain, ny * heightGain)` times; the panel as a whole only
     * `min(widthGain, heightGain)` times. When that is below [SPLIT_BELOW], the panel is cut into
     * the fewest parts that reach [target]: first a single row or column of slices, else a grid
     * reaching [GRID_TARGET_SHARE] of it, else whatever enlarges most, and not at all when that is
     * less than [MIN_GAIN]. At most [maxParts] parts.
     *
     * Parts run along rows from top to bottom, [rightToLeft] within a row.
     *
     * [profile], when given, returns for a region the fraction of ink at each position across it, by
     * column or by row (see [inkProfile]). Cuts move to the emptiest position near the ideal one, so
     * that a cut lands between two speech bubbles rather than through one.
     */
    fun split(
        panel: PanelRect,
        widthGain: Float,
        heightGain: Float,
        target: Float = DEFAULT_TARGET,
        maxParts: Int = DEFAULT_MAX_PARTS,
        rightToLeft: Boolean = false,
        profile: ((region: PanelRect, byColumn: Boolean) -> FloatArray)? = null,
    ): List<PanelRect> {
        val whole = minOf(widthGain, heightGain)
        val limit = maxOf(2, maxParts)
        var columns = 1
        var rows = 1
        var gain = whole

        if (whole < SPLIT_BELOW && widthGain > 0f && heightGain > 0f) {
            val slicesX = ceil(target / widthGain).toInt()
            val slicesY = ceil(target / heightGain).toInt()
            val xReaches = slicesX in 2..limit && minOf(slicesX * widthGain, heightGain) >= target
            val yReaches = slicesY in 2..limit && minOf(widthGain, slicesY * heightGain) >= target
            when {
                xReaches && (!yReaches || slicesX <= slicesY) -> {
                    columns = slicesX
                    rows = 1
                    gain = minOf(slicesX * widthGain, heightGain)
                }
                yReaches -> {
                    columns = 1
                    rows = slicesY
                    gain = minOf(widthGain, slicesY * heightGain)
                }
                else -> {
                    // Neither axis alone gets there: the panel is large in both.
                    columns = 0
                    for (count in 2..limit) {
                        var bestX = 0
                        var bestY = 0
                        var bestGain = 0f
                        for (nx in 1..count) {
                            if (count % nx != 0) continue
                            val ny = count / nx
                            val candidate = minOf(nx * widthGain, ny * heightGain)
                            // Ties go to cutting along x: steps then follow the reading direction.
                            if (candidate > bestGain + 1e-4f || (abs(candidate - bestGain) <= 1e-4f && nx > bestX)) {
                                bestX = nx
                                bestY = ny
                                bestGain = candidate
                            }
                        }
                        if (bestGain > gain + 1e-4f) {
                            columns = bestX
                            rows = bestY
                            gain = bestGain
                            if (gain >= target * GRID_TARGET_SHARE) break
                        }
                    }
                }
            }
            if (columns == 0 || gain < whole * MIN_GAIN) return listOf(panel)
        }

        val xs = cuts(columns, panel, byColumn = true, profile)
        val ys = cuts(rows, panel, byColumn = false, profile)
        val result = ArrayList<PanelRect>(columns * rows)
        for (row in 0 until rows) {
            val order = if (rightToLeft) columns - 1 downTo 0 else 0 until columns
            for (column in order) {
                result += PanelRect(
                    left = panel.left + panel.width * minOf(xs[column], xs[column + 1]),
                    top = panel.top + panel.height * minOf(ys[row], ys[row + 1]),
                    right = panel.left + panel.width * maxOf(xs[column], xs[column + 1]),
                    bottom = panel.top + panel.height * maxOf(ys[row], ys[row + 1]),
                )
            }
        }
        return result
    }

    /**
     * Positions of the [count] cuts across [panel], as fractions of its width when [byColumn] and
     * of its height otherwise, starting at 0 and ending at 1.
     */
    private fun cuts(
        count: Int,
        panel: PanelRect,
        byColumn: Boolean,
        profile: ((region: PanelRect, byColumn: Boolean) -> FloatArray)?,
    ): FloatArray {
        val result = FloatArray(count + 1)
        for (i in 1 until count) {
            result[i] = i.toFloat() / count
        }
        result[count] = 1f
        if (count < 2) return result
        val ink = profile?.invoke(panel, byColumn)
        if (ink == null || ink.size < 2) return result
        val length = ink.size
        val reach = (CUT_TOLERANCE * length / count).toInt().coerceAtLeast(1)
        for (i in 1 until count) {
            val ideal = i.toFloat() / count
            var best = ideal
            // A cut at position p separates the pixels p - 1 and p; neither should carry ink.
            var bestInk = Float.MAX_VALUE
            val centre = ideal * length
            val from = max(1, centre.toInt() - reach)
            val to = min(length - 1, centre.toInt() + reach)
            for (p in from..to) {
                val straddling = max(ink[p - 1], ink[p])
                val emptier = straddling < bestInk - INK_EPSILON ||
                    (abs(straddling - bestInk) <= INK_EPSILON && abs(p - centre) < abs(best * length - centre))
                if (emptier) {
                    bestInk = straddling
                    best = p.toFloat() / length
                }
            }
            // The middle of the emptiest stretch clears drawings on both sides of the cut.
            var start = (best * length).roundToInt()
            var end = start
            while (start > from && max(ink[start - 2], ink[start - 1]) <= bestInk + INK_EPSILON) start--
            while (end < to && max(ink[end], ink[end + 1]) <= bestInk + INK_EPSILON) end++
            result[i] = (start + end) / 2f / length
        }
        return result
    }

    /**
     * Fraction of ink at each position across [region] of a page whose paper colour is
     * [background]: one entry per pixel column of the region when [byColumn], else per pixel row.
     * The outermost pixels along the other axis, where the panel's frame runs, are left out.
     */
    fun inkProfile(image: GrayImage, background: Int, region: PanelRect, byColumn: Boolean): FloatArray {
        val left = (region.left * image.width).toInt().coerceIn(0, image.width - 1)
        val right = (region.right * image.width).toInt().coerceIn(left + 1, image.width)
        val top = (region.top * image.height).toInt().coerceIn(0, image.height - 1)
        val bottom = (region.bottom * image.height).toInt().coerceIn(top + 1, image.height)
        val along = if (byColumn) right - left else bottom - top
        val across = if (byColumn) bottom - top else right - left
        if (along <= 0 || across <= 2) return FloatArray(0)
        val skip = max(1, (across * FRAME_MARGIN_FRACTION).toInt()).coerceAtMost(across / 4)

        val pixels = image.pixels
        val result = FloatArray(along)
        var i = top * image.width + left
        val stride = if (byColumn) 1 else image.width
        for (at in 0 until across) {
            val counted = at >= skip && at < across - skip
            var k = i
            for (position in 0 until along) {
                if (counted && abs((pixels[k].toInt() and 0xFF) - background) > INK_THRESHOLD) {
                    result[position]++
                }
                k += stride
            }
            i += if (byColumn) image.width else 1
        }
        val counted = (across - 2 * skip).toFloat()
        for (position in result.indices) {
            result[position] /= counted
        }
        return result
    }
}
