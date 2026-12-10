package app.jarscan.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Copying and naming helpers for the page images we keep in the app cache. */
object FileUtils {

    fun pagesDir(context: Context): File =
        File(context.cacheDir, "pages").apply { mkdirs() }

    fun newPageFile(context: Context): File =
        File(pagesDir(context), "page_${System.currentTimeMillis()}_${(0..9999).random()}.jpg")

    /** Copies a content:// (or file://) uri into the page cache. Returns null on failure. */
    fun copyToPages(context: Context, uri: Uri): File? = runCatching {
        val target = newPageFile(context)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        target
    }.getOrNull()

    fun mimeType(context: Context, uri: Uri): String? =
        runCatching { context.contentResolver.getType(uri) }.getOrNull()

    fun displayName(context: Context, uri: Uri): String {
        val fromResolver = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
        return fromResolver ?: uri.lastPathSegment ?: "file"
    }

    fun isPdf(context: Context, uri: Uri): Boolean {
        val mime = mimeType(context, uri)
        if (mime == "application/pdf") return true
        return displayName(context, uri).endsWith(".pdf", ignoreCase = true)
    }
}
