package app.jarscan.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Plain SQLite storage for scan history - no ORM, no migration headaches. */
class ScanRepository(context: Context) {

    private val helper = object : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    text TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    languages TEXT NOT NULL,
                    engine TEXT NOT NULL,
                    page_count INTEGER NOT NULL,
                    confidence INTEGER,
                    duration_ms INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX idx_scans_created_at ON $TABLE (created_at DESC)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS $TABLE")
            onCreate(db)
        }
    }

    fun insert(scan: Scan): Long {
        val values = ContentValues().apply {
            put("title", scan.title)
            put("text", scan.text)
            put("created_at", scan.createdAt)
            put("languages", scan.languages)
            put("engine", scan.engine)
            put("page_count", scan.pageCount)
            if (scan.confidence == null) putNull("confidence") else put("confidence", scan.confidence)
            put("duration_ms", scan.durationMs)
        }
        return helper.writableDatabase.insert(TABLE, null, values)
    }

    fun updateText(id: Long, text: String) {
        val values = ContentValues().apply { put("text", text) }
        helper.writableDatabase.update(TABLE, values, "id = ?", arrayOf(id.toString()))
    }

    fun recent(limit: Int = 5): List<Scan> = query("ORDER BY created_at DESC LIMIT $limit")

    fun all(): List<Scan> = query("ORDER BY created_at DESC")

    fun byId(id: Long): Scan? = query("WHERE id = $id").firstOrNull()

    fun delete(id: Long) {
        helper.writableDatabase.delete(TABLE, "id = ?", arrayOf(id.toString()))
    }

    fun clear() {
        helper.writableDatabase.delete(TABLE, null, null)
    }

    private fun query(suffix: String): List<Scan> {
        val out = mutableListOf<Scan>()
        helper.readableDatabase.rawQuery(
            "SELECT id, title, text, created_at, languages, engine, page_count, confidence, duration_ms FROM $TABLE $suffix",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                out += Scan(
                    id = cursor.getLong(0),
                    title = cursor.getString(1),
                    text = cursor.getString(2),
                    createdAt = cursor.getLong(3),
                    languages = cursor.getString(4),
                    engine = cursor.getString(5),
                    pageCount = cursor.getInt(6),
                    confidence = if (cursor.isNull(7)) null else cursor.getInt(7),
                    durationMs = cursor.getLong(8)
                )
            }
        }
        return out
    }

    private companion object {
        const val DB_NAME = "jarscan.db"
        const val DB_VERSION = 1
        const val TABLE = "scans"
    }
}
