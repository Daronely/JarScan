package app.jarscan.export

import app.jarscan.util.TextUtils
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal Office Open XML (.docx) writer.
 *
 * A .docx is just a zip with a handful of XML parts, so writing one by hand keeps the app free of
 * a 10 MB document library. Paragraph direction is chosen per line, which is what makes mixed
 * Persian/English scans come out readable in Word.
 */
object DocxWriter {

    fun write(text: String, out: OutputStream, title: String = "JarScan scan") {
        val zip: ZipOutputStream = ZipOutputStream(out)
        try {
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(CONTENT_TYPES.toByteArray(Charsets.UTF_8))

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(RELATIONSHIPS.toByteArray(Charsets.UTF_8))

            zip.putNextEntry(ZipEntry("docProps/core.xml"))
            zip.write(coreXml(title).toByteArray(Charsets.UTF_8))

            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml(text).toByteArray(Charsets.UTF_8))
        } finally {
            zip.close()
        }
    }

    fun documentXml(text: String): String {
        val paragraphs = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .joinToString("") { line -> paragraphXml(line) }

        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")
            append(paragraphs)
            append(
                """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""" +
                    """<w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>"""
            )
            append("</w:body></w:document>")
        }
    }

    private fun paragraphXml(line: String): String {
        val rtl = TextUtils.isRtl(line)
        val direction = if (rtl) {
            """<w:pPr><w:bidi/><w:jc w:val="right"/></w:pPr>"""
        } else {
            """<w:pPr><w:jc w:val="left"/></w:pPr>"""
        }
        val runProperties = buildString {
            append("""<w:rPr><w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/>""")
            append("""<w:sz w:val="24"/><w:szCs w:val="24"/>""")
            if (rtl) append("<w:rtl/>")
            append("</w:rPr>")
        }
        return """<w:p>$direction<w:r>$runProperties<w:t xml:space="preserve">${escape(line)}</w:t></w:r></w:p>"""
    }

    private fun coreXml(title: String): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .format(Date())
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" """ +
            """xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" """ +
            """xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
            """<dc:title>${escape(title)}</dc:title><dc:creator>JarScan</dc:creator>""" +
            """<dcterms:created xsi:type="dcterms:W3CDTF">$timestamp</dcterms:created>""" +
            """</cp:coreProperties>"""
    }

    internal fun escape(text: String): String {
        val builder = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                '&' -> builder.append("&amp;")
                '<' -> builder.append("&lt;")
                '>' -> builder.append("&gt;")
                '"' -> builder.append("&quot;")
                '\'' -> builder.append("&apos;")
                '\t' -> builder.append("&#9;")
                else -> if (ch.code >= 0x20 || ch == '\n') builder.append(ch)
            }
        }
        return builder.toString()
    }

    private val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
        """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
        """<Default Extension="xml" ContentType="application/xml"/>""" +
        """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
        """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""" +
        """</Types>"""

    private val RELATIONSHIPS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
        """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
        """</Relationships>"""
}
