package com.thalison.auris.server

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.thalison.auris.catalog.CatalogSearchResult
import com.thalison.auris.data.model.CatalogAlbum
import com.thalison.auris.data.model.CatalogArtist
import com.thalison.auris.data.model.SavedPlaylist
import com.thalison.auris.data.model.ScanResult
import com.thalison.auris.data.model.ServerConfig
import com.thalison.auris.data.model.ServerStats
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AuthResponse(
    val token: String,
    val username: String,
    val role: String,
)

data class RemoteCommand(
    val id: String,
    val action: String,
    val tracks: List<Track>,
    val startIndex: Int,
    val positionMs: Long = 0L,
    val volume: Float = -1f,
)

data class SyncLibrarySnapshot(
    val favorites: List<Track>,
    val playlists: List<SavedPlaylist>,
    val history: List<Track>,
)

data class ServerResolvedAudio(
    val streamUrl: String,
    val durationMs: Long,
    val thumbnailUrl: String? = null,
    val videoStreamUrl: String? = null,
)

class AurisServerClient(
    private val okHttpClient: OkHttpClient,
) {
    private val probeClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    private val offlineUntilMs = ConcurrentHashMap<String, Long>()
    private val activeUploadCalls = ConcurrentHashMap<String, Call>()

    fun cancelUpload(trackId: String) {
        activeUploadCalls.remove(trackId)?.cancel()
    }

    fun markServerOffline(serverId: String) {
        offlineUntilMs[serverId] = System.currentTimeMillis() + 15_000L
    }

    suspend fun isServerReachable(server: ServerConfig): Boolean = withContext(Dispatchers.IO) {
        val until = offlineUntilMs[server.id] ?: 0L
        if (System.currentTimeMillis() < until) return@withContext false
        val base = normalizeBaseUrl(server.baseUrl)
        val req = Request.Builder().url("$base/health").get().build()
        val ok = runCatching {
            probeClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        if (!ok) {
            markServerOffline(server.id)
        } else {
            offlineUntilMs.remove(server.id)
        }
        ok
    }
    private fun normalizeBaseUrl(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun Request.Builder.withServerAuth(server: ServerConfig): Request.Builder {
        val session = server.sessionToken.trim()
        if (session.isNotEmpty()) {
            header("X-Session-Token", session)
        }
        val token = server.apiToken.trim()
        if (token.isNotEmpty()) {
            header("X-API-Key", token)
        }
        return this
    }

    fun buildStreamUrl(server: ServerConfig, serverTrackId: String): String {
        val base = normalizeBaseUrl(server.baseUrl)
        val token = server.sessionToken.trim().ifEmpty { server.apiToken.trim() }
        return if (token.isNotEmpty()) {
            "$base/api/tracks/$serverTrackId/stream?token=${URLEncoder.encode(token, "UTF-8")}"
        } else {
            "$base/api/tracks/$serverTrackId/stream"
        }
    }

    fun buildCoverUrl(server: ServerConfig, serverTrackId: String): String {
        val base = normalizeBaseUrl(server.baseUrl)
        val token = server.sessionToken.trim().ifEmpty { server.apiToken.trim() }
        return if (token.isNotEmpty()) {
            "$base/api/tracks/$serverTrackId/cover?token=${URLEncoder.encode(token, "UTF-8")}"
        } else {
            "$base/api/tracks/$serverTrackId/cover"
        }
    }

    suspend fun testConnection(server: ServerConfig): Result<ServerStats> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val healthReq = Request.Builder().url("$base/health").get().build()
            val healthObj = okHttpClient.newCall(healthReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Servidor inacessível (HTTP ${resp.code})")
                }
                runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull() ?: JSONObject()
            }

            val pingReq = Request.Builder()
                .url("$base/api/ping")
                .withServerAuth(server)
                .get()
                .build()
            val authed = okHttpClient.newCall(pingReq).execute().use { resp ->
                if (resp.code == 401) {
                    if (server.apiToken.isBlank() && server.sessionToken.isBlank()) {
                        false
                    } else {
                        throw IOException("Token inválido ou ausente")
                    }
                } else if (!resp.isSuccessful) {
                    throw IOException("Erro ao autenticar no servidor (HTTP ${resp.code})")
                } else {
                    true
                }
            }

            if (authed) {
                getStatsInternal(server)
            } else {
                ServerStats(
                    serverName = healthObj.optString("server_name", server.name),
                    version = healthObj.optString("version", "0.2.0"),
                    trackCount = 0L,
                    totalBytes = 0L,
                    authRequired = healthObj.optBoolean("auth_required", true),
                )
            }
        }
    }

    suspend fun getStats(server: ServerConfig): Result<ServerStats> = withContext(Dispatchers.IO) {
        runCatching { getStatsInternal(server) }
    }

    private fun getStatsInternal(server: ServerConfig): ServerStats {
        val base = normalizeBaseUrl(server.baseUrl)
        val req = Request.Builder()
            .url("$base/api/stats")
            .withServerAuth(server)
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw IOException("Token inválido")
            if (!resp.isSuccessful) throw IOException("Falha ao buscar stats (HTTP ${resp.code})")
            val json = JSONObject(resp.body?.string().orEmpty())
            ServerStats(
                serverName = json.optString("server_name", server.name),
                version = json.optString("version", "?"),
                trackCount = json.optLong("track_count", 0L),
                totalBytes = json.optLong("total_bytes", 0L),
                authRequired = json.optBoolean("auth_required", false),
            )
        }
    }

    suspend fun scanLibrary(server: ServerConfig): Result<ScanResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val req = Request.Builder()
                .url("$base/api/scan")
                .withServerAuth(server)
                .post("".toRequestBody(null))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Token inválido")
                if (!resp.isSuccessful) throw IOException("Falha ao escanear pasta (HTTP ${resp.code})")
                val json = JSONObject(resp.body?.string().orEmpty())
                ScanResult(
                    added = json.optInt("added", 0),
                    removed = json.optInt("removed", 0),
                    total = json.optInt("total", 0),
                )
            }
        }
    }

    suspend fun downloadYouTubeOnServer(
        server: ServerConfig,
        youtubeUrl: String,
    ): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("url", youtubeUrl.trim())
                .put("source", "youtube")
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())

            val req = Request.Builder()
                .url("$base/api/youtube/download")
                .withServerAuth(server)
                .post(payload)
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 401) throw IOException("Token inválido")
                if (!resp.isSuccessful) {
                    val detail = runCatching { JSONObject(raw).optString("detail") }.getOrNull()
                    throw IOException(detail?.ifBlank { null } ?: "Erro ao baixar no servidor (HTTP ${resp.code})")
                }
                parseServerTrack(server, JSONObject(raw))
            }
        }
    }

    suspend fun listTracks(
        server: ServerConfig,
        query: String? = null,
        spotifyId: String? = null,
        source: String? = null,
    ): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val params = buildList {
                if (!query.isNullOrBlank()) {
                    add("q=${URLEncoder.encode(query.trim(), "UTF-8")}")
                }
                if (!spotifyId.isNullOrBlank()) {
                    add("spotify_id=${URLEncoder.encode(spotifyId.trim(), "UTF-8")}")
                }
                if (!source.isNullOrBlank()) {
                    add("source=${URLEncoder.encode(source.trim(), "UTF-8")}")
                }
            }
            val url = if (params.isEmpty()) {
                "$base/api/tracks"
            } else {
                "$base/api/tracks?${params.joinToString("&")}"
            }

            val req = Request.Builder()
                .url(url)
                .withServerAuth(server)
                .get()
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Token inválido")
                if (!resp.isSuccessful) throw IOException("Falha ao listar músicas (HTTP ${resp.code})")
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        add(parseServerTrack(server, arr.getJSONObject(i)))
                    }
                }
            }
        }
    }

    private fun parseServerTrack(server: ServerConfig, obj: JSONObject): Track {
        val trackId = obj.getString("id")
        val coverFile = obj.optString("cover_file").takeIf {
            it.isNotBlank() && it != "null"
        }
        return Track(
            id = "srv_${server.id}_$trackId",
            title = obj.optString("title", "Sem título"),
            artist = obj.optString("artist", "Artista desconhecido"),
            album = obj.optString("album", ""),
            durationMs = obj.optLong("duration_ms", 0L),
            artworkUri = coverFile?.let { buildCoverUrl(server, trackId) },
            source = TrackSource.SERVER,
            spotifyId = obj.optString("spotify_id").takeIf {
                it.isNotBlank() && it != "null"
            },
            serverTrackId = trackId,
            serverId = server.id,
            mimeType = obj.optString("mime_type", "audio/mpeg"),
            fileSize = obj.optLong("file_size", 0L),
            fileName = obj.optString("file_name", "$trackId.mp3"),
            category = obj.optString("source", "upload"),
        )
    }

    private fun resolveUploadCoverBytes(context: Context, track: Track, localUriStr: String): ByteArray? {
        val art = track.artworkUri?.trim().orEmpty()
        if (art.startsWith("http://") || art.startsWith("https://")) {
            val req = Request.Builder().url(art).get().build()
            val bytes = runCatching {
                probeClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) return bytes
        } else if (art.startsWith("content://")) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(Uri.parse(art))?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) return bytes
        } else if (art.isNotBlank()) {
            val f = resolveLocalFile(art)
            if (f.exists()) {
                val bytes = runCatching { f.readBytes() }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) return bytes
            }
        }
        return runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                if (localUriStr.startsWith("content://")) {
                    mmr.setDataSource(context, Uri.parse(localUriStr))
                } else {
                    mmr.setDataSource(resolveLocalFile(localUriStr).absolutePath)
                }
                mmr.embeddedPicture
            } finally {
                mmr.release()
            }
        }.getOrNull()
    }

    private fun resolveLocalFile(uriString: String): File {
        val path = if (uriString.startsWith("file://")) {
            Uri.parse(uriString).path ?: uriString.removePrefix("file://")
        } else {
            uriString
        }
        return File(path)
    }

    suspend fun uploadTrack(
        context: Context,
        server: ServerConfig,
        track: Track,
    ): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val localUriStr = track.localUri
                ?: throw IOException("Faixa não possui arquivo local para enviar")
            val base = normalizeBaseUrl(server.baseUrl)
            val fileName = track.fileName?.takeIf { it.isNotBlank() }
                ?: "${track.artist} - ${track.title}.mp3"
            val mediaType = (track.mimeType ?: "audio/mpeg").toMediaTypeOrNull()

            val fileBody = object : RequestBody() {
                override fun contentType() = mediaType
                override fun contentLength(): Long = if (track.fileSize > 0) track.fileSize else -1L
                override fun writeTo(sink: BufferedSink) {
                    val input = if (localUriStr.startsWith("content://")) {
                        context.contentResolver.openInputStream(Uri.parse(localUriStr))
                    } else {
                        resolveLocalFile(localUriStr).inputStream()
                    } ?: throw IOException("Não foi possível abrir o arquivo local")
                    input.source().use { source ->
                        sink.writeAll(source)
                    }
                }
            }

            val uploadSource = when {
                track.category.equals("spotify", true) || track.source == TrackSource.SPOTIFY -> "spotify"
                track.category.equals("youtube", true) || track.source == TrackSource.YOUTUBE -> "youtube"
                else -> "upload"
            }

            val coverBytes = resolveUploadCoverBytes(context, track, localUriStr)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, fileBody)
                .addFormDataPart("title", track.title)
                .addFormDataPart("artist", track.artist)
                .addFormDataPart("album", track.album)
                .addFormDataPart("duration_ms", track.durationMs.toString())
                .addFormDataPart("source", uploadSource)
                .apply {
                    track.spotifyId?.let { addFormDataPart("spotify_id", it) }
                    if (coverBytes != null && coverBytes.isNotEmpty()) {
                        addFormDataPart(
                            "cover",
                            "cover.jpg",
                            coverBytes.toRequestBody("image/jpeg".toMediaType()),
                        )
                    }
                }
                .build()

            val req = Request.Builder()
                .url("$base/api/tracks/upload")
                .withServerAuth(server)
                .post(multipart)
                .build()

            val call = okHttpClient.newCall(req)
            activeUploadCalls[track.id] = call
            try {
                call.execute().use { resp ->
                    if (resp.code == 401) throw IOException("Token inválido")
                    if (!resp.isSuccessful) {
                        val detail = runCatching {
                            JSONObject(resp.body?.string().orEmpty()).optString("detail")
                        }.getOrNull()
                        throw IOException(detail?.ifBlank { null } ?: "Falha no upload (HTTP ${resp.code})")
                    }
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val serverTrackId = obj.getString("id")
                    track.copy(
                        serverTrackId = serverTrackId,
                        serverId = server.id,
                        fileSize = obj.optLong("file_size", track.fileSize),
                    )
                }
            } finally {
                activeUploadCalls.remove(track.id)
            }
        }
    }

    suspend fun deleteTrack(
        server: ServerConfig,
        serverTrackId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val req = Request.Builder()
                .url("$base/api/tracks/$serverTrackId")
                .withServerAuth(server)
                .delete()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Token inválido")
                if (!resp.isSuccessful) throw IOException("Falha ao remover do servidor (HTTP ${resp.code})")
            }
        }
    }

    suspend fun loginOrRegister(
        server: ServerConfig,
        username: String,
        password: String,
        isRegister: Boolean,
    ): Result<AuthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val endpoint = if (isRegister) "/api/auth/register" else "/api/auth/login"
            val payload = JSONObject()
                .put("username", username.trim())
                .put("password", password)
                .toString()
            val req = Request.Builder()
                .url("$base$endpoint")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val detail = runCatching { JSONObject(raw).optString("detail") }.getOrNull()
                    throw IOException(detail?.ifBlank { null } ?: "Auth failed (HTTP ${resp.code})")
                }
                val obj = JSONObject(raw)
                val userObj = obj.optJSONObject("user") ?: JSONObject()
                AuthResponse(
                    token = obj.getString("token"),
                    username = userObj.optString("username", username.trim()),
                    role = userObj.optString("role", "user"),
                )
            }
        }
    }

    suspend fun syncPull(
        server: ServerConfig,
    ): Result<SyncLibrarySnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val req = Request.Builder()
                .url("$base/api/sync/library")
                .withServerAuth(server)
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Sessão expirada ou inválida")
                if (!resp.isSuccessful) throw IOException("Falha ao sincronizar (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val favArr = obj.optJSONArray("favorites") ?: JSONArray()
                val favorites = buildList(favArr.length()) {
                    for (i in 0 until favArr.length()) {
                        favArr.optJSONObject(i)?.let { add(parseSyncTrack(it, server)) }
                    }
                }
                val plArr = obj.optJSONArray("playlists") ?: JSONArray()
                val playlists = buildList(plArr.length()) {
                    for (i in 0 until plArr.length()) {
                        val p = plArr.optJSONObject(i) ?: continue
                        val tArr = p.optJSONArray("tracks") ?: JSONArray()
                        val tracks = buildList(tArr.length()) {
                            for (j in 0 until tArr.length()) {
                                tArr.optJSONObject(j)?.let { add(parseSyncTrack(it, server)) }
                            }
                        }
                        add(
                            SavedPlaylist(
                                id = p.getString("id"),
                                name = p.optString("name", "Playlist"),
                                sourceUrl = p.optString("source_url", "").ifBlank { null },
                                imageUrl = p.optString("image_url", "").ifBlank { null },
                                tracks = tracks,
                                updatedAt = System.currentTimeMillis(),
                            )
                        )
                    }
                }
                val histArr = obj.optJSONArray("history") ?: JSONArray()
                val history = buildList(histArr.length()) {
                    for (i in 0 until histArr.length()) {
                        histArr.optJSONObject(i)?.let { add(parseSyncTrack(it, server)) }
                    }
                }
                SyncLibrarySnapshot(favorites = favorites, playlists = playlists, history = history)
            }
        }
    }

    suspend fun syncRecordHistory(
        server: ServerConfig,
        track: Track,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("track_id", track.id)
                .put("track", trackToSyncJson(track))
                .toString()
            val req = Request.Builder()
                .url("$base/api/sync/history")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Sync history failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun createShareLink(
        server: ServerConfig,
        track: Track,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("server_track_id", track.serverTrackId ?: "")
                .put("track", trackToSyncJson(track))
                .toString()
            val req = Request.Builder()
                .url("$base/api/share")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Share failed (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val path = obj.getString("url")
                "$base$path"
            }
        }
    }

    suspend fun syncToggleFavorite(
        server: ServerConfig,
        track: Track,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("track_id", track.id)
                .put("track", trackToSyncJson(track))
                .toString()
            val req = Request.Builder()
                .url("$base/api/sync/favorites/toggle")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Sync favorite failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun syncUpsertPlaylist(
        server: ServerConfig,
        playlist: SavedPlaylist,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val tracksArr = JSONArray()
            playlist.tracks.forEach { tracksArr.put(trackToSyncJson(it)) }
            val payload = JSONObject()
                .put("id", playlist.id)
                .put("name", playlist.name)
                .put("source_url", playlist.sourceUrl ?: "")
                .put("image_url", playlist.imageUrl ?: "")
                .put("tracks", tracksArr)
                .toString()
            val req = Request.Builder()
                .url("$base/api/sync/playlists")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Sync playlist failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun sendRemoteHeartbeat(
        server: ServerConfig,
        deviceId: String,
        deviceName: String,
        title: String?,
        artist: String?,
        artworkUri: String?,
        positionMs: Long,
        durationMs: Long,
        volume: Float,
        isPlaying: Boolean,
    ): Result<List<RemoteCommand>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("device_id", deviceId)
                .put("device_name", deviceName)
                .put("title", title ?: "")
                .put("artist", artist ?: "")
                .put("artwork_uri", artworkUri ?: "")
                .put("position_ms", positionMs)
                .put("duration_ms", durationMs)
                .put("volume", volume.toDouble())
                .put("is_playing", isPlaying)
                .toString()
            val req = Request.Builder()
                .url("$base/api/remote/heartbeat")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Heartbeat failed (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("commands") ?: JSONArray()
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        val tArr = c.optJSONArray("tracks") ?: JSONArray()
                        val tracks = buildList(tArr.length()) {
                            for (j in 0 until tArr.length()) {
                                tArr.optJSONObject(j)?.let { add(parseSyncTrack(it, server)) }
                            }
                        }
                        add(
                            RemoteCommand(
                                id = c.optString("id", ""),
                                action = c.optString("action", ""),
                                tracks = tracks,
                                startIndex = c.optInt("start_index", 0),
                                positionMs = c.optLong("position_ms", 0L),
                                volume = c.optDouble("volume", -1.0).toFloat(),
                            )
                        )
                    }
                }
            }
        }
    }

    private fun trackToSyncJson(track: Track): JSONObject =
        JSONObject()
            .put("id", track.id)
            .put("title", track.title)
            .put("artist", track.artist)
            .put("album", track.album)
            .put("duration_ms", track.durationMs)
            .put("artwork_uri", track.artworkUri ?: "")
            .put("source", track.source.name)
            .put("spotify_id", track.spotifyId ?: "")
            .put("youtube_url", track.youtubeUrl ?: "")
            .put("server_track_id", track.serverTrackId ?: "")
            .put("file_name", track.fileName ?: "")
            .put("category", track.category)

    private fun parseSyncTrack(obj: JSONObject, server: ServerConfig): Track {
        val rawSource = obj.optString("source", "").uppercase()
        val serverTrackId = obj.optString("server_track_id", obj.optString("serverTrackId", "")).ifBlank { null }
            ?: if (rawSource in setOf("UPLOAD", "LIBRARY", "YOUTUBE") && obj.optString("id", "").isNotBlank()) {
                obj.optString("id")
            } else {
                null
            }
        val source = when (rawSource) {
            "SPOTIFY" -> TrackSource.SPOTIFY
            "YOUTUBE" -> TrackSource.YOUTUBE
            "APP_DOWNLOAD" -> TrackSource.APP_DOWNLOAD
            "LOCAL", "LOCAL_DEVICE" -> TrackSource.LOCAL_DEVICE
            "SERVER", "UPLOAD", "LIBRARY" -> TrackSource.SERVER
            else -> if (serverTrackId != null) TrackSource.SERVER else TrackSource.SPOTIFY
        }
        val rawArtwork = obj.optString("artwork_uri", obj.optString("artworkUri", "")).ifBlank { null }
        val resolvedArtwork = when {
            rawArtwork != null && rawArtwork.startsWith("/") ->
                "${normalizeBaseUrl(server.baseUrl)}$rawArtwork"
            rawArtwork != null -> rawArtwork
            serverTrackId != null -> buildCoverUrl(server, serverTrackId)
            else -> null
        }
        return Track(
            id = obj.optString("id", serverTrackId ?: java.util.UUID.randomUUID().toString()),
            title = obj.optString("title", "Faixa"),
            artist = obj.optString("artist", "Desconhecido"),
            album = obj.optString("album", ""),
            durationMs = obj.optLong("duration_ms", obj.optLong("durationMs", 0L)),
            artworkUri = resolvedArtwork,
            source = source,
            spotifyId = obj.optString("spotify_id", obj.optString("spotifyId", "")).ifBlank { null },
            youtubeUrl = obj.optString("youtube_url", obj.optString("youtubeUrl", "")).ifBlank { null },
            serverTrackId = serverTrackId,
            serverId = if (serverTrackId != null) server.id else null,
            fileName = obj.optString("file_name", obj.optString("fileName", "")).ifBlank { null },
            category = obj.optString("category", ""),
        )
    }

    suspend fun resolveAudioOnServer(
        server: ServerConfig,
        title: String,
        artist: String,
        youtubeUrl: String? = null,
    ): Result<ServerResolvedAudio> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val payload = JSONObject()
                .put("url", youtubeUrl ?: "")
                .put("title", title)
                .put("artist", artist)
                .toString()
            val req = Request.Builder()
                .url("$base/api/youtube/resolve")
                .withServerAuth(server)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Server resolve failed (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val streamUrl = obj.optString("stream_url", "")
                if (streamUrl.isBlank()) throw IOException("Empty stream URL from server")
                ServerResolvedAudio(
                    streamUrl = streamUrl,
                    durationMs = obj.optLong("duration_ms", 0L),
                    thumbnailUrl = obj.optString("thumbnail_url", "").ifBlank { null },
                    videoStreamUrl = obj.optString("video_stream_url", "").ifBlank { null },
                )
            }
        }
    }

    suspend fun searchYouTubeOnServer(
        server: ServerConfig,
        query: String,
    ): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val req = Request.Builder()
                .url("$base/api/youtube/search?q=$encoded")
                .withServerAuth(server)
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Server YT search failed (HTTP ${resp.code})")
                val arr = JSONArray(resp.body?.string().orEmpty())
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val ytUrl = o.optString("youtube_url", "").ifBlank { continue }
                        add(
                            Track(
                                id = o.optString("id", "yt_${ytUrl.hashCode()}"),
                                title = o.optString("title", "Faixa"),
                                artist = o.optString("artist", "YouTube"),
                                durationMs = o.optLong("duration_ms", 0L),
                                artworkUri = o.optString("artwork_uri", "").ifBlank { null },
                                source = TrackSource.YOUTUBE,
                                youtubeUrl = ytUrl,
                                category = "youtube",
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun searchCatalogOnServer(
        server: ServerConfig,
        query: String,
    ): Result<CatalogSearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(server.baseUrl)
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val req = Request.Builder()
                .url("$base/api/catalog/search?q=$encoded")
                .withServerAuth(server)
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Server catalog search failed (HTTP ${resp.code})")
                val obj = JSONObject(resp.body?.string().orEmpty())
                val tArr = obj.optJSONArray("tracks") ?: JSONArray()
                val tracks = buildList(tArr.length()) {
                    for (i in 0 until tArr.length()) {
                        val t = tArr.optJSONObject(i) ?: continue
                        add(
                            Track(
                                id = t.optString("id", "dz_${i}"),
                                title = t.optString("title", "Faixa"),
                                artist = t.optString("artist", "Artista"),
                                album = t.optString("album", ""),
                                durationMs = t.optLong("duration_ms", 0L),
                                artworkUri = t.optString("artwork_uri", "").ifBlank { null },
                                source = TrackSource.SPOTIFY,
                                category = "catalog",
                            )
                        )
                    }
                }
                val alArr = obj.optJSONArray("albums") ?: JSONArray()
                val albums = buildList(alArr.length()) {
                    for (i in 0 until alArr.length()) {
                        val a = alArr.optJSONObject(i) ?: continue
                        add(
                            CatalogAlbum(
                                id = a.optString("id", ""),
                                title = a.optString("title", ""),
                                artist = a.optString("artist", ""),
                                coverUrl = a.optString("cover_url", "").ifBlank { null },
                                trackCount = a.optInt("track_count", 0),
                            )
                        )
                    }
                }
                val arArr = obj.optJSONArray("artists") ?: JSONArray()
                val artists = buildList(arArr.length()) {
                    for (i in 0 until arArr.length()) {
                        val ar = arArr.optJSONObject(i) ?: continue
                        add(
                            CatalogArtist(
                                id = ar.optString("id", ""),
                                name = ar.optString("name", ""),
                                pictureUrl = ar.optString("picture_url", "").ifBlank { null },
                            )
                        )
                    }
                }
                CatalogSearchResult(tracks = tracks, albums = albums, artists = artists)
            }
        }
    }
}
