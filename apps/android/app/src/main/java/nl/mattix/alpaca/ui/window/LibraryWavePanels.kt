// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.ui.window

import nl.mattix.alpaca.backend.yandexmusic.YandexRotorSession
import nl.mattix.alpaca.core.yandexapi.YandexWaveSettings
import nl.mattix.alpaca.state.LibraryOps
import nl.mattix.alpaca.state.WinampState
import nl.mattix.alpaca.state.WinampViewModel
import nl.mattix.alpaca.state.YandexWaveActions

/**
 * Native Winamp-skinned row model and interaction helpers for:
 * 1) My Wave 3 sub-tabs ("СПИСОК" | "АКТИВНЫЙ" | "НАСТРОЙКИ")
 * 2) Global Active Track mini-strip & full Active Track view available from every LIBRARY tab.
 */
internal data class LibraryPanelRow(
    val label: String,
    val detail: String = "",
    val heading: Boolean = false,
    val highlight: Boolean = false,
    val action: String? = null,
)

internal object LibraryWavePanels {
    val SUBTAB_LABELS: List<String> = listOf("СПИСОК", "АКТИВНЫЙ", "НАСТРОЙКИ")

    /** Width in virtual px of each quick-action cell (♥ and ✕) in the bottom Active Track strip. */
    const val MINI_ACTION_W: Int = 20

    fun hasWaveSubTabs(ops: LibraryOps): Boolean = ops.isMyWavePage && !ops.globalActiveOpen

    fun hasGlobalNowStrip(
        ops: LibraryOps,
        s: WinampState,
    ): Boolean = s.currentTrack != null && !(ops.isMyWavePage && !ops.globalActiveOpen && ops.waveSubTab == LibraryOps.WaveSubTab.ACTIVE)

    fun activePanelRows(
        ops: LibraryOps,
        s: WinampState,
        likedIds: Set<String>,
        settings: YandexWaveSettings,
    ): List<LibraryPanelRow> =
        when {
            ops.showingActiveTrack -> buildActiveTrackRows(ops, s, likedIds)
            ops.showingWaveSettings -> buildWaveSettingsRows(settings)
            else -> emptyList()
        }

    fun buildActiveTrackRows(
        ops: LibraryOps,
        s: WinampState,
        likedIds: Set<String>,
    ): List<LibraryPanelRow> {
        val track = s.currentTrack
        if (track == null) {
            return buildList {
                add(LibraryPanelRow("▶ АКТИВНЫЙ ТРЕК", heading = true, highlight = true))
                add(LibraryPanelRow("НИЧЕГО НЕ ИГРАЕТ"))
                if (ops.globalActiveOpen) {
                    add(LibraryPanelRow(".. НАЗАД К СПИСКУ", highlight = true, action = "back"))
                }
            }
        }
        val rawId = YandexRotorSession.rawTrackId(track)
        val isYandex = rawId != null
        val isWave = rawId != null && YandexRotorSession.entryFor(rawId) != null
        val isLiked = rawId != null && rawId in likedIds
        val durSec = (track.durationMs / 1000L).toInt().coerceAtLeast(0)
        val durText = if (durSec > 0) "%d:%02d".format(durSec / 60, durSec % 60) else ""
        val sourceLabel =
            when {
                isWave -> "⚡ МОЯ ВОЛНА"
                isYandex -> "ЯНДЕКС МУЗЫКА"
                else -> "ЛОКАЛЬНЫЙ ТРЕК"
            }
        val qualityDetail =
            buildString {
                s.bitrateKbps?.let { append("${it}K") }
                s.sampleRateKhz?.let {
                    if (isNotEmpty()) append(" ")
                    append("${it}KHZ")
                }
            }

        return buildList {
            add(LibraryPanelRow("▶ АКТИВНЫЙ ТРЕК", detail = durText, heading = true, highlight = true))
            add(LibraryPanelRow(track.title.ifBlank { "Без названия" }, highlight = true))
            add(LibraryPanelRow(track.artist.ifBlank { "Неизвестный исполнитель" }))
            add(LibraryPanelRow(sourceLabel, detail = qualityDetail))
            if (isYandex) {
                add(
                    LibraryPanelRow(
                        label = if (isLiked) "[ ♥ В ЛЮБИМЫХ ]" else "[ ♡ НРАВИТСЯ ]",
                        detail = if (isLiked) "УБРАТЬ" else "ЛАЙК",
                        highlight = isLiked,
                        action = "like",
                    ),
                )
                add(
                    LibraryPanelRow(
                        label = "[ ✕ НЕ НРАВИТСЯ ]",
                        detail = "ДИЗЛАЙК",
                        action = "dislike",
                    ),
                )
            }
            add(LibraryPanelRow(label = "[ ▶| ПРОПУСТИТЬ ТРЕК ]", detail = "NEXT", action = "skip"))
            if (isYandex && ops.isMyWavePage) {
                add(LibraryPanelRow(label = "[ ⚙ НАСТРОЙКИ ВОЛНЫ ]", detail = "API", action = "wave_settings"))
            }
            if (ops.globalActiveOpen) {
                add(LibraryPanelRow(label = "[ .. НАЗАД К СПИСКУ ]", highlight = true, action = "back"))
            }
        }
    }

