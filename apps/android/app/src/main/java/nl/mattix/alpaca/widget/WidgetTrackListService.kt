// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import nl.mattix.alpaca.R
import nl.mattix.alpaca.core.model.Track
import nl.mattix.alpaca.state.PlaybackRoot

/**
 * Feeds scrollable track rows into the home screen widget's attached Yandex Music and Playlist
 * blocks.
 */
class WidgetTrackListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val blockName = intent.getStringExtra(EXTRA_BLOCK)
        val block = WidgetBlock.entries.firstOrNull { it.name == blockName } ?: WidgetBlock.YANDEX
        return Factory(applicationContext, block)
    }

    private class Factory(
        private val context: Context,
        private val block: WidgetBlock,
    ) : RemoteViewsFactory {
        private var items: List<Row> = emptyList()

        private data class Row(
            val title: String,
            val duration: String,
            val index: Int,
            val active: Boolean,
            val clickable: Boolean,
        )

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            items =
                when (block) {
                    WidgetBlock.YANDEX -> buildYandexRows()
                    WidgetBlock.PLAYLIST -> buildPlaylistRows()
                    WidgetBlock.PLAYER -> emptyList()
                }
        }

        private fun buildYandexRows(): List<Row> {
            if (!WidgetTrackCache.isSignedIn(context)) {
                return listOf(Row("Войдите в Яндекс ID в настройках", "", -1, active = false, clickable = false))
            }
            val tab = WidgetSettings.read(context).yandexTab
            val tracks = WidgetTrackCache.tracksFor(tab)
            if (tracks.isEmpty()) {
                val msg =
                    when {
                        WidgetTrackCache.isLoading(tab) -> "Загрузка ${tab.labelRu}..."
                        WidgetTrackCache.errorFor(tab) != null -> "Нет сети · нажмите ↻"
                        else -> "Нажмите ↻ для загрузки"
                    }
                return listOf(Row(msg, "", -1, active = false, clickable = false))
            }
            val currentId = runCatching { PlaybackRoot.backend(context).state.value.currentTrack?.id }.getOrNull()
            return tracks.mapIndexed { idx, t ->
                Row(
                    title = "${idx + 1}. ${formatTrackTitle(t)}",
                    duration = formatDuration(t.durationMs),
                    index = idx,
                    active = currentId != null && t.id == currentId,
                    clickable = true,
                )
            }
        }

        private fun buildPlaylistRows(): List<Row> {
            val state = runCatching { PlaybackRoot.backend(context).state.value }.getOrNull()
            val queue = state?.queue.orEmpty()
            if (queue.isEmpty()) {
                return listOf(Row("Плейлист пуст", "", -1, active = false, clickable = false))
            }
            val currentIdx = state?.currentIndex ?: -1
            return queue.mapIndexed { idx, t ->
                Row(
                    title = "${idx + 1}. ${formatTrackTitle(t)}",
                    duration = formatDuration(t.durationMs),
                    index = idx,
                    active = idx == currentIdx,
                    clickable = true,
                )
            }
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val row = items.getOrNull(position) ?: Row("", "", -1, active = false, clickable = false)
            val rv = RemoteViews(context.packageName, R.layout.widget_track_row)
            rv.setTextViewText(R.id.widget_row_title, row.title)
            rv.setTextViewText(R.id.widget_row_duration, row.duration)
            val textColor = if (row.active) COLOR_ACTIVE else COLOR_NORMAL
            rv.setTextColor(R.id.widget_row_title, textColor)
            rv.setTextColor(R.id.widget_row_duration, if (row.active) COLOR_ACTIVE else COLOR_MUTED)
            rv.setInt(
                R.id.widget_row_root,
                "setBackgroundColor",
                if (row.active) COLOR_ACTIVE_BG else Color.TRANSPARENT,
            )
            if (row.clickable && row.index >= 0) {
                val fillIn =
                    Intent()
                        .putExtra(WidgetIntents.EXTRA_BLOCK, block.name)
                        .putExtra(WidgetIntents.EXTRA_INDEX, row.index)
                rv.setOnClickFillInIntent(R.id.widget_row_root, fillIn)
            }
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long = position.toLong()

        override fun hasStableIds(): Boolean = false

        private fun formatTrackTitle(t: Track): String =
            if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title

        private fun formatDuration(ms: Long): String {
            if (ms <= 0L) return ""
            val totalSec = ms / 1000L
            return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
        }
    }

    companion object {
        const val EXTRA_BLOCK = "widget_block"
        private const val COLOR_ACTIVE = 0xFF4CE0C8.toInt()
        private const val COLOR_ACTIVE_BG = 0x331B5E52
        private const val COLOR_NORMAL = 0xFFD8E2EC.toInt()
        private const val COLOR_MUTED = 0xFF8A99A8.toInt()
    }
}
