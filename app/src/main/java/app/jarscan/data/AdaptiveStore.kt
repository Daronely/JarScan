package app.jarscan.data

import android.content.Context
import app.jarscan.ocr.OcrCandidate

/**
 * On-device learning, part 1: remember which OCR candidate usually wins.
 *
 * Every time a page is read, the winning candidate (engine + clean-up filter + layout mode) is
 * counted per language set. On the next page the candidates are tried in that order, so the app
 * stops wasting passes on combinations that never win for this user and their documents.
 */
class AdaptiveStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun recordWin(languageKey: String, candidateKey: String) {
        val counts = load()
        val key = "$languageKey|$candidateKey"
        counts[key] = (counts[key] ?: 0) + 1
        save(prune(counts))
    }

    /** Stable sort: candidates with no history keep their original order. */
    fun rank(languageKey: String, candidates: List<OcrCandidate>): List<OcrCandidate> {
        val counts = load()
        return candidates.sortedByDescending { counts["$languageKey|${it.key}"] ?: 0 }
    }

    fun wins(languageKey: String, candidateKey: String): Int = load()["$languageKey|$candidateKey"] ?: 0

    fun size(): Int = load().size

    fun clear() {
        prefs.edit().remove(KEY_COUNTS).apply()
    }

    private fun load(): MutableMap<String, Int> {
        val raw = prefs.getString(KEY_COUNTS, "").orEmpty()
        val out = mutableMapOf<String, Int>()
        if (raw.isBlank()) return out
        for (entry in raw.split(';')) {
            val separator = entry.lastIndexOf('=')
            if (separator <= 0) continue
            val count = entry.substring(separator + 1).toIntOrNull() ?: continue
            out[entry.substring(0, separator)] = count
        }
        return out
    }

    private fun save(counts: Map<String, Int>) {
        val encoded = counts.entries.joinToString(";") { "${it.key}=${it.value}" }
        prefs.edit().putString(KEY_COUNTS, encoded).apply()
    }

    private fun prune(counts: Map<String, Int>): Map<String, Int> {
        if (counts.size <= MAX_ENTRIES) return counts
        return counts.entries
            .sortedByDescending { it.value }
            .take(MAX_ENTRIES)
            .associate { it.key to it.value }
    }

    private companion object {
        const val NAME = "jarscan_adaptive"
        const val KEY_COUNTS = "candidate_wins"
        const val MAX_ENTRIES = 120
    }
}
