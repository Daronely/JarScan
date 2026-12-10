package app.jarscan.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Flattens the document outline back into a rectangle (the classic scanner "deskew"). */
object PerspectiveWarp {

    private const val MAX_OUTPUT_SIDE = 3000
    private const val MIN_OUTPUT_SIDE = 16

    fun warp(source: Bitmap, quad: Quad): Bitmap {
        val width = source.width.toFloat()
        val height = source.height.toFloat()

        val src = floatArrayOf(
            quad.topLeft.x * width, quad.topLeft.y * height,
            quad.topRight.x * width, quad.topRight.y * height,
            quad.bottomRight.x * width, quad.bottomRight.y * height,
            quad.bottomLeft.x * width, quad.bottomLeft.y * height
        )

        var outWidth = max(
            distance(quad.topLeft, quad.topRight, width, height),
            distance(quad.bottomLeft, quad.bottomRight, width, height)
        ).roundToInt()
        var outHeight = max(
            distance(quad.topLeft, quad.bottomLeft, width, height),
            distance(quad.topRight, quad.bottomRight, width, height)
        ).roundToInt()

        if (outWidth < MIN_OUTPUT_SIDE || outHeight < MIN_OUTPUT_SIDE) return source

        // Keep the warped page inside a sane pixel budget.
        val longest = max(outWidth, outHeight)
        if (longest > MAX_OUTPUT_SIDE) {
            val scale = MAX_OUTPUT_SIDE.toFloat() / longest
            outWidth = (outWidth * scale).roundToInt()
            outHeight = (outHeight * scale).roundToInt()
        }

        val dst = floatArrayOf(
            0f, 0f,
            outWidth.toFloat(), 0f,
            outWidth.toFloat(), outHeight.toFloat(),
            0f, outHeight.toFloat()
        )

        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return source

        val out = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun distance(a: NormalizedPoint, b: NormalizedPoint, width: Float, height: Float): Float {
        val dx = (a.x - b.x) * width
        val dy = (a.y - b.y) * height
        return sqrt(dx * dx + dy * dy)
    }
}
