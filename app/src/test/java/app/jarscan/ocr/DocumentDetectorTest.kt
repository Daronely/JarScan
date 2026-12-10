package app.jarscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DocumentDetectorTest {

    private val dark = 0xFF202020.toInt()
    private val paper = 0xFFC8C8C8.toInt()

    private fun image(width: Int, height: Int, inside: (Int, Int) -> Boolean): IntArray {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (inside(x, y)) paper else dark
            }
        }
        return pixels
    }

    private fun assertClose(expected: Float, actual: Float, tolerance: Float = 0.06f) {
        assertTrue("expected $expected but was $actual", abs(expected - actual) <= tolerance)
    }

    @Test
    fun `bright rectangle on a dark desk is detected`() {
        val width = 200
        val height = 150
        val pixels = image(width, height) { x, y -> x in 40..160 && y in 30..120 }

        val quad = DocumentDetector.detect(pixels, width, height)

        assertNotNull(quad)
        quad!!
        assertClose(0.2f, quad.topLeft.x)
        assertClose(0.2f, quad.topLeft.y)
        assertClose(0.8f, quad.topRight.x)
        assertClose(0.2f, quad.topRight.y)
        assertClose(0.8f, quad.bottomRight.x)
        assertClose(0.8f, quad.bottomRight.y)
        assertClose(0.2f, quad.bottomLeft.x)
        assertClose(0.8f, quad.bottomLeft.y)
    }

    @Test
    fun `dark page on a bright desk is detected`() {
        val width = 200
        val height = 150
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            if (x in 40..160 && y in 30..120) dark else paper
        }

        val quad = DocumentDetector.detect(pixels, width, height)

        assertNotNull(quad)
        quad!!
        assertClose(0.2f, quad.topLeft.x)
        assertClose(0.8f, quad.bottomRight.y)
    }

    @Test
    fun `tilted page is detected`() {
        val width = 240
        val height = 180
        val centreX = width / 2f
        val centreY = height / 2f
        val halfWidth = 70f
        val halfHeight = 50f
        val angle = Math.toRadians(12.0)
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()

        val pixels = image(width, height) { x, y ->
            val dx = x - centreX
            val dy = y - centreY
            val localX = dx * cosA + dy * sinA
            val localY = -dx * sinA + dy * cosA
            abs(localX) <= halfWidth && abs(localY) <= halfHeight
        }

        val quad = DocumentDetector.detect(pixels, width, height)

        assertNotNull(quad)
        quad!!
        // The tilted page is wider than tall, so its corners must not collapse onto each other.
        assertTrue(quad.isValid())
        val area = quad.area()
        assertTrue("area was $area", area in 0.2f..0.5f)
    }

    @Test
    fun `uniform image has no document`() {
        val pixels = IntArray(120 * 90) { paper }
        assertNull(DocumentDetector.detect(pixels, 120, 90))
    }

    @Test
    fun `page filling the whole frame is not detected`() {
        val pixels = image(200, 150) { _, _ -> true }
        assertNull(DocumentDetector.detect(pixels, 200, 150))
    }

    @Test
    fun `tiny region is ignored`() {
        val pixels = image(200, 150) { x, y -> x in 95..104 && y in 70..79 }
        assertNull(DocumentDetector.detect(pixels, 200, 150))
    }

    @Test
    fun `degenerate input is rejected`() {
        assertNull(DocumentDetector.detect(IntArray(10), 4, 2))
        assertNull(DocumentDetector.detect(IntArray(100), 10, 10))
    }

    @Test
    fun `quad area and validity`() {
        val quad = Quad.full()
        assertEquals(1f, quad.area(), 0.001f)
        assertTrue(quad.isValid())

        val collapsed = Quad(
            NormalizedPoint(0.5f, 0.5f),
            NormalizedPoint(0.5f, 0.5f),
            NormalizedPoint(0.6f, 0.6f),
            NormalizedPoint(0.4f, 0.4f)
        )
        assertTrue(!collapsed.isValid())
    }

    @Test
    fun `full quad with inset stays inside the image`() {
        val quad = Quad.full(0.05f)
        assertTrue(quad.points.all { it.x in 0f..1f && it.y in 0f..1f })
        assertEquals(0.81f, quad.area(), 0.001f)
    }
}
