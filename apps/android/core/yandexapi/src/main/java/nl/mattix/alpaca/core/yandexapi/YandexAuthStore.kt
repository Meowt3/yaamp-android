// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.core.yandexapi

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide settings and OAuth token storage for the built-in Yandex Music source.
 */
class YandexAuthStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<YandexSettings> = _settings.asStateFlow()

    val current: YandexSettings get() = _settings.value

    fun update(transform: (YandexSettings) -> YandexSettings) {
        val next = transform(read())
        write(next)
        _settings.value = next
    }

    fun signOut() {
        update { it.copy(token = "", uid = 0L, login = "", hasPlus = false) }
    }

    private fun read(): YandexSettings =
        YandexSettings(
            token = prefs.getString(KEY_TOKEN, "").orEmpty(),
            uid = prefs.getLong(KEY_UID, 0L),
            login = prefs.getString(KEY_LOGIN, "").orEmpty(),
            hasPlus = prefs.getBoolean(KEY_PLUS, false),
            wifiQuality = parseQuality(prefs.getString(KEY_WIFI_Q, null), YandexQuality.LOSSLESS),
            mobileQuality = parseQuality(prefs.getString(KEY_MOBILE_Q, null), YandexQuality.HIGH),
            waveMood = prefs.getString(KEY_WAVE_MOOD, "all").orEmpty(),
            waveDiversity = prefs.getString(KEY_WAVE_DIV, "default").orEmpty(),
            waveLanguage = prefs.getString(KEY_WAVE_LANG, "any").orEmpty(),
            normalizeR128 = prefs.getBoolean(KEY_R128, true),
            podcastSpeed = prefs.getFloat(KEY_POD_SPEED, 1.0f),
            cacheLimitMb = prefs.getInt(KEY_CACHE_MB, 2048),
        )

    private fun write(s: YandexSettings) {
        prefs.edit()
            .putString(KEY_TOKEN, s.token)
            .putLong(KEY_UID, s.uid)
            .putString(KEY_LOGIN, s.login)
            .putBoolean(KEY_PLUS, s.hasPlus)
            .putString(KEY_WIFI_Q, s.wifiQuality.name)
            .putString(KEY_MOBILE_Q, s.mobileQuality.name)
            .putString(KEY_WAVE_MOOD, s.waveMood)
            .putString(KEY_WAVE_DIV, s.waveDiversity)
            .putString(KEY_WAVE_LANG, s.waveLanguage)
            .putBoolean(KEY_R128, s.normalizeR128)
            .putFloat(KEY_POD_SPEED, s.podcastSpeed)
            .putInt(KEY_CACHE_MB, s.cacheLimitMb)
            .apply()
    }

    private fun parseQuality(raw: String?, fallback: YandexQuality): YandexQuality =
        YandexQuality.entries.firstOrNull { it.name == raw } ?: fallback

    companion object {
        private const val PREFS_NAME = "yamp_yandex_music"
        private const val KEY_TOKEN = "token"
        private const val KEY_UID = "uid"
        private const val KEY_LOGIN = "login"
        private const val KEY_PLUS = "has_plus"
        private const val KEY_WIFI_Q = "wifi_quality"
        private const val KEY_MOBILE_Q = "mobile_quality"
        private const val KEY_WAVE_MOOD = "wave_mood"
        private const val KEY_WAVE_DIV = "wave_diversity"
        private const val KEY_WAVE_LANG = "wave_language"
        private const val KEY_R128 = "r128"
        private const val KEY_POD_SPEED = "podcast_speed"
        private const val KEY_CACHE_MB = "cache_mb"

        @Volatile
        private var instance: YandexAuthStore? = null

        fun get(context: Context): YandexAuthStore =
            instance ?: synchronized(this) {
                instance ?: YandexAuthStore(context.applicationContext).also { instance = it }
            }
    }
}
