package app.jarscan.ocr

/** A point in normalised image coordinates: 0..1 on both axes. */
data class NormalizedPoint(val x: Float, val y: Float)

/**
 * Outline of the document inside a page image, in normalised coordinates and ordered clockwise
 * from the top-left corner. Normalised coordinates keep the quad valid no matter how the image is
 * scaled for display or detection.
 */
data class Quad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint
) {

    val points: List<NormalizedPoint>
        get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun area(): Float {
        val p = points
        var sum = 0f
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            sum += a.x * b.y - b.x * a.y
        }
        return kotlin.math.abs(sum) / 2f
    }

    /** Rejects degenerate outlines: collapsed corners or outlines that leave the image. */
    fun isValid(minSide: Float = 0.05f): Boolean {
        val p = points
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            val dx = a.x - b.x
            val dy = a.y - b.y
            if (kotlin.math.sqrt(dx * dx + dy * dy) < minSide) return false
        }
        return p.all { it.x in -0.001f..1.001f && it.y in -0.001f..1.001f }
    }

    fun clamped(): Quad = Quad(
        NormalizedPoint(topLeft.x.coerceIn(0f, 1f), topLeft.y.coerceIn(0f, 1f)),
        NormalizedPoint(topRight.x.coerceIn(0f, 1f), topRight.y.coerceIn(0f, 1f)),
        NormalizedPoint(bottomRight.x.coerceIn(0f, 1f), bottomRight.y.coerceIn(0f, 1f)),
        NormalizedPoint(bottomLeft.x.coerceIn(0f, 1f), bottomLeft.y.coerceIn(0f, 1f))
    )

    companion object {
        /** The whole image, optionally pulled in by [inset] on every side. */
        fun full(inset: Float = 0f): Quad = Quad(
            NormalizedPoint(inset, inset),
            NormalizedPoint(1f - inset, inset),
            NormalizedPoint(1f - inset, 1f - inset),
            NormalizedPoint(inset, 1f - inset)
        )
    }
}
