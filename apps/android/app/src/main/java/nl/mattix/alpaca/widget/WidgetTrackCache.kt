// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.mattix.alpaca.backend.yandexmusic.YandexBrowseSource
import nl.mattix.alpaca.backend.yandexmusic.YandexRotorSession
import nl.mattix.alpaca.core.model.LibraryAlbum
import nl.mattix.alpaca.core.model.LibraryArtist
import nl.mattix.alpaca.core.model.LibraryPlaylist
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.state.PlaybackRoot
import nl.mattix.andamp.widget.MainWindowWidget
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Holds the navigation state and loaded data for the native LIBRARY window rendered inside
 * the stretchable home screen widget.
 */
internal object WidgetTrackCache {
    private const val TAG = "WidgetTrackCache"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val TABS = listOf("ARTISTS", "ALBUMS", "LISTS", "RADIO", "FIND")

    data class Row(
        val label: String,
        val duration: String = "",
        val trackId: String? = null,
    )

    data class Page(
        val activeTab: Int = 2, // LISTS by default
        val header: String = "⚡ МОЯ ВОЛНА",
        val canGoBack: Boolean = true,
        val rows: List<Row> = emptyList(),
        val tracks: List<Track>? = null,
        val status: String = "",
        val scroll: Int = 0,
        val loading: Boolean = false,
        val error: String? = null,
    )

    private sealed class Level {
        data object ArtistsRoot : Level()
        data class ArtistAlbums(val artist: LibraryArtist) : Level()
        data object AlbumsRoot : Level()
        data class AlbumTracks(val album: LibraryAlbum) : Level()
        data object ListsRoot : Level()
        data class PlaylistTracks(val playlist: LibraryPlaylist) : Level()
    }

    private val rev = AtomicInteger(0)
    val revision: Int get() = rev.get()

    @Volatile
    var page: Page = Page()
        private set

    @Volatile
    private var level: Level = Level.PlaylistTracks(LibraryPlaylist("virtual:my_wave", "⚡ Моя волна"))

    @Volatile
    private var artists: List<LibraryArtist> = emptyList()

    @Volatile
    private var albums: List<LibraryAlbum> = emptyList()

    @Volatile
    private var playlists: List<LibraryPlaylist> = emptyList()

    @Volatile
    private var initialized = false

    private val fetching = AtomicBoolean(false)

    fun ensureInitialized(context: Context) {
        if (initialized) {
            syncLiveMyWave()
            return
        }
        val app = context.applicationContext
        if (!YandexAuthStore.get(app).current.isSignedIn) {
            page =
                Page(
                    activeTab = 2,
                    header = "LISTS",
                    canGoBack = false,
                    rows = listOf(Row("Войдите в Яндекс ID в настройках")),
                    status = "0 TRACKS",
                )
            initialized = true
            rev.incrementAndGet()
            return
        }
        initialized = true
        loadLevel(app, level)
    }

    private fun syncLiveMyWave() {
        val currentLevel = level
        if (currentLevel is Level.PlaylistTracks && currentLevel.playlist.id == "virtual:my_wave") {
            val live = YandexRotorSession.myWaveTracks.value
            val shown = page.tracks.orEmpty()
            if (live.size > shown.size) {
                page = buildTracksPage(activeTab = 2, header = currentLevel.playlist.name, tracks = live, scroll = page.scroll)
                rev.incrementAndGet()
            }
        }
    }

    fun selectTab(
        context: Context,
        tabIndex: Int,
    ) {
        val app = context.applicationContext
        when (tabIndex) {
            0 -> loadLevel(app, Level.ArtistsRoot)
            1 -> loadLevel(app, Level.AlbumsRoot)
            2 -> loadLevel(app, Level.ListsRoot)
            3 -> loadLevel(app, Level.PlaylistTracks(LibraryPlaylist("virtual:my_wave", "⚡ Моя волна")))
            else -> Unit
        }
    }

