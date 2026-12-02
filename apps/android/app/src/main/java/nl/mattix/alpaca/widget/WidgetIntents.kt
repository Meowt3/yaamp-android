// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import nl.mattix.alpaca.MainActivity
import nl.mattix.andamp.widget.MainWindowWidget

internal object WidgetIntents {
    const val ACTION_PRESS = "nl.mattix.andamp.widget.PRESS"
    const val ACTION_SLIDE = "nl.mattix.andamp.widget.SLIDE"
    const val ACTION_LIB_TAB = "nl.mattix.andamp.widget.LIB_TAB"
    const val ACTION_LIB_UP = "nl.mattix.andamp.widget.LIB_UP"
    const val ACTION_LIB_ROW = "nl.mattix.andamp.widget.LIB_ROW"
    const val ACTION_LIB_SCROLL = "nl.mattix.andamp.widget.LIB_SCROLL"
    const val ACTION_LIB_PLAY = "nl.mattix.andamp.widget.LIB_PLAY"
    const val ACTION_LIB_ADD = "nl.mattix.andamp.widget.LIB_ADD"
    const val ACTION_PL_ROW = "nl.mattix.andamp.widget.PL_ROW"

    private const val MENU_CODE = 9_000
    private const val WINDOW_CODE_BASE = 9_100
    private const val LIB_TAB_BASE = 9_200
    private const val LIB_ROW_BASE = 9_300
    private const val PL_ROW_BASE = 9_400
    private const val LIB_UP_CODE = 9_500
    private const val LIB_SCROLL_UP_CODE = 9_501
    private const val LIB_SCROLL_DOWN_CODE = 9_502
    private const val LIB_PLAY_CODE = 9_503
    private const val LIB_ADD_CODE = 9_504

    private const val EXTRA_BUTTON = "button"
    private const val EXTRA_TARGET = "target"
    private const val EXTRA_SLIDER = "slider"
    private const val EXTRA_FRACTION = "fraction"
    private const val EXTRA_INDEX = "index"
    private const val EXTRA_DELTA = "delta"
    private const val EXTRA_VISIBLE = "visible"

    private const val SLIDE_CODES = 1_000
    private const val SLIDE_STRIDE = 1_000

    fun slideRequestCode(
        slider: WidgetSlider,
        fraction: Float,
    ) = SLIDE_CODES + slider.ordinal * SLIDE_STRIDE + (fraction * (SLIDE_STRIDE - 1)).toInt()

    fun press(
        context: Context,
        button: WidgetButton,
        target: Boolean,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            button.ordinal,
            Intent(context, MainWindowWidget::class.java)
                .setAction(ACTION_PRESS)
                .putExtra(EXTRA_BUTTON, button.name)
                .putExtra(EXTRA_TARGET, target),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun slide(
        context: Context,
        step: SliderStep,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            slideRequestCode(step.slider, step.fraction),
            Intent(context, MainWindowWidget::class.java)
                .setAction(ACTION_SLIDE)
                .putExtra(EXTRA_SLIDER, step.slider.name)
                .putExtra(EXTRA_FRACTION, step.fraction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun menu(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            MENU_CODE,
            Intent(context, WidgetMenuActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun openWindow(
        context: Context,
        windowId: String,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            WINDOW_CODE_BASE + (windowId.hashCode() and 0xFF),
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_WINDOW, windowId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libTab(context: Context, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            LIB_TAB_BASE + index,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_LIB_TAB).putExtra(EXTRA_INDEX, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libUp(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            LIB_UP_CODE,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_LIB_UP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libRow(context: Context, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            LIB_ROW_BASE + index,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_LIB_ROW).putExtra(EXTRA_INDEX, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libScroll(context: Context, delta: Int, visibleRows: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            if (delta < 0) LIB_SCROLL_UP_CODE else LIB_SCROLL_DOWN_CODE,
            Intent(context, MainWindowWidget::class.java)
                .setAction(ACTION_LIB_SCROLL)
                .putExtra(EXTRA_DELTA, delta)
                .putExtra(EXTRA_VISIBLE, visibleRows),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libPlay(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            LIB_PLAY_CODE,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_LIB_PLAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun libAdd(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            LIB_ADD_CODE,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_LIB_ADD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun plRow(context: Context, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            PL_ROW_BASE + index,
            Intent(context, MainWindowWidget::class.java).setAction(ACTION_PL_ROW).putExtra(EXTRA_INDEX, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun readPress(intent: Intent): Pair<WidgetButton, Boolean>? {
        if (intent.action != ACTION_PRESS) return null
        val name = intent.getStringExtra(EXTRA_BUTTON) ?: return null
        val button = runCatching { WidgetButton.valueOf(name) }.getOrNull() ?: return null
        return button to intent.getBooleanExtra(EXTRA_TARGET, false)
    }

    fun readSlide(intent: Intent): Pair<WidgetSlider, Float>? {
        if (intent.action != ACTION_SLIDE) return null
        val name = intent.getStringExtra(EXTRA_SLIDER) ?: return null
        val fraction = intent.getFloatExtra(EXTRA_FRACTION, -1f)
        if (fraction < 0f) return null
        val slider = runCatching { WidgetSlider.valueOf(name) }.getOrNull() ?: return null
        return slider to fraction
    }

    fun readIndex(intent: Intent, action: String): Int? {
        if (intent.action != action) return null
        val idx = intent.getIntExtra(EXTRA_INDEX, -1)
        return idx.takeIf { it >= 0 }
    }

    fun readScroll(intent: Intent): Pair<Int, Int>? {
        if (intent.action != ACTION_LIB_SCROLL) return null
        return intent.getIntExtra(EXTRA_DELTA, 0) to intent.getIntExtra(EXTRA_VISIBLE, 5)
    }
}
