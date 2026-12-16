package dev.finall.signaldigest.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.finall.signaldigest.model.CaptureEntity
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.CaptureStatus
import dev.finall.signaldigest.model.DailyDigest
import dev.finall.signaldigest.model.SourceCategory
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Native SQLite + FTS5 storage helper without KSP/annotation processor dependencies.
 */
class DigestDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS captures (
                id TEXT PRIMARY KEY,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                digest_date TEXT NOT NULL,
                source_package TEXT NOT NULL,
                source_app_label TEXT NOT NULL,
                source_category TEXT NOT NULL,
                raw_text TEXT NOT NULL,
                extracted_urls TEXT NOT NULL,
                screenshot_paths TEXT NOT NULL,
                fetched_context TEXT NOT NULL,
                status TEXT NOT NULL,
                title TEXT NOT NULL,
                summary_one_liner TEXT NOT NULL,
                key_points TEXT NOT NULL,
                caveats TEXT NOT NULL,
                entities TEXT NOT NULL,
                tags TEXT NOT NULL,
                ai_model TEXT NOT NULL,
                ai_error TEXT NOT NULL,
                is_read INTEGER NOT NULL DEFAULT 0,
                is_starred INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_captures_created ON captures(created_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_captures_date ON captures(digest_date)")

        tryCreateFtsTable(db)

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS daily_digests (
                date_key TEXT PRIMARY KEY,
                generated_at INTEGER NOT NULL,
                markdown_content TEXT NOT NULL,
                item_count INTEGER NOT NULL,
                source_ids TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema v1 initial version.
    }

    fun upsertCapture(item: CaptureItem) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("id", item.id)
                put("created_at", item.createdAt)
                put("updated_at", item.updatedAt)
                put("digest_date", item.digestDate)
                put("source_package", item.sourcePackage)
                put("source_app_label", item.sourceAppLabel)
                put("source_category", item.sourceCategory.name)
                put("raw_text", item.rawText)
                put("extracted_urls", json.encodeToString(item.extractedUrls))
                put("screenshot_paths", json.encodeToString(item.screenshotPaths))
                put("fetched_context", item.fetchedContext)
                put("status", item.status.name)
                put("title", item.title)
                put("summary_one_liner", item.summaryOneLiner)
                put("key_points", json.encodeToString(item.keyPoints))
                put("caveats", json.encodeToString(item.caveats))
                put("entities", json.encodeToString(item.entities))
                put("tags", json.encodeToString(item.tags))
                put("ai_model", item.aiModel)
                put("ai_error", item.aiError)
                put("is_read", if (item.isRead) 1 else 0)
                put("is_starred", if (item.isStarred) 1 else 0)
            }
            db.insertWithOnConflict("captures", null, values, SQLiteDatabase.CONFLICT_REPLACE)

            if (hasFtsTable(db)) {
                db.delete("captures_fts", "capture_id = ?", arrayOf(item.id))
                val ftsValues = ContentValues().apply {
                    put("capture_id", item.id)
                    put("title", item.title)
                    put("summary_one_liner", item.summaryOneLiner)
                    put("key_points", item.keyPoints.joinToString("\n"))
                    put("raw_text", item.rawText)
                    put("tags", item.tags.joinToString(" "))
                    put("extracted_urls", item.extractedUrls.joinToString(" "))
                }
                db.insert("captures_fts", null, ftsValues)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getCaptureById(id: String): CaptureItem? {
        val db = readableDatabase
        db.rawQuery("SELECT * FROM captures WHERE id = ? LIMIT 1", arrayOf(id)).use { cursor ->
            return if (cursor.moveToFirst()) readCapture(cursor) else null
        }
    }

    fun getAllCaptures(): List<CaptureItem> {
        val db = readableDatabase
        val result = mutableListOf<CaptureItem>()
        db.rawQuery("SELECT * FROM captures ORDER BY created_at DESC", emptyArray()).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readCapture(cursor))
            }
        }
        return result
    }

    fun getCapturesByDate(dateKey: String): List<CaptureItem> {
        val db = readableDatabase
        val result = mutableListOf<CaptureItem>()
        db.rawQuery(
            "SELECT * FROM captures WHERE digest_date = ? ORDER BY created_at DESC",
            arrayOf(dateKey),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(readCapture(cursor))
            }
        }
        return result
    }

    fun deleteCapture(id: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (hasFtsTable(db)) {
                db.delete("captures_fts", "capture_id = ?", arrayOf(id))
            }
            db.delete("captures", "id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markCapturesRead(ids: Collection<String>, read: Boolean = true) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val readFlag = if (read) 1 else 0
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                put("is_read", readFlag)
                put("updated_at", now)
            }
            for (id in ids) {
                db.update("captures", values, "id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Combines FTS5 prefix/token search with substring LIKE matching so both English tokens
     * and arbitrary CJK multi-character phrases match reliably.
     */
    fun searchCaptures(query: String): List<CaptureItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return getAllCaptures()

        val db = readableDatabase
        val orderedIds = LinkedHashSet<String>()

        val ftsQuery = buildFtsQuery(trimmed)
        if (ftsQuery.isNotEmpty() && hasFtsTable(db)) {
            runCatching {
                db.rawQuery(
                    "SELECT capture_id FROM captures_fts WHERE captures_fts MATCH ?",
                    arrayOf(ftsQuery),
                ).use { c ->
                    while (c.moveToNext()) {
                        orderedIds.add(c.getString(0))
                    }
                }
            }
        }

        val likeArg = "%${escapeLike(trimmed)}%"
        db.rawQuery(
            """
            SELECT id FROM captures
            WHERE title LIKE ? ESCAPE '\'
               OR summary_one_liner LIKE ? ESCAPE '\'
               OR key_points LIKE ? ESCAPE '\'
               OR raw_text LIKE ? ESCAPE '\'
               OR tags LIKE ? ESCAPE '\'
               OR extracted_urls LIKE ? ESCAPE '\'
               OR source_app_label LIKE ? ESCAPE '\'
            ORDER BY created_at DESC
            """.trimIndent(),
            arrayOf(likeArg, likeArg, likeArg, likeArg, likeArg, likeArg, likeArg),
        ).use { c ->
            while (c.moveToNext()) {
                orderedIds.add(c.getString(0))
            }
        }

        if (orderedIds.isEmpty()) return emptyList()
        val itemsById = mutableMapOf<String, CaptureItem>()
        val placeholders = orderedIds.joinToString(",") { "?" }
        db.rawQuery(
            "SELECT * FROM captures WHERE id IN ($placeholders) ORDER BY created_at DESC",
            orderedIds.toTypedArray(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val item = readCapture(cursor)
                itemsById[item.id] = item
            }
        }
        return itemsById.values.sortedByDescending { it.createdAt }
    }

    fun upsertDailyDigest(digest: DailyDigest) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("date_key", digest.dateKey)
            put("generated_at", digest.generatedAt)
            put("markdown_content", digest.markdownContent)
            put("item_count", digest.itemCount)
            put("source_ids", json.encodeToString(digest.sourceIds))
        }
        db.insertWithOnConflict("daily_digests", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAllDailyDigests(): Map<String, DailyDigest> {
        val db = readableDatabase
        val out = linkedMapOf<String, DailyDigest>()
        db.rawQuery("SELECT * FROM daily_digests ORDER BY date_key DESC", emptyArray()).use { c ->
            while (c.moveToNext()) {
                val digest = readDigest(c)
                out[digest.dateKey] = digest
            }
        }
        return out
    }

    private fun readCapture(c: Cursor): CaptureItem {
        val statusName = c.getString(c.getColumnIndexOrThrow("status"))
        val categoryName = c.getString(c.getColumnIndexOrThrow("source_category"))
        return CaptureItem(
            id = c.getString(c.getColumnIndexOrThrow("id")),
            createdAt = c.getLong(c.getColumnIndexOrThrow("created_at")),
            updatedAt = c.getLong(c.getColumnIndexOrThrow("updated_at")),
            digestDate = c.getString(c.getColumnIndexOrThrow("digest_date")),
            sourcePackage = c.getString(c.getColumnIndexOrThrow("source_package")),
            sourceAppLabel = c.getString(c.getColumnIndexOrThrow("source_app_label")),
            sourceCategory = runCatching { SourceCategory.valueOf(categoryName) }
                .getOrDefault(SourceCategory.OTHER),
            rawText = c.getString(c.getColumnIndexOrThrow("raw_text")),
            extractedUrls = decodeList(c.getString(c.getColumnIndexOrThrow("extracted_urls"))),
            screenshotPaths = decodeList(c.getString(c.getColumnIndexOrThrow("screenshot_paths"))),
            fetchedContext = c.getString(c.getColumnIndexOrThrow("fetched_context")),
            status = runCatching { CaptureStatus.valueOf(statusName) }
                .getOrDefault(CaptureStatus.PENDING),
            title = c.getString(c.getColumnIndexOrThrow("title")),
            summaryOneLiner = c.getString(c.getColumnIndexOrThrow("summary_one_liner")),
            keyPoints = decodeList(c.getString(c.getColumnIndexOrThrow("key_points"))),
            caveats = decodeList(c.getString(c.getColumnIndexOrThrow("caveats"))),
            entities = decodeEntities(c.getString(c.getColumnIndexOrThrow("entities"))),
            tags = decodeList(c.getString(c.getColumnIndexOrThrow("tags"))),
            aiModel = c.getString(c.getColumnIndexOrThrow("ai_model")),
            aiError = c.getString(c.getColumnIndexOrThrow("ai_error")),
            isRead = c.getInt(c.getColumnIndexOrThrow("is_read")) == 1,
            isStarred = c.getInt(c.getColumnIndexOrThrow("is_starred")) == 1,
        )
    }

    private fun readDigest(c: Cursor): DailyDigest {
        return DailyDigest(
            dateKey = c.getString(c.getColumnIndexOrThrow("date_key")),
            generatedAt = c.getLong(c.getColumnIndexOrThrow("generated_at")),
            markdownContent = c.getString(c.getColumnIndexOrThrow("markdown_content")),
            itemCount = c.getInt(c.getColumnIndexOrThrow("item_count")),
            sourceIds = decodeList(c.getString(c.getColumnIndexOrThrow("source_ids"))),
        )
    }

    private fun decodeList(raw: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())

    private fun decodeEntities(raw: String): List<CaptureEntity> =
        runCatching { json.decodeFromString<List<CaptureEntity>>(raw) }.getOrDefault(emptyList())

    private fun buildFtsQuery(input: String): String {
        val tokens = input.split(Regex("\\s+"))
            .map { it.replace("\"", "").trim() }
            .filter { it.isNotEmpty() }
        return tokens.joinToString(" ") { "\"$it\"*" }
    }

    private fun escapeLike(input: String): String =
        input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private fun tryCreateFtsTable(db: SQLiteDatabase) {
        val fts5Sql = """
            CREATE VIRTUAL TABLE IF NOT EXISTS captures_fts USING fts5(
                capture_id UNINDEXED,
                title,
                summary_one_liner,
                key_points,
                raw_text,
                tags,
                extracted_urls,
                tokenize='unicode61'
            )
        """.trimIndent()
        val fts4Sql = """
            CREATE VIRTUAL TABLE IF NOT EXISTS captures_fts USING fts4(
                capture_id,
                title,
                summary_one_liner,
                key_points,
                raw_text,
                tags,
                extracted_urls,
                notindexed=capture_id,
                tokenize=unicode61
            )
        """.trimIndent()
        runCatching { db.execSQL(fts5Sql) }
            .onFailure {
                runCatching { db.execSQL(fts4Sql) }
            }
    }

    private fun hasFtsTable(db: SQLiteDatabase): Boolean {
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='captures_fts' LIMIT 1",
            emptyArray(),
        ).use { c ->
            return c.moveToFirst()
        }
    }

    companion object {
        private const val DB_NAME = "signal_digest.db"
        private const val DB_VERSION = 1
    }
}
