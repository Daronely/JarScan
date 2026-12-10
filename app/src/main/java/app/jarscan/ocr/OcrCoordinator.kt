package app.jarscan.ocr

import android.content.Context
import android.graphics.Bitmap
import app.jarscan.data.AdaptiveStore
import app.jarscan.data.CorrectionRepository
import app.jarscan.util.TextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Thrown when the chosen languages need a Tesseract pack that is not on the device yet. */
class MissingLanguagePackException(val languages: List<OcrLanguage>) :
    IOException("Missing OCR language pack: " + languages.joinToString { it.code })

/** One attempt at reading a page: which engine, on which cleaned-up image, in which layout mode. */
data class OcrCandidate(
    val engineId: String,
    val filter: ImageFilter,
    val psm: Int
) {
    val key: String get() = "$engineId/${filter.name}/$psm"
}

/** Everything the UI needs to know about one recognised page. */
data class PageOcr(
    val text: String,
    val blocks: List<OcrBlock>,
    val confidence: Int?,
    val engineId: String,
    val durationMs: Long,
    val filter: ImageFilter,
    val score: Double,
    val passes: Int
)

/**
 * Runs the OCR engines and decides which answer to believe.
 *
 * "Auto" is not a guess any more: every engine that could help is run on the page, each result is
 * scored by [TextQuality], and the best one wins. In [AccuracyMode.ACCURATE] the page is also read
 * with stronger clean-up filters and a second layout mode, so a page that only reads well after
 * the shadow is removed still comes out right.
 *
 * Two things make it faster and sharper over time, both stored on the device:
 * [AdaptiveStore] remembers which candidate usually wins for a language set and tries it first,
 * and [CorrectionRepository] applies the word fixes the user has made in earlier scans.
 */
class OcrCoordinator(context: Context) {

    private val appContext = context.applicationContext
    private val packs = LanguagePackManager(appContext)
    private val mlKit = MlKitOcrEngine()
    private val tesseract = TesseractOcrEngine(packs.dataPath)
    private val adaptive = AdaptiveStore(appContext)
    private val corrections = CorrectionRepository(appContext)

    /** The engine that will be used when the user has not forced one, for display purposes. */
    fun effectiveEngine(languages: List<OcrLanguage>, mode: EngineMode): EngineMode {
        val usable = languages.ifEmpty { listOf(OcrLanguage.ENG) }
        return when (mode) {
            EngineMode.MLKIT -> EngineMode.MLKIT
            EngineMode.TESSERACT -> EngineMode.TESSERACT
            EngineMode.AUTO -> if (usable.all { it.mlKit }) EngineMode.MLKIT else EngineMode.TESSERACT
        }
    }

    private suspend fun recognize(
        bitmap: Bitmap,
        languages: List<OcrLanguage>,
        engineId: String,
        psm: Int
    ): OcrResult {
        val usable = languages.ifEmpty { listOf(OcrLanguage.ENG) }
        val installed = usable.filter { packs.isInstalled(it) }

        return if (engineId == MLKIT) {
            val result = runCatching { mlKit.recognize(bitmap, usable, psm) }
            if (result.isSuccess) return result.getOrThrow()
            // ML Kit failed - Tesseract is the safety net when a pack for it is on disk.
            if (installed.isEmpty()) throw result.exceptionOrNull() ?: IOException("OCR failed")
            tesseract.recognize(bitmap, installed, psm)
        } else {
            if (installed.isEmpty()) throw MissingLanguagePackException(usable)
            tesseract.recognize(bitmap, installed, psm)
        }
    }

