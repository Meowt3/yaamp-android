// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import nl.mattix.alpaca.skin.Skin
import nl.mattix.alpaca.state.CurrentSkin
import nl.mattix.alpaca.state.PlaybackRoot
import nl.mattix.alpaca.state.WinampState
import nl.mattix.alpaca.ui.window.LibraryLayout
import nl.mattix.alpaca.ui.window.MAIN_W
import nl.mattix.alpaca.ui.window.PlaylistTextRasterizer
import nl.mattix.alpaca.ui.window.frameFor
import nl.mattix.alpaca.wal.WalStill
import kotlin.math.roundToInt

/**
 * Renders the native LIBRARY, PLAYLIST, and EQ windows directly from the main player's own
 * skin engine ([frameFor], [Skin.pledit], [WalStill]) into bitmaps for the home screen widget,
 * returning exact tap target rectangles in widget pixels.
 */
internal object WidgetNativeWindows {
    const val MAX_TAP_ROWS = 10

    data class RenderedBlock(
        val bitmap: Bitmap,
        val widthPx: Int,
        val heightPx: Int,
        val tabRects: List<WidgetLayout.Rect> = emptyList(),
        val headerRect: WidgetLayout.Rect? = null,
        val rowRects: List<WidgetLayout.Rect> = emptyList(),
        val scrollUpRect: WidgetLayout.Rect? = null,
        val scrollDownRect: WidgetLayout.Rect? = null,
        val playRect: WidgetLayout.Rect? = null,
        val addRect: WidgetLayout.Rect? = null,
        val visibleRows: Int = 0,
    )

    fun renderEq(
        still: WalStill,
        layout: WidgetLayout,
        state: WinampState,
        atMs: Long,
    ): RenderedBlock? {
        val raw =
            still.main(
                WalStill.stillOf(state, atMs, shaded = false).copy(window = WalStill.EQUALIZER),
            )?.asAndroidBitmap() ?: return null
        val w = layout.widthPx
        val h = (raw.height * layout.factor).roundToInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply { setScale(w.toFloat() / raw.width, h.toFloat() / raw.height) }
        Canvas(out).drawBitmap(raw, m, Paint().apply { isFilterBitmap = false })
        return RenderedBlock(bitmap = out, widthPx = w, heightPx = h)
    }

    fun renderLibrary(
        context: Context,
        layout: WidgetLayout,
        targetHeightPx: Int,
    ): RenderedBlock? {
        val skin = CurrentSkin.widgetKeyed(context)?.second ?: CurrentSkin.cached(context) ?: return null
        val frame = frameFor(skin)
        val rowH = LibraryLayout.ROW_H
        val targetVirtualH = (targetHeightPx / layout.factor).roundToInt()
        val maxRows =
            ((targetVirtualH - frame.chromeH - LibraryLayout.furnitureH(rowH)) / rowH)
                .coerceIn(3, MAX_TAP_ROWS)
        val libLayout = LibraryLayout(visibleRows = maxRows, width = MAIN_W, rowH = rowH)
        val virtualW = libLayout.width
        val virtualH = libLayout.height(frame)
        val page = WidgetTrackCache.page
        val playingId = runCatching { PlaybackRoot.backend(context).state.value.currentTrack?.id }.getOrNull()

        val bitmap =
            renderSkinnedListWindow(
                context = context,
                skin = skin,
                title = LibraryLayout.TITLE,
                layout = layout,
                libLayout = libLayout,
                tabs = WidgetTrackCache.TABS,
                activeTab = page.activeTab,
                headerText = if (page.canGoBack) "..  ${page.header}" else page.header,
                rows = page.rows.drop(page.scroll).take(maxRows),
                playingTrackId = playingId,
                statusText = page.status,
                showPlayAdd = true,
                scrollFraction =
                    if (page.rows.size > maxRows) {
                        page.scroll.toFloat() / (page.rows.size - maxRows)
                    } else {
                        0f
                    },
            )

        val f = layout.factor
        fun toPx(x: Int, y: Int, w: Int, h: Int) =
            WidgetLayout.Rect(
                (x * f).roundToInt(),
                (y * f).roundToInt(),
                (w * f).roundToInt().coerceAtLeast(1),
                (h * f).roundToInt().coerceAtLeast(1),
            )

        val listW = libLayout.listWidth(frame)
        val rowsW = libLayout.rowsWidth(frame)
        val tabCells = LibraryLayout.tabCells(listW, WidgetTrackCache.TABS.size)
        val tabRects = tabCells.map { c -> toPx(frame.leftW + c.start, frame.titleH, c.end - c.start, rowH) }
        val headerRect = toPx(frame.leftW, frame.titleH + libLayout.headerTop, listW, rowH)
        val rowRects =
            (0 until maxRows).map { i ->
                toPx(frame.leftW, frame.titleH + libLayout.rowsTop + i * rowH, rowsW, rowH)
            }
        val scrollX = frame.leftW + rowsW
        val scrollHalfH = (libLayout.rowsH / 2).coerceAtLeast(rowH)
        val scrollUpRect = toPx(scrollX, frame.titleH + libLayout.rowsTop, LibraryLayout.SCROLLBAR_W + 6, scrollHalfH)
        val scrollDownRect = toPx(scrollX, frame.titleH + libLayout.rowsTop + scrollHalfH, LibraryLayout.SCROLLBAR_W + 6, libLayout.rowsH - scrollHalfH)
        val barCells = LibraryLayout.BarCells(listW)
        val playRect = toPx(frame.leftW + barCells.playLeft, frame.titleH + libLayout.barTop, barCells.addLeft - barCells.playLeft, libLayout.barH)
        val addRect = toPx(frame.leftW + barCells.addLeft, frame.titleH + libLayout.barTop, listW - barCells.addLeft, libLayout.barH)

        return RenderedBlock(
            bitmap = bitmap,
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            tabRects = tabRects,
            headerRect = headerRect,
            rowRects = rowRects,
            scrollUpRect = scrollUpRect,
            scrollDownRect = scrollDownRect,
            playRect = playRect,
            addRect = addRect,
            visibleRows = maxRows,
        )
    }

