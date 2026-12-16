package dev.finall.signaldigest

import android.app.Application
import android.content.Context
import dev.finall.signaldigest.ai.AiClient
import dev.finall.signaldigest.ai.LinkEnricher
import dev.finall.signaldigest.capture.CaptureCoordinator
import dev.finall.signaldigest.capture.NotificationHelper
import dev.finall.signaldigest.data.DigestDatabaseHelper
import dev.finall.signaldigest.data.DigestRepository
import dev.finall.signaldigest.data.SettingsStore

class SignalDigestApp : Application() {

    lateinit var dbHelper: DigestDatabaseHelper
        private set
    lateinit var repository: DigestRepository
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var notifications: NotificationHelper
        private set
    lateinit var captureCoordinator: CaptureCoordinator
        private set
    lateinit var linkEnricher: LinkEnricher
        private set
    lateinit var aiClient: AiClient
        private set

    override fun onCreate() {
        super.onCreate()
        dbHelper = DigestDatabaseHelper(this)
        repository = DigestRepository(this, dbHelper)
        settingsStore = SettingsStore(this)
        notifications = NotificationHelper(this).apply { ensureChannel() }
        captureCoordinator = CaptureCoordinator(this, repository, settingsStore, notifications)
        linkEnricher = LinkEnricher()
        aiClient = AiClient()
    }

    companion object {
        fun from(context: Context): SignalDigestApp =
            context.applicationContext as SignalDigestApp
    }
}
