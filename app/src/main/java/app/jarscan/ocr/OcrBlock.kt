package app.jarscan.ocr

/**
 * One recognised region of a page (a text line), in normalised image coordinates.
 * This is what powers the overlay mode: the boxes are drawn on the page and a long press copies
 * the text of the box under the finger.
 */
data class OcrBlock(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun contains(x: Float, y: Float, tolerance: Float = 0f): Boolean =
        x >= left - tolerance && x <= right + tolerance &&
            y >= top - tolerance && y <= bottom + tolerance

    fun area(): Float = (right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)
}
