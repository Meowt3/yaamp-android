// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import androidx.annotation.StringRes
import nl.mattix.alpaca.R
import nl.mattix.alpaca.state.VisMode
import nl.mattix.andamp.widget.MainWindowWidget

/**
 * Native player windows that can be attached seamlessly inside the home screen widget when
 * resized vertically.
 */
enum class WidgetBlock(
    val labelRu: String,
) {
    PLAYER("Плеер (MAIN)"),
    LIBRARY("Библиотека / Яндекс Музыка (LIBRARY)"),
    PLAYLIST("Плейлист (PL)"),
    EQ("Эквалайзер (EQ)"),
}

enum class WidgetSize(
    @StringRes val label: Int,
    @StringRes val summary: Int,
) {
    FILL(
        label = R.string.prefs_widget_size_fill,
        summary = R.string.prefs_widget_size_fill_summary,
    ),
    LARGEST(
        label = R.string.prefs_widget_size_largest,
        summary = R.string.prefs_widget_size_largest_summary,
    ),
}

enum class WidgetRefresh(
    val windowMs: Long,
    val burstMs: Long,
    @StringRes val label: Int,
    @StringRes val summary: Int,
    @StringRes val timeOnly: Int,
) {
    LOW(
        windowMs = 5_000,
        burstMs = 30_000,
        label = R.string.prefs_widget_refresh_low,
        summary = R.string.prefs_widget_refresh_low_summary,
        timeOnly = R.string.prefs_widget_refresh_low_time_only,
    ),
    MEDIUM(
        windowMs = 1_000,
        burstMs = 5_000,
        label = R.string.prefs_widget_refresh_medium,
        summary = R.string.prefs_widget_refresh_medium_summary,
        timeOnly = R.string.prefs_widget_refresh_ticking_time_only,
    ),
    HIGH(
        windowMs = 1_000,
        burstMs = 2_000,
        label = R.string.prefs_widget_refresh_high,
        summary = R.string.prefs_widget_refresh_high_summary,
        timeOnly = R.string.prefs_widget_refresh_ticking_time_only,
    ),
}

data class WidgetSettings(
    val mode: VisMode = VisMode.Analyzer,
    val refresh: WidgetRefresh = WidgetRefresh.MEDIUM,
    val size: WidgetSize = WidgetSize.LARGEST,
    val openOnLogo: Boolean = false,
    val volumeControl: Boolean = false,
    val showLibraryBlock: Boolean = true,
    val showPlaylistBlock: Boolean = false,
    val showEqBlock: Boolean = false,
    val blockOrder: List<WidgetBlock> = DEFAULT_BLOCK_ORDER,
) {
    val activeBlocks: List<WidgetBlock>
        get() =
            normalizedOrder(blockOrder).filter { block ->
                when (block) {
                    WidgetBlock.PLAYER -> true
                    WidgetBlock.LIBRARY -> showLibraryBlock
                    WidgetBlock.PLAYLIST -> showPlaylistBlock
                    WidgetBlock.EQ -> showEqBlock
                }
            }

    companion object {
        val DEFAULT_BLOCK_ORDER = listOf(WidgetBlock.PLAYER, WidgetBlock.LIBRARY, WidgetBlock.EQ, WidgetBlock.PLAYLIST)

        private const val PREFS = "widget"
        private const val KEY_MODE = "settings.vismode"
        private const val KEY_SIZE = "settings.size"
        private const val KEY_LOGO = "settings.openonlogo"
        private const val KEY_VOLUME = "settings.volumecontrol"
        private const val KEY_REFRESH = "settings.refresh"
        private const val KEY_SHOW_LIBRARY = "settings.showyandex"
        private const val KEY_SHOW_PLAYLIST = "settings.showplaylist"
        private const val KEY_SHOW_EQ = "settings.showeq"
        private const val KEY_BLOCK_ORDER = "settings.blockorder"

        fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun normalizedOrder(raw: List<WidgetBlock>): List<WidgetBlock> {
            val seen = LinkedHashSet<WidgetBlock>()
            raw.forEach { seen.add(it) }
            DEFAULT_BLOCK_ORDER.forEach { seen.add(it) }
            return seen.toList()
        }

        fun read(context: Context): WidgetSettings {
            val p = prefs(context)
            val stored = p.getString(KEY_REFRESH, null)
            val mode = p.getString(KEY_MODE, null)
            val rawOrder =
                p.getString(KEY_BLOCK_ORDER, null)
                    ?.split(',')
                    ?.mapNotNull { name ->
                        val mapped = if (name.trim() == "YANDEX") "LIBRARY" else name.trim()
                        WidgetBlock.entries.firstOrNull { it.name == mapped }
                    }.orEmpty()
            return WidgetSettings(
                mode = VisMode.entries.firstOrNull { it.name == mode } ?: VisMode.Analyzer,
                refresh = WidgetRefresh.entries.firstOrNull { it.name == stored } ?: WidgetRefresh.MEDIUM,
                size =
                    WidgetSize.entries.firstOrNull { it.name == p.getString(KEY_SIZE, null) }
                        ?: WidgetSize.LARGEST,
                openOnLogo = p.getBoolean(KEY_LOGO, false),
                volumeControl = p.getBoolean(KEY_VOLUME, false),
                showLibraryBlock = p.getBoolean(KEY_SHOW_LIBRARY, true),
                showPlaylistBlock = p.getBoolean(KEY_SHOW_PLAYLIST, false),
                showEqBlock = p.getBoolean(KEY_SHOW_EQ, false),
                blockOrder = normalizedOrder(rawOrder),
            )
        }

        fun update(
            context: Context,
            settings: WidgetSettings,
        ) {
            write(context, settings)
            MainWindowWidget.refresh(context)
        }

        fun write(
            context: Context,
            settings: WidgetSettings,
        ) {
            val order = normalizedOrder(settings.blockOrder)
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MODE, settings.mode.name)
                .putString(KEY_REFRESH, settings.refresh.name)
                .putString(KEY_SIZE, settings.size.name)
                .putBoolean(KEY_LOGO, settings.openOnLogo)
                .putBoolean(KEY_VOLUME, settings.volumeControl)
                .putBoolean(KEY_SHOW_LIBRARY, settings.showLibraryBlock)
                .putBoolean(KEY_SHOW_PLAYLIST, settings.showPlaylistBlock)
                .putBoolean(KEY_SHOW_EQ, settings.showEqBlock)
                .putString(KEY_BLOCK_ORDER, order.joinToString(",") { it.name })
                .apply()
        }
    }
}
