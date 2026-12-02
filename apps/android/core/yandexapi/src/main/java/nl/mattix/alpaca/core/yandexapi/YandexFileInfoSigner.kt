// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.core.yandexapi

import android.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signs parameters for `GET /get-file-info` (Lossless FLAC / encraw negotiation).
 */
internal object YandexFileInfoSigner {
    private const val SIGN_KEY = "p93jhgh689SBReK6ghtw62"

    fun sign(
        ts: Long,
        trackId: String,
        quality: String,
        codecs: String,
        transports: String,
    ): String {
        val payload = "$ts$trackId$quality${codecs.replace(",", "")}${transports.replace(",", "")}"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SIGN_KEY.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val raw = mac.doFinal(payload.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(raw, Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
