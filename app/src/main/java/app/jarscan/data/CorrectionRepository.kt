package app.jarscan.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
/**
 * On-device learning, part 2: learn from the corrections the user makes.
 *
 * When the text of a scan is edited before it is saved, the original and the edited version are
 * compared word by word. A word that was changed becomes a candidate correction; once the same
 * fix has been seen [MIN_COUNT] times it is applied automatically to later scans.
 *
 * Deliberately conservative: a one-off edit never changes anything, structural rewrites are
 * ignored entirely, and the store is bounded.
 */
class CorrectionRepository(context: Context) {

    private val helper = object : SQLiteOpenHelper(
        context.applicationContext,
        DB_NAME,
        null,
        DB_VERSION
    ) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE $TABLE (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    langs TEXT NOT NULL,
                    original TEXT NOT NULL,
                    replacement TEXT NOT NULL,
                    count INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL,
                    UNIQUE (langs, original, replacement)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX idx_corrections_langs ON $TABLE (langs, count DESC)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS $TABLE")
            onCreate(db)
        }
    }

    /** Compares [original] with [edited] and remembers the word level fixes. */
    fun learn(languageKey: String, original: String, edited: String) {
        val pairs = CorrectionMatcher.wordPairs(original, edited)
        if (pairs.isEmpty()) return
        val db = helper.writableDatabase
        for ((from, to) in pairs) {
            upsert(db, languageKey, from, to)
        }
        prune(db)
    }

    /** Applies the corrections that have been seen often enough. */
    fun apply(languageKey: String, text: String): String =
        CorrectionMatcher.applyMap(text, loadMap(languageKey))

    fun count(): Int = helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { cursor ->
        if (cursor.moveToFirst()) cursor.getInt(0) else 0
    }

    fun clear() {
        helper.writableDatabase.delete(TABLE, null, null)
    }

    private fun upsert(db: SQLiteDatabase, languageKey: String, from: String, to: String) {
        val now = System.currentTimeMillis()
        val updated = db.compileStatement(
            "UPDATE $TABLE SET count = count + 1, updated_at = ? WHERE langs = ? AND original = ? AND replacement = ?"
        ).apply {
            bindLong(1, now)
            bindString(2, languageKey)
            bindString(3, from)
            bindString(4, to)
        }.executeUpdateDelete()

        if (updated == 0) {
            val values = ContentValues().apply {
                put("langs", languageKey)
                put("original", from)
                put("replacement", to)
                put("count", 1)
                put("updated_at", now)
            }
            db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    private fun loadMap(languageKey: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        helper.readableDatabase.rawQuery(
            "SELECT original, replacement FROM $TABLE WHERE langs = ? AND count >= ? ORDER BY count DESC",
            arrayOf(languageKey, MIN_COUNT.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                // Highest count first, so the first entry for a word wins.
                out.putIfAbsent(cursor.getString(0), cursor.getString(1))
            }
        }
        return out
    }

    private fun prune(db: SQLiteDatabase) {
        db.execSQL(
            """
            DELETE FROM $TABLE WHERE id NOT IN (
                SELECT id FROM $TABLE ORDER BY updated_at DESC LIMIT $MAX_ROWS
            )
            """.trimIndent()
        )
    }

    private companion object {
        const val DB_NAME = "jarscan_corrections.db"
        const val DB_VERSION = 1
        const val TABLE = "corrections"
        const val MIN_COUNT = 2
        const val MAX_ROWS = 4000
    }
}
