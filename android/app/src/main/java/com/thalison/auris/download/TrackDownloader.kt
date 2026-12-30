package com.thalison.auris.download

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import com.thalison.auris.artwork.TrackArtworkResolver
import com.thalison.auris.data.model.ServerConfig
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.data.storage.AurisPreferences
import com.thalison.auris.data.storage.DownloadsRepository
import com.thalison.auris.server.AurisServerClient
import com.thalison.auris.youtube.YouTubeAudioResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TrackDownloader(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val prefs: AurisPreferences,
    private val downloadsRepo: DownloadsRepository,
    private val ytResolver: YouTubeAudioResolver,
    private val serverClient: AurisServerClient,
    private val artworkResolver: TrackArtworkResolver,
) {
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val activeCalls = ConcurrentHashMap<String, Call>()

    fun cancelDownload(trackId: String) {
        activeCalls.remove(trackId)?.cancel()
        _downloadProgress.update { it - trackId }
    }

    fun getDefaultDownloadsDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(base, DEFAULT_FOLDER_NAME).apply { mkdirs() }
    }

    suspend fun downloadYouTubeLink(rawUrl: String): Result<Track> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = rawUrl.trim()
            val resolved = ytResolver.resolveFromVideoUrl(clean)
            val title = resolved.title.ifBlank { "Áudio YouTube" }
            val tempTrack = Track(
                id = "yt_link_${UUID.randomUUID()}",
                title = title,
                artist = "YouTube",
                durationMs = resolved.durationMs,
                source = TrackSource.YOUTUBE,
                youtubeUrl = clean,
                category = "youtube",
            )
            downloadTrack(tempTrack, null).getOrThrow()
        }
    }

    suspend fun downloadTrack(
        track: Track,
        serverForTrack: ServerConfig?,
    ): Result<Track> = withContext(Dispatchers.IO) {
        if (_downloadProgress.value.containsKey(track.id)) {
            return@withContext Result.failure(IllegalStateException("Download já está em andamento"))
        }

        _downloadProgress.update { it + (track.id to 0.01f) }
        try {
            val streamUrl: String
            val mimeType: String
            val extension: String
            var resolvedDuration = track.durationMs
            var finalTitle = track.title
            var fallbackThumb: String? = null

            if (track.serverTrackId != null && serverForTrack != null) {
                streamUrl = serverClient.buildStreamUrl(serverForTrack, track.serverTrackId)
                mimeType = track.mimeType ?: "audio/mpeg"
                extension = extensionFromFileNameOrMime(track.fileName, mimeType)
            } else {
                val resolved = if (!track.youtubeUrl.isNullOrBlank()) {
                    ytResolver.resolveFromVideoUrl(track.youtubeUrl)
                } else {
                    ytResolver.resolveForTrack(track.title, track.artist, track.durationMs)
                }
                streamUrl = resolved.streamUrl
                mimeType = resolved.mimeType
                extension = resolved.extension
                fallbackThumb = resolved.thumbnailUrl
                if (resolvedDuration <= 0L) resolvedDuration = resolved.durationMs
                if (finalTitle.isBlank() || finalTitle == "Áudio YouTube") {
                    finalTitle = resolved.title.ifBlank { finalTitle }
                }
            }

            val resolvedArtwork = artworkResolver.resolveForTrack(track)
                ?: fallbackThumb
                ?: artworkResolver.cleanTrackArtwork(track)

            val (category, subfolder) = resolveCategoryAndFolder(track)
            val safeBaseName = sanitizeFileName("${track.artist} - $finalTitle")
            val fileName = "$safeBaseName.$extension"

            val request = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", "Mozilla/5.0 (Android) Auris/0.2")
                .build()

            val call = okHttpClient.newCall(request)
            activeCalls[track.id] = call
            val (savedUri, bytesWritten) = call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Falha ao baixar áudio (HTTP ${response.code})")
                }
                val body = response.body ?: throw IOException("Resposta de áudio vazia")
                val totalBytes = body.contentLength()
                val target = openOutputTarget(subfolder, fileName, mimeType)

                try {
                    target.outputStream.use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(16 * 1024)
                            var copied = 0L
                            var lastEmit = 0L
                            var lastProgress = 0f
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                copied += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 250L) {
                                    val progress = if (totalBytes > 0L) {
                                        (copied.toFloat() / totalBytes.toFloat()).coerceIn(0.01f, 0.99f)
                                    } else {
                                        0.5f
                                    }
                                    if (kotlin.math.abs(progress - lastProgress) >= 0.03f || lastEmit == 0L) {
                                        lastEmit = now
                                        lastProgress = progress
                                        _downloadProgress.update { it + (track.id to progress) }
                                    }
                                }
                            }
                            out.flush()
                            target.uriString to copied
                        }
                    }
                } catch (e: Exception) {
                    target.onFailureCleanup()
                    throw e
                }
            }

            val savedTrack = Track(
                id = track.spotifyId?.let { "dl_sp_$it" }
                    ?: track.serverTrackId?.let { "dl_srv_$it" }
                    ?: "dl_${UUID.randomUUID()}",
                title = finalTitle,
                artist = track.artist,
                album = track.album,
                durationMs = resolvedDuration,
                artworkUri = resolvedArtwork,
                source = TrackSource.APP_DOWNLOAD,
                spotifyId = track.spotifyId,
                youtubeUrl = track.youtubeUrl,
                localUri = savedUri,
                serverTrackId = track.serverTrackId,
                serverId = track.serverId,
                mimeType = mimeType,
                fileSize = bytesWritten,
                fileName = "$subfolder/$fileName",
                category = category,
            )

            downloadsRepo.upsert(savedTrack)
            Result.success(savedTrack)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            activeCalls.remove(track.id)
            _downloadProgress.update { it - track.id }
        }
    }

    private fun resolveCategoryAndFolder(track: Track): Pair<String, String> {
        return when {
            track.category.equals("youtube", true) || track.source == TrackSource.YOUTUBE -> "youtube" to "YouTube"
            track.category.equals("server", true) || track.source == TrackSource.SERVER -> "server" to "Servidor"
            else -> "spotify" to "Spotify"
        }
    }

    private data class OutputTarget(
        val uriString: String,
        val outputStream: OutputStream,
        val onFailureCleanup: () -> Unit,
    )

    private fun openOutputTarget(subfolder: String, fileName: String, mimeType: String): OutputTarget {
        val treeUriStr = prefs.downloadTreeUri
        if (!treeUriStr.isNullOrBlank()) {
            val treeUri = Uri.parse(treeUriStr)
            val treeDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (treeDoc != null && treeDoc.canWrite()) {
                val subDoc = treeDoc.findFile(subfolder)?.takeIf { it.isDirectory }
                    ?: treeDoc.createDirectory(subfolder)
                    ?: treeDoc
                subDoc.findFile(fileName)?.delete()
                val doc = subDoc.createFile(mimeType, fileName)
                    ?: throw IOException("Não foi possível criar arquivo na pasta selecionada")
                val out = context.contentResolver.openOutputStream(doc.uri)
                    ?: throw IOException("Não foi possível abrir fluxo de escrita")
                return OutputTarget(
                    uriString = doc.uri.toString(),
                    outputStream = out,
                    onFailureCleanup = { runCatching { doc.delete() } },
                )
            }
        }

        val dir = File(getDefaultDownloadsDir(), subfolder).apply { mkdirs() }
        val destFile = File(dir, fileName)
        return OutputTarget(
            uriString = Uri.fromFile(destFile).toString(),
            outputStream = destFile.outputStream(),
            onFailureCleanup = { runCatching { destFile.delete() } },
        )
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
            .ifBlank { "auris_track" }
    }

    private fun extensionFromFileNameOrMime(fileName: String?, mimeType: String): String {
        val fromName = fileName?.substringAfterLast('.', "")?.lowercase()
        if (!fromName.isNullOrBlank() && fromName.length <= 5) return fromName
        return when (mimeType.lowercase()) {
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/x-m4a" -> "m4a"
            "audio/aac" -> "aac"
            "audio/opus" -> "opus"
            "audio/ogg" -> "ogg"
            "audio/flac" -> "flac"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/webm" -> "webm"
            else -> "m4a"
        }
    }

    companion object {
        const val DEFAULT_FOLDER_NAME = "AurisDownloads"
    }
}
