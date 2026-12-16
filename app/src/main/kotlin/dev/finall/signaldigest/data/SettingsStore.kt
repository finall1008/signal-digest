package dev.finall.signaldigest.data

import android.content.Context
import android.content.SharedPreferences
import dev.finall.signaldigest.model.AiProvider
import dev.finall.signaldigest.model.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists user API, capture, and prompt settings in SharedPreferences.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settingsFlow = MutableStateFlow(load())
    val settingsFlow: StateFlow<AppSettings> = _settingsFlow.asStateFlow()

    fun current(): AppSettings = _settingsFlow.value

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settingsFlow.value)
        save(next)
        _settingsFlow.value = next
    }

    fun replace(settings: AppSettings) {
        save(settings)
        _settingsFlow.value = settings
    }

    private fun load(): AppSettings {
        val providerName = prefs.getString(KEY_PROVIDER, AiProvider.OPENAI_COMPAT.name)
        val provider = runCatching { AiProvider.valueOf(providerName.orEmpty()) }
            .getOrDefault(AiProvider.OPENAI_COMPAT)
        return AppSettings(
            apiProvider = provider,
            baseUrl = prefs.getString(KEY_BASE_URL, "https://api.openai.com/v1")
                .orEmpty()
                .ifBlank { "https://api.openai.com/v1" },
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
            model = prefs.getString(KEY_MODEL, "gpt-4o-mini").orEmpty().ifBlank { "gpt-4o-mini" },
            opencodeSessionId = prefs.getString(KEY_OPENCODE_SESSION, "").orEmpty(),
            attachScreenshot = prefs.getBoolean(KEY_ATTACH_SCREENSHOT, true),
            enableGithubEnrich = prefs.getBoolean(KEY_ENABLE_GITHUB_ENRICH, true),
            enableAppendOverlay = prefs.getBoolean(KEY_ENABLE_APPEND_OVERLAY, true),
            captureDelayMs = prefs.getLong(KEY_CAPTURE_DELAY_MS, 180L).coerceIn(80L, 2000L),
            customPrompt = prefs.getString(KEY_CUSTOM_PROMPT, "").orEmpty(),
        )
    }

    private fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_PROVIDER, settings.apiProvider.name)
            .putString(KEY_BASE_URL, settings.baseUrl.trim())
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_MODEL, settings.model.trim())
            .putString(KEY_OPENCODE_SESSION, settings.opencodeSessionId.trim())
            .putBoolean(KEY_ATTACH_SCREENSHOT, settings.attachScreenshot)
            .putBoolean(KEY_ENABLE_GITHUB_ENRICH, settings.enableGithubEnrich)
            .putBoolean(KEY_ENABLE_APPEND_OVERLAY, settings.enableAppendOverlay)
            .putLong(KEY_CAPTURE_DELAY_MS, settings.captureDelayMs.coerceIn(80L, 2000L))
            .putString(KEY_CUSTOM_PROMPT, settings.customPrompt.trim())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "signal_digest_settings"
        private const val KEY_PROVIDER = "api_provider"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL = "model"
        private const val KEY_OPENCODE_SESSION = "opencode_session_id"
        private const val KEY_ATTACH_SCREENSHOT = "attach_screenshot"
        private const val KEY_ENABLE_GITHUB_ENRICH = "enable_github_enrich"
        private const val KEY_ENABLE_APPEND_OVERLAY = "enable_append_overlay"
        private const val KEY_CAPTURE_DELAY_MS = "capture_delay_ms"
        private const val KEY_CUSTOM_PROMPT = "custom_prompt"
    }
}
