package com.t9mini.browser.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Raw SQLiteOpenHelper for zero-overhead persistence of Speed Dial, Bookmarks, and History.
 */
class BrowserDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE speed_dial (
                slot INTEGER PRIMARY KEY,
                title TEXT NOT NULL,
                url TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL UNIQUE,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                visited_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createDownloadsTable(db)
        seedDefaultSpeedDial(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createDownloadsTable(db)
        }
    }

    private fun createDownloadsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                system_download_id INTEGER NOT NULL,
                file_name TEXT NOT NULL,
                url TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun seedDefaultSpeedDial(db: SQLiteDatabase) {
        val defaults = listOf(
            SpeedDialItem(1, "DDG Lite", "https://lite.duckduckgo.com/lite/"),
            SpeedDialItem(2, "Wikipedia", "https://en.m.wikipedia.org/"),
            SpeedDialItem(3, "Hacker News", "https://news.ycombinator.com/"),
            SpeedDialItem(4, "FrogFind", "http://frogfind.com/"),
            SpeedDialItem(5, "CNN Lite", "https://lite.cnn.com/"),
            SpeedDialItem(6, "GitHub", "https://github.com/")
        )
        for (item in defaults) {
            val cv = ContentValues().apply {
                put("slot", item.slot)
                put("title", item.title)
                put("url", item.url)
            }
            db.insert("speed_dial", null, cv)
        }
    }

    // --- Speed Dial ---
    fun getSpeedDialItems(): List<SpeedDialItem> {
        val result = ArrayList<SpeedDialItem>()
        readableDatabase.rawQuery("SELECT slot, title, url FROM speed_dial ORDER BY slot ASC", null).use { c ->
            while (c.moveToNext()) {
                result.add(SpeedDialItem(c.getInt(0), c.getString(1), c.getString(2)))
            }
        }
        return result
    }

    fun upsertSpeedDial(slot: Int, title: String, url: String) {
        val cv = ContentValues().apply {
            put("slot", slot)
            put("title", title)
            put("url", url)
        }
        writableDatabase.insertWithOnConflict("speed_dial", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteSpeedDial(slot: Int) {
        writableDatabase.delete("speed_dial", "slot = ?", arrayOf(slot.toString()))
    }

    // --- Bookmarks ---
    fun getBookmarks(): List<BookmarkItem> {
        val result = ArrayList<BookmarkItem>()
        readableDatabase.rawQuery(
            "SELECT id, title, url, created_at FROM bookmarks ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(BookmarkItem(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return result
    }

    fun addBookmark(title: String, url: String) {
        val cv = ContentValues().apply {
            put("title", title.ifBlank { url })
            put("url", url)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("bookmarks", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteBookmark(id: Long) {
        writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
    }

    // --- History ---
    fun recordHistory(title: String, url: String) {
        if (url.startsWith("t9mini://") || url == "about:blank") return
        val db = writableDatabase
        db.delete("history", "url = ?", arrayOf(url))
        val cv = ContentValues().apply {
            put("title", title.ifBlank { url })
            put("url", url)
            put("visited_at", System.currentTimeMillis())
        }
        db.insert("history", null, cv)
        // Keep history lean (max 200 rows)
        db.execSQL(
            "DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visited_at DESC LIMIT 200)"
        )
    }

    fun getHistory(limit: Int = 60): List<HistoryItem> {
        val result = ArrayList<HistoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, title, url, visited_at FROM history ORDER BY visited_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(HistoryItem(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return result
    }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
    }

    // --- Downloads ---
    fun recordDownload(systemDownloadId: Long, fileName: String, url: String, mimeType: String) {
        val cv = ContentValues().apply {
            put("system_download_id", systemDownloadId)
            put("file_name", fileName)
            put("url", url)
            put("mime_type", mimeType)
            put("created_at", System.currentTimeMillis())
        }
        writableDatabase.insert("downloads", null, cv)
        writableDatabase.execSQL(
            "DELETE FROM downloads WHERE id NOT IN (SELECT id FROM downloads ORDER BY created_at DESC LIMIT 100)"
        )
    }

    fun getDownloads(limit: Int = 50): List<DownloadItem> {
        val result = ArrayList<DownloadItem>()
        readableDatabase.rawQuery(
            "SELECT id, system_download_id, file_name, url, mime_type, created_at FROM downloads ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    DownloadItem(
                        id = c.getLong(0),
                        systemDownloadId = c.getLong(1),
                        fileName = c.getString(2),
                        url = c.getString(3),
                        mimeType = c.getString(4),
                        createdAt = c.getLong(5)
                    )
                )
            }
        }
        return result
    }

    fun deleteDownload(id: Long) {
        writableDatabase.delete("downloads", "id = ?", arrayOf(id.toString()))
    }

    fun searchSuggestions(query: String, limit: Int = 6): List<Pair<String, String>> {
        val q = "%${query.trim()}%"
        val seen = LinkedHashSet<String>()
        val results = ArrayList<Pair<String, String>>()

        readableDatabase.rawQuery(
            "SELECT title, url FROM bookmarks WHERE title LIKE ? OR url LIKE ? LIMIT ?",
            arrayOf(q, q, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.getString(1)
                if (seen.add(url)) results.add(c.getString(0) to url)
            }
        }

        if (results.size < limit) {
            readableDatabase.rawQuery(
                "SELECT title, url FROM history WHERE title LIKE ? OR url LIKE ? ORDER BY visited_at DESC LIMIT ?",
                arrayOf(q, q, limit.toString())
            ).use { c ->
                while (c.moveToNext() && results.size < limit) {
                    val url = c.getString(1)
                    if (seen.add(url)) results.add(c.getString(0) to url)
                }
            }
        }
        return results
    }

    companion object {
        private const val DB_NAME = "t9mini.db"
        private const val DB_VERSION = 2
    }
}
