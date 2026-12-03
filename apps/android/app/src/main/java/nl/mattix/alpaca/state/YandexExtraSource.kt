// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.state

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import nl.mattix.alpaca.backend.yandexmusic.YandexBrowseSource
import nl.mattix.alpaca.backend.yandexmusic.YandexMusicBackend
import nl.mattix.alpaca.backend.yandexmusic.YandexSettingsActivity
import nl.mattix.alpaca.core.playback.BrowseSource
import nl.mattix.alpaca.core.playback.PlaybackBackend
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore

/**
 * Built-in [ExtraSource] wiring Yandex Music into Yaamp's native source lanes,
 * Media Library, and Preferences > Music sources without modifying the Winamp UI.
 */
class YandexExtraSource : ExtraSource {
    override val source: MusicSource = MusicSource("YANDEX", "Яндекс Музыка")

    override fun signedIn(context: Context): Boolean = YandexAuthStore.get(context).current.isSignedIn

    override fun accountChanges(context: Context): Flow<SourceStanding> =
        YandexAuthStore.get(context).settings.map { s ->
            if (s.isSignedIn) SourceStanding.READY else SourceStanding.SIGNED_OUT
        }

    override fun backend(
        context: Context,
        scope: CoroutineScope,
    ): PlaybackBackend? {
        if (!signedIn(context)) return null
        val app = context.applicationContext
        return YandexMusicBackend.create(app, scope) { newTracks ->
            PlaybackRoot.backend(app).enqueue(newTracks)
            nl.mattix.andamp.widget.MainWindowWidget.refresh(app)
        }
    }

    override fun browse(context: Context): BrowseSource? =
        if (signedIn(context)) YandexBrowseSource(context) else null

    @Composable
    override fun Warning(signedIn: Boolean): String? =
        if (signedIn) null else "Войдите в Яндекс ID в настройках источника"

    override fun settings(context: Context): Intent =
        Intent(context, YandexSettingsActivity::class.java)
}
