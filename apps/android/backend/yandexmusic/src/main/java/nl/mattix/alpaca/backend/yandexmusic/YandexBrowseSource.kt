// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.content.Context
import kotlinx.coroutines.CancellationException
import nl.mattix.alpaca.core.model.BrowseCapabilities
import nl.mattix.alpaca.core.model.LibraryAlbum
import nl.mattix.alpaca.core.model.LibraryArtist
import nl.mattix.alpaca.core.model.LibraryPlaylist
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.playback.BrowseSource
import nl.mattix.alpaca.core.playback.SourceUnreachable
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi

/**
 * Exposes Yandex Music (My Wave, Chart, Liked Tracks, Playlists, Artists, Albums, Search)
 * natively inside Yaamp's Winamp Media Library window.
 */
class YandexBrowseSource(context: Context) : BrowseSource {
    private val store = YandexAuthStore.get(context)
    private val api = YandexMusicApi(store)

    override val capabilities: BrowseCapabilities =
        BrowseCapabilities(
            hasArtists = true,
            hasAlbums = true,
            canSearch = true,
            hasPlaylists = true,
            hasCatalogue = true,
        )

    override val available: Boolean get() = store.current.isSignedIn

    override suspend fun artists(): List<LibraryArtist> =
        wrapNetwork {
            api.getLikedArtists().map { a ->
                LibraryArtist(id = a.id, name = a.name, trackCount = a.trackCount)
            }
        }

    override suspend fun albums(artistId: String?): List<LibraryAlbum> =
        wrapNetwork {
            val raw = if (artistId == null) api.getLikedAlbums() else api.getArtistAlbums(artistId)
            raw.map { a ->
                LibraryAlbum(
                    id = a.id,
                    title = a.title,
                    artist = a.artist,
                    year = a.year,
                    trackCount = a.trackCount,
                )
            }
        }

    override suspend fun tracks(albumId: String): List<Track> =
        wrapNetwork {
            api.getAlbumTracks(albumId).map(YandexRotorSession::toTrack)
        }

    override suspend fun playlists(): List<LibraryPlaylist> =
        wrapNetwork {
            val virtual =
                listOf(
                    LibraryPlaylist(id = PL_MY_WAVE, name = "⚡ Моя волна"),
                    LibraryPlaylist(id = PL_LIKED, name = "♥ Мне нравится"),
                    LibraryPlaylist(id = PL_CHART, name = "★ Чарт и Тренды"),
                )
            val userLists =
                api.getUserPlaylists().map { p ->
                    LibraryPlaylist(id = p.id, name = p.title, trackCount = p.trackCount, owner = p.owner)
                }
            virtual + userLists
        }

    override suspend fun playlistTracks(id: String): List<Track> =
        wrapNetwork {
            when {
                id == PL_MY_WAVE -> {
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
                    combined.values.toList().also { YandexRotorSession.recordMyWaveTracks(it, replace = true) }
                }

                id == PL_LIKED -> {
                    val liked = api.getLikedTracks()
                    YandexRotorSession.recordLikedIds(liked.map { it.id })
                    liked.map(YandexRotorSession::toTrack)
                }

                id == PL_CHART -> api.getChartTracks().map(YandexRotorSession::toTrack)

                id.startsWith("pl:") -> {
                    val parts = id.split(":")
                    val uid = parts.getOrNull(1)?.toLongOrNull()
                    val kind = parts.getOrNull(2)?.toLongOrNull()
                    if (parts.size == 3 && uid != null && kind != null) {
                        api.getPlaylistTracks(uid, kind).map(YandexRotorSession::toTrack)
                    } else {
                        emptyList()
                    }
                }

                else -> emptyList()
            }
        }

    override suspend fun search(query: String, limit: Int): List<Track> =
        wrapNetwork {
            api.searchTracks(query, limit).map(YandexRotorSession::toTrack)
        }

    override suspend fun findArtists(query: String, limit: Int): List<LibraryArtist> =
        wrapNetwork {
            api.searchArtists(query, limit).map { a -> LibraryArtist(id = a.id, name = a.name) }
        }

    private inline fun <T> wrapNetwork(block: () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SourceUnreachable(e.message ?: "Yandex Music unreachable", e)
        }

    companion object {
        private const val PL_MY_WAVE = "virtual:my_wave"
        private const val PL_LIKED = "virtual:liked"
        private const val PL_CHART = "virtual:chart"
    }
}
