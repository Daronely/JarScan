package app.jarscan.util

/**
 * Small, dependency-free text helpers. Everything here is pure Kotlin so it can be unit tested
 * on the JVM (see `app/src/test/java/app/jarscan/util/TextUtilsTest.kt`).
 */
object TextUtils {

    data class TextStats(val chars: Int, val words: Int, val lines: Int)

    /** True when the first "strong" character of [text] belongs to a right-to-left script. */
    fun isRtl(text: String): Boolean {
        for (ch in text) {
            if (!ch.isLetterOrDigit()) continue
            val code = ch.code
            return when (code) {
                in 0x0590..0x08FF,   // Hebrew, Arabic, Syriac, Thaana, NKo
                in 0xFB1D..0xFDFF,   // Hebrew and Arabic presentation forms A
                in 0xFE70..0xFEFF -> true // Arabic presentation forms B
                else -> false
            }
        }
        return false
    }

    fun stats(text: String): TextStats {
        val chars = text.length
        val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
        val lines = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
        return TextStats(chars, words, lines)
    }

    /**
     * Tesseract likes to emit trailing spaces and runs of empty lines. Clean those up so the
     * editor and the exported files look like a document instead of a raw dump.
     */
    fun normalizeOcrText(raw: String): String {
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .joinToString("\n") { it.trimEnd() }
        // collapse 3+ blank lines into a single blank line
        return cleaned.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /** Builds a file-name-safe slug from a scan title. */
    fun slug(text: String, fallback: String = "jarscan"): String {
        val s = text
            .lowercase()
            .replace(Regex("[^a-z0-9\\u0600-\\u06FF]+"), "-")
            .trim('-')
            .take(40)
        return if (s.isBlank()) fallback else s
    }
}
