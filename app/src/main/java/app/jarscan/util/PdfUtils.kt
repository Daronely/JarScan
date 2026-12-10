package app.jarscan.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** Renders every page of a PDF into JPEG files inside the page cache. */
object PdfUtils {

    private const val MAX_DIMENSION = 2400

    fun renderPages(context: Context, uri: Uri): List<File> {
        val out = mutableListOf<File>()
        val descriptor: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalArgumentException("cannot open pdf")
        var renderer: PdfRenderer? = null
        try {
            renderer = PdfRenderer(descriptor)
            for (index in 0 until renderer.pageCount) {
                val page = renderer.openPage(index)
                try {
                    val scale = MAX_DIMENSION.toFloat() / maxOf(page.width, page.height)
                    val width = (page.width * scale).toInt().coerceAtLeast(1)
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    // PDF pages are transparent by default; OCR needs a white sheet.
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val file = FileUtils.newPageFile(context)
                    file.outputStream().use { stream ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                    }
                    bitmap.recycle()
                    out += file
                } finally {
                    page.close()
                }
            }
        } finally {
            renderer?.close()
            descriptor.close()
        }
        return out
    }
}
