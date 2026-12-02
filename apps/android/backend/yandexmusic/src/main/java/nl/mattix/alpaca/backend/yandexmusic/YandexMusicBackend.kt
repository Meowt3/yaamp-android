// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.mattix.alpaca.backend.media3.Media3Backend
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.model.Transport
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
        onEnqueueRotorTracks: (List<Track>) -> Unit = {},
    ): PlaybackBackend {
        val store = YandexAuthStore.get(context)
        val api = YandexMusicApi(store)
        var backendRef: Media3Backend? = null

        val dataSourceFactory =
            YandexAesCtrDataSource.Factory(context, api, store) { trackId, info ->
                val targetId = "yandex:$trackId"
                scope.launch(Dispatchers.Main) {
                    val backend = backendRef ?: return@launch
                    val fallbackKhz =
                        when {
                            info.codec.contains("flac", ignoreCase = true) -> 48
                            info.bitrateKbps <= 64 -> 22
                            else -> 44
                        }
                    backend.patchStreamInfo(
                        trackId = targetId,
                        bitrateKbps = info.bitrateKbps.takeIf { it > 0 },
                        sampleRateKhz = fallbackKhz,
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
        ).also { backend ->
            backendRef = backend
            observeRotorFeedback(backend, api, scope, onEnqueueRotorTracks)
        }
    }

    private fun observeRotorFeedback(
        backend: Media3Backend,
        api: YandexMusicApi,
        scope: CoroutineScope,
        onEnqueueRotorTracks: (List<Track>) -> Unit,
    ) {
        scope.launch(Dispatchers.Default) {
            var activeTrackId: String? = null
            var activeEntry: YandexRotorSession.Entry? = null
            var maxPositionMs = 0L
            var activeDurationMs = 0L
            var lastFetchedTailId: String? = null
            var fetchingMore = false

            fun flushPrevious(finished: Boolean) {
                val prevId = activeTrackId ?: return
                val entry = activeEntry ?: return
                val playedSec = (maxPositionMs / 1000.0).coerceAtLeast(0.0)
                val type = if (finished) "trackFinished" else "skip"
                scope.launch(Dispatchers.IO) {
                    api.sendRotorFeedback(
                        stationId = entry.stationId,
                        batchId = entry.batchId,
                        type = type,
                        trackId = prevId,
                        totalPlayedSeconds = playedSec,
                    )
                }
                activeTrackId = null
                activeEntry = null
                maxPositionMs = 0L
                activeDurationMs = 0L
            }

            fun startTrack(
                rawId: String,
                entry: YandexRotorSession.Entry,
                durationMs: Long,
                positionMs: Long,
            ) {
                activeTrackId = rawId
                activeEntry = entry
                activeDurationMs = durationMs
                maxPositionMs = positionMs.coerceAtLeast(0L)
                scope.launch(Dispatchers.IO) {
                    api.sendRotorFeedback(
                        stationId = entry.stationId,
                        batchId = entry.batchId,
                        type = "trackStarted",
                        trackId = rawId,
                    )
                }
            }

            fun maybeFetchNextRotorBatch(
                entry: YandexRotorSession.Entry,
                queue: List<Track>,
                currentIndex: Int,
            ) {
                if (fetchingMore || queue.isEmpty()) return
                if (currentIndex < queue.lastIndex - PREFETCH_REMAINING_TRACKS) return
                val tailTrack = queue.lastOrNull() ?: return
                val tailRawId = tailTrack.id.removePrefix("yandex:").takeIf { tailTrack.id.startsWith("yandex:") } ?: return
                if (tailRawId == lastFetchedTailId) return
                val existingIds = queue.mapTo(HashSet(queue.size)) { it.id }
                fetchingMore = true
                lastFetchedTailId = tailRawId
                scope.launch(Dispatchers.IO) {
                    try {
                        val nextBatch = api.getRotorTracks(entry.stationId, queue = tailRawId)
                        if (nextBatch.tracks.isNotEmpty()) {
                            YandexRotorSession.recordBatch(entry.stationId, nextBatch)
                            val toAppend =
                                nextBatch.tracks
                                    .map(YandexRotorSession::toTrack)
                                    .filter { it.id !in existingIds }
                            if (toAppend.isNotEmpty()) {
                                YandexRotorSession.recordMyWaveTracks(toAppend, replace = false)
                                withContext(Dispatchers.Main) {
                                    onEnqueueRotorTracks(toAppend)
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to fetch next My Wave batch: ${e.message}")
                        // Allow retry on next state update if this fetch failed
                        lastFetchedTailId = null
                    } finally {
                        fetchingMore = false
                    }
                }
            }

            backend.state.collect { s ->
                val current = s.currentTrack
                val rawId = current?.id?.removePrefix("yandex:")?.takeIf { current.id.startsWith("yandex:") }
                val entry = rawId?.let(YandexRotorSession::entryFor)

                if (rawId != activeTrackId) {
                    val wasFinished =
                        activeDurationMs > 0 && maxPositionMs >= (activeDurationMs - FINISH_SLACK_MS).coerceAtLeast(0L)
                    flushPrevious(finished = wasFinished)
                    if (rawId != null && entry != null && s.transport == Transport.Playing) {
                        startTrack(rawId, entry, current.durationMs, s.positionMs)
                        maybeFetchNextRotorBatch(entry, s.queue, s.currentIndex)
                    }
                    return@collect
                }

                if (activeTrackId != null) {
                    if (s.positionMs > maxPositionMs) maxPositionMs = s.positionMs
                    if ((current?.durationMs ?: 0L) > activeDurationMs) {
                        activeDurationMs = current?.durationMs ?: activeDurationMs
                    }
                    if (entry != null && s.transport == Transport.Playing) {
                        maybeFetchNextRotorBatch(entry, s.queue, s.currentIndex)
                    }
                    if (s.transport == Transport.Stopped &&
                        activeDurationMs > 0 &&
                        maxPositionMs >= (activeDurationMs - FINISH_SLACK_MS).coerceAtLeast(0L)
                    ) {
                        flushPrevious(finished = true)
                    }
                }
            }
        }
    }

    private const val TAG = "YandexMusicBackend"
    private const val FINISH_SLACK_MS = 3_000L
    private const val PREFETCH_REMAINING_TRACKS = 2
}
