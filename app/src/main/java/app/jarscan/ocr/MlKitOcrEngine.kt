package app.jarscan.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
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

    override suspend fun recognize(
        bitmap: Bitmap,
        languages: List<OcrLanguage>,
        psm: Int
    ): OcrResult {
        val started = System.currentTimeMillis()
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = suspendCancellableCoroutine<Text> { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { text ->
                    if (continuation.isActive) continuation.resume(text)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

        val width = bitmap.width.toFloat().coerceAtLeast(1f)
        val height = bitmap.height.toFloat().coerceAtLeast(1f)
        val blocks = mutableListOf<OcrBlock>()
        for (block in result.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                if (line.text.isBlank()) continue
                blocks += OcrBlock(
                    text = line.text,
                    left = box.left / width,
                    top = box.top / height,
                    right = box.right / width,
                    bottom = box.bottom / height
                )
            }
        }

        return OcrResult(
            text = result.text.trim(),
            blocks = blocks,
            confidence = null,
            engineId = id,
            durationMs = System.currentTimeMillis() - started
        )
    }

    override fun close() {
        recognizer.close()
    }
}
