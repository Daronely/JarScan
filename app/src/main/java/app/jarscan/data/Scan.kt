package app.jarscan.data

/** One saved scan. [text] is the user-editable result, everything else is metadata. */
data class Scan(
    val id: Long = 0L,
    val title: String,
    val text: String,
    val createdAt: Long,
    val languages: String,
    val engine: String,
    val pageCount: Int,
    val confidence: Int?,
    val durationMs: Long
)
