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
    val waveMood: String = "all",
    val waveDiversity: String = "default",
    val waveLanguage: String = "any",
    val normalizeR128: Boolean = true,
    val podcastSpeed: Float = 1.0f,
    val cacheLimitMb: Int = 2048,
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
    val isPodcast: Boolean = false,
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
