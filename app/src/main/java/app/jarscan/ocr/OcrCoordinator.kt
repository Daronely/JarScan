package app.jarscan.ocr

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Thrown when the chosen languages need a Tesseract pack that is not on the device yet. */
class MissingLanguagePackException(val languages: List<OcrLanguage>) :
    IOException("Missing OCR language pack: " + languages.joinToString { it.code })

/** Everything the UI needs to know about one recognised page. */
data class PageOcr(
    val text: String,
    val blocks: List<OcrBlock>,
    val confidence: Int?,
    val engineId: String,
    val durationMs: Long,
    val filter: ImageFilter
)

/**
 * Picks the right engine for the selected languages and keeps both of them alive for the whole
 * app session (Tesseract initialisation is expensive, ML Kit likes a warm recogniser).
 */
class OcrCoordinator(context: Context) {

    private val packs = LanguagePackManager(context.applicationContext)
    private val mlKit = MlKitOcrEngine()
    private val tesseract = TesseractOcrEngine(packs.dataPath)

    /** The engine [recognize] would actually use, for display purposes. */
    fun effectiveEngine(languages: List<OcrLanguage>, mode: EngineMode): EngineMode {
        val usable = languages.ifEmpty { listOf(OcrLanguage.ENG) }
        return when (mode) {
            EngineMode.MLKIT -> EngineMode.MLKIT
            EngineMode.TESSERACT -> EngineMode.TESSERACT
            EngineMode.AUTO -> if (usable.all { it.mlKit }) EngineMode.MLKIT else EngineMode.TESSERACT
        }
    }

    suspend fun recognize(bitmap: Bitmap, languages: List<OcrLanguage>, mode: EngineMode): OcrResult {
        val usable = languages.ifEmpty { listOf(OcrLanguage.ENG) }
        val installed = usable.filter { packs.isInstalled(it) }

        return when (effectiveEngine(usable, mode)) {
            EngineMode.MLKIT, EngineMode.AUTO -> {
                val result = runCatching { mlKit.recognize(bitmap, usable) }
                if (result.isSuccess) return result.getOrThrow()
                // ML Kit failed - Tesseract is the safety net when a pack for it is on disk.
                if (installed.isEmpty()) throw result.exceptionOrNull() ?: IOException("OCR failed")
                tesseract.recognize(bitmap, installed)
            }

            EngineMode.TESSERACT -> {
                if (installed.isEmpty()) throw MissingLanguagePackException(usable)
                tesseract.recognize(bitmap, installed)
            }
        }
    }

    /**
     * Prepares a page and reads it, retrying with a stronger clean-up when Tesseract is not
     * confident. A phone photo with a shadow often reads badly as-is and perfectly once the
     * lighting is flattened, so the extra pass is worth the seconds it costs.
     */
    suspend fun recognizePage(
        imagePath: String,
        rotation: Int,
        filter: ImageFilter,
        languages: List<OcrLanguage>,
        mode: EngineMode
    ): PageOcr {
        val bitmap = withContext(Dispatchers.IO) {
            ImagePreprocessor.prepare(imagePath, rotation, filter)
        } ?: throw IOException("page could not be decoded: $imagePath")

        var best = recognize(bitmap, languages, mode)
        var bestFilter = filter

        if (best.engineId == TESSERACT && (best.confidence ?: 0) < RETRY_BELOW_CONFIDENCE) {
            for (candidate in RETRY_FILTERS) {
                if (candidate == bestFilter) continue
                val prepared = withContext(Dispatchers.IO) { candidate.apply(bitmap) }
                val retry = runCatching { recognize(prepared, languages, mode) }.getOrNull() ?: continue
                if ((retry.confidence ?: 0) > (best.confidence ?: 0)) {
                    best = retry
                    bestFilter = candidate
                }
                if ((best.confidence ?: 0) >= GOOD_ENOUGH_CONFIDENCE) break
            }
        }

        return PageOcr(
            text = best.text,
            blocks = best.blocks,
            confidence = best.confidence,
            engineId = best.engineId,
            durationMs = best.durationMs,
            filter = bestFilter
        )
    }

    fun close() {
        mlKit.close()
        tesseract.close()
    }

    private companion object {
        const val TESSERACT = "tesseract"
        const val RETRY_BELOW_CONFIDENCE = 75
        const val GOOD_ENOUGH_CONFIDENCE = 85
        val RETRY_FILTERS = listOf(ImageFilter.MAGIC, ImageFilter.BLACK_WHITE)
    }
}
