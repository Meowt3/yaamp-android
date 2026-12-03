// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.compose.ui.graphics.toArgb
import nl.mattix.alpaca.R
import nl.mattix.alpaca.skin.PleditStyle
import nl.mattix.alpaca.state.CurrentSkin
import nl.mattix.alpaca.state.PlaybackRoot

/**
 * Feeds native finger-scrollable rows styled in the current skin's [PleditStyle] into the
 * static ListViews overlaid inside the widget's native LIBRARY and PLAYLIST window frames.
 */
class WidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val blockName = intent.getStringExtra(EXTRA_BLOCK)
        val block = WidgetBlock.entries.firstOrNull { it.name == blockName } ?: WidgetBlock.LIBRARY
        return Factory(applicationContext, block)
    }

    private class Factory(
        private val context: Context,
        private val block: WidgetBlock,
    ) : RemoteViewsFactory {
        private var rows: List<RowData> = emptyList()
        private var normalColor: Int = PleditStyle.DEFAULT.normal.toArgb()
        private var currentColor: Int = PleditStyle.DEFAULT.current.toArgb()
        private var selectedBgColor: Int = PleditStyle.DEFAULT.selectedBg.toArgb()

        private data class RowData(
            val label: String,
            val duration: String,
            val active: Boolean,
            val clickable: Boolean,
        )

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            val style = CurrentSkin.widgetKeyed(context)?.second?.pledit ?: CurrentSkin.cached(context)?.pledit ?: PleditStyle.DEFAULT
            normalColor = style.normal.toArgb()
            currentColor = style.current.toArgb()
            selectedBgColor = style.selectedBg.toArgb()

            rows =
                when (block) {
                    WidgetBlock.LIBRARY -> {
                        WidgetTrackCache.ensureInitialized(context)
                        val page = WidgetTrackCache.page
                        val playingId = runCatching { PlaybackRoot.backend(context).state.value.currentTrack?.id }.getOrNull()
                        if (page.rows.isEmpty()) {
                            listOf(RowData("Пусто", "", active = false, clickable = false))
                        } else {
                            page.rows.map { r ->
                                RowData(
                                    label = r.label,
                                    duration = r.duration,
                                    active = playingId != null && r.trackId == playingId,
                                    clickable = !page.loading && page.error == null,
                                )
                            }
                        }
                    }

                    WidgetBlock.PLAYLIST -> {
                        val state = runCatching { PlaybackRoot.backend(context).state.value }.getOrNull()
                        val queue = state?.queue.orEmpty()
                        val curIdx = state?.currentIndex ?: -1
                        if (queue.isEmpty()) {
                            listOf(RowData("Плейлист пуст", "", active = false, clickable = false))
                        } else {
                            queue.mapIndexed { idx, t ->
                                val title = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
                                val sec = (t.durationMs / 1000L).toInt().coerceAtLeast(0)
                                val dur = if (sec > 0) "%d:%02d".format(sec / 60, sec % 60) else ""
                                RowData(
                                    label = "${idx + 1}. $title",
                                    duration = dur,
                                    active = idx == curIdx,
                                    clickable = true,
                                )
                            }
                        }
                    }

                    else -> emptyList()
                }
        }

        override fun onDestroy() {
            rows = emptyList()
        }

        override fun getCount(): Int = rows.size

        override fun getViewAt(position: Int): RemoteViews {
            val row = rows.getOrNull(position) ?: RowData("", "", active = false, clickable = false)
            val rv = RemoteViews(context.packageName, R.layout.widget_skin_row)
            rv.setTextViewText(R.id.widget_skin_row_title, row.label)
            rv.setTextViewText(R.id.widget_skin_row_duration, row.duration)
            val fg = if (row.active) currentColor else normalColor
            rv.setTextColor(R.id.widget_skin_row_title, fg)
            rv.setTextColor(R.id.widget_skin_row_duration, fg)
            rv.setInt(
                R.id.widget_skin_row_root,
                "setBackgroundColor",
                if (row.active) selectedBgColor else Color.TRANSPARENT,
            )
            if (row.clickable) {
                val fillIn =
                    Intent()
                        .putExtra(WidgetIntents.EXTRA_BLOCK, block.name)
                        .putExtra(WidgetIntents.EXTRA_INDEX, position)
                rv.setOnClickFillInIntent(R.id.widget_skin_row_root, fillIn)
            }
            return rv
        }

        override fun getLoadingView(): RemoteViews? = null

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long = position.toLong()

        override fun hasStableIds(): Boolean = false
    }

    companion object {
        const val EXTRA_BLOCK = "widget_block"
    }
}