    fun renderPlaylist(
        context: Context,
        layout: WidgetLayout,
        targetHeightPx: Int,
    ): RenderedBlock? {
        val skin = CurrentSkin.widgetKeyed(context)?.second ?: CurrentSkin.cached(context) ?: return null
        val frame = frameFor(skin)
        val rowH = LibraryLayout.ROW_H
        val targetVirtualH = (targetHeightPx / layout.factor).roundToInt()
        val maxRows =
            ((targetVirtualH - frame.chromeH - LibraryLayout.furnitureH(rowH)) / rowH)
                .coerceIn(3, MAX_TAP_ROWS)
        val libLayout = LibraryLayout(visibleRows = maxRows, width = MAIN_W, rowH = rowH)

        val backendState = runCatching { PlaybackRoot.backend(context).state.value }.getOrNull()
        val queue = backendState?.queue.orEmpty()
        val curIdx = backendState?.currentIndex ?: -1
        val start = (curIdx - 2).coerceAtLeast(0).coerceAtMost((queue.size - maxRows).coerceAtLeast(0))
        val rows =
            if (queue.isEmpty()) {
                listOf(WidgetTrackCache.Row("Плейлист пуст"))
            } else {
                queue.subList(start, (start + maxRows).coerceAtMost(queue.size)).mapIndexed { i, t ->
                    val num = start + i + 1
                    val title = if (t.artist.isNotBlank()) "${t.artist} - ${t.title}" else t.title
                    val sec = (t.durationMs / 1000L).toInt().coerceAtLeast(0)
                    val dur = if (sec > 0) "%d:%02d".format(sec / 60, sec % 60) else ""
                    WidgetTrackCache.Row("$num. $title", dur, t.id)
                }
            }
        val totalSec = queue.sumOf { (it.durationMs / 1000L).coerceAtLeast(0L) }
        val status = "${queue.size} TRACKS  %d:%02d".format(totalSec / 60L, totalSec % 60L)

        val bitmap =
            renderSkinnedListWindow(
                context = context,
                skin = skin,
                title = "PLAYLIST",
                layout = layout,
                libLayout = libLayout,
                tabs = emptyList(),
                activeTab = -1,
                headerText = "PLAYLIST (${queue.size})",
                rows = rows,
                playingTrackId = backendState?.currentTrack?.id,
                statusText = status,
                showPlayAdd = false,
                scrollFraction = if (queue.size > maxRows) start.toFloat() / (queue.size - maxRows) else 0f,
            )

        val f = layout.factor
        val rowsW = libLayout.rowsWidth(frame)
        val rowRects =
            (0 until maxRows).map { i ->
                WidgetLayout.Rect(
                    ((frame.leftW) * f).roundToInt(),
                    ((frame.titleH + libLayout.rowsTop + i * rowH) * f).roundToInt(),
                    (rowsW * f).roundToInt().coerceAtLeast(1),
                    (rowH * f).roundToInt().coerceAtLeast(1),
                )
            }
        return RenderedBlock(
            bitmap = bitmap,
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            rowRects = rowRects,
            visibleRows = maxRows,
        )
    }

