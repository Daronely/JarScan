package app.jarscan.ocr

import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Tesseract 5 (LSTM) through the Tesseract4Android JNI bridge.
 *
 * This is the engine that reads Persian, Arabic and every other script ML Kit cannot handle.
 * The native API is not thread safe, so every call is serialised behind a mutex.
 */
class TesseractOcrEngine(private val dataPath: String) : OcrEngine {

    override val id: String = "tesseract"

    private var api: TessBaseAPI? = null
    private var currentSpec: String? = null
    private val mutex = Mutex()

    override suspend fun recognize(
        bitmap: Bitmap,
        languages: List<OcrLanguage>,
        psm: Int
    ): OcrResult =
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val started = System.currentTimeMillis()
                val spec = languages.map { it.code }.distinct().sorted().joinToString("+")
                val tess = api ?: TessBaseAPI().also { api = it }

                if (currentSpec != spec) {
                    val initialised = runCatching { tess.init(dataPath, spec) }.getOrDefault(false)
                    if (!initialised) {
                        tess.recycle()
                        api = null
                        currentSpec = null
                        throw IOException("Tesseract could not load language pack(s): $spec")
                    }
                    currentSpec = spec
                }

                tess.setPageSegMode(psm)
                tess.setImage(bitmap)
                val text = tess.getUTF8Text()
                val blocks = readBlocks(tess, bitmap)
                val confidence = tess.meanConfidence()
                tess.clear()

                OcrResult(
                    text = text.trim(),
                    blocks = blocks,
                    confidence = confidence.takeIf { it in 0..100 },
                    engineId = id,
                    durationMs = System.currentTimeMillis() - started
                )
            }
        }

    /** Walks the recognised lines and records where each one sits on the page. */
    private fun readBlocks(tess: TessBaseAPI, bitmap: Bitmap): List<OcrBlock> {
        val blocks = mutableListOf<OcrBlock>()
        val width = bitmap.width.toFloat().coerceAtLeast(1f)
        val height = bitmap.height.toFloat().coerceAtLeast(1f)
        val iterator = runCatching { tess.resultIterator }.getOrNull() ?: return blocks
        try {
            iterator.begin()
            do {
                val line = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                if (!line.isNullOrBlank() && rect != null && rect.width() > 0 && rect.height() > 0) {
                    blocks += OcrBlock(
                        text = line.trim(),
                        left = rect.left / width,
                        top = rect.top / height,
                        right = rect.right / width,
                        bottom = rect.bottom / height
                    )
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
        } catch (e: Exception) {
            // Overlay boxes are a nice-to-have; never let them break recognition.
            return blocks
        } finally {
            runCatching { iterator.delete() }
        }
        return blocks
    }

    override fun close() {
        api?.recycle()
        api = null
        currentSpec = null
    }
}
