package dev.finall.signaldigest.capture

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.finall.signaldigest.ai.AiPipelineWorker
import dev.finall.signaldigest.data.DigestRepository
import dev.finall.signaldigest.data.SettingsStore
import dev.finall.signaldigest.model.CaptureItem
import dev.finall.signaldigest.model.CaptureStatus
import dev.finall.signaldigest.model.DigestDates
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Orchestrates capture triggers (AI key / Share / Delayed test) -> Accessibility capture -> WorkManager AI pipeline.
 */
class CaptureCoordinator(
    private val context: Context,
    private val repository: DigestRepository,
    private val settingsStore: SettingsStore,
    private val notifications: NotificationHelper,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _lastBannerFlow = MutableStateFlow<String?>(null)
    val lastBannerFlow: StateFlow<String?> = _lastBannerFlow.asStateFlow()

    fun triggerFromAiKey(delayOverrideMs: Long? = null) {
        val service = DigestAccessibilityService.instance
        if (service == null) {
            _lastBannerFlow.value = "请先在系统设置中开启「SignalDigest 瞬摘捕获服务」无障碍权限"
            notifications.showFailed("no-a11y", "无障碍服务未开启，请先授权后使用一键瞬摘")
            mainHandler.post {
                Toast.makeText(context, "请先开启 SignalDigest 无障碍服务", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val captureId = UUID.randomUUID().toString()
        val delayMs = delayOverrideMs ?: settingsStore.current().captureDelayMs
        _lastBannerFlow.value = "正在捕获屏幕…"

        mainHandler.postDelayed({
            performScreenFrameCapture(
                service = service,
                captureId = captureId,
                frameIndex = 0,
                isAppend = false,
            )
        }, delayMs)
    }

    fun triggerAppendFrame(captureId: String, nextFrameIndex: Int) {
        val service = DigestAccessibilityService.instance ?: return
        mainHandler.postDelayed({
            performScreenFrameCapture(
                service = service,
                captureId = captureId,
                frameIndex = nextFrameIndex,
                isAppend = true,
            )
        }, 180L)
    }

    fun triggerFromShare(
        sharedText: String?,
        sharedSubject: String?,
        imageUri: Uri?,
    ) {
        scope.launch {
            val now = System.currentTimeMillis()
            val captureId = UUID.randomUUID().toString()
            val combinedText = listOfNotNull(
                sharedSubject?.trim()?.takeIf { it.isNotEmpty() },
                sharedText?.trim()?.takeIf { it.isNotEmpty() },
            ).joinToString("\n\n")

            val (urls, _) = ViewTreeExtractor.extractUrlsAndRepos(combinedText)
            val copiedImagePath = imageUri?.let { copySharedImage(captureId, it) }

            val item = CaptureItem(
                id = captureId,
                createdAt = now,
                updatedAt = now,
                digestDate = DigestDates.dateKeyFor(now),
                sourcePackage = "android.intent.action.SEND",
                sourceAppLabel = "系统分享",
                sourceCategory = dev.finall.signaldigest.model.SourceCategory.OTHER,
                rawText = combinedText.ifBlank { "(分享图片)" },
                extractedUrls = urls,
                screenshotPaths = listOfNotNull(copiedImagePath),
                status = CaptureStatus.PENDING,
            )
            repository.upsert(item)
            notifications.showProcessing(captureId, item.sourceAppLabel)
            enqueueAiPipeline(captureId)
            _lastBannerFlow.value = "已接收系统分享，正在提炼…"
        }
    }

    fun enqueueAiPipeline(captureId: String) {
        val request = OneTimeWorkRequestBuilder<AiPipelineWorker>()
            .setInputData(workDataOf(AiPipelineWorker.KEY_CAPTURE_ID to captureId))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "digest_$captureId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun reprocessPendingOrFailed() {
        scope.launch {
            val targets = repository.capturesFlow.value.filter {
                it.status == CaptureStatus.PENDING ||
                    it.status == CaptureStatus.FAILED ||
                    it.status == CaptureStatus.COLLECTING
            }
            targets.forEach { item ->
                if (item.status == CaptureStatus.COLLECTING) {
                    repository.updateCapture(item.id) { it.copy(status = CaptureStatus.PENDING) }
                }
                enqueueAiPipeline(item.id)
            }
            _lastBannerFlow.value = if (targets.isEmpty()) {
                "没有待处理的收藏"
            } else {
                "已重新入队 ${targets.size} 条收藏"
            }
        }
    }

    fun clearBanner() {
        _lastBannerFlow.value = null
    }

    private fun performScreenFrameCapture(
        service: DigestAccessibilityService,
        captureId: String,
        frameIndex: Int,
        isAppend: Boolean,
    ) {
        val outFile = File(repository.capturesDir, "${captureId}_$frameIndex.jpg")
        service.captureCurrentScreen(outFile) { payload ->
            scope.launch {
                val now = System.currentTimeMillis()
                val existing = if (isAppend) repository.getByIdSync(captureId) else null
                val appLabel = resolveAppLabel(payload.sourcePackage)
                val meta = ViewTreeExtractor.resolveSource(payload.sourcePackage, appLabel)

                val mergedText = if (existing == null) {
                    payload.extracted.text
                } else {
                    mergeFrameText(existing.rawText, payload.extracted.text, frameIndex)
                }
                val mergedUrls = ((existing?.extractedUrls.orEmpty()) + payload.extracted.urls).distinct()
                val mergedShots = (existing?.screenshotPaths.orEmpty() + listOfNotNull(payload.screenshotPath)).distinct()

                val allowOverlay = settingsStore.current().enableAppendOverlay && frameIndex < 4
                val nextStatus = if (allowOverlay) CaptureStatus.COLLECTING else CaptureStatus.PENDING

                val item = if (existing == null) {
                    CaptureItem(
                        id = captureId,
                        createdAt = now,
                        updatedAt = now,
                        digestDate = DigestDates.dateKeyFor(now),
                        sourcePackage = meta.packageName,
                        sourceAppLabel = meta.appLabel,
                        sourceCategory = meta.category,
                        rawText = mergedText.ifBlank { "(屏幕未提取到可读文字)" },
                        extractedUrls = mergedUrls,
                        screenshotPaths = mergedShots,
                        status = nextStatus,
                    )
                } else {
                    existing.copy(
                        updatedAt = now,
                        rawText = mergedText,
                        extractedUrls = mergedUrls,
                        screenshotPaths = mergedShots,
                        status = nextStatus,
                    )
                }
                repository.upsert(item)

                if (allowOverlay) {
                    notifications.showCollecting(captureId, item.sourceAppLabel, frameIndex + 1)
                    _lastBannerFlow.value = "已收录（${item.sourceAppLabel}），等待补抓或提交…"
                    service.showAppendCapsule(
                        captureId = captureId,
                        frameCount = frameIndex + 1,
                        onAppendClick = {
                            triggerAppendFrame(captureId, frameIndex + 1)
                        },
                        onFinishTimeout = {
                            finalizeCollectingCapture(captureId, item.sourceAppLabel)
                        },
                    )
                } else {
                    finalizeCollectingCapture(captureId, item.sourceAppLabel)
                }
            }
        }
    }

    private fun finalizeCollectingCapture(captureId: String, appLabel: String) {
        scope.launch {
            val current = repository.getByIdSync(captureId) ?: return@launch
            if (current.status == CaptureStatus.COLLECTING) {
                repository.upsertSync(current.copy(status = CaptureStatus.PENDING, updatedAt = System.currentTimeMillis()))
            }
            notifications.showProcessing(captureId, appLabel)
            enqueueAiPipeline(captureId)
            _lastBannerFlow.value = "已提交 AI 提炼（$appLabel）"
        }
    }

    private fun mergeFrameText(prev: String, next: String, frameIndex: Int): String {
        val trimmedNext = next.trim()
        if (trimmedNext.isEmpty()) return prev
        val prevLines = prev.lines().toSet()
        val deltaLines = trimmedNext.lines().filter { !prevLines.contains(it) }
        if (deltaLines.isEmpty()) return prev
        return "$prev\n\n--- 补抓第 ${frameIndex + 1} 屏 ---\n${deltaLines.joinToString("\n")}"
    }

    private fun copySharedImage(captureId: String, uri: Uri): String? {
        return runCatching {
            val target = File(repository.capturesDir, "${captureId}_share.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            }
            if (target.exists() && target.length() > 0L) target.absolutePath else null
        }.getOrElse {
            Log.w(TAG, "Failed copying shared image", it)
            null
        }
    }

    private fun resolveAppLabel(packageName: String): String? {
        if (packageName.isBlank() || packageName == "unknown") return null
        return runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            pm.getApplicationLabel(appInfo).toString()
        }.getOrNull()
    }

    companion object {
        private const val TAG = "CaptureCoordinator"
    }
}
