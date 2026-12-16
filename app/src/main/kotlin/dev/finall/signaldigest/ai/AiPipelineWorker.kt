package dev.finall.signaldigest.ai

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.finall.signaldigest.SignalDigestApp
import dev.finall.signaldigest.model.CaptureStatus

/**
 * Background WorkManager worker: optional GitHub/link enrichment -> Multimodal AI or local fallback -> SQLite/FTS5 update.
 */
class AiPipelineWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val captureId = inputData.getString(KEY_CAPTURE_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()

        val app = SignalDigestApp.from(applicationContext)
        val repo = app.repository
        val settings = app.settingsStore.current()
        val notifications = app.notifications

        val current = repo.getByIdSync(captureId) ?: return Result.success()
        repo.updateCapture(captureId) { it.copy(status = CaptureStatus.PROCESSING, aiError = "") }

        val enrichedContext = if (settings.enableGithubEnrich) {
            runCatching {
                app.linkEnricher.enrich(current.rawText, current.extractedUrls)
            }.getOrElse {
                Log.w(TAG, "Link enrichment failed", it)
                ""
            }
        } else {
            ""
        }

        val withContextItem = if (enrichedContext.isNotBlank()) {
            repo.updateCapture(captureId) { it.copy(fetchedContext = enrichedContext) } ?: current
        } else {
            current
        }

        val hasApiKey = settings.apiKey.isNotBlank()
        val outcome = runCatching {
            if (hasApiKey) {
                app.aiClient.summarizeCapture(withContextItem, settings)
            } else {
                LocalFallbackSummarizer.summarize(withContextItem)
            }
        }

        return outcome.fold(
            onSuccess = { summary ->
                val modelLabel = if (hasApiKey) settings.model else "本地结构化提炼 (未填 Key)"
                val updated = repo.updateCapture(captureId) { item ->
                    item.copy(
                        status = CaptureStatus.DONE,
                        title = summary.title,
                        summaryOneLiner = summary.oneLiner,
                        keyPoints = summary.keyPoints,
                        caveats = summary.caveats,
                        entities = summary.entities,
                        tags = summary.tags,
                        aiModel = modelLabel,
                        aiError = "",
                    )
                }
                if (updated != null) {
                    notifications.showDone(captureId, updated.title, updated.summaryOneLiner)
                }
                app.captureCoordinator.clearBanner()
                Result.success()
            },
            onFailure = { err ->
                Log.e(TAG, "AI summarization failed, falling back locally", err)
                val fallback = LocalFallbackSummarizer.summarize(withContextItem)
                val errMsg = err.message ?: err.javaClass.simpleName
                val updated = repo.updateCapture(captureId) { item ->
                    item.copy(
                        status = if (hasApiKey) CaptureStatus.FAILED else CaptureStatus.DONE,
                        title = fallback.title,
                        summaryOneLiner = fallback.oneLiner,
                        keyPoints = fallback.keyPoints,
                        caveats = fallback.caveats,
                        entities = fallback.entities,
                        tags = fallback.tags,
                        aiModel = "本地兜底",
                        aiError = errMsg,
                    )
                }
                if (updated != null) {
                    notifications.showFailed(captureId, errMsg)
                }
                app.captureCoordinator.clearBanner()
                Result.success()
            },
        )
    }

    companion object {
        private const val TAG = "AiPipelineWorker"
        const val KEY_CAPTURE_ID = "capture_id"
    }
}
