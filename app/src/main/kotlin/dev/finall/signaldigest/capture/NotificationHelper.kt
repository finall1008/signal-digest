package dev.finall.signaldigest.capture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.finall.signaldigest.R
import dev.finall.signaldigest.ui.MainActivity

/**
 * Manages capture/digest progress notifications without interrupting reading flow.
 */
class NotificationHelper(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "瞬摘收录进度",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "显示 AI 键捕获与后台提炼摘要的实时状态"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun showCollecting(captureId: String, appLabel: String, frameCount: Int) {
        val title = if (frameCount <= 1) "已收录当前屏 · $appLabel" else "已补抓第 $frameCount 屏 · $appLabel"
        post(
            captureId = captureId,
            title = title,
            body = "点击悬浮胶囊可继续补抓评论区，稍后自动由 AI 提炼。",
            ongoing = true,
            progress = true,
        )
    }

    fun showProcessing(captureId: String, appLabel: String) {
        post(
            captureId = captureId,
            title = "正在提炼 · $appLabel",
            body = "正在整理要点、识别外链与提取结构化实体…",
            ongoing = true,
            progress = true,
        )
    }

    fun showDone(captureId: String, title: String, oneLiner: String) {
        post(
            captureId = captureId,
            title = "已瞬摘：${title.ifBlank { "新收藏" }}",
            body = oneLiner.ifBlank { "点击查看提炼摘要与原图" },
            ongoing = false,
            progress = false,
        )
    }

    fun showFailed(captureId: String, reason: String) {
        post(
            captureId = captureId,
            title = "提炼失败（已保留原始图文）",
            body = reason.take(120),
            ongoing = false,
            progress = false,
        )
    }

    private fun post(
        captureId: String,
        title: String,
        body: String,
        ongoing: Boolean,
        progress: Boolean,
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_CAPTURE_ID, captureId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            captureId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_trigger)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .apply {
                if (progress) setProgress(0, 0, true)
            }
            .build()
        manager.notify(NOTIFICATION_ID_BASE + (captureId.hashCode() and 0x0FFF), notification)
    }

    companion object {
        const val CHANNEL_ID = "capture_status"
        private const val NOTIFICATION_ID_BASE = 24000
    }
}
