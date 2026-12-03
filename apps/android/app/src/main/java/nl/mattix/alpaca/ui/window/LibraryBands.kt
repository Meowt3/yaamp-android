// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.ui.window

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import nl.mattix.alpaca.skin.PleditStyle
import nl.mattix.alpaca.state.LibraryOps
import nl.mattix.alpaca.state.WinampState

/**
 * Everything under the words: the background, the rules between the parts, the active tab, the
 * selected row, and whatever the finger is on.
 */
internal fun DrawScope.drawLibraryBands(
    ops: LibraryOps,
    s: WinampState,
    style: PleditStyle,
    width: Int,
    layout: LibraryLayout,
    hasSource: Boolean,
) {
    val band = style.selectedBg
    fill(style.normalBg, 0, 0, width, layout.contentH)
    val categories = ops.visibleCategories
    LibraryLayout.tabCells(width, categories.size).zip(categories) { cell, category ->
        if (category == ops.category || s.pressedWidget == "library.tab.${category.name.lowercase()}") {
            fill(band, cell.start, 0, cell.end, layout.barH)
        }
    }
    for (rule in listOf(layout.barH, layout.headerTop + layout.barH, layout.rowsBottom)) {
        fill(band, 0, rule, width, LibraryLayout.RULE_H)
    }
    // pressed art only where the header does something: up, or open the search
    val tappable = ops.depth > 0 || (ops.canSearch && !ops.searching)
    if (s.pressedWidget == "library.header" && tappable) fill(band, 0, layout.headerTop, width, layout.barH)
    if (hasSource && s.pressedWidget == "library.source") {
        fill(band, width - LibraryLayout.SOURCE_CELL_W, layout.headerTop, width, layout.barH)
    }

    val hasSubTabs = LibraryWavePanels.hasWaveSubTabs(ops)
    val hasNowStrip = LibraryWavePanels.hasGlobalNowStrip(ops, s)
    if (hasSubTabs) {
        val subCells = LibraryLayout.tabCells(width, LibraryWavePanels.SUBTAB_LABELS.size)
        val subTabs = LibraryOps.WaveSubTab.entries
        subCells.zip(subTabs) { cell, subTab ->
            val widgetId = "library.wave.${subTab.name.lowercase()}"
            if (subTab == ops.waveSubTab || s.pressedWidget == widgetId) {
                fill(band, cell.start, layout.rowsTop, cell.end, layout.rowH)
            }
        }
        fill(band, 0, layout.rowsTop + layout.rowH - LibraryLayout.RULE_H, width, LibraryLayout.RULE_H)
    }
    drawRowBands(ops, s, band, width, layout, hasSubTabs, hasNowStrip)
    if (hasNowStrip) {
        val stripTop = layout.rowsBottom - layout.rowH
        fill(band, 0, stripTop, width, LibraryLayout.RULE_H)
        val actionW = LibraryWavePanels.MINI_ACTION_W
        val likeLeft = (width - 2 * actionW).coerceAtLeast(0)
        val dislikeLeft = (width - actionW).coerceAtLeast(0)
        if (ops.globalActiveOpen || s.pressedWidget == "library.now.open") {
            fill(band, 0, stripTop + LibraryLayout.RULE_H, likeLeft, layout.rowH - LibraryLayout.RULE_H)
        }
        if (s.pressedWidget == "library.now.like") {
            fill(band, likeLeft, stripTop + LibraryLayout.RULE_H, dislikeLeft, layout.rowH - LibraryLayout.RULE_H)
        }
        if (s.pressedWidget == "library.now.dislike") {
            fill(band, dislikeLeft, stripTop + LibraryLayout.RULE_H, width, layout.rowH - LibraryLayout.RULE_H)
        }
    }
    if (ops.canPlayPage) drawBarBands(ops, s, band, width, layout)
    if (ops.canOrder && s.pressedWidget == "library.order") {
        fill(band, width - LibraryLayout.ORDER_CELL_W, layout.barTop, width, layout.barH)
    }
}

/** The band under the selected, pressed and picked rows, and the rule under a section's heading. */
private fun DrawScope.drawRowBands(
    ops: LibraryOps,
    s: WinampState,
    band: Color,
    width: Int,
    layout: LibraryLayout,
    hasSubTabs: Boolean,
    hasNowStrip: Boolean,
) {
    val rowsW = width - LibraryLayout.SCROLLBAR_W
    val listTop = layout.rowsTop + if (hasSubTabs) layout.rowH else 0
    val listVisible = (layout.visibleRows - (if (hasSubTabs) 1 else 0) - (if (hasNowStrip) 1 else 0)).coerceAtLeast(1)
    val panelMode = ops.showingActiveTrack || ops.showingWaveSettings
    val panelRows =
        if (panelMode) {
            LibraryWavePanels.activePanelRows(
                ops,
                s,
                nl.mattix.alpaca.backend.yandexmusic.YandexRotorSession.likedTrackIds.value,
                nl.mattix.alpaca.backend.yandexmusic.YandexRotorSession.waveSettings.value,
            )
        } else {
            emptyList()
        }
    val totalRows = if (panelMode) panelRows.size else ops.rows.size
    for (at in 0 until listVisible) {
        val index = s.libraryScroll + at
        if (index >= totalRows) break
        val top = listTop + at * layout.rowH
        val banded =
            if (panelMode) {
                index == s.libraryPressedRow
            } else {
                index == s.librarySelected || index == s.libraryPressedRow || index in ops.chosen
            }
        if (banded) fill(band, 0, top, rowsW, layout.rowH)
        val isHeading = if (panelMode) panelRows[index].heading else ops.headingAt(index)
        if (isHeading) fill(band, 0, top + layout.rowH - LibraryLayout.RULE_H, rowsW, LibraryLayout.RULE_H)
    }
}

/** The band under a pressed cell of the bar; the cells are there only where PLAY and ADD act. */
private fun DrawScope.drawBarBands(
    ops: LibraryOps,
    s: WinampState,
    band: Color,
    width: Int,
    layout: LibraryLayout,
) {
    val cells = LibraryLayout.BarCells(width)
    val top = layout.barTop
    when (s.pressedWidget) {
        "library.new" -> {
            if (ops.category == LibraryOps.Category.RADIO &&
                !ops.searching
            ) {
                fill(band, cells.newLeft, top, cells.playLeft, layout.barH)
            }
        }

        "library.delete" -> {
            if (ops.canDeletePage) fill(band, cells.deleteLeft, top, cells.playLeft, layout.barH)
        }

        "library.play" -> {
            fill(band, cells.playLeft, top, cells.addLeft, layout.barH)
        }

        "library.add" -> {
            fill(band, cells.addLeft, top, width, layout.barH)
        }
    }
}

/** A rectangle of [color] from [left] to [right], [height] tall from [top], in virtual px. */
internal fun DrawScope.fill(
    color: Color,
    left: Int,
    top: Int,
    right: Int,
    height: Int,
) = drawRect(color, Offset(left.toFloat(), top.toFloat()), Size((right - left).toFloat(), height.toFloat()))
