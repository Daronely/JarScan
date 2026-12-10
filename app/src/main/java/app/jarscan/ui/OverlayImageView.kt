package app.jarscan.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import app.jarscan.ocr.OcrBlock
import kotlin.math.min

/**
 * Overlay mode: draws the page and outlines every recognised line.
 *
 * A long press on a box reports it through [onBlockLongPressed] so the caller can copy that
 * region; a tap only moves the highlight.
 */
class OverlayImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var bitmap: Bitmap? = null
    private var blocks: List<OcrBlock> = emptyList()
    private var highlighted: OcrBlock? = null

    private val imageRect = RectF()
    private val boxRect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = 0xFF5B4BFF.toInt()
    }
    private val highlightFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x555B4BFF }
    private val highlightStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        color = Color.WHITE
    }

    var onBlockLongPressed: ((OcrBlock) -> Unit)? = null
    var onBlockTapped: ((OcrBlock) -> Unit)? = null

    private val gestures = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true

            override fun onSingleTapUp(event: MotionEvent): Boolean {
                val block = blockAt(event.x, event.y) ?: return false
                highlighted = block
                invalidate()
                onBlockTapped?.invoke(block)
                return true
            }

            override fun onLongPress(event: MotionEvent) {
                val block = blockAt(event.x, event.y) ?: return
                highlighted = block
                invalidate()
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                onBlockLongPressed?.invoke(block)
            }
        }
    )

    fun setImage(bitmap: Bitmap) {
        this.bitmap = bitmap
        highlighted = null
        invalidate()
    }

    fun setBlocks(blocks: List<OcrBlock>) {
        this.blocks = blocks
        highlighted = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = bitmap ?: return
        computeImageRect(image)
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return

        canvas.drawBitmap(image, null, imageRect, bitmapPaint)

        for (block in blocks) {
            toViewRect(block)
            val isHighlighted = block == highlighted
            if (isHighlighted) canvas.drawRect(boxRect, highlightFill)
            canvas.drawRect(boxRect, if (isHighlighted) highlightStroke else boxPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestures.onTouchEvent(event)
        return true
    }

    private fun blockAt(viewX: Float, viewY: Float): OcrBlock? {
        if (imageRect.width() <= 0f) return null
        val nx = (viewX - imageRect.left) / imageRect.width()
        val ny = (viewY - imageRect.top) / imageRect.height()
        // Smallest box wins so overlapping lines resolve to the tightest match.
        return blocks
            .filter { it.contains(nx, ny, tolerance = 0.01f) }
            .minByOrNull { it.area() }
    }

    private fun toViewRect(block: OcrBlock) {
        boxRect.set(
            imageRect.left + block.left * imageRect.width(),
            imageRect.top + block.top * imageRect.height(),
            imageRect.left + block.right * imageRect.width(),
            imageRect.top + block.bottom * imageRect.height()
        )
    }

    private fun computeImageRect(image: Bitmap) {
        val availableWidth = width - paddingLeft - paddingRight
        val availableHeight = height - paddingTop - paddingBottom
        if (availableWidth <= 0 || availableHeight <= 0) {
            imageRect.setEmpty()
            return
        }
        val scale = min(
            availableWidth.toFloat() / image.width,
            availableHeight.toFloat() / image.height
        )
        val drawnWidth = image.width * scale
        val drawnHeight = image.height * scale
        val left = paddingLeft + (availableWidth - drawnWidth) / 2f
        val top = paddingTop + (availableHeight - drawnHeight) / 2f
        imageRect.set(left, top, left + drawnWidth, top + drawnHeight)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
