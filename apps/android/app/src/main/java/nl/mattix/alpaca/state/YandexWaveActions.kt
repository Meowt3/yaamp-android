// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.state

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.mattix.alpaca.backend.yandexmusic.YandexRotorSession
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi
import nl.mattix.alpaca.core.yandexapi.YandexWaveSettings

/**
 * Executes Yandex Music interactive actions (Like/Unlike, Dislike + Skip, and My Wave settings2)
 * directly from the native Winamp LIBRARY window with instant visual feedback.
 */
class YandexWaveActions(
    context: Context,
    private val scope: CoroutineScope,
    private val vm: WinampViewModel,
) {
    private val store = YandexAuthStore.get(context.applicationContext)
    private val api = YandexMusicApi(store)
    private var syncedLikes = false

    fun syncLikesIfNeeded() {
        if (syncedLikes || !store.current.isSignedIn) return
        syncedLikes = true
        scope.launch(Dispatchers.IO) {
            try {
                val ids = api.getLikedTrackIds()
                YandexRotorSession.recordLikedIds(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncedLikes = false
                Log.w(TAG, "syncLikesIfNeeded failed: ${e.message}")
            }
        }
    }

    fun toggleLike(track: Track?) {
        val rawId = YandexRotorSession.rawTrackId(track)
        if (rawId == null) {
            vm.libraryOps.showFlash("ТОЛЬКО ЯНДЕКС МУЗЫКА")
            return
        }
        val willLike = !YandexRotorSession.isLiked(rawId)
        YandexRotorSession.setLiked(rawId, willLike)
        vm.libraryOps.showFlash(if (willLike) "♥ В ЛЮБИМЫХ" else "♡ УБРАНО ИЗ ЛЮБИМЫХ")

        scope.launch(Dispatchers.IO) {
            try {
                if (willLike) {
                    api.likeTrack(rawId)
                    YandexRotorSession.entryFor(rawId)?.let { entry ->
                        api.sendRotorFeedback(
                            stationId = entry.stationId,
                            batchId = entry.batchId,
                            type = "like",
                            trackId = rawId,
                        )
                    }
                } else {
                    api.unlikeTrack(rawId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "toggleLike($rawId) failed: ${e.message}")
                YandexRotorSession.setLiked(rawId, !willLike)
                withContext(Dispatchers.Main) {
                    vm.libraryOps.showFlash("ОШИБКА СЕТИ")
                }
            }
        }
    }

    fun dislike(
        track: Track?,
        skipIfCurrent: Boolean = true,
    ) {
        val rawId = YandexRotorSession.rawTrackId(track)
        if (rawId == null) {
            vm.libraryOps.showFlash("ТОЛЬКО ЯНДЕКС МУЗЫКА")
            return
        }
        YandexRotorSession.setLiked(rawId, false)
        vm.libraryOps.showFlash("✕ ДИЗЛАЙК ОТПРАВЛЕН")
        if (skipIfCurrent && track?.id == vm.state.currentTrack?.id) {
            vm.next()
        }

        scope.launch(Dispatchers.IO) {
            try {
                api.dislikeTrack(rawId)
                YandexRotorSession.entryFor(rawId)?.let { entry ->
                    api.sendRotorFeedback(
                        stationId = entry.stationId,
                        batchId = entry.batchId,
                        type = "dislike",
                        trackId = rawId,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "dislike($rawId) failed: ${e.message}")
                withContext(Dispatchers.Main) {
                    vm.libraryOps.showFlash("ОШИБКА ДИЗЛАЙКА")
                }
            }
        }
    }

    fun applyWaveSettings(settings: YandexWaveSettings) {
        if (!store.current.isSignedIn) {
            vm.libraryOps.showFlash("ВОЙДИТЕ В ЯНДЕКС МУЗЫКУ")
            return
        }
        YandexRotorSession.updateWaveSettings(settings)
        vm.libraryOps.showFlash("⚡ ОБНОВЛЕНИЕ ВОЛНЫ...")

        scope.launch(Dispatchers.IO) {
            try {
                api.updateRotorSettings(YandexRotorSession.STATION_MY_WAVE, settings)
                val first = api.getRotorTracks(YandexRotorSession.STATION_MY_WAVE)
                YandexRotorSession.recordBatch(YandexRotorSession.STATION_MY_WAVE, first)
                api.sendRotorFeedback(YandexRotorSession.STATION_MY_WAVE, first.batchId, "radioStarted")
                val combined = LinkedHashMap<String, Track>()
                first.tracks.forEach { t -> combined[t.id] = YandexRotorSession.toTrack(t) }
                val tailId = first.tracks.lastOrNull()?.id
                if (tailId != null) {
                    val second =
                        try {
                            api.getRotorTracks(YandexRotorSession.STATION_MY_WAVE, queue = tailId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    if (second != null && second.tracks.isNotEmpty()) {
                        YandexRotorSession.recordBatch(YandexRotorSession.STATION_MY_WAVE, second)
                        second.tracks.forEach { t -> combined.putIfAbsent(t.id, YandexRotorSession.toTrack(t)) }
                    }
                }
                val freshTracks = combined.values.toList()
                YandexRotorSession.recordMyWaveTracks(freshTracks, replace = true)
                withContext(Dispatchers.Main) {
                    vm.libraryOps.replaceMyWaveTracks(freshTracks)
                    if (freshTracks.isNotEmpty()) {
                        vm.libraryOps.playTracks(freshTracks, 0)
                    }
                    vm.libraryOps.selectWaveSubTab(LibraryOps.WaveSubTab.LIST)
                    vm.libraryOps.showFlash("⚡ ВОЛНА ОБНОВЛЕНА (${freshTracks.size})")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "applyWaveSettings failed: ${e.message}")
                withContext(Dispatchers.Main) {
                    vm.libraryOps.showFlash("ОШИБКА НАСТРОЕК ВОЛНЫ")
                }
            }
        }
    }

    companion object {
        private const val TAG = "YandexWaveActions"
    }
}
