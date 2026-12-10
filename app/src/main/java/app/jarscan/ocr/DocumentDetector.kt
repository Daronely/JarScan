package app.jarscan.ocr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Finds the document inside a page photo.
 *
 * This is the "vision" step that runs right after a capture: it looks for the dominant bright (or
 * dark) region, takes its convex hull and reduces that hull to four extreme corners. The result is
 * only a *suggestion* - the user can drag every corner before the page is cropped.
 *
 * The whole algorithm works on a plain pixel array (no Android types) so it can be unit tested on
 * the JVM, and it runs on a ~240 px thumbnail so it stays fast on a phone.
 */
object DocumentDetector {

    private const val MAX_SIDE = 240
    private const val MIN_AREA_RATIO = 0.12f
    private const val MAX_AREA_RATIO = 0.97f
    private const val MIN_RECTANGULARITY = 0.55f
    private const val BORDER_MARGIN = 0.02f

    /**
     * @param pixels ARGB pixels of the page image
     * @return the detected outline, or null when nothing convincing was found
     */
    fun detect(pixels: IntArray, width: Int, height: Int): Quad? {
        if (width < 16 || height < 16 || pixels.size < width * height) return null

        val scale = MAX_SIDE.toFloat() / max(width, height)
        val smallWidth = max(16, (width * scale).toInt())
        val smallHeight = max(16, (height * scale).toInt())
        val gray = downscaleGray(pixels, width, height, smallWidth, smallHeight)

        // Try both polarities: a bright page on a dark desk, and a dark page on a bright desk.
        val candidates = listOfNotNull(
            candidate(gray, smallWidth, smallHeight, bright = true),
            candidate(gray, smallWidth, smallHeight, bright = false)
        )
        return candidates.maxByOrNull { it.score }?.quad
    }

    private data class Candidate(val quad: Quad, val score: Float)

    private fun candidate(gray: IntArray, width: Int, height: Int, bright: Boolean): Candidate? {
        val threshold = otsu(gray)
        val mask = BooleanArray(gray.size)
        var foreground = 0
        for (i in gray.indices) {
            val on = if (bright) gray[i] > threshold else gray[i] <= threshold
            mask[i] = on
            if (on) foreground++
        }
        val ratio = foreground.toFloat() / gray.size
        if (ratio < MIN_AREA_RATIO || ratio > MAX_AREA_RATIO) return null

        val component = largestComponent(mask, width, height) ?: return null
        val componentRatio = component.size.toFloat() / gray.size
        if (componentRatio < MIN_AREA_RATIO || componentRatio > MAX_AREA_RATIO) return null

        val quad = hullQuad(component, width, height) ?: return null
        if (!quad.isValid()) return null

        // A document is a rectangle: if the four-corner outline covers much less than the region
        // it came from, the region is a blob and the corners are meaningless.
        val rectangularity = (quad.area() / componentRatio).coerceIn(0f, 1f)
        if (rectangularity < MIN_RECTANGULARITY) return null

        // An outline that hugs the frame is usually the background (desk, table, screen), not a
        // page. Penalise every corner that sits on the image border.
        val borderCorners = quad.points.count {
            it.x < BORDER_MARGIN || it.x > 1f - BORDER_MARGIN ||
                it.y < BORDER_MARGIN || it.y > 1f - BORDER_MARGIN
        }

        val score = rectangularity - abs(componentRatio - 0.5f) * 0.2f - borderCorners * 0.15f
        return Candidate(quad.clamped(), score)
    }

