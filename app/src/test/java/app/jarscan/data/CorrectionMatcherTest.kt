package app.jarscan.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectionMatcherTest {

    @Test
    fun `a single word fix is learned`() {
        val pairs = CorrectionMatcher.wordPairs("the quick brown fox", "the quick black fox")
        assertEquals(listOf("brown" to "black"), pairs)
    }

    @Test
    fun `several fixes are learned in order`() {
        val pairs = CorrectionMatcher.wordPairs(
            "the quick brown fox jumps",
            "the fast brown fox runs"
        )
        assertEquals(listOf("quick" to "fast", "jumps" to "runs"), pairs)
    }

    @Test
    fun `identical texts produce nothing`() {
        assertTrue(CorrectionMatcher.wordPairs("same text here", "same text here").isEmpty())
    }

    @Test
    fun `a rewritten text is ignored`() {
        val original = "one two three four five six seven eight nine ten"
        val edited = "completely different sentence with a very different length"
        assertTrue(CorrectionMatcher.wordPairs(original, edited).isEmpty())
    }

    @Test
    fun `single character tokens are ignored`() {
        val pairs = CorrectionMatcher.wordPairs("a b hello", "a c hello")
        assertTrue(pairs.isEmpty())
    }

    @Test
    fun `empty input produces nothing`() {
        assertTrue(CorrectionMatcher.wordPairs("", "text").isEmpty())
        assertTrue(CorrectionMatcher.wordPairs("text", "").isEmpty())
    }

    @Test
    fun `corrections replace whole words only`() {
        val map = mapOf("teh" to "the")
        assertEquals("the cat", CorrectionMatcher.applyMap("teh cat", map))
        // "tehcat" must not be touched.
        assertEquals("tehcat", CorrectionMatcher.applyMap("tehcat", map))
        // punctuation next to the word is preserved.
        assertEquals("the, cat", CorrectionMatcher.applyMap("teh, cat", map))
    }

    @Test
    fun `an empty map leaves the text alone`() {
        assertEquals("unchanged text", CorrectionMatcher.applyMap("unchanged text", emptyMap()))
    }

    @Test
    fun `newlines and spacing survive`() {
        val map = mapOf("wrold" to "world")
        val result = CorrectionMatcher.applyMap("hello wrold\nsecond wrold line", map)
        assertEquals("hello world\nsecond world line", result)
    }
}