    @Suppress("LongParameterList")
    private fun renderSkinnedListWindow(
        context: Context,
        skin: Skin,
        title: String,
        layout: WidgetLayout,
        libLayout: LibraryLayout,
        tabs: List<String>,
        activeTab: Int,
        headerText: String,
        rows: List<WidgetTrackCache.Row>,
        playingTrackId: String?,
        statusText: String,
        showPlayAdd: Boolean,
        scrollFraction: Float,
    ): Bitmap {
        val frame = frameFor(skin)
        val virtualW = libLayout.width
        val virtualH = libLayout.height(frame)
        val outW = layout.widthPx
        val outH = (virtualH * layout.factor).roundToInt().coerceAtLeast(1)

        // 1. Render the EXACT native GEN.BMP / PLEDIT.BMP frame at 1x via Compose CanvasDrawScope
        val chrome1x = ImageBitmap(virtualW, virtualH)
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            ComposeCanvas(chrome1x),
            Size(virtualW.toFloat(), virtualH.toFloat()),
        ) {
            with(frame) { draw(skin, virtualW, virtualH, title, closePressed = false) }
        }

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val sx = outW.toFloat() / virtualW
        val sy = outH.toFloat() / virtualH
        canvas.drawBitmap(chrome1x.asAndroidBitmap(), Matrix().apply { setScale(sx, sy) }, Paint().apply { isFilterBitmap = false })

        // 2. Draw native PLEDIT.TXT content inside the frame hole at full crisp widget resolution
        val style = skin.pledit
        val bgColor = style.normalBg.toArgb()
        val selBgColor = style.selectedBg.toArgb()
        val normalColor = style.normal.toArgb()
        val currentColor = style.current.toArgb()
        val ruleColor = blend(normalColor, bgColor, 0.28f)

        val holeLeft = frame.leftW * sx
        val holeTop = frame.titleH * sy
        val listW = libLayout.listWidth(frame)
        val rowsW = libLayout.rowsWidth(frame)
        val holeRight = (frame.leftW + listW) * sx
        val holeBottom = (frame.titleH + libLayout.contentH) * sy

        val fillPaint = Paint().apply { color = bgColor; isAntiAlias = false }
        canvas.drawRect(holeLeft, holeTop, holeRight, holeBottom, fillPaint)

