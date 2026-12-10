package app.jarscan.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import app.jarscan.ocr.NormalizedPoint
import app.jarscan.ocr.Quad
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shows a page with the detected document outline on top and lets the user drag each corner.
 *
 * The outline is stored in normalised coordinates, so the view only has to know where the bitmap
 * ended up being drawn (letterboxed inside the view).
 */
class QuadCropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var bitmap: Bitmap? = null
    private var quad: Quad = Quad.full(0.06f)
    private var draggingCorner = -1

    private val imageRect = RectF()
    private val quadPath = Path()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        color = Color.WHITE
    }
    private val shadePaint = Paint().apply { color = 0x99000000.toInt() }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = 0xFF5B4BFF.toInt()
    }

    var onQuadChanged: ((Quad) -> Unit)? = null

    private val handleRadius get() = dp(12f)
    private val grabRadius get() = dp(30f)

    fun setImage(bitmap: Bitmap) {
        this.bitmap = bitmap
        invalidate()
    }

    fun setQuad(quad: Quad) {
        this.quad = quad.clamped()
        invalidate()
    }

    fun getQuad(): Quad = quad

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val image = bitmap ?: return
        computeImageRect(image)
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return

        canvas.drawBitmap(image, null, imageRect, bitmapPaint)

        quadPath.reset()
        val corners = cornersInView()
        quadPath.moveTo(corners[0].x, corners[0].y)
        for (i in 1 until corners.size) quadPath.lineTo(corners[i].x, corners[i].y)
        quadPath.close()

        // Dim everything outside the outline so the selection is obvious.
        canvas.save()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            canvas.clipOutPath(quadPath)
        } else {
            @Suppress("DEPRECATION")
            canvas.clipPath(quadPath, android.graphics.Region.Op.DIFFERENCE)
        }
        canvas.drawRect(imageRect, shadePaint)
        canvas.restore()

        canvas.drawPath(quadPath, strokePaint)
        corners.forEachIndexed { index, point ->
            val radius = if (index == draggingCorner) handleRadius * 1.25f else handleRadius
            canvas.drawCircle(point.x, point.y, radius, handleFill)
            canvas.drawCircle(point.x, point.y, radius, handleStroke)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val image = bitmap ?: return false
        computeImageRect(image)
        if (imageRect.width() <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                draggingCorner = nearestCorner(event.x, event.y)
                if (draggingCorner == -1) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (draggingCorner == -1) return false
                moveCorner(draggingCorner, event.x, event.y)
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (draggingCorner == -1) return false
                draggingCorner = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                onQuadChanged?.invoke(quad)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun moveCorner(index: Int, viewX: Float, viewY: Float) {
        val nx = ((viewX - imageRect.left) / imageRect.width()).coerceIn(0f, 1f)
        val ny = ((viewY - imageRect.top) / imageRect.height()).coerceIn(0f, 1f)
        val point = NormalizedPoint(nx, ny)
        quad = when (index) {
            0 -> quad.copy(topLeft = point)
            1 -> quad.copy(topRight = point)
            2 -> quad.copy(bottomRight = point)
            else -> quad.copy(bottomLeft = point)
        }.clamped()
    }

    private fun nearestCorner(viewX: Float, viewY: Float): Int {
        var best = -1
        var bestDistance = grabRadius
        cornersInView().forEachIndexed { index, point ->
            val distance = max(abs(point.x - viewX), abs(point.y - viewY))
            if (distance <= bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }

    private fun cornersInView(): List<NormalizedPoint> = quad.points.map { point ->
        NormalizedPoint(
            imageRect.left + point.x * imageRect.width(),
            imageRect.top + point.y * imageRect.height()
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
