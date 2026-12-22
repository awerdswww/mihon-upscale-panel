package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import androidx.core.view.isVisible
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import kotlin.math.max
import kotlin.math.min

/**
 * Small label at the bottom of a page showing how far the reader has got through the page's panels:
 * one segment per step, the current one lit, a count, and what the enhancement of the page is doing.
 * It never handles touches.
 */
class PanelProgressView(context: Context) : View(context) {

    /** Number of parts each panel is stepped through in, in reading order; empty while none are known. */
    private var parts = IntArray(0)
        set(value) {
            field = value
            total = value.sum()
            firstStep = IntArray(value.size)
            var start = 0
            for (panel in value.indices) {
                firstStep[panel] = start
                start += value[panel]
            }
        }

    private var total = 0

    /** Index of the first step of each panel. */
    private var firstStep = IntArray(0)

    /** Index of the step shown, or -1 for the whole page. */
    private var step = -1

    /** What the enhancement of the page is doing; null hides the line. */
    private var status: String? = null

    private val density = resources.displayMetrics.density
    private val paddingH = 12f * density
    private val paddingV = 7f * density
    private val rowGap = 5f * density
    private val segmentWidth = 9f * density
    private val segmentGap = 2.5f * density
    private val panelGap = 6.5f * density
    private val barHeight = 4f * density
    private val barTextGap = 8f * density

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12f * resources.displayMetrics.scaledDensity
    }
    private val metrics = textPaint.fontMetrics
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC4000000.toInt() }
    private val segmentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rounded = RectF()

    /** How much of their width the segments keep once the label is as wide as the page allows. */
    private var squeeze = 1f

    init {
        isClickable = false
        isFocusable = false
        isLongClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setSteps(parts: IntArray, step: Int) {
        if (this.parts.contentEquals(parts) && this.step == step) return
        this.parts = parts
        this.step = step
        requestLayout()
        invalidate()
        refreshVisibility()
    }

    fun setStatus(status: String?) {
        if (TextUtils.equals(this.status, status)) return
        this.status = status
        requestLayout()
        invalidate()
        refreshVisibility()
    }

    private fun refreshVisibility() {
        isVisible = total > 0 || status != null
    }

    private fun label(): String {
        if (total == 0) return ""
        if (step < 0) return context.stringResource(MR.strings.panel_progress_panels, parts.size)
        val panel = panelOf(step)
        val current = context.stringResource(MR.strings.panel_progress_current, panel + 1, parts.size)
        return if (parts[panel] > 1) {
            current + " · " + context.stringResource(MR.strings.panel_progress_part, step - firstStep[panel] + 1, parts[panel])
        } else {
            current
        }
    }

    private fun panelOf(step: Int) = firstStep.indexOfLast { it <= step }

    /** Gap before the segment of step [index]: a wide one when a panel begins there. */
    private fun gapBefore(index: Int): Float = when {
        index <= 0 -> 0f
        firstStep[panelOf(index)] == index -> panelGap
        else -> segmentGap
    }

    private fun barWidth() = (0 until total).fold(0f) { width, index -> width + segmentWidth + gapBefore(index) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val text = label()
        val statusWidth = status?.let { textPaint.measureText(it) } ?: 0f
        val barRowWidth = if (total == 0) 0f else barWidth() + barTextGap + textPaint.measureText(text)
        val rows = (if (total > 0) 1 else 0) + (if (status != null) 1 else 0)
        val rowHeight = metrics.descent - metrics.ascent
        val height = paddingV * 2 + rows * rowHeight + (rows - 1).coerceAtLeast(0) * rowGap

        val wrap = (paddingH * 2 + max(barRowWidth, statusWidth)).toInt()
        val width = resolveSize(wrap, widthMeasureSpec)
        // Segments give way first when the page is too narrow for the label at its natural size.
        val available = width - paddingH * 2 - barTextGap - textPaint.measureText(text)
        squeeze = if (total > 0 && available > 0f) min(1f, available / barWidth()) else 1f
        setMeasuredDimension(width, resolveSize(height.toInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        rounded.set(0f, 0f, w, h)
        canvas.drawRoundRect(rounded, h / 2f, h / 2f, pillPaint)

        val rowHeight = metrics.descent - metrics.ascent
        var top = paddingV
        status?.let {
            canvas.drawText(it, (w - textPaint.measureText(it)) / 2f, top - metrics.ascent, textPaint)
            top += rowHeight + rowGap
        }
        if (total == 0) return

        val text = label()
        val barWidth = barWidth() * squeeze
        val left = (w - barWidth - barTextGap - textPaint.measureText(text)) / 2f
        val barTop = top + (rowHeight - barHeight) / 2f
        var x = left
        for (index in 0 until total) {
            x += gapBefore(index) * squeeze
            segmentPaint.color = when {
                index == step -> Color.WHITE
                index < step -> 0xB3FFFFFF.toInt()
                else -> 0x66FFFFFF.toInt()
            }
            rounded.set(x, barTop, x + segmentWidth * squeeze, barTop + barHeight)
            canvas.drawRoundRect(rounded, barHeight / 2f, barHeight / 2f, segmentPaint)
            x += segmentWidth * squeeze
        }
        canvas.drawText(text, left + barWidth + barTextGap, top - metrics.ascent, textPaint)
    }
}
