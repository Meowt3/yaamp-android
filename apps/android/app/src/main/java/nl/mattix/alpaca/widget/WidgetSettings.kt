// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import androidx.annotation.StringRes
import nl.mattix.alpaca.R
import nl.mattix.alpaca.state.VisMode
import nl.mattix.andamp.widget.MainWindowWidget

/**
 * Blocks that can be stacked seamlessly inside the home screen widget when resized vertically.
 */
enum class WidgetBlock(
    val labelRu: String,
) {
    PLAYER("Плеер"),
    YANDEX("Яндекс Музыка"),
    PLAYLIST("Плейлист"),
}

/**
 * Quick tabs shown inside the Yandex Music widget block.
 */
enum class WidgetYandexTab(
    val labelRu: String,
    val playlistId: String,
) {
    MY_WAVE("⚡ Волна", "virtual:my_wave"),
    LIKED("♥ Лайки", "virtual:liked"),
    CHART("★ Чарт", "virtual:chart"),
}

/**
 * How big the player is allowed to be in the cell it was given. A cell is almost never a whole
 * number of players wide, so either the art stops short of the edge or it leaves the whole-pixel
 * grid; the listener chooses. The label and the summary are string resources.
 */
enum class WidgetSize(
    @StringRes val label: Int,
    @StringRes val summary: Int,
) {
    /**
     * The exact scale in place of the whole one below it, so the art reaches the edge of the cell.
     * Still uniform, but off the whole-pixel grid of ENGINEERING.md's Pixel rule 2.
     */
    FILL(
        label = R.string.prefs_widget_size_fill,
        summary = R.string.prefs_widget_size_fill_summary,
    ),

    /** The largest whole-number scale that fits. */
    LARGEST(
        label = R.string.prefs_widget_size_largest,
        summary = R.string.prefs_widget_size_largest_summary,
    ),
}

/**
 * How hard the home screen widget works. A widget is not told whether anyone is looking at it, so
 * the listener chooses the rate. Each summary says what the rate costs and what it shows, in terms
 * a listener can see. The label and the summaries are string resources.
 */
enum class WidgetRefresh(
    /** The step of the clock the widget shows. */
    val windowMs: Long,
    /** How long a loop of the analyzer plays before the audio is followed again. */
    val burstMs: Long,
    @StringRes val label: Int,
    @StringRes val summary: Int,
    /**
     * The summary shown when the visualizer is off and the clock is all that moves. Medium and High
     * step the clock the same, so their text is the same.
     */
    @StringRes val timeOnly: Int,
) {
    /** The clock steps every five seconds and the analyzer keeps one loop for half a minute. */
    LOW(
        windowMs = 5_000,
        burstMs = 30_000,
        label = R.string.prefs_widget_refresh_low,
        summary = R.string.prefs_widget_refresh_low_summary,
        timeOnly = R.string.prefs_widget_refresh_low_time_only,
    ),

    /** A ticking clock and a loop replaced every five seconds. */
    MEDIUM(
        windowMs = 1_000,
        burstMs = 5_000,
        label = R.string.prefs_widget_refresh_medium,
        summary = R.string.prefs_widget_refresh_medium_summary,
        timeOnly = R.string.prefs_widget_refresh_ticking_time_only,
    ),

    /**
     * The clock cannot go faster than the second it displays, so this buys the analyzer alone: a
     * loop replaced every two seconds.
     */
    HIGH(
        windowMs = 1_000,
        burstMs = 2_000,
        label = R.string.prefs_widget_refresh_high,
        summary = R.string.prefs_widget_refresh_high_summary,
        timeOnly = R.string.prefs_widget_refresh_ticking_time_only,
    ),
}

/**
 * What the listener chose for the widget, and the defaults. The visualizer is one [VisMode], which
 * already carries Off alongside the two pictures.
 */
