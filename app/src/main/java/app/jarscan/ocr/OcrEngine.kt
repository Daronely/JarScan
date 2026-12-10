package app.jarscan.ocr

import android.graphics.Bitmap

/** Which engine the user asked for. [AUTO] lets the coordinator pick per language set. */
enum class EngineMode { AUTO, MLKIT, TESSERACT }

data class OcrResult(
    val text: String,
    /** Recognised lines with their position on the page, for overlay mode. */
    val blocks: List<OcrBlock>,
    /** 0..100 when the engine reports it, null otherwise (ML Kit does not expose confidence). */
    val confidence: Int?,
    val engineId: String,
    val durationMs: Long
)

interface OcrEngine {
    val id: String
    suspend fun recognize(bitmap: Bitmap, languages: List<OcrLanguage>): OcrResult
    fun close() {}
}
