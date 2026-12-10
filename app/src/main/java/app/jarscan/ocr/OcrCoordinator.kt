package app.jarscan.ocr

import android.content.Context
import android.graphics.Bitmap
import java.io.IOException

/** Thrown when the chosen languages need a Tesseract pack that is not on the device yet. */
class MissingLanguagePackException(val languages: List<OcrLanguage>) :
    IOException("Missing OCR language pack: " + languages.joinToString { it.code })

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

    fun close() {
        mlKit.close()
        tesseract.close()
    }
}
