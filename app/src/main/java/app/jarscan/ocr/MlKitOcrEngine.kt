package app.jarscan.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * ML Kit text recognition v2 with the Latin model bundled inside the APK.
 *
 * This is the accurate, fast path: it needs neither Play Services nor a network connection.
 * It only reads Latin script, so anything else goes through [TesseractOcrEngine].
 */
class MlKitOcrEngine : OcrEngine {

    override val id: String = "mlkit"

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognize(bitmap: Bitmap, languages: List<OcrLanguage>): OcrResult {
        val started = System.currentTimeMillis()
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = suspendCancellableCoroutine<String> { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result.text)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
        return OcrResult(
            text = text.trim(),
            confidence = null,
            engineId = id,
            durationMs = System.currentTimeMillis() - started
        )
    }

    override fun close() {
        recognizer.close()
    }
}