    /** Depth-first flood fill over a 4-connected mask; returns the indices of the biggest region. */
    private fun largestComponent(mask: BooleanArray, width: Int, height: Int): IntArray? {
        val labels = IntArray(mask.size) { -1 }
        val queue = IntArray(mask.size)
        var bestLabel = -1
        var bestSize = 0
        var label = 0

        for (start in mask.indices) {
            if (!mask[start] || labels[start] != -1) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            labels[start] = label

            while (head < tail) {
                val index = queue[head++]
                val x = index % width
                val y = index / width

                if (x > 0) {
                    val n = index - 1
                    if (mask[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (x < width - 1) {
                    val n = index + 1
                    if (mask[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = index - width
                    if (mask[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (y < height - 1) {
                    val n = index + width
                    if (mask[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
            }

            if (tail > bestSize) {
                bestSize = tail
                bestLabel = label
            }
            label++
        }

        if (bestLabel == -1) return null
        val out = IntArray(bestSize)
        var cursor = 0
        for (i in labels.indices) {
            if (labels[i] == bestLabel) out[cursor++] = i
        }
        return out
    }

    /** Convex hull of the region, reduced to the four extreme corners. */
    private fun hullQuad(indices: IntArray, width: Int, height: Int): Quad? {
        val points = Array(indices.size) { i ->
            val index = indices[i]
            floatArrayOf((index % width + 0.5f) / width, (index / width + 0.5f) / height)
        }
        val hull = convexHull(points)
        if (hull.size < 4) return null

        var topLeft = hull[0]
        var bottomRight = hull[0]
        var topRight = hull[0]
        var bottomLeft = hull[0]
        for (point in hull) {
            val sum = point[0] + point[1]
            val difference = point[0] - point[1]
            if (sum < topLeft[0] + topLeft[1]) topLeft = point
            if (sum > bottomRight[0] + bottomRight[1]) bottomRight = point
            if (difference > topRight[0] - topRight[1]) topRight = point
            if (difference < bottomLeft[0] - bottomLeft[1]) bottomLeft = point
        }

        return Quad(
            NormalizedPoint(topLeft[0], topLeft[1]),
            NormalizedPoint(topRight[0], topRight[1]),
            NormalizedPoint(bottomRight[0], bottomRight[1]),
            NormalizedPoint(bottomLeft[0], bottomLeft[1])
        )
    }

    /** Andrew's monotone chain. */
    private fun convexHull(points: Array<FloatArray>): List<FloatArray> {
        if (points.size < 3) return points.toList()
        val sorted = points.sortedWith(compareBy({ it[0] }, { it[1] }))

        val lower = mutableListOf<FloatArray>()
        for (point in sorted) {
            while (lower.size >= 2 &&
                cross(lower[lower.size - 2], lower[lower.size - 1], point) <= 0f
            ) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(point)
        }

        val upper = mutableListOf<FloatArray>()
        for (point in sorted.asReversed()) {
            while (upper.size >= 2 &&
                cross(upper[upper.size - 2], upper[upper.size - 1], point) <= 0f
            ) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(point)
        }

        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    private fun cross(origin: FloatArray, a: FloatArray, b: FloatArray): Float =
        (a[0] - origin[0]) * (b[1] - origin[1]) - (a[1] - origin[1]) * (b[0] - origin[0])

    /** Block-averaged grayscale thumbnail; averaging keeps thin text from turning into noise. */
    private fun downscaleGray(
        pixels: IntArray,
        width: Int,
        height: Int,
        smallWidth: Int,
        smallHeight: Int
    ): IntArray {
        val out = IntArray(smallWidth * smallHeight)
        val blockWidth = width.toFloat() / smallWidth
        val blockHeight = height.toFloat() / smallHeight
        val stepX = max(1, (blockWidth / 3).toInt())
        val stepY = max(1, (blockHeight / 3).toInt())

        for (sy in 0 until smallHeight) {
            val y0 = (sy * blockHeight).toInt()
            val y1 = min(height, ((sy + 1) * blockHeight).toInt().coerceAtLeast(y0 + 1))
            for (sx in 0 until smallWidth) {
                val x0 = (sx * blockWidth).toInt()
                val x1 = min(width, ((sx + 1) * blockWidth).toInt().coerceAtLeast(x0 + 1))
                var sum = 0
                var count = 0
                var y = y0
                while (y < y1) {
                    var x = x0
                    while (x < x1) {
                        val pixel = pixels[y * width + x]
                        sum += ((pixel shr 16 and 0xFF) * 299 +
                            (pixel shr 8 and 0xFF) * 587 +
                            (pixel and 0xFF) * 114) / 1000
                        count++
                        x += stepX
                    }
                    y += stepY
                }
                out[sy * smallWidth + sx] = if (count == 0) 0 else sum / count
            }
        }
        return out
    }

    private fun otsu(gray: IntArray): Int {
        val histogram = IntArray(256)
        for (value in gray) histogram[value.coerceIn(0, 255)]++
        val total = gray.size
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
        return threshold
    }
}
