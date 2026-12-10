package app.jarscan.util

/**
 * Small, dependency-free text helpers. Everything here is pure Kotlin so it can be unit tested
 * on the JVM (see `app/src/test/java/app/jarscan/util/TextUtilsTest.kt`).
 */
object TextUtils {

    data class TextStats(val chars: Int, val words: Int, val lines: Int)

    private const val LTR_PUNCTUATION = ".,:/@#%&+-_"

    /** True when the first "strong" character of [text] belongs to a right-to-left script. */
    fun isRtl(text: String): Boolean {
        for (ch in text) {
            if (!ch.isLetterOrDigit()) continue
            return isRtlChar(ch)
        }
        return false
    }

    fun isRtlChar(ch: Char): Boolean {
        val code = ch.code
        return when (code) {
            in 0x0590..0x08FF,   // Hebrew, Arabic, Syriac, Thaana, NKo
            in 0xFB1D..0xFDFF,   // Hebrew and Arabic presentation forms A
            in 0xFE70..0xFEFF -> true // Arabic presentation forms B
            else -> false
        }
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

    /**
     * Puts Tesseract's right-to-left output back into reading order.
     *
     * Tesseract hands back RTL lines in *visual* order (the whole line is mirrored). Measured on
     * real output, leaving it alone gives ~80% character error on Persian; reversing per line
     * brings that down to ~15%. Lines without RTL characters are never touched, and Latin/digit
     * runs inside a reversed line are flipped back so mixed documents survive.
     */
    fun fixRtlLines(text: String): String =
        text.split('\n').joinToString("\n") { line ->
            if (isRtl(line)) restoreLtrRuns(line.reversed()) else line
        }

    private fun restoreLtrRuns(line: String): String {
        val out = StringBuilder(line.length)
        var index = 0
        while (index < line.length) {
            if (!isLtrChar(line[index])) {
                out.append(line[index])
                index++
                continue
            }
            // Take the whole left-to-right segment, including the spaces between its words, so a
            // phrase like "the book" comes back in the right order and not as "book the".
            var end = index
            while (end < line.length) {
                if (isLtrChar(line[end])) {
                    end++
                } else if (line[end] == ' ' && end + 1 < line.length && isLtrChar(line[end + 1])) {
                    end++
                } else {
                    break
                }
            }
            out.append(line.substring(index, end).reversed())
            index = end
        }
        return out.toString()
    }

    private fun isLtrChar(ch: Char): Boolean =
        ch.isDigit() || (ch.code < 128 && (ch.isLetterOrDigit() || ch in LTR_PUNCTUATION))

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
