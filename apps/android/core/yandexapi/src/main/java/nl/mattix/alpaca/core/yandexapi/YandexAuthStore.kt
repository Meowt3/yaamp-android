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
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(migrateAndRead())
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

    private fun migrateAndRead(): YandexSettings {
        val current = read()
        if (current.token.isNotBlank()) return current
        val legacy = appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
        val legacyToken = legacy.getString(KEY_TOKEN, "").orEmpty()
        if (legacyToken.isBlank()) return current
        val migrated =
            YandexSettings(
                token = legacyToken,
                uid = legacy.getLong(KEY_UID, 0L),
                login = legacy.getString(KEY_LOGIN, "").orEmpty(),
                hasPlus = legacy.getBoolean(KEY_PLUS, false),
                wifiQuality = parseQuality(legacy.getString(KEY_WIFI_Q, null), YandexQuality.LOSSLESS),
                mobileQuality = parseQuality(legacy.getString(KEY_MOBILE_Q, null), YandexQuality.HIGH),
            )
        write(migrated)
        legacy.edit().clear().apply()
        return migrated
    }

    private fun read(): YandexSettings =
        YandexSettings(
            token = prefs.getString(KEY_TOKEN, "").orEmpty(),
            uid = prefs.getLong(KEY_UID, 0L),
            login = prefs.getString(KEY_LOGIN, "").orEmpty(),
            hasPlus = prefs.getBoolean(KEY_PLUS, false),
            wifiQuality = parseQuality(prefs.getString(KEY_WIFI_Q, null), YandexQuality.LOSSLESS),
            mobileQuality = parseQuality(prefs.getString(KEY_MOBILE_Q, null), YandexQuality.HIGH),
        )

    private fun write(s: YandexSettings) {
        prefs.edit()
            .putString(KEY_TOKEN, s.token)
            .putLong(KEY_UID, s.uid)
            .putString(KEY_LOGIN, s.login)
            .putBoolean(KEY_PLUS, s.hasPlus)
            .putString(KEY_WIFI_Q, s.wifiQuality.name)
            .putString(KEY_MOBILE_Q, s.mobileQuality.name)
            .apply()
    }

    private fun parseQuality(raw: String?, fallback: YandexQuality): YandexQuality =
        YandexQuality.entries.firstOrNull { it.name == raw } ?: fallback

    companion object {
        private const val PREFS_NAME = "yaamp_yandex_music"
        private const val LEGACY_PREFS_NAME = "yamp_yandex_music"
        private const val KEY_TOKEN = "token"
        private const val KEY_UID = "uid"
        private const val KEY_LOGIN = "login"
        private const val KEY_PLUS = "has_plus"
        private const val KEY_WIFI_Q = "wifi_quality"
        private const val KEY_MOBILE_Q = "mobile_quality"

        @Volatile
        private var instance: YandexAuthStore? = null

        fun get(context: Context): YandexAuthStore =
            instance ?: synchronized(this) {
                instance ?: YandexAuthStore(context.applicationContext).also { instance = it }
            }
    }
}
