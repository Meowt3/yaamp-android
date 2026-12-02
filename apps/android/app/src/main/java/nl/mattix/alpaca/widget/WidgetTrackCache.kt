// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.mattix.alpaca.R
import nl.mattix.alpaca.backend.yandexmusic.YandexBrowseSource
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.state.PlaybackRoot
import nl.mattix.andamp.widget.MainWindowWidget
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory track cache and playback bridge for the stretchable home screen widget's
 * attached Yandex Music and Playlist blocks.
 */
internal object WidgetTrackCache {
    private const val TAG = "WidgetTrackCache"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val yandexTracks = ConcurrentHashMap<WidgetYandexTab, List<Track>>()
    private val loadingTabs = ConcurrentHashMap.newKeySet<WidgetYandexTab>()
    private val errors = ConcurrentHashMap<WidgetYandexTab, String>()

    fun tracksFor(tab: WidgetYandexTab): List<Track> = yandexTracks[tab].orEmpty()

    fun isLoading(tab: WidgetYandexTab): Boolean = tab in loadingTabs

    fun errorFor(tab: WidgetYandexTab): String? = errors[tab]

    fun isSignedIn(context: Context): Boolean = YandexAuthStore.get(context).current.isSignedIn

    fun ensureLoaded(
        context: Context,
        tab: WidgetYandexTab,
        force: Boolean = false,
    ) {
        val app = context.applicationContext
        if (!isSignedIn(app)) return
        if (!force && yandexTracks[tab]?.isNotEmpty() == true) return
        if (!loadingTabs.add(tab)) return
        errors.remove(tab)
        notifyLists(app)
        scope.launch {
            try {
                val browse = YandexBrowseSource(app)
                val loaded = browse.playlistTracks(tab.playlistId)
                yandexTracks[tab] = loaded
                errors.remove(tab)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load widget tab ${tab.name}: ${e.message}")
                errors[tab] = e.message ?: "Ошибка загрузки"
            } finally {
                loadingTabs.remove(tab)
                notifyLists(app)
            }
        }
    }

    fun playYandexTrack(
        context: Context,
        tab: WidgetYandexTab,
        index: Int,
    ) {
        val app = context.applicationContext
        val list = yandexTracks[tab].orEmpty()
        if (index !in list.indices) return
        scope.launch {
            withContext(Dispatchers.Main) {
                runCatching {
                    val backend = PlaybackRoot.backend(app)
                    backend.setQueue(list, startIndex = index)
                    backend.play()
                    notifyLists(app)
                }.onFailure { Log.w(TAG, "Failed to play Yandex track from widget", it) }
            }
        }
    }

    fun playPlaylistTrack(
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
                        notifyLists(app)
                    }
                }.onFailure { Log.w(TAG, "Failed to play playlist track from widget", it) }
            }
        }
    }

    fun notifyLists(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, MainWindowWidget::class.java))
        if (ids.isEmpty()) return
        manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_yandex_list)
        manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_playlist_list)
    }
}
