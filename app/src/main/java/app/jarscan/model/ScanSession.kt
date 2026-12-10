package app.jarscan.model

import app.jarscan.ocr.ImageFilter

/**
 * The scan currently being built, shared between the camera, review and result screens.
 *
 * Deliberately a plain in-memory singleton for v0.1: pages live in the app cache directory, and
 * losing them on a process death is acceptable until the "saved documents" feature lands.
 */
object ScanSession {

    data class Page(
        val imagePath: String,
        var rotation: Int = 0,
        var filter: ImageFilter = ImageFilter.ORIGINAL
    )

    data class PageResult(
        val text: String,
        val confidence: Int?,
        val engineId: String,
        val durationMs: Long
    )

    val pages = mutableListOf<Page>()
    var results: List<PageResult> = emptyList()

    fun addPage(path: String) {
        pages += Page(path)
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
}