        val typeface =
            runCatching { Typeface.createFromAsset(context.assets, PlaylistTextRasterizer.ASSET_PATH) }
                .getOrDefault(Typeface.SANS_SERIF)
        val textPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = (libLayout.rowH * 0.72f) * sy
            }
        val tabPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = Typeface.create(typeface, Typeface.BOLD)
                textSize = (libLayout.rowH * 0.62f) * sy
            }
        val rulePaint = Paint().apply { color = ruleColor }

        fun drawCenteredText(text: String, leftPx: Float, topPx: Float, widthPx: Float, heightPx: Float, paint: Paint) {
            val fm = paint.fontMetrics
            val baseline = topPx + (heightPx - fm.bottom - fm.top) / 2f
            val tw = paint.measureText(text)
            canvas.drawText(text, leftPx + (widthPx - tw) / 2f, baseline, paint)
        }

        fun drawLeftText(text: String, leftPx: Float, topPx: Float, maxW: Float, heightPx: Float, paint: Paint) {
            if (maxW <= 4f) return
            val fm = paint.fontMetrics
            val baseline = topPx + (heightPx - fm.bottom - fm.top) / 2f
            val clipped = clipText(text, maxW, paint)
            canvas.drawText(clipped, leftPx, baseline, paint)
        }

        // Tabs strip (ARTISTS | ALBUMS | LISTS | RADIO | FIND)
        if (tabs.isNotEmpty()) {
            val cells = LibraryLayout.tabCells(listW, tabs.size)
            cells.forEachIndexed { idx, cell ->
                val l = (frame.leftW + cell.start) * sx
                val r = (frame.leftW + cell.end) * sx
                val t = holeTop
                val b = holeTop + libLayout.rowH * sy
                if (idx == activeTab) {
                    fillPaint.color = selBgColor
                    canvas.drawRect(l, t, r, b, fillPaint)
                    tabPaint.color = currentColor
                } else {
                    tabPaint.color = normalColor
                }
                drawCenteredText(tabs[idx], l, t, r - l, b - t, tabPaint)
            }
            val ruleY = holeTop + libLayout.rowH * sy
            canvas.drawRect(holeLeft, ruleY, holeRight, ruleY + sy, rulePaint)
        }

        // Header bar (.. ⚡ МОЯ ВОЛНА)
        val hdrTop = holeTop + libLayout.headerTop * sy
        val hdrH = libLayout.rowH * sy
        textPaint.color = currentColor
        drawLeftText(headerText.uppercase(), holeLeft + 3f * sx, hdrTop, (listW - 6) * sx, hdrH, textPaint)
        val hdrRuleY = hdrTop + hdrH
        canvas.drawRect(holeLeft, hdrRuleY, holeRight, hdrRuleY + sy, rulePaint)

        // Track rows
        val rowsTopPx = holeTop + libLayout.rowsTop * sy
        val rowHPx = libLayout.rowH * sy
        val rowsRightPx = (frame.leftW + rowsW) * sx
        rows.forEachIndexed { i, row ->
            val top = rowsTopPx + i * rowHPx
            val active = playingTrackId != null && row.trackId == playingTrackId
            if (active) {
                fillPaint.color = selBgColor
                canvas.drawRect(holeLeft, top, rowsRightPx, top + rowHPx, fillPaint)
            }
            textPaint.color = if (active) currentColor else normalColor
            val durW = if (row.duration.isNotBlank()) textPaint.measureText(row.duration) + 6f * sx else 0f
            drawLeftText(row.label, holeLeft + 3f * sx, top, (rowsRightPx - holeLeft) - durW - 4f * sx, rowHPx, textPaint)
            if (row.duration.isNotBlank()) {
                val fm = textPaint.fontMetrics
                val baseline = top + (rowHPx - fm.bottom - fm.top) / 2f
                val tw = textPaint.measureText(row.duration)
                canvas.drawText(row.duration, rowsRightPx - tw - 2f * sx, baseline, textPaint)
            }
        }

        // Scrollbar track & thumb
        val sbLeft = rowsRightPx + 1f * sx
        val sbRight = holeRight - 1f * sx
        val sbH = libLayout.rowsH * sy
        fillPaint.color = blend(normalColor, bgColor, 0.14f)
        canvas.drawRect(sbLeft, rowsTopPx, sbRight, rowsTopPx + sbH, fillPaint)
        val thumbH = (sbH * 0.25f).coerceAtLeast(10f * sy)
        val thumbTop = rowsTopPx + ((sbH - thumbH) * scrollFraction.coerceIn(0f, 1f))
        fillPaint.color = blend(normalColor, bgColor, 0.55f)
        canvas.drawRect(sbLeft, thumbTop, sbRight, thumbTop + thumbH, fillPaint)

        // Bottom bar (N TRACKS  MM:SS   PLAY  ADD)
        val barRuleY = holeTop + libLayout.rowsBottom * sy
        canvas.drawRect(holeLeft, barRuleY, holeRight, barRuleY + sy, rulePaint)
        val barTop = holeTop + libLayout.barTop * sy
        val barH = libLayout.barH * sy
        tabPaint.color = normalColor
        val barCells = LibraryLayout.BarCells(listW)
        val statusMaxW = if (showPlayAdd) (barCells.playLeft - 4) * sx else (listW - 6) * sx
        drawLeftText(statusText, holeLeft + 3f * sx, barTop, statusMaxW, barH, tabPaint)
        if (showPlayAdd) {
            drawCenteredText("PLAY", (frame.leftW + barCells.playLeft) * sx, barTop, (barCells.addLeft - barCells.playLeft) * sx, barH, tabPaint)
            drawCenteredText("ADD", (frame.leftW + barCells.addLeft) * sx, barTop, (listW - barCells.addLeft) * sx, barH, tabPaint)
        }

        return out
    }

    private fun clipText(text: String, maxW: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxW) return text
        val ell = "…"
        val ellW = paint.measureText(ell)
        val count = paint.breakText(text, true, (maxW - ellW).coerceAtLeast(0f), null)
        return text.take(count) + ell
    }

    private fun blend(fg: Int, bg: Int, alpha: Float): Int {
        val inv = 1f - alpha
        val r = (((fg shr 16) and 0xFF) * alpha + ((bg shr 16) and 0xFF) * inv).roundToInt()
        val g = (((fg shr 8) and 0xFF) * alpha + ((bg shr 8) and 0xFF) * inv).roundToInt()
        val b = ((fg and 0xFF) * alpha + (bg and 0xFF) * inv).roundToInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
