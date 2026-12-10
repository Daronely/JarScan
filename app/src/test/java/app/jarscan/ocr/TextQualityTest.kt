package app.jarscan.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextQualityTest {

    private val cleanEnglish = """
        The quick brown fox jumps over the lazy dog.
        Document scanning should work without a network connection.
        Optical character recognition converts images into text.
    """.trimIndent()

    // Real Tesseract output on a synthetic Persian photo (character error ~13%).
    private val goodPersian = "اپ‌ن بک متن آزمایش‌ی ررا‌ی سنج‌ش دق‌ت تشخب‌ص حروف اس‌تب\n" +
        "اسکین اسناد داید ددو‌ن اتصال ره ابذترن‌ت کار کند\n" +
        "هر صفح۹ رو‌ی همین دسنگام برداز‌ش می شود."

    // The same page read with a worse layout mode (character error ~31%).
    private val badPersian = "اسکن اسناد باید ددو‌ن اتصال +۵ ایذترن‌ت کار کند\n" +
        "دُشخب‌ص نویس ذور‌ی دصویر را ٩ من دیدی‌ل می کند\n" +
        "هر صفح ٩۹ رو‌ی همین دسنگام درداز‌ش ۸ی شود."

    @Test
    fun `empty text scores zero`() {
        assertEquals(0.0, TextQuality.score(""), 0.0001)
        assertEquals(0.0, TextQuality.score("   \n  "), 0.0001)
    }

    @Test
    fun `pure noise scores almost nothing`() {
        val noise = "| ~ ^ ` ||| ~~~ ^^^ \\\\ //  ##"
        assertTrue("noise scored ${TextQuality.score(noise)}", TextQuality.score(noise) < 0.05)
    }

    @Test
    fun `clean prose scores well`() {
        assertTrue("score was ${TextQuality.score(cleanEnglish)}", TextQuality.score(cleanEnglish) >= 0.45)
    }

    @Test
    fun `longer clean text beats a short fragment`() {
        assertTrue(TextQuality.score(cleanEnglish) > TextQuality.score("hello world"))
    }

    @Test
    fun `fragmented words are penalised`() {
        val fragmented = "The qui ck br own fox jum ps ov er the la zy dog.\n" +
            "Doc ument scan ning sho uld wo rk."
        assertTrue(TextQuality.score(fragmented) < TextQuality.score(cleanEnglish))
    }

    @Test
    fun `repeated identical lines are penalised`() {
        val repeated = (1..6).joinToString("\n") { "the same line over and over" }
        val varied = (1..6).joinToString("\n") { "line number $it has different words in it" }
        assertTrue(TextQuality.score(repeated) < TextQuality.score(varied))
    }

    @Test
    fun `long character runs are penalised`() {
        val runs = "aaaaaaa bbbbbbb ccccccc " + cleanEnglish
        assertTrue(TextQuality.score(runs) < TextQuality.score(cleanEnglish))
    }

    @Test
    fun `the better persian read wins`() {
        val good = TextQuality.score(goodPersian)
        val bad = TextQuality.score(badPersian)
        assertTrue("good=$good bad=$bad", good > bad)
    }

    @Test
    fun `confidence nudges but does not dominate`() {
        val confident = TextQuality.scoreWithConfidence(cleanEnglish, 95)
        val unsure = TextQuality.scoreWithConfidence(cleanEnglish, 30)
        val unknown = TextQuality.scoreWithConfidence(cleanEnglish, null)
        assertTrue(confident > unsure)
        // A missing confidence must not penalise the result.
        assertEquals(TextQuality.score(cleanEnglish), unknown, 0.0001)
        // Even a very confident page of noise stays below real text.
        val noise = "| ~ ^ ` ||| ~~~ ^^^"
        assertTrue(TextQuality.scoreWithConfidence(noise, 100) < TextQuality.score(cleanEnglish))
    }

    @Test
    fun `stats count what matters`() {
        val stats = TextQuality.stats("hello world\n\n42 ~")
        assertEquals(12, stats.meaningful) // hello world + 42
        assertEquals(1, stats.garbage)     // ~
        assertEquals(4, stats.tokens)
        assertEquals(3, stats.words)       // hello, world, 42
        assertEquals(2, stats.lines)
        assertEquals(2, stats.uniqueLines)
    }
}
