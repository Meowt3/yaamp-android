// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.backend.yandexmusic

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import kotlinx.coroutines.runBlocking
import nl.mattix.alpaca.core.yandexapi.YandexAuthStore
import nl.mattix.alpaca.core.yandexapi.YandexMusicApi
import nl.mattix.alpaca.core.yandexapi.YandexStreamInfo
import java.io.IOException
import java.math.BigInteger
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Media3 [DataSource] that resolves `yandex:track:<id>` URIs via [YandexMusicApi.getFileInfo]
 * and decrypts `encraw` (Lossless FLAC-in-MP4) streams in-place using AES-128-CTR with
 * random-access seek support.
 */
@UnstableApi
class YandexAesCtrDataSource(
    private val context: Context,
    private val api: YandexMusicApi,
    private val store: YandexAuthStore,
    private val cache: ConcurrentHashMap<String, CachedStream>,
    private val onStreamResolved: (trackId: String, info: YandexStreamInfo) -> Unit = { _, _ -> },
) : BaseDataSource(/* isNetwork = */ true) {

    data class CachedStream(
        val info: YandexStreamInfo,
        val expiresAtMs: Long,
    )

    private val upstream =
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .createDataSource()

    private var activeUri: Uri? = null
    private var cipher: Cipher? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val uri = dataSpec.uri
        activeUri = uri
        val trackId = parseTrackId(uri) ?: throw IOException("Unsupported Yandex URI: $uri")
        val stream = resolveStream(trackId)
        onStreamResolved(trackId, stream)

        val keyHex = stream.keyHex
        cipher =
            if (stream.transport.equals("encraw", ignoreCase = true) && !keyHex.isNullOrBlank()) {
                initCtrCipher(keyHex, dataSpec.position)
            } else {
                null
            }

        val resolvedSpec = dataSpec.buildUpon().setUri(Uri.parse(stream.url)).build()
        val length = upstream.open(resolvedSpec)
        opened = true
        transferStarted(dataSpec)
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val read = upstream.read(buffer, offset, length)
        if (read == C.RESULT_END_OF_INPUT) return C.RESULT_END_OF_INPUT
        val activeCipher = cipher
        if (activeCipher != null && read > 0) {
            activeCipher.update(buffer, offset, read, buffer, offset)
        }
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = activeUri

    override fun close() {
        cipher = null
        activeUri = null
        val wasOpened = opened
        opened = false
        try {
            upstream.close()
        } finally {
            if (wasOpened) transferEnded()
        }
    }

    private fun resolveStream(trackId: String): YandexStreamInfo {
        val now = System.currentTimeMillis()
        val quality = if (isOnWifi()) store.current.wifiQuality else store.current.mobileQuality
        val cacheKey = "$trackId:${quality.name}"
        val cached = cache[cacheKey]
        if (cached != null && cached.expiresAtMs > now) return cached.info
        if (cache.size > MAX_CACHE_ENTRIES) {
            cache.entries.removeIf { it.value.expiresAtMs <= now }
        }
        val info = runBlocking { api.getFileInfo(trackId, quality) }
        cache[cacheKey] = CachedStream(info, now + STREAM_TTL_MS)
        return info
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun initCtrCipher(keyHex: String, byteOffset: Long): Cipher {
        val keyBytes = hexToBytes(keyHex)
        val blockIndex = byteOffset / 16L
        val intraBlockOffset = (byteOffset % 16L).toInt()
        val iv = counterToIv(blockIndex)
        val c = Cipher.getInstance("AES/CTR/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
        if (intraBlockOffset > 0) {
            // Advance keystream to exact byte offset inside the 16-byte AES block
            c.update(ByteArray(intraBlockOffset))
        }
        return c
    }

    private fun counterToIv(blockCounter: Long): ByteArray {
        val bytes = BigInteger.valueOf(blockCounter).toByteArray()
        val iv = ByteArray(16)
        val srcStart = maxOf(0, bytes.size - 16)
        val copyLen = minOf(bytes.size, 16)
        System.arraycopy(bytes, srcStart, iv, 16 - copyLen, copyLen)
        return iv
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        if (clean.isEmpty() || clean.length % 2 != 0) {
            throw IOException("Invalid AES key length: ${clean.length}")
        }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] =
                clean.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte()
                    ?: throw IOException("Invalid hex in AES key")
        }
        return out
    }

    private fun parseTrackId(uri: Uri): String? {
        val raw = uri.toString()
        return if (raw.startsWith("yandex:track:")) raw.removePrefix("yandex:track:") else null
    }

    class Factory(
        private val context: Context,
        private val api: YandexMusicApi,
        private val store: YandexAuthStore,
        private val onStreamResolved: (trackId: String, info: YandexStreamInfo) -> Unit = { _, _ -> },
    ) : DataSource.Factory {
        private val cache = ConcurrentHashMap<String, CachedStream>()

        override fun createDataSource(): DataSource =
            YandexAesCtrDataSource(context.applicationContext, api, store, cache, onStreamResolved)
    }

    companion object {
        private const val STREAM_TTL_MS = 180_000L
        private const val MAX_CACHE_ENTRIES = 64
    }
}
