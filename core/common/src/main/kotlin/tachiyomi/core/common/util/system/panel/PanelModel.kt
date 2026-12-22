package tachiyomi.core.common.util.system.panel

/** Luminance image, row-major, one unsigned byte (0 = black, 255 = white) per pixel. */
class GrayImage(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0 && pixels.size == width * height)
    }
    fun lum(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF
}

/**
 * Axis-aligned region normalised to the image, 0..1, left < right, top < bottom.
 *
 * [corners] is set for a panel with slanted edges: the four corners of its frame as
 * `x0, y0, x1, y1, x2, y2, x3, y3`, clockwise from the top left, in the same 0..1 space and inside
 * the rect. It is empty when the panel is the rect itself.
 */
data class PanelRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val corners: List<Float> = emptyList(),
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

/**
 * Whether blocks of panels separated by a full-height gutter are read down their columns, the way
 * 4-koma pages are printed, instead of row by row.
 */
enum class StripMode {
    /** Every page is read row by row. */
    OFF,

    /**
     * Only a block that looks like a strip page is: two columns of at least two cells each, three or
     * more in one of them. Illustrations, regular pages and text pages keep their usual order.
     */
    AUTO,

    /**
     * Every block with two columns or more is, whatever the cells. A block whose panels all reach
     * across its middle is cut at the paper gutter there.
     */
    ALWAYS,
}

/** Finds regions of interest on a page. Implementations must be pure and thread-safe. A future ML bubble detector is expected to implement this interface. */
fun interface PanelDetector {
    fun detect(image: GrayImage): List<PanelRect>
}