    /** Reads a page, trying several candidates and keeping the highest scoring result. */
    suspend fun recognizePage(
        imagePath: String,
        rotation: Int,
        filter: ImageFilter,
        languages: List<OcrLanguage>,
        mode: EngineMode,
        accuracy: AccuracyMode = AccuracyMode.ACCURATE,
        applyCorrections: Boolean = true
    ): PageOcr {
        val base = withContext(Dispatchers.IO) {
            ImagePreprocessor.prepare(imagePath, rotation, filter)
        } ?: throw IOException("page could not be decoded: $imagePath")

        val languageKey = languages.joinToString("+") { it.code }.ifEmpty { OcrLanguage.ENG.code }
        val candidates = adaptive.rank(languageKey, buildCandidates(languages, mode, accuracy, filter))

        var bestText = ""
        var bestResult: OcrResult? = null
        var bestBlocks: List<OcrBlock> = emptyList()
        var bestScore = -1.0
        var bestCandidate: OcrCandidate? = null
        var passes = 0

        for (candidate in candidates) {
            if (passes >= MAX_PASSES) break
            val bitmap = withContext(Dispatchers.IO) {
                if (candidate.filter == filter) base else candidate.filter.apply(base)
            }
            val result = runCatching {
                recognize(bitmap, languages, candidate.engineId, candidate.psm)
            }.getOrNull() ?: continue
            passes++

            // Tesseract hands back right-to-left lines mirrored; put them back in reading order.
            val text = if (result.engineId == TESSERACT) {
                TextUtils.fixRtlLines(result.text)
            } else {
                result.text
            }
            val blocks = if (result.engineId == TESSERACT) {
                result.blocks.map { it.copy(text = TextUtils.fixRtlLines(it.text)) }
            } else {
                result.blocks
            }
            val score = TextQuality.scoreWithConfidence(text, result.confidence)
            if (score > bestScore) {
                bestScore = score
                bestText = text
                bestResult = result
                bestBlocks = blocks
                bestCandidate = candidate
            }

            val confident = bestResult?.confidence?.let { it >= EARLY_STOP_CONFIDENCE } ?: true
            if (accuracy == AccuracyMode.ACCURATE && bestScore >= EARLY_STOP_SCORE && confident) break
        }

        val winner = bestResult
            ?: throw IOException("no OCR candidate produced a result")
        val winningCandidate = bestCandidate ?: candidates.first()

        adaptive.recordWin(languageKey, winningCandidate.key)

        val finalText = if (applyCorrections) {
            withContext(Dispatchers.IO) { corrections.apply(languageKey, bestText) }
        } else {
            bestText
        }

        return PageOcr(
            text = finalText,
            blocks = bestBlocks,
            confidence = winner.confidence,
            engineId = winner.engineId,
            durationMs = winner.durationMs,
            filter = winningCandidate.filter,
            score = bestScore,
            passes = passes
        )
    }

    private fun buildCandidates(
        languages: List<OcrLanguage>,
        mode: EngineMode,
        accuracy: AccuracyMode,
        filter: ImageFilter
    ): List<OcrCandidate> {
        val out = mutableListOf<OcrCandidate>()
        val wantMlKit = mode != EngineMode.TESSERACT
        val wantTesseract = mode != EngineMode.MLKIT

        if (wantMlKit) {
            out += OcrCandidate(MLKIT, filter, Psm.AUTO)
            if (accuracy == AccuracyMode.ACCURATE && filter != ImageFilter.MAGIC) {
                out += OcrCandidate(MLKIT, ImageFilter.MAGIC, Psm.AUTO)
            }
        }

        if (wantTesseract) {
            out += OcrCandidate(TESSERACT, filter, Psm.AUTO)
            if (accuracy == AccuracyMode.ACCURATE) {
                out += OcrCandidate(TESSERACT, filter, Psm.SINGLE_BLOCK)
                for (extra in listOf(ImageFilter.MAGIC, ImageFilter.BLACK_WHITE)) {
                    if (extra == filter) continue
                    out += OcrCandidate(TESSERACT, extra, Psm.AUTO)
                    out += OcrCandidate(TESSERACT, extra, Psm.SINGLE_BLOCK)
                }
            }
        }

        return out
    }

    fun close() {
        mlKit.close()
        tesseract.close()
    }

    private companion object {
        const val MLKIT = "mlkit"
        const val TESSERACT = "tesseract"
        const val MAX_PASSES = 8
        const val EARLY_STOP_SCORE = 0.6
        const val EARLY_STOP_CONFIDENCE = 80
    }
}
