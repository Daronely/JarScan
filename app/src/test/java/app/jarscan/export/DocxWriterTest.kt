package app.jarscan.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class DocxWriterTest {

    private fun partsOf(text: String): Map<String, String> {
        val bytes = ByteArrayOutputStream().also { DocxWriter.write(text, it, "Test scan") }.toByteArray()
        val parts = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                parts[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        return parts
    }

    @Test
    fun `package contains the required ooxml parts`() {
        val parts = partsOf("hello")
        assertTrue(parts.containsKey("[Content_Types].xml"))
        assertTrue(parts.containsKey("_rels/.rels"))
        assertTrue(parts.containsKey("word/document.xml"))
        assertTrue(parts.containsKey("docProps/core.xml"))
    }

    @Test
    fun `english lines are left aligned`() {
        val document = partsOf("hello world")["word/document.xml"]!!
        assertTrue(document.contains("""<w:jc w:val="left"/>"""))
        assertFalse(document.contains("<w:bidi/>"))
        assertTrue(document.contains("hello world"))
    }

    @Test
    fun `persian lines get bidi and rtl runs`() {
        val document = partsOf("سلام دنیا")["word/document.xml"]!!
        assertTrue(document.contains("<w:bidi/>"))
        assertTrue(document.contains("""<w:jc w:val="right"/>"""))
        assertTrue(document.contains("<w:rtl/>"))
    }

    @Test
    fun `mixed documents switch direction per line`() {
        val document = partsOf("hello\nسلام")["word/document.xml"]!!
        assertTrue(document.contains("""<w:jc w:val="left"/>"""))
        assertTrue(document.contains("""<w:jc w:val="right"/>"""))
    }

    @Test
    fun `xml special characters are escaped`() {
        val document = partsOf("a < b & c > d")["word/document.xml"]!!
        assertTrue(document.contains("a &lt; b &amp; c &gt; d"))
        assertFalse(document.contains("a < b & c"))
    }

    @Test
    fun `empty lines become empty paragraphs`() {
        val document = partsOf("a\n\nb")["word/document.xml"]!!
        assertEquals(3, Regex("<w:p>").findAll(document).count())
    }

    @Test
    fun `core properties carry the title`() {
        val parts = partsOf("hello")
        assertTrue(parts["docProps/core.xml"]!!.contains("<dc:title>Test scan</dc:title>"))
    }

    @Test
    fun `escape drops control characters`() {
        assertEquals("ab", DocxWriter.escape("a\u0007b"))
    }
}
