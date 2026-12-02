// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import nl.mattix.alpaca.core.yandexapi.YandexRotorBatch
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks which `yandex:<id>` tracks belong to an active "Моя волна" (Rotor) session
 * and their `batchId`, so playback transitions can report `trackStarted`, `trackFinished`,
 * and `skip` feedback to Yandex Music.
 */
internal object YandexRotorSession {
    const val STATION_MY_WAVE = "user:onyourwave"

    data class Entry(
        val stationId: String,
        val batchId: String,
    )

    private val trackBatches = ConcurrentHashMap<String, Entry>()

    fun recordBatch(
        stationId: String,
        batch: YandexRotorBatch,
    ) {
        val entry = Entry(stationId = stationId, batchId = batch.batchId)
        batch.tracks.forEach { t ->
            trackBatches[t.id] = entry
        }
    }

    fun entryFor(trackId: String): Entry? = trackBatches[trackId]
}
