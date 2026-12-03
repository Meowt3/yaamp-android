// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.core.yandexapi

enum class YandexQuality(
    val apiQuality: String,
    val codecs: String,
    val labelRu: String,
) {
    LOSSLESS("lossless", "flac-mp4,flac,aac-mp4,aac,he-aac,mp3", "Lossless (FLAC)"),
    HIGH("lossless", "mp3,aac-mp4,aac", "Высокое (320 kbps)"),
    BALANCED("nq", "aac-mp4,aac,mp3", "Оптимальное (192 kbps)"),
    EFFICIENT("lq", "he-aac,aac,mp3", "Экономное (64 kbps)"),
}

data class YandexSettings(
    val token: String = "",
    val uid: Long = 0L,
    val login: String = "",
    val hasPlus: Boolean = false,
    val wifiQuality: YandexQuality = YandexQuality.LOSSLESS,
    val mobileQuality: YandexQuality = YandexQuality.HIGH,
) {
    val isSignedIn: Boolean get() = token.isNotBlank()
}

data class YandexTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artworkUri: String? = null,
)

data class YandexArtist(
    val id: String,
    val name: String,
    val trackCount: Int? = null,
)

data class YandexAlbum(
    val id: String,
    val title: String,
    val artist: String,
    val year: Int? = null,
    val trackCount: Int? = null,
)

data class YandexPlaylist(
    val id: String,
    val title: String,
    val trackCount: Int? = null,
    val owner: String? = null,
)

data class YandexStreamInfo(
    val url: String,
    val codec: String,
    val bitrateKbps: Int,
    val transport: String,
    val keyHex: String?,
)

data class YandexAccountStatus(
    val uid: Long,
    val login: String,
    val hasPlus: Boolean,
)

data class YandexRotorBatch(
    val batchId: String,
    val tracks: List<YandexTrack>,
)

data class YandexWaveSettings(
    val moodEnergy: String = "all",
    val diversity: String = "default",
    val language: String = "any",
) {
    companion object {
        val MOOD_OPTIONS =
            listOf(
                "all" to "Любое",
                "active" to "Бодрое",
                "fun" to "Весёлое",
                "calm" to "Спокойное",
                "sad" to "Грустное",
            )
        val DIVERSITY_OPTIONS =
            listOf(
                "default" to "Смешанное",
                "favorite" to "Любимое",
                "discover" to "Незнакомое",
                "popular" to "Популярное",
            )
        val LANGUAGE_OPTIONS =
            listOf(
                "any" to "Любой",
                "russian" to "Русский",
                "not-russian" to "Иностранный",
            )
    }
}