    fun goUpOrRefresh(context: Context) {
        val app = context.applicationContext
        val next =
            when (level) {
                is Level.ArtistAlbums -> Level.ArtistsRoot
                is Level.AlbumTracks -> Level.AlbumsRoot
                is Level.PlaylistTracks -> Level.ListsRoot
                else -> level
            }
        loadLevel(app, next)
    }

    fun scrollBy(
        context: Context,
        delta: Int,
        visibleRows: Int,
    ) {
        val cur = page
        val maxScroll = (cur.rows.size - visibleRows).coerceAtLeast(0)
        val nextScroll = (cur.scroll + delta).coerceIn(0, maxScroll)
        if (nextScroll != cur.scroll) {
            page = cur.copy(scroll = nextScroll)
            rev.incrementAndGet()
            MainWindowWidget.refresh(context)
        }
    }

    fun tapRow(
        context: Context,
        visibleRowIndex: Int,
    ) {
        val app = context.applicationContext
        val cur = page
        val absoluteIndex = cur.scroll + visibleRowIndex
        val tracks = cur.tracks
        if (tracks != null) {
            if (absoluteIndex in tracks.indices) {
                playTracks(app, tracks, absoluteIndex, enqueueOnly = false)
            }
            return
        }
        when (level) {
            Level.ArtistsRoot -> artists.getOrNull(absoluteIndex)?.let { loadLevel(app, Level.ArtistAlbums(it)) }
            is Level.ArtistAlbums -> albums.getOrNull(absoluteIndex)?.let { loadLevel(app, Level.AlbumTracks(it)) }
            Level.AlbumsRoot -> albums.getOrNull(absoluteIndex)?.let { loadLevel(app, Level.AlbumTracks(it)) }
            Level.ListsRoot -> playlists.getOrNull(absoluteIndex)?.let { loadLevel(app, Level.PlaylistTracks(it)) }
            else -> Unit
        }
    }

    fun playAll(context: Context) {
        val tracks = page.tracks ?: return
        if (tracks.isNotEmpty()) playTracks(context.applicationContext, tracks, 0, enqueueOnly = false)
    }

    fun addAll(context: Context) {
        val tracks = page.tracks ?: return
        if (tracks.isNotEmpty()) playTracks(context.applicationContext, tracks, 0, enqueueOnly = true)
    }

    fun tapPlaylistRow(
        context: Context,
        index: Int,
    ) {
        val app = context.applicationContext
        scope.launch {
            withContext(Dispatchers.Main) {
                runCatching {
                    val backend = PlaybackRoot.backend(app)
                    if (index in backend.state.value.queue.indices) {
                        backend.playAt(index)
                        rev.incrementAndGet()
                        MainWindowWidget.refresh(app)
                    }
                }.onFailure { Log.w(TAG, "Failed to play playlist row", it) }
            }
        }
    }

    private fun playTracks(
        app: Context,
        tracks: List<Track>,
        startIndex: Int,
        enqueueOnly: Boolean,
    ) {
        scope.launch {
            withContext(Dispatchers.Main) {
                runCatching {
                    val backend = PlaybackRoot.backend(app)
                    if (enqueueOnly) {
                        backend.enqueue(tracks)
                    } else {
                        backend.setQueue(tracks, startIndex = startIndex)
                        backend.play()
                    }
                    rev.incrementAndGet()
                    MainWindowWidget.refresh(app)
                }.onFailure { Log.w(TAG, "Failed to play tracks from widget", it) }
            }
        }
    }

