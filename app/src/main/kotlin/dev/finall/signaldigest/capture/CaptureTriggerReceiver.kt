package dev.finall.signaldigest.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.finall.signaldigest.SignalDigestApp

/**
 * Receives explicit trigger broadcasts from the companion launcher-only trigger APK
 * (`dev.finall.signaldigest.trigger`) under signature-level permission protection.
 */
class CaptureTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_AI_KEY_CAPTURE) return
        SignalDigestApp.from(context).captureCoordinator.triggerFromAiKey()
    }

    companion object {
        const val ACTION_AI_KEY_CAPTURE = "dev.finall.signaldigest.ACTION_AI_KEY_CAPTURE"
    }
}
