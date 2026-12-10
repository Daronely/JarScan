package app.jarscan.ocr

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Owns the on-disk `tessdata` directory.
 *
 * Tesseract cannot read traineddata straight from the APK, so the bundled packs are copied to
 * `filesDir/tesseract/tessdata` on first launch. Extra packs are downloaded there directly, which
 * means they are used offline from then on.
 */
class LanguagePackManager(private val context: Context) {

    /** Tesseract wants the *parent* of `tessdata`. */
    val dataPath: String = File(context.filesDir, "tesseract").absolutePath

    private val tessDataDir: File = File(dataPath, "tessdata").apply { mkdirs() }

    fun fileFor(language: OcrLanguage): File = File(tessDataDir, language.trainedDataFileName)

    fun isInstalled(language: OcrLanguage): Boolean = fileFor(language).let { it.exists() && it.length() > 1024 }

    fun installedLanguages(): List<OcrLanguage> = OcrLanguage.entries.filter(::isInstalled)

    /** Copies the packs that ship inside the APK. Safe to call on every launch. */
    suspend fun ensureBundled() = withContext(Dispatchers.IO) {
        for (language in OcrLanguage.entries.filter { it.bundled }) {
            val target = fileFor(language)
            if (target.exists() && target.length() > 1024) continue
            val assetName = "tessdata/${language.trainedDataFileName}"
            val temp = File(tessDataDir, "${language.trainedDataFileName}.tmp")
            try {
                context.assets.open(assetName).use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
            } catch (e: IOException) {
                temp.delete()
            }
        }
    }

    /** Downloads one pack. [onProgress] reports 0..100 on the calling coroutine. */
    suspend fun download(language: OcrLanguage, onProgress: (Int) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            val target = fileFor(language)
            val temp = File(tessDataDir, "${language.trainedDataFileName}.part")
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(language.downloadUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                }
                if (connection.responseCode !in 200..299) {
                    return@withContext Result.failure(IOException("HTTP ${connection.responseCode}"))
                }
                val total = connection.contentLengthLong
                var done = 0L
                var lastReported = -1
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != lastReported) {
                                    lastReported = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                }
                if (temp.length() < 1024) {
                    temp.delete()
                    return@withContext Result.failure(IOException("downloaded file is empty"))
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                Result.success(target)
            } catch (e: Exception) {
                temp.delete()
                Result.failure(e)
            } finally {
                connection?.disconnect()
            }
        }

    fun delete(language: OcrLanguage): Boolean {
        if (language.bundled) return false
        return fileFor(language).delete()
    }
}
