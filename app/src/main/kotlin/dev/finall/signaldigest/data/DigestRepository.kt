package dev.finall.signaldigest.data

import android.content.Context
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.DailyDigest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Coordinates SQLite + FTS5 persistence, reactive UI streams, and local screenshot files.
 */
class DigestRepository(
    context: Context,
    private val db: DigestDatabaseHelper,
) {
    val capturesDir: File = File(context.filesDir, "captures").apply { mkdirs() }

    private val _capturesFlow = MutableStateFlow<List<CaptureItem>>(emptyList())
    val capturesFlow: StateFlow<List<CaptureItem>> = _capturesFlow.asStateFlow()

    private val _digestsFlow = MutableStateFlow<Map<String, DailyDigest>>(emptyMap())
    val digestsFlow: StateFlow<Map<String, DailyDigest>> = _digestsFlow.asStateFlow()

    init {
        refreshSync()
    }

    fun refreshSync() {
        _capturesFlow.value = db.getAllCaptures()
        _digestsFlow.value = db.getAllDailyDigests()
    }

    fun getByIdSync(id: String): CaptureItem? = db.getCaptureById(id)

    fun getByDateSync(dateKey: String): List<CaptureItem> = db.getCapturesByDate(dateKey)

    fun upsertSync(item: CaptureItem) {
        db.upsertCapture(item)
        _capturesFlow.value = db.getAllCaptures()
    }

    suspend fun upsert(item: CaptureItem) = withContext(Dispatchers.IO) {
        upsertSync(item)
    }

    suspend fun updateCapture(id: String, transform: (CaptureItem) -> CaptureItem): CaptureItem? =
        withContext(Dispatchers.IO) {
            val current = db.getCaptureById(id) ?: return@withContext null
            val next = transform(current).copy(updatedAt = System.currentTimeMillis())
            db.upsertCapture(next)
            _capturesFlow.value = db.getAllCaptures()
            next
        }

    suspend fun toggleRead(id: String) {
        updateCapture(id) { it.copy(isRead = !it.isRead) }
    }

    suspend fun markRead(id: String, read: Boolean = true) = withContext(Dispatchers.IO) {
        val current = db.getCaptureById(id) ?: return@withContext
        if (current.isRead == read) return@withContext
        db.upsertCapture(current.copy(isRead = read, updatedAt = System.currentTimeMillis()))
        _capturesFlow.value = db.getAllCaptures()
    }

    suspend fun markManyRead(ids: Collection<String>) = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        db.markCapturesRead(ids, read = true)
        _capturesFlow.value = db.getAllCaptures()
    }

    suspend fun toggleStar(id: String) {
        updateCapture(id) { it.copy(isStarred = !it.isStarred) }
    }

    suspend fun deleteCapture(id: String) = withContext(Dispatchers.IO) {
        val existing = db.getCaptureById(id)
        db.deleteCapture(id)
        existing?.screenshotPaths?.forEach { path ->
            runCatching {
                val file = File(path)
                if (file.exists() && file.canonicalPath.startsWith(capturesDir.canonicalPath)) {
                    file.delete()
                }
            }
        }
        _capturesFlow.value = db.getAllCaptures()
    }

    suspend fun search(query: String): List<CaptureItem> = withContext(Dispatchers.IO) {
        db.searchCaptures(query)
    }

    suspend fun saveDailyDigest(digest: DailyDigest) = withContext(Dispatchers.IO) {
        db.upsertDailyDigest(digest)
        _digestsFlow.value = db.getAllDailyDigests()
    }
}
