// SPDX-License-Identifier: GPL-3.0-or-later

package nl.mattix.alpaca.core.yandexapi

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Unofficial Yandex Music REST API client (including signed `get-file-info` Lossless FLAC).
 */
class YandexMusicApi(
    private val store: YandexAuthStore,
    private val http: OkHttpClient = sharedHttp,
) {
    suspend fun getAccountStatus(tokenOverride: String? = null): YandexAccountStatus =
        withContext(Dispatchers.IO) {
            val token = (tokenOverride ?: store.current.token).trim()
            if (token.isBlank()) throw IOException("Токен Яндекс Музыки не задан")
            val root = getJson("$API_BASE/account/status", tokenOverride = token)
            val result = root.optJSONObject("result") ?: JSONObject()
            val account = result.optJSONObject("account") ?: JSONObject()
            val plus = result.optJSONObject("plus") ?: JSONObject()
            val uid = account.optLong("uid", 0L)
            if (uid <= 0L) throw IOException("Неверный токен Яндекс Музыки")
            YandexAccountStatus(
                uid = uid,
                login = account.optString("login", ""),
                hasPlus = plus.optBoolean("hasPlus", false),
            )
        }

    suspend fun getFileInfo(
        trackId: String,
        quality: YandexQuality = store.current.wifiQuality,
    ): YandexStreamInfo =
        withContext(Dispatchers.IO) {
            val ts = System.currentTimeMillis() / 1000L
            val transports = "encraw,raw"
            val sign =
                YandexFileInfoSigner.sign(
                    ts = ts,
                    trackId = trackId,
                    quality = quality.apiQuality,
                    codecs = quality.codecs,
                    transports = transports,
                )
            val url =
                "$API_BASE/get-file-info".toHttpUrl().newBuilder()
                    .addQueryParameter("ts", ts.toString())
                    .addQueryParameter("trackId", trackId)
                    .addQueryParameter("quality", quality.apiQuality)
                    .addQueryParameter("codecs", quality.codecs)
                    .addQueryParameter("transports", transports)
                    .addQueryParameter("sign", sign)
                    .build()

            val info =
                try {
                    getJson(url.toString())
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            val dl = info?.optJSONObject("result")?.optJSONObject("downloadInfo")
            if (dl != null && dl.optString("url").isNotBlank()) {
                val codec = dl.optString("codec", "flac")
                val rawBitrate = dl.optInt("bitrate", 0)
                val bitrateKbps =
                    when {
                        rawBitrate > 10_000 -> rawBitrate / 1000
                        rawBitrate > 0 -> rawBitrate
                        codec.contains("flac", ignoreCase = true) -> 1411
                        quality == YandexQuality.EFFICIENT -> 64
                        quality == YandexQuality.BALANCED -> 192
                        else -> 320
                    }
                val transport = dl.optString("transport", "raw")
                Log.d(TAG, "getFileInfo track=$trackId quality=${quality.apiQuality} codec=$codec bitrate=$bitrateKbps (raw=$rawBitrate) transport=$transport")
                return@withContext YandexStreamInfo(
                    url = dl.getString("url"),
                    codec = codec,
                    bitrateKbps = bitrateKbps,
                    transport = transport,
                    keyHex = dl.optString("key").takeIf { it.isNotBlank() },
                )
            }
            Log.d(TAG, "getFileInfo fallback to legacy track=$trackId quality=${quality.apiQuality}")
            getLegacyDownloadInfo(trackId)
        }

    private fun getLegacyDownloadInfo(trackId: String): YandexStreamInfo {
        val root = getJson("$API_BASE/tracks/$trackId/download-info")
        val list = root.optJSONArray("result") ?: throw IOException("No download info for $trackId")
        var best: JSONObject? = null
        var bestBr = -1
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val br = item.optInt("bitrateInKbps", 0)
            if (br > bestBr) {
                bestBr = br
                best = item
            }
        }
        val chosen = best ?: throw IOException("Empty download info for $trackId")
        val xmlUrl = chosen.getString("downloadInfoUrl")
        val xml = getString(xmlUrl)
        val host = extractXmlTag(xml, "host")
        val path = extractXmlTag(xml, "path")
        val ts = extractXmlTag(xml, "ts")
        val s = extractXmlTag(xml, "s")
        val md5 = md5Hex(LEGACY_SALT + path.drop(1) + s)
        val directUrl = "https://$host/get-mp3/$md5/$ts$path"
        return YandexStreamInfo(
            url = directUrl,
            codec = chosen.optString("codec", "mp3"),
            bitrateKbps = if (bestBr > 0) bestBr else 192,
            transport = "raw",
            keyHex = null,
        )
    }

    suspend fun getLikedTracks(): List<YandexTrack> =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            val root = getJson("$API_BASE/users/$uid/likes/tracks")
            val arr = root.optJSONObject("result")?.optJSONObject("library")?.optJSONArray("tracks")
                ?: return@withContext emptyList()
            val ids = ArrayList<String>(minOf(arr.length(), 150))
            for (i in 0 until minOf(arr.length(), 150)) {
                val id = arr.getJSONObject(i).optString("id")
                if (id.isNotBlank()) ids.add(id)
            }
            if (ids.isEmpty()) return@withContext emptyList()
            fetchTracksByIds(ids)
        }

    suspend fun getUserPlaylists(): List<YandexPlaylist> =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            val root = getJson("$API_BASE/users/$uid/playlists/list")
            val arr = root.optJSONArray("result") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    val kind = p.optLong("kind", -1L)
                    if (kind >= 0) {
                        add(
                            YandexPlaylist(
                                id = "pl:$uid:$kind",
                                title = p.optString("title", "Плейлист"),
                                trackCount = p.optInt("trackCount", 0),
                            ),
                        )
                    }
                }
            }
        }

    suspend fun getPlaylistTracks(uid: Long, kind: Long): List<YandexTrack> =
        withContext(Dispatchers.IO) {
            val root = getJson("$API_BASE/users/$uid/playlists/$kind")
            val arr = root.optJSONObject("result")?.optJSONArray("tracks") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val wrap = arr.getJSONObject(i)
                    val trackObj = wrap.optJSONObject("track") ?: wrap
                    parseTrack(trackObj)?.let(::add)
                }
            }
        }

    suspend fun getRotorTracks(
        stationId: String = "user:onyourwave",
        queue: String? = null,
    ): YandexRotorBatch =
        withContext(Dispatchers.IO) {
            val url =
                "$API_BASE/rotor/station/$stationId/tracks".toHttpUrl().newBuilder()
                    .addQueryParameter("settings2", "true")
                    .apply { if (!queue.isNullOrBlank()) addQueryParameter("queue", queue) }
                    .build()
            val root = getJson(url.toString())
            val result = root.optJSONObject("result") ?: JSONObject()
            val batchId = result.optString("batchId", "")
            val seq = result.optJSONArray("sequence") ?: JSONArray()
            val tracks =
                buildList {
                    for (i in 0 until seq.length()) {
                        val item = seq.getJSONObject(i).optJSONObject("track") ?: continue
                        parseTrack(item)?.let(::add)
                    }
                }
            YandexRotorBatch(batchId = batchId, tracks = tracks)
        }

    suspend fun sendRotorFeedback(
        stationId: String,
        batchId: String,
        type: String,
        trackId: String? = null,
        totalPlayedSeconds: Double? = null,
    ) = withContext(Dispatchers.IO) {
        val json =
            JSONObject().apply {
                put("type", type)
                put("timestamp", System.currentTimeMillis() / 1000.0)
                if (!trackId.isNullOrBlank()) put("trackId", trackId)
                if (totalPlayedSeconds != null) put("totalPlayedSeconds", totalPlayedSeconds)
            }
        val url =
            "$API_BASE/rotor/station/$stationId/feedback".toHttpUrl().newBuilder()
                .apply { if (batchId.isNotBlank()) addQueryParameter("batch-id", batchId) }
                .build()
        try {
            postJson(url.toString(), json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "sendRotorFeedback($type) failed: ${e.message}")
        }
    }


    suspend fun getLikedTrackIds(): Set<String> =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            val root = getJson("$API_BASE/users/$uid/likes/tracks")
            val arr = root.optJSONObject("result")?.optJSONObject("library")?.optJSONArray("tracks")
                ?: return@withContext emptySet()
            buildSet(arr.length()) {
                for (i in 0 until arr.length()) {
                    val id = arr.getJSONObject(i).optString("id")
                    if (id.isNotBlank()) add(id)
                }
            }
        }

    suspend fun likeTrack(trackId: String) =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            postForm("$API_BASE/users/$uid/likes/tracks/add-multiple", "track-ids=$trackId")
        }

    suspend fun unlikeTrack(trackId: String) =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            postForm("$API_BASE/users/$uid/likes/tracks/remove", "track-ids=$trackId")
        }

    suspend fun dislikeTrack(trackId: String) =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            postForm("$API_BASE/users/$uid/dislikes/tracks/add-multiple", "track-ids=$trackId")
        }

    suspend fun updateRotorSettings(
        stationId: String,
        settings: YandexWaveSettings,
    ) = withContext(Dispatchers.IO) {
        val json =
            JSONObject().apply {
                put("moodEnergy", settings.moodEnergy)
                put("diversity", settings.diversity)
                put("language", settings.language)
            }
        postJson("$API_BASE/rotor/station/$stationId/settings2", json)
    }

    suspend fun getChartTracks(): List<YandexTrack> =
        withContext(Dispatchers.IO) {
            val root = getJson("$API_BASE/landing3/chart")
            val arr = root.optJSONObject("result")?.optJSONObject("chart")?.optJSONArray("tracks")
                ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i).optJSONObject("track") ?: continue
                    parseTrack(item)?.let(::add)
                }
            }
        }

    suspend fun getLikedArtists(): List<YandexArtist> =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            val root = getJson("$API_BASE/users/$uid/likes/artists")
            val arr = root.optJSONArray("result") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    val id = a.optString("id")
                    if (id.isBlank()) continue
                    add(
                        YandexArtist(
                            id = id,
                            name = a.optString("name", "Неизвестный"),
                            trackCount = a.optJSONObject("counts")?.optInt("tracks"),
                        ),
                    )
                }
            }
        }

    suspend fun getLikedAlbums(): List<YandexAlbum> =
        withContext(Dispatchers.IO) {
            val uid = ensureUid()
            val root = getJson("$API_BASE/users/$uid/likes/albums")
            val arr = root.optJSONArray("result") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i).optJSONObject("album") ?: arr.getJSONObject(i)
                    parseAlbum(a)?.let(::add)
                }
            }
        }

    suspend fun getArtistAlbums(artistId: String): List<YandexAlbum> =
        withContext(Dispatchers.IO) {
            val root = getJson("$API_BASE/artists/$artistId/direct-albums?page=0&page-size=50")
            val arr = root.optJSONObject("result")?.optJSONArray("albums") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    parseAlbum(arr.getJSONObject(i))?.let(::add)
                }
            }
        }

    suspend fun getAlbumTracks(albumId: String): List<YandexTrack> =
        withContext(Dispatchers.IO) {
            val root = getJson("$API_BASE/albums/$albumId/with-tracks")
            val volumes = root.optJSONObject("result")?.optJSONArray("volumes") ?: return@withContext emptyList()
            buildList {
                for (v in 0 until volumes.length()) {
                    val vol = volumes.getJSONArray(v)
                    for (i in 0 until vol.length()) {
                        parseTrack(vol.getJSONObject(i))?.let(::add)
                    }
                }
            }
        }

    suspend fun searchTracks(query: String, limit: Int = 50): List<YandexTrack> =
        withContext(Dispatchers.IO) {
            val url =
                "$API_BASE/search".toHttpUrl().newBuilder()
                    .addQueryParameter("text", query)
                    .addQueryParameter("type", "track")
                    .addQueryParameter("page", "0")
                    .build()
            val root = getJson(url.toString())
            val arr = root.optJSONObject("result")?.optJSONObject("tracks")?.optJSONArray("results")
                ?: return@withContext emptyList()
            buildList {
                for (i in 0 until minOf(arr.length(), limit)) {
                    parseTrack(arr.getJSONObject(i))?.let(::add)
                }
            }
        }

    suspend fun searchArtists(query: String, limit: Int = 30): List<YandexArtist> =
        withContext(Dispatchers.IO) {
            val url =
                "$API_BASE/search".toHttpUrl().newBuilder()
                    .addQueryParameter("text", query)
                    .addQueryParameter("type", "artist")
                    .addQueryParameter("page", "0")
                    .build()
            val root = getJson(url.toString())
            val arr = root.optJSONObject("result")?.optJSONObject("artists")?.optJSONArray("results")
                ?: return@withContext emptyList()
            buildList {
                for (i in 0 until minOf(arr.length(), limit)) {
                    val a = arr.getJSONObject(i)
                    val id = a.optString("id")
                    if (id.isNotBlank()) {
                        add(YandexArtist(id = id, name = a.optString("name", "")))
                    }
                }
            }
        }

    private fun fetchTracksByIds(ids: List<String>): List<YandexTrack> {
        val body = "track-ids=${ids.joinToString(",")}".toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val req = authorizedRequest("$API_BASE/tracks").post(body).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("result") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    parseTrack(arr.getJSONObject(i))?.let(::add)
                }
            }
        }
    }

    private suspend fun ensureUid(): Long {
        val cached = store.current.uid
        if (cached > 0L) return cached
        val status = getAccountStatus()
        store.update { it.copy(uid = status.uid, login = status.login, hasPlus = status.hasPlus) }
        return status.uid
    }

    private fun authorizedRequest(url: String, tokenOverride: String? = null): Request.Builder {
        val token = tokenOverride ?: store.current.token
        return Request.Builder()
            .url(url)
            .header("Authorization", "OAuth $token")
            .header("X-Yandex-Music-Client", CLIENT_HEADER)
            .header("Accept-Language", "ru")
    }

    private fun getJson(url: String, tokenOverride: String? = null): JSONObject {
        val req = authorizedRequest(url, tokenOverride).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            return JSONObject(resp.body?.string().orEmpty())
        }
    }

    private fun postJson(url: String, payload: JSONObject): JSONObject {
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = authorizedRequest(url).post(body).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            val text = resp.body?.string().orEmpty()
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }


    private fun postForm(url: String, formBody: String): JSONObject {
        val body = formBody.toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val req = authorizedRequest(url).post(body).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            val text = resp.body?.string().orEmpty()
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    private fun getString(url: String): String {
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseTrack(obj: JSONObject): YandexTrack? {
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val artistsArr = obj.optJSONArray("artists")
        val artistNames =
            buildList {
                if (artistsArr != null) {
                    for (i in 0 until artistsArr.length()) {
                        val name = artistsArr.getJSONObject(i).optString("name")
                        if (name.isNotBlank()) add(name)
                    }
                }
            }.joinToString(", ").ifBlank { "Неизвестный" }
        val albumObj = obj.optJSONArray("albums")?.optJSONObject(0)
        val cover = obj.optString("coverUri").takeIf { it.isNotBlank() }?.let { "https://${it.replace("%%", "400x400")}" }
        return YandexTrack(
            id = id,
            title = obj.optString("title", "Без названия"),
            artist = artistNames,
            album = albumObj?.optString("title", "").orEmpty(),
            durationMs = obj.optLong("durationMs", 0L),
            artworkUri = cover,
        )
    }

    private fun parseAlbum(obj: JSONObject): YandexAlbum? {
        val id = obj.optString("id")
        if (id.isBlank()) return null
        val artist = obj.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        return YandexAlbum(
            id = id,
            title = obj.optString("title", ""),
            artist = artist,
            year = obj.optInt("year", 0).takeIf { it > 0 },
            trackCount = obj.optInt("trackCount", 0).takeIf { it > 0 },
        )
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val start = xml.indexOf("<$tag>")
        val end = xml.indexOf("</$tag>")
        if (start < 0 || end <= start) throw IOException("Missing <$tag> in download-info XML")
        return xml.substring(start + tag.length + 2, end)
    }

    private fun md5Hex(input: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val TAG = "YandexMusicApi"
        private const val API_BASE = "https://api.music.yandex.net"
        private const val CLIENT_HEADER = "YandexMusicAndroid/24023621"
        private const val LEGACY_SALT = "XGRlBW9FXlekgbPrRHuSiA"

        private val sharedHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
