package app.jarscan.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.annotation.StringRes
import app.jarscan.R
import kotlin.math.max
import kotlin.math.min

/**
 * Per-page image clean-up. Filters are applied right before recognition, the original capture is
 * never modified, so switching back and forth is free.
 */
enum class ImageFilter(@StringRes val label: Int) {
    ORIGINAL(R.string.filter_original),
    ENHANCE(R.string.filter_enhance),
    MAGIC(R.string.filter_magic),
    GRAYSCALE(R.string.filter_gray),
    BLACK_WHITE(R.string.filter_bw);

    fun next(): ImageFilter = entries[(ordinal + 1) % entries.size]

    fun apply(source: Bitmap): Bitmap = when (this) {
        ORIGINAL -> source
        GRAYSCALE -> recolor(source, ColorMatrix().apply { setSaturation(0f) })
        ENHANCE -> recolor(source, enhanceMatrix())
        MAGIC -> magic(source)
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
     * "Magic" document clean-up.
     *
     * Phone photos of paper almost always have a lighting gradient and a hand shadow. This
     * estimates the paper brightness with a coarse max-filter + blur, divides it out (a cheap
     * retinex), and stretches the result to the full range. Text ends up dark and even on a white
     * page no matter how the room was lit - which is exactly what an OCR engine wants.
     */
    private fun magic(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        val gray = IntArray(width * height)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            gray[i] = ((pixel shr 16 and 0xFF) * 299 +
                (pixel shr 8 and 0xFF) * 587 +
                (pixel and 0xFF) * 114) / 1000
        }

        val background = estimateBackground(gray, width, height)
        for (i in gray.indices) {
            val paper = max(1, background[i])
            gray[i] = (gray[i] * 255 / paper).coerceIn(0, 255)
        }

        // Stretch to the full range, ignoring the darkest 1% (specks) and brightest 1% (glare).
        val histogram = IntArray(256)
        for (value in gray) histogram[value]++
        val cutoff = max(1, gray.size / 100)
        var low = 0
        var high = 255
        var accumulated = 0
        for (value in 0..255) {
            accumulated += histogram[value]
            if (accumulated >= cutoff) {
                low = value
                break
            }
        }
        accumulated = 0
        for (value in 255 downTo 0) {
            accumulated += histogram[value]
            if (accumulated >= cutoff) {
                high = value
                break
            }
        }
        val span = max(1, high - low)

        for (i in gray.indices) {
            val value = ((gray[i] - low) * 255 / span).coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (value shl 16) or (value shl 8) or value
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        return out
    }

    /** Coarse paper-brightness estimate, upsampled back to full resolution. */
    private fun estimateBackground(gray: IntArray, width: Int, height: Int): IntArray {
        val step = 8
        val smallWidth = max(4, width / step)
        val smallHeight = max(4, height / step)
        val small = IntArray(smallWidth * smallHeight)

        // Block maximum: paper is the brightest thing in a block, ink is the darkest.
        for (sy in 0 until smallHeight) {
            val y0 = sy * height / smallHeight
            val y1 = min(height, (sy + 1) * height / smallHeight)
            for (sx in 0 until smallWidth) {
                val x0 = sx * width / smallWidth
                val x1 = min(width, (sx + 1) * width / smallWidth)
                var brightest = 0
                for (y in y0 until max(y1, y0 + 1)) {
                    for (x in x0 until max(x1, x0 + 1)) {
                        val value = gray[y * width + x]
                        if (value > brightest) brightest = value
                    }
                }
                small[sy * smallWidth + sx] = brightest
            }
        }

        val blurred = blur(blur(small, smallWidth, smallHeight), smallWidth, smallHeight)

        val out = IntArray(width * height)
        val scaleX = (smallWidth - 1).toFloat() / max(1, width - 1)
        val scaleY = (smallHeight - 1).toFloat() / max(1, height - 1)
        for (y in 0 until height) {
            val fy = y * scaleY
            val y0 = fy.toInt().coerceIn(0, smallHeight - 1)
            val y1 = min(smallHeight - 1, y0 + 1)
            val ty = fy - y0
            for (x in 0 until width) {
                val fx = x * scaleX
                val x0 = fx.toInt().coerceIn(0, smallWidth - 1)
                val x1 = min(smallWidth - 1, x0 + 1)
                val tx = fx - x0
                val top = blurred[y0 * smallWidth + x0] * (1 - tx) + blurred[y0 * smallWidth + x1] * tx
                val bottom = blurred[y1 * smallWidth + x0] * (1 - tx) + blurred[y1 * smallWidth + x1] * tx
                out[y * width + x] = (top * (1 - ty) + bottom * ty).toInt().coerceIn(1, 255)
            }
        }
        return out
    }

    /** Separable box blur, radius 2, on a small grid. */
    private fun blur(values: IntArray, width: Int, height: Int): IntArray {
        val horizontal = IntArray(values.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                var count = 0
                for (dx in -2..2) {
                    val nx = x + dx
                    if (nx in 0 until width) {
                        sum += values[y * width + nx]
                        count++
                    }
                }
                horizontal[y * width + x] = sum / max(1, count)
            }
        }
        val out = IntArray(values.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var sum = 0
                var count = 0
                for (dy in -2..2) {
                    val ny = y + dy
                    if (ny in 0 until height) {
                        sum += horizontal[ny * width + x]
                        count++
                    }
                }
                out[y * width + x] = sum / max(1, count)
            }
        }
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
            pixels[i] = if (luminance > threshold) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, width, 0, 0, width, height)
        if (out != source) source.recycle()
        return out
    }
}
