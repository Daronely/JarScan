package app.jarscan.model

import app.jarscan.ocr.ImageFilter
import app.jarscan.ocr.OcrBlock

/**
 * The scan currently being built, shared between the camera, crop, review and result screens.
 *
 * Deliberately a plain in-memory singleton for v0.x: pages live in the app cache directory, and
 * losing them on a process death is acceptable until the "saved documents" feature lands.
 */
object ScanSession {

    /**
     * One page of the scan.
     *
     * [originalPath] is the untouched capture; [imagePath] is what OCR reads, which is the
     * perspective-corrected copy once the user has cropped the page.
     */
    data class Page(
        val originalPath: String,
        var imagePath: String = originalPath,
        var rotation: Int = 0,
        var filter: ImageFilter = ImageFilter.ENHANCE,
        var cropped: Boolean = false
    )

    data class PageResult(
        val text: String,
        val blocks: List<OcrBlock>,
        val confidence: Int?,
        val engineId: String,
        val durationMs: Long,
        val filter: ImageFilter
    )

    val pages = mutableListOf<Page>()
    var results: List<PageResult> = emptyList()

    fun addPage(path: String) {
        pages += Page(originalPath = path)
    }

    /** Points the page at a freshly cropped file and drops the rotation it was cropped with. */
    fun applyCrop(index: Int, croppedPath: String) {
        val page = pages.getOrNull(index) ?: return
        page.imagePath = croppedPath
        page.cropped = true
        page.rotation = 0
    }

    fun removePage(index: Int) {
        if (index in pages.indices) {
            pages.removeAt(index)
            if (index < results.size) {
                results = results.filterIndexed { i, _ -> i != index }
            }
        }
    }

    fun clear() {
        pages.clear()
        results = emptyList()
    }

    fun joinedText(): String = results.joinToString("\n\n") { it.text }.trim()

    fun averageConfidence(): Int? {
        val values = results.mapNotNull { it.confidence }
        return if (values.isEmpty()) null else values.average().toInt()
    }

    fun totalDurationMs(): Long = results.sumOf { it.durationMs }

    fun engineIds(): String = results.map { it.engineId }.distinct().joinToString("+")

    fun hasOverlayData(): Boolean =
        results.isNotEmpty() && results.size == pages.size && results.any { it.blocks.isNotEmpty() }
}
