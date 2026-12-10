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

    override suspend fun recognize(bitmap: Bitmap, languages: List<OcrLanguage>): OcrResult =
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
                    tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                    currentSpec = spec
                }

                tess.setImage(bitmap)
                val text = tess.getUTF8Text()
                val confidence = tess.meanConfidence()
                tess.clear()

                OcrResult(
                    text = text.trim(),
                    confidence = confidence.takeIf { it in 0..100 },
                    engineId = id,
                    durationMs = System.currentTimeMillis() - started
                )
            }
        }

    override fun close() {
        api?.recycle()
        api = null
        currentSpec = null
    }
}