data class WidgetSettings(
    val mode: VisMode = VisMode.Analyzer,
    val refresh: WidgetRefresh = WidgetRefresh.MEDIUM,
    val size: WidgetSize = WidgetSize.LARGEST,
    /**
     * Whether only the logo opens the app, not the whole picture. On is for a listener who lands in
     * the app when a finger misses a button.
     */
    val openOnLogo: Boolean = false,
    /**
     * Whether the volume slider takes presses. Off by default: it is the smallest control on the
     * widget and sits beside the seek bar.
     */
    val volumeControl: Boolean = false,
    /** Whether the Yandex Music block is attached when the widget is stretched vertically. */
    val showYandexBlock: Boolean = true,
    /** Whether the current Playlist block is attached when the widget is stretched vertically. */
    val showPlaylistBlock: Boolean = false,
    /** Vertical order of blocks inside the stretched widget. */
    val blockOrder: List<WidgetBlock> = DEFAULT_BLOCK_ORDER,
    /** Active tab inside the Yandex Music widget block. */
    val yandexTab: WidgetYandexTab = WidgetYandexTab.MY_WAVE,
) {
    /** Enabled blocks in the listener's chosen order (PLAYER is always present). */
    val activeBlocks: List<WidgetBlock>
        get() =
            normalizedOrder(blockOrder).filter { block ->
                when (block) {
                    WidgetBlock.PLAYER -> true
                    WidgetBlock.YANDEX -> showYandexBlock
                    WidgetBlock.PLAYLIST -> showPlaylistBlock
                }
            }

    companion object {
        val DEFAULT_BLOCK_ORDER = listOf(WidgetBlock.PLAYER, WidgetBlock.YANDEX, WidgetBlock.PLAYLIST)

        private const val PREFS = "widget"
        private const val KEY_MODE = "settings.vismode"
        private const val KEY_SIZE = "settings.size"
        private const val KEY_LOGO = "settings.openonlogo"
        private const val KEY_VOLUME = "settings.volumecontrol"
        private const val KEY_REFRESH = "settings.refresh"
        private const val KEY_SHOW_YANDEX = "settings.showyandex"
        private const val KEY_SHOW_PLAYLIST = "settings.showplaylist"
        private const val KEY_BLOCK_ORDER = "settings.blockorder"
        private const val KEY_YANDEX_TAB = "settings.yandextab"

        /** The preferences file these live in, which [WidgetSignals.settings] listens to. */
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
                    ?.mapNotNull { name -> WidgetBlock.entries.firstOrNull { it.name == name.trim() } }
                    .orEmpty()
            return WidgetSettings(
                mode = VisMode.entries.firstOrNull { it.name == mode } ?: VisMode.Analyzer,
                refresh = WidgetRefresh.entries.firstOrNull { it.name == stored } ?: WidgetRefresh.MEDIUM,
                size =
                    WidgetSize.entries.firstOrNull { it.name == p.getString(KEY_SIZE, null) }
                        ?: WidgetSize.LARGEST,
                openOnLogo = p.getBoolean(KEY_LOGO, false),
                volumeControl = p.getBoolean(KEY_VOLUME, false),
                showYandexBlock = p.getBoolean(KEY_SHOW_YANDEX, true),
                showPlaylistBlock = p.getBoolean(KEY_SHOW_PLAYLIST, false),
                blockOrder = normalizedOrder(rawOrder),
                yandexTab =
                    WidgetYandexTab.entries.firstOrNull { it.name == p.getString(KEY_YANDEX_TAB, null) }
                        ?: WidgetYandexTab.MY_WAVE,
            )
        }

        /** What the preferences screen calls: saves the choice and redraws every placed widget. */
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
                .putBoolean(KEY_SHOW_YANDEX, settings.showYandexBlock)
                .putBoolean(KEY_SHOW_PLAYLIST, settings.showPlaylistBlock)
                .putString(KEY_BLOCK_ORDER, order.joinToString(",") { it.name })
                .putString(KEY_YANDEX_TAB, settings.yandexTab.name)
                .apply()
        }
    }
}
