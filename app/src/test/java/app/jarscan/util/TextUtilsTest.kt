package app.jarscan.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUtilsTest {

    @Test
    fun `persian text is detected as rtl`() {
        assertTrue(TextUtils.isRtl("سلام دنیا"))
    }

    @Test
    fun `english text is not rtl`() {
        assertFalse(TextUtils.isRtl("Hello world"))
    }

    @Test
    fun `leading punctuation and digits are skipped`() {
        assertTrue(TextUtils.isRtl("۱۲۳ - سلام"))
        assertFalse(TextUtils.isRtl("123 - hello"))
    }

    @Test
    fun `empty and symbol only text is ltr by default`() {
        assertFalse(TextUtils.isRtl(""))
        assertFalse(TextUtils.isRtl("...!?"))
    }

    @Test
    fun `stats count words lines and characters`() {
        val stats = TextUtils.stats("one two\nthree")
        assertEquals(13, stats.chars)
        assertEquals(3, stats.words)
        assertEquals(2, stats.lines)
    }

    @Test
    fun `stats of empty text are zero`() {
        val stats = TextUtils.stats("")
        assertEquals(0, stats.chars)
        assertEquals(0, stats.words)
        assertEquals(0, stats.lines)
    }

    @Test
    fun `normalize trims line ends and collapses blank runs`() {
        val raw = "first line   \n\n\n\nsecond   \n"
        assertEquals("first line\n\nsecond", TextUtils.normalizeOcrText(raw))
    }

    @Test
    fun `normalize handles windows line endings`() {
        assertEquals("a\nb", TextUtils.normalizeOcrText("a\r\nb"))
    }

    @Test
    fun `slug keeps persian letters and drops punctuation`() {
        assertEquals("سلام-دنیا", TextUtils.slug("سلام دنیا!"))
        assertEquals("hello-world", TextUtils.slug("Hello, World"))
        assertEquals("jarscan", TextUtils.slug("!!!"))
    }

    @Test
    fun `tesseract rtl lines are put back in reading order`() {
        val logical = "سلام دنیا"
        assertEquals(logical, TextUtils.fixRtlLines(logical.reversed()))
    }

    @Test
    fun `ltr lines are never touched`() {
        assertEquals("hello world", TextUtils.fixRtlLines("hello world"))
    }

    @Test
    fun `multi line text keeps its line order`() {
        val first = "سلام"
        val second = "دنیا"
        val visual = "${first.reversed()}\n${second.reversed()}"
        assertEquals("$first\n$second", TextUtils.fixRtlLines(visual))
    }

    @Test
    fun `latin phrases inside an rtl line survive`() {
        // Tesseract mirrors the RTL text but keeps embedded left-to-right runs in reading order.
        val visual = "تسا the book باتک نیا"
        assertEquals("این کتاب the book است", TextUtils.fixRtlLines(visual))
    }

    @Test
    fun `numbers inside an rtl line keep their order`() {
        val visual = "ناموت ۱۲۳ تمیق"
        assertEquals("قیمت ۱۲۳ تومان", TextUtils.fixRtlLines(visual))
    }

    @Test
    fun `empty input is safe`() {
        assertEquals("", TextUtils.fixRtlLines(""))
        assertEquals("\n", TextUtils.fixRtlLines("\n"))
    }
}