    private fun loadLevel(
        app: Context,
        target: Level,
    ) {
        level = target
        val tab =
            when (target) {
                Level.ArtistsRoot, is Level.ArtistAlbums -> 0
                Level.AlbumsRoot, is Level.AlbumTracks -> 1
                Level.ListsRoot, is Level.PlaylistTracks -> 2
            }
        val header =
            when (target) {
                Level.ArtistsRoot -> "ARTISTS"
                is Level.ArtistAlbums -> target.artist.name
                Level.AlbumsRoot -> "ALBUMS"
                is Level.AlbumTracks -> target.album.title
                Level.ListsRoot -> "LISTS"
                is Level.PlaylistTracks -> target.playlist.name
            }
        val canBack = target !is Level.ArtistsRoot && target !is Level.AlbumsRoot && target !is Level.ListsRoot
        page =
            Page(
                activeTab = tab,
                header = header,
                canGoBack = canBack,
                rows = listOf(Row("Загрузка...")),
                status = "...",
                loading = true,
            )
        rev.incrementAndGet()
        MainWindowWidget.refresh(app)

        if (!fetching.compareAndSet(false, true)) return
        scope.launch {
            try {
                val browse = YandexBrowseSource(app)
                val loadedPage =
                    when (target) {
                        Level.ArtistsRoot -> {
                            val list = browse.artists()
                            artists = list
                            Page(
                                activeTab = 0,
                                header = "ARTISTS",
                                canGoBack = false,
                                rows = list.map { Row(it.name, it.trackCount?.toString().orEmpty()) },
                                status = "${list.size} ARTISTS",
                            )
                        }

                        is Level.ArtistAlbums -> {
                            val list = browse.albums(target.artist.id)
                            albums = list
                            Page(
                                activeTab = 0,
                                header = target.artist.name,
                                canGoBack = true,
                                rows = list.map { Row(it.title, it.year?.toString().orEmpty()) },
                                status = "${list.size} ALBUMS",
                            )
                        }

                        Level.AlbumsRoot -> {
                            val list = browse.albums(null)
                            albums = list
                            Page(
                                activeTab = 1,
                                header = "ALBUMS",
                                canGoBack = false,
                                rows = list.map { Row(if (it.artist.isNotBlank()) "${it.artist} - ${it.title}" else it.title, it.year?.toString().orEmpty()) },
                                status = "${list.size} ALBUMS",
                            )
                        }

                        is Level.AlbumTracks -> {
                            val list = browse.tracks(target.album.id)
                            buildTracksPage(activeTab = 1, header = target.album.title, tracks = list, scroll = 0)
                        }

                        Level.ListsRoot -> {
                            val list = browse.playlists()
                            playlists = list
                            Page(
                                activeTab = 2,
                                header = "LISTS",
                                canGoBack = false,
                                rows = list.map { Row(it.name, it.trackCount?.toString().orEmpty()) },
                                status = "${list.size} LISTS",
                            )
                        }

                        is Level.PlaylistTracks -> {
                            val list = browse.playlistTracks(target.playlist.id)
                            buildTracksPage(activeTab = 2, header = target.playlist.name, tracks = list, scroll = 0)
                        }
                    }
                page = loadedPage
            } catch (e: Exception) {
                Log.w(TAG, "Widget library load failed: ${e.message}")
                page =
                    Page(
                        activeTab = tab,
                        header = header,
                        canGoBack = canBack,
                        rows = listOf(Row("Ошибка сети · нажмите на заголовок")),
                        status = "OFFLINE",
                        error = e.message,
                    )
            } finally {
                fetching.set(false)
                rev.incrementAndGet()
                MainWindowWidget.refresh(app)
            }
        }
    }

    private fun buildTracksPage(
        activeTab: Int,
        header: String,
        tracks: List<Track>,
        scroll: Int,
    ): Page {
        val totalSec = tracks.sumOf { (it.durationMs / 1000L).coerceAtLeast(0L) }
        val totalStr = "%d:%02d".format(totalSec / 60L, totalSec % 60L)
        val rows =
            tracks.mapIndexed { idx, t ->
                val title = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
                val sec = (t.durationMs / 1000L).toInt().coerceAtLeast(0)
                val dur = if (sec > 0) "%d:%02d".format(sec / 60, sec % 60) else ""
                Row("${idx + 1}. $title", dur, t.id)
            }
        return Page(
            activeTab = activeTab,
            header = header,
            canGoBack = true,
            rows = rows,
            tracks = tracks,
            status = "${tracks.size} TRACKS  $totalStr",
            scroll = scroll,
        )
    }
}