    fun buildWaveSettingsRows(settings: YandexWaveSettings): List<LibraryPanelRow> =
        buildList {
            add(
                LibraryPanelRow(
                    label = "[ ⚡ ПРИМЕНИТЬ К ВОЛНЕ ]",
                    detail = "ОБНОВИТЬ",
                    highlight = true,
                    action = "apply",
                ),
            )
            add(LibraryPanelRow("НАСТРОЕНИЕ", detail = settings.moodEnergy.uppercase(), heading = true, highlight = true))
            YandexWaveSettings.MOOD_OPTIONS.forEach { (id, label) ->
                val selected = settings.moodEnergy == id
                add(
                    LibraryPanelRow(
                        label = if (selected) "► $label" else "  $label",
                        highlight = selected,
                        action = "mood:$id",
                    ),
                )
            }
            add(LibraryPanelRow("ХАРАКТЕР", detail = settings.diversity.uppercase(), heading = true, highlight = true))
            YandexWaveSettings.DIVERSITY_OPTIONS.forEach { (id, label) ->
                val selected = settings.diversity == id
                add(
                    LibraryPanelRow(
                        label = if (selected) "► $label" else "  $label",
                        highlight = selected,
                        action = "div:$id",
                    ),
                )
            }
            add(LibraryPanelRow("ЯЗЫК", detail = settings.language.uppercase(), heading = true, highlight = true))
            YandexWaveSettings.LANGUAGE_OPTIONS.forEach { (id, label) ->
                val selected = settings.language == id
                add(
                    LibraryPanelRow(
                        label = if (selected) "► $label" else "  $label",
                        highlight = selected,
                        action = "lang:$id",
                    ),
                )
            }
            add(
                LibraryPanelRow(
                    label = "[ ⚡ ПРИМЕНИТЬ И ОБНОВИТЬ ]",
                    detail = "SETTINGS2",
                    highlight = true,
                    action = "apply",
                ),
            )
        }

    fun handlePanelTap(
        action: String,
        vm: WinampViewModel,
        waveActions: YandexWaveActions,
    ) {
        when {
            action == "like" -> waveActions.toggleLike(vm.state.currentTrack)
            action == "dislike" -> waveActions.dislike(vm.state.currentTrack, skipIfCurrent = true)
            action == "skip" -> {
                vm.next()
                vm.libraryOps.showFlash("▶| СЛЕДУЮЩИЙ ТРЕК")
            }

            action == "wave_settings" -> vm.libraryOps.selectWaveSubTab(LibraryOps.WaveSubTab.SETTINGS)
            action == "back" -> vm.libraryOps.closeGlobalActiveTrack()
            action == "apply" -> waveActions.applyWaveSettings(YandexRotorSession.waveSettings.value)
            action.startsWith("mood:") -> {
                val cur = YandexRotorSession.waveSettings.value
                YandexRotorSession.updateWaveSettings(cur.copy(moodEnergy = action.removePrefix("mood:")))
            }

            action.startsWith("div:") -> {
                val cur = YandexRotorSession.waveSettings.value
                YandexRotorSession.updateWaveSettings(cur.copy(diversity = action.removePrefix("div:")))
            }

            action.startsWith("lang:") -> {
                val cur = YandexRotorSession.waveSettings.value
                YandexRotorSession.updateWaveSettings(cur.copy(language = action.removePrefix("lang:")))
            }
        }
    }
}
