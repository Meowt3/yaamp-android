// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import nl.mattix.alpaca.backend.media3.Media3Backend
import nl.mattix.alpaca.core.playback.PlaybackBackend
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi

/**
 * Playback backend for Yandex Music built directly on top of Andamp's [Media3Backend]
 * with [YandexAesCtrDataSource] so Lossless FLAC streams run through the native 10-band EQ,
 * Lua DSP rack, and Milkdrop/AVS PCM tap with real bitrate/kHz readouts on the Winamp LCD.
 */
object YandexMusicBackend {
    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        scope: CoroutineScope,
    ): PlaybackBackend {
        val store = YandexAuthStore.get(context)
        val api = YandexMusicApi(store)
        var backendRef: PlaybackBackend? = null

        val dataSourceFactory =
            YandexAesCtrDataSource.Factory(context, api, store) { trackId, info ->
                val targetId = "yandex:$trackId"
                scope.launch(Dispatchers.Main) {
                    val backend = backendRef ?: return@launch
                    val existing = backend.state.value.queue.firstOrNull { it.id == targetId } ?: return@launch
                    val fallbackKhz =
                        when {
                            info.codec.contains("flac", ignoreCase = true) -> 48
                            info.bitrateKbps <= 64 -> 22
                            else -> 44
                        }
                    backend.patchTracks(
                        listOf(
                            existing.copy(
                                bitrateKbps = info.bitrateKbps.takeIf { it > 0 } ?: existing.bitrateKbps,
                                sampleRateKhz = existing.sampleRateKhz ?: fallbackKhz,
                            ),
                        ),
                    )
                }
            }

        val factory = DefaultMediaSourceFactory(dataSourceFactory)
        return Media3Backend(
            context = context,
            tracks = emptyList(),
            scope = scope,
            startIndex = 0,
            customMediaSourceFactory = factory,
        ).also { backendRef = it }
    }
}
