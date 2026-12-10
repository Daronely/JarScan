package app.jarscan.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.annotation.StringRes
import app.jarscan.R
import kotlin.math.max

/**
 * Per-page image clean-up. Filters are applied right before recognition, the original capture is
 * never modified, so switching back and forth is free.
 */
enum class ImageFilter(@StringRes val label: Int) {
    ORIGINAL(R.string.filter_original),
    ENHANCE(R.string.filter_enhance),
    GRAYSCALE(R.string.filter_gray),
    BLACK_WHITE(R.string.filter_bw);

    fun next(): ImageFilter = entries[(ordinal + 1) % entries.size]

    fun apply(source: Bitmap): Bitmap = when (this) {
        ORIGINAL -> source
        GRAYSCALE -> recolor(source, ColorMatrix().apply { setSaturation(0f) })
        ENHANCE -> recolor(source, enhanceMatrix())
        BLACK_WHITE -> binarize(recolor(source, ColorMatrix().apply { setSaturation(0f) }))
    }

    private fun enhanceMatrix(): ColorMatrix {
        val matrix = ColorMatrix().apply { setSaturation(0.35f) }
        val contrast = 1.45f
        val brightness = -18f
        matrix.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, brightness,
                    0f, contrast, 0f, 0f, brightness,
                    0f, 0f, contrast, 0f, brightness,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        return matrix
    }

    private fun recolor(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(out).drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Otsu thresholding: picks the black/white cut-off that best separates the two brightness
     * groups, which survives uneven phone lighting far better than a fixed threshold.
     */
    private fun binarize(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val histogram = IntArray(256)
        for (pixel in pixels) {
            val luminance = ((pixel shr 16 and 0xFF) * 299 + (pixel shr 8 and 0xFF) * 587 + (pixel and 0xFF) * 114) / 1000
            histogram[luminance]++
        }

        val total = pixels.size
        var sum = 0.0
        for (i in 0..255) sum += i.toDouble() * histogram[i]
        var sumBackground = 0.0
        var weightBackground = 0
        var best = 0.0
        var threshold = 128
        for (t in 0..255) {
            weightBackground += histogram[t]
            if (weightBackground == 0) continue
            val weightForeground = total - weightBackground
            if (weightForeground == 0) break
            sumBackground += t.toDouble() * histogram[t]
            val meanBackground = sumBackground / weightBackground
            val meanForeground = (sum - sumBackground) / weightForeground
            val between = weightBackground.toDouble() * weightForeground.toDouble() *
                (meanBackground - meanForeground) * (meanBackground - meanForeground)
            if (between > best) {
                best = between
                threshold = t
            }
        }

        for (i in pixels.indices) {
            val pixel = pixels[i]
            val luminance = ((pixel shr 16 and 0xFF) * 299 + (pixel shr 8 and 0xFF) * 587 + (pixel and 0xFF) * 114) / 1000
            val value = if (luminance > threshold) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
            pixels[i] = value
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        if (out != source) source.recycle()
        return out
    }

    companion object {
        /** Useful when a caller needs to know how much memory a filter will need. */
        fun estimateBytes(bitmap: Bitmap): Long =
            max(1L, bitmap.width.toLong() * bitmap.height.toLong() * 4L)
    }
}
