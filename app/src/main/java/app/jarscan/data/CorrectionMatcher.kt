package app.jarscan.data

import kotlin.math.min

/**
 * Pure word-level diff used by [CorrectionRepository] to learn from user edits.
 * Kept free of Android types so it can be unit tested.
 */
object CorrectionMatcher {

    private const val MIN_WORD = 2
    private const val MAX_WORD = 40

    /**
     * Returns the (original, edited) word pairs of a text the user corrected.
     *
     * The result is empty when the edit changed the structure of the text (a different number of
     * words beyond a small tolerance) or when either side is too short or too long to be a word.
     */
    fun wordPairs(original: String, edited: String): List<Pair<String, String>> {
        val before = tokenize(original)
        val after = tokenize(edited)
        if (before.isEmpty() || after.isEmpty()) return emptyList()
        // A different number of words means the user rewrote the text: nothing to learn, and
        // pairing by index would be guesswork.
        if (before.size != after.size) return emptyList()

        val size = min(before.size, after.size)
        val pairs = mutableListOf<Pair<String, String>>()
        for (i in 0 until size) {
            val from = before[i]
            val to = after[i]
            if (from == to) continue
            if (from.length !in MIN_WORD..MAX_WORD || to.length !in MIN_WORD..MAX_WORD) continue
            pairs += from to to
        }
        return pairs
    }

    fun tokenize(text: String): List<String> =
        text.split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** Applies a correction map to a text, replacing whole words only. */
    fun applyMap(text: String, corrections: Map<String, String>): String {
        if (corrections.isEmpty()) return text
        // Word tokens only, so punctuation and spacing around a corrected word survive.
        return Regex("[\\p{L}\\p{N}_]+").replace(text) { match -> corrections[match.value] ?: match.value }
    }
}
