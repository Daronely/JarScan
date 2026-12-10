package app.jarscan.export

import java.io.OutputStream

/** Plain UTF-8 text export. */
object TxtWriter {

    private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    /**
     * A byte order mark is written first so that Windows editors (Notepad, Word) detect UTF-8
     * instead of mangling Persian text into mojibake.
     */
    fun write(text: String, out: OutputStream) {
        out.write(BOM)
        out.write(text.toByteArray(Charsets.UTF_8))
        out.flush()
    }
}
