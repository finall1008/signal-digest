package dev.finall.signaldigest.trigger

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.VibratorManager
import android.widget.Toast

/**
 * Translucent, no-history standalone launcher proxy for HyperOS AI Key.
 * Sends an explicit, signature-protected broadcast to SignalDigest and exits immediately.
 */
class TriggerProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suppressTransitions()
        triggerHaptic()

        val installed = runCatching {
            packageManager.getPackageInfo(MAIN_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
        }.isSuccess

        if (!installed) {
            Toast.makeText(this, "请先安装 SignalDigest 主应用", Toast.LENGTH_SHORT).show()
        } else {
            val triggerIntent = Intent(ACTION_AI_KEY_CAPTURE).apply {
                component = ComponentName(MAIN_PACKAGE, RECEIVER_CLASS)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES or Intent.FLAG_RECEIVER_FOREGROUND)
            }
            sendBroadcast(triggerIntent)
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
            vm?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }

    companion object {
        private const val MAIN_PACKAGE = "dev.finall.signaldigest"
        private const val RECEIVER_CLASS = "dev.finall.signaldigest.capture.CaptureTriggerReceiver"
        private const val ACTION_AI_KEY_CAPTURE = "dev.finall.signaldigest.ACTION_AI_KEY_CAPTURE"
    }
}
