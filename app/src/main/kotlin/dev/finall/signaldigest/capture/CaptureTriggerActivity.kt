package dev.finall.signaldigest.capture

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dev.finall.signaldigest.SignalDigestApp

/**
 * Translucent, no-history entry point bound directly to Xiaomi's physical AI key
 * (or invoked via ACTION_SEND from any share sheet). Triggers background capture and exits immediately.
 */
class CaptureTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suppressTransitions()
        triggerHaptic()

        val app = SignalDigestApp.from(this)
        val coordinator = app.captureCoordinator

        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                coordinator.triggerFromShare(text, subject, streamUri)
            }
            else -> {
                coordinator.triggerFromAiKey()
            }
        }

        finish()
        suppressTransitions()
    }

    private fun suppressTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun triggerHaptic() {
        runCatching {
            val vm = getSystemService(VibratorManager::class.java)
            val vibrator: Vibrator? = vm?.defaultVibrator
            vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }
}
