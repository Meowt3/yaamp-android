// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import nl.mattix.alpaca.backend.media3.Media3Backend
import nl.mattix.alpaca.core.playback.PlaybackBackend
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi

/**
 * Playback backend for Yandex Music built directly on top of Andamp's [Media3Backend]
 * with [YandexAesCtrDataSource] so Lossless FLAC streams run through the native 10-band EQ,
 * Lua DSP rack, and Milkdrop/AVS PCM tap with zero code duplication.
 */
object YandexMusicBackend {
    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        scope: CoroutineScope,
    ): PlaybackBackend {
        val store = YandexAuthStore.get(context)
        val api = YandexMusicApi(store)
        val factory = DefaultMediaSourceFactory(YandexAesCtrDataSource.Factory(context, api, store))
        return Media3Backend(
            context = context,
            tracks = emptyList(),
            scope = scope,
            startIndex = 0,
            customMediaSourceFactory = factory,
        )
    }
}
