// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.yandexapi.YandexRotorBatch
import nl.mattix.alpaca.core.yandexapi.YandexTrack
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks which `yandex:<id>` tracks belong to an active "Моя волна" (Rotor) session
 * and their `batchId`, so playback transitions can report `trackStarted`, `trackFinished`,
 * and `skip` feedback, auto-load the next batch, and live-update the open Library list.
 */
object YandexRotorSession {
    const val STATION_MY_WAVE = "user:onyourwave"
    private const val MAX_ENTRIES = 500

    data class Entry(
        val stationId: String,
        val batchId: String,
    )

    private val trackBatches = ConcurrentHashMap<String, Entry>()
    private val _myWaveTracks = MutableStateFlow<List<Track>>(emptyList())
    val myWaveTracks: StateFlow<List<Track>> = _myWaveTracks.asStateFlow()

    fun recordBatch(
        stationId: String,
        batch: YandexRotorBatch,
    ) {
        if (trackBatches.size > MAX_ENTRIES) {
            trackBatches.clear()
        }
        val entry = Entry(stationId = stationId, batchId = batch.batchId)
        batch.tracks.forEach { t ->
            trackBatches[t.id] = entry
        }
    }

    fun recordMyWaveTracks(
        tracks: List<Track>,
        replace: Boolean,
    ) {
        if (replace) {
            _myWaveTracks.value = tracks
            return
        }
        if (tracks.isEmpty()) return
        val existing = _myWaveTracks.value
        val seen = existing.mapTo(HashSet(existing.size + tracks.size)) { it.id }
        val fresh = tracks.filter { seen.add(it.id) }
        if (fresh.isNotEmpty()) {
            _myWaveTracks.value = existing + fresh
        }
    }

    fun entryFor(trackId: String): Entry? = trackBatches[trackId]

    fun toTrack(t: YandexTrack): Track =
        Track(
            id = "yandex:${t.id}",
            artist = t.artist,
            title = t.title,
            durationMs = t.durationMs,
            uri = "yandex:track:${t.id}",
            artworkUri = t.artworkUri,
        )
}
