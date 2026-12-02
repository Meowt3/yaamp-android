// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.andamp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import nl.mattix.alpaca.state.WindowStore
import nl.mattix.alpaca.widget.WidgetControl
import nl.mattix.alpaca.widget.WidgetFlash
import nl.mattix.alpaca.widget.WidgetIntents
import nl.mattix.alpaca.widget.WidgetSender
import nl.mattix.alpaca.widget.WidgetSlider
import nl.mattix.alpaca.widget.WidgetTrackCache

class MainWindowWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        ids.forEach { WidgetSender.render(context, manager, it, whole = true) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle,
    ) {
        WidgetSender.render(context, manager, id, whole = true)
    }

    override fun onDeleted(
        context: Context,
        ids: IntArray,
    ) {
        WidgetSender.forget(ids)
    }

    override fun onDisabled(context: Context) {
        WidgetSender.forgetAll()
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        WidgetIntents.readPress(intent)?.let { (button, target) ->
            WidgetFlash.flash(WidgetFlash.idOf(button)) { refresh(context) }
            WidgetControl.press(context, button, target)
            holdUntilSent()
            return
        }
        WidgetIntents.readSlide(intent)?.let { (slider, fraction) ->
            WidgetFlash.flash(WidgetFlash.idOf(slider)) { refresh(context) }
            when (slider) {
                WidgetSlider.SEEK -> WidgetControl.seekToFraction(fraction)
                WidgetSlider.VOLUME -> WidgetControl.setVolume(fraction)
            }
            holdUntilSent()
            return
        }
        WidgetIntents.readIndex(intent, WidgetIntents.ACTION_LIB_TAB)?.let { tab ->
            if (tab == 4) {
                // FIND tab opens native Library in the app directly so keyboard works smoothly
                WidgetIntents.openWindow(context, WindowStore.LIBRARY).send()
            } else {
                WidgetTrackCache.selectTab(context, tab)
            }
            holdUntilSent()
            return
        }
        if (intent.action == WidgetIntents.ACTION_LIB_UP) {
            WidgetTrackCache.goUpOrRefresh(context)
            holdUntilSent()
            return
        }
        WidgetIntents.readIndex(intent, WidgetIntents.ACTION_LIB_ROW)?.let { row ->
            WidgetTrackCache.tapRow(context, row)
            holdUntilSent()
            return
        }
        WidgetIntents.readScroll(intent)?.let { (delta, visible) ->
            WidgetTrackCache.scrollBy(context, delta, visible)
            holdUntilSent()
            return
        }
        if (intent.action == WidgetIntents.ACTION_LIB_PLAY) {
            WidgetTrackCache.playAll(context)
            holdUntilSent()
            return
        }
        if (intent.action == WidgetIntents.ACTION_LIB_ADD) {
            WidgetTrackCache.addAll(context)
            holdUntilSent()
            return
        }
        WidgetIntents.readIndex(intent, WidgetIntents.ACTION_PL_ROW)?.let { row ->
            WidgetTrackCache.tapPlaylistRow(context, row)
            holdUntilSent()
            return
        }
        super.onReceive(context, intent)
        holdUntilSent()
    }

    private fun holdUntilSent() {
        val pending = goAsync()
        WidgetSender.afterQueue { pending.finish() }
    }

    companion object {
        fun hasInstances(context: Context) = WidgetSender.hasInstances(context)

        fun refresh(context: Context) = WidgetSender.refresh(context)
    }
}
