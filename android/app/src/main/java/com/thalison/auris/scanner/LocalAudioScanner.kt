package com.thalison.auris.scanner

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.thalison.auris.data.model.LocalFolderPlaylist
import com.thalison.auris.data.model.LocalScanMode
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.data.storage.AurisPreferences
import com.thalison.auris.download.TrackDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class LocalScanOutput(
    val tracks: List<Track>,
    val folderPlaylists: List<LocalFolderPlaylist>,
)

class LocalAudioScanner(
    private val context: Context,
    private val prefs: AurisPreferences,
) {
    private val artCacheDir: File by lazy {
        File(context.cacheDir, "local_art").apply { mkdirs() }
    }

    suspend fun scan(): LocalScanOutput = withContext(Dispatchers.IO) {
        val minDurationMs = prefs.minLocalDurationSec * 1000L
        val excludedMarkers = buildExcludedPathMarkers()

        when (prefs.localScanMode) {
            LocalScanMode.ALL_STORAGE -> scanMediaStore(minDurationMs, excludedMarkers)
            LocalScanMode.SELECTED_FOLDERS -> scanSelectedFolders(minDurationMs, excludedMarkers)
        }
    }

    private fun scanMediaStore(
        minDurationMs: Long,
        excludedMarkers: List<String>,
    ): LocalScanOutput {
        val results = mutableListOf<Track>()
        val folderBuckets = linkedMapOf<String, MutableList<Track>>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATA,
        )

        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.DURATION} >= ?",
            arrayOf(minDurationMs.toString()),
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val relPathIdx = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

            while (cursor.moveToNext()) {
                val displayName = cursor.getString(nameIdx).orEmpty()
                val ext = displayName.substringAfterLast('.', "").lowercase()
                if (ext !in SUPPORTED_EXTENSIONS) continue

                val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx).orEmpty() else ""
                val dataPath = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                if (isExcluded("$relPath/$dataPath", excludedMarkers)) continue

                val id = cursor.getLong(idIdx)
                val contentUri = ContentUris.withAppendedId(collection, id)
                val albumId = cursor.getLong(albumIdIdx)
                var albumArtUri = if (albumId > 0) {
                    ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                } else {
                    null
                }
                if (albumArtUri == null && dataPath.isNotBlank()) {
                    albumArtUri = findSidecarImageFile(File(dataPath))
                }

                val (fallbackTitle, fallbackArtist) = parseFilenameFallback(displayName)
                val rawTitle = cursor.getString(titleIdx)?.trim().orEmpty()
                val rawArtist = cursor.getString(artistIdx)?.trim().orEmpty()

                val title = rawTitle.takeIf { it.isNotBlank() && !it.equals("<unknown>", true) }
                    ?: fallbackTitle
                val artist = rawArtist.takeIf { it.isNotBlank() && !it.equals("<unknown>", true) }
                    ?: fallbackArtist

                val track = Track(
                    id = "local_ms_$id",
                    title = title,
                    artist = artist,
                    album = cursor.getString(albumIdx)?.takeUnless { it.equals("<unknown>", true) }.orEmpty(),
                    durationMs = cursor.getLong(durIdx),
                    artworkUri = albumArtUri,
                    source = TrackSource.LOCAL_DEVICE,
                    localUri = contentUri.toString(),
                    mimeType = cursor.getString(mimeIdx) ?: guessMime(ext),
                    fileSize = cursor.getLong(sizeIdx),
                    fileName = displayName,
                    category = "local",
                )
                results.add(track)

                val folderName = relPath.trim('/').substringAfterLast('/').ifBlank {
                    File(dataPath).parentFile?.name ?: "Local"
                }
                folderBuckets.getOrPut(folderName) { mutableListOf() }.add(track)
            }
        }

        val playlists = folderBuckets.entries
            .sortedBy { it.key.lowercase() }
            .map { (name, list) ->
                LocalFolderPlaylist(
                    id = "folder_ms_${sha1Short(name)}",
                    name = name,
                    tracks = list,
                    coverUri = list.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
                )
            }

        return LocalScanOutput(
            tracks = results.sortedBy { it.title.lowercase() },
            folderPlaylists = playlists,
        )
    }

    private fun scanSelectedFolders(
        minDurationMs: Long,
        excludedMarkers: List<String>,
    ): LocalScanOutput {
        val allTracks = mutableListOf<Track>()
        val folderBuckets = linkedMapOf<String, MutableList<Track>>()
        val seenUris = mutableSetOf<String>()
        val downloadTree = prefs.downloadTreeUri

        prefs.selectedLocalFolderUris.forEach { treeUriString ->
            if (downloadTree != null && treeUriString == downloadTree) return@forEach
            val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return@forEach
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@forEach
            val rootName = root.name?.takeIf { it.isNotBlank() }
                ?: Uri.decode(treeUriString).substringAfterLast(':').substringAfterLast('/').ifBlank { "Local" }

            walkDocumentTree(
                dir = root,
                currentFolderName = rootName,
                minDurationMs = minDurationMs,
                excludedMarkers = excludedMarkers,
                seenUris = seenUris,
                allOut = allTracks,
                folderBuckets = folderBuckets,
                depth = 0,
            )
        }

        val playlists = folderBuckets.entries.map { (folderKey, list) ->
            val displayName = folderKey.substringAfter("|")
            LocalFolderPlaylist(
                id = "folder_saf_${sha1Short(folderKey)}",
                name = displayName,
                tracks = list.sortedBy { it.title.lowercase() },
                coverUri = list.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri,
            )
        }

        return LocalScanOutput(
            tracks = allTracks.sortedBy { it.title.lowercase() },
            folderPlaylists = playlists,
        )
    }

    private fun walkDocumentTree(
        dir: DocumentFile,
        currentFolderName: String,
        minDurationMs: Long,
        excludedMarkers: List<String>,
        seenUris: MutableSet<String>,
        allOut: MutableList<Track>,
        folderBuckets: MutableMap<String, MutableList<Track>>,
        depth: Int,
    ) {
        if (depth > 5 || !dir.isDirectory) return
        val dirUri = dir.uri.toString()
        if (isExcluded(dirUri, excludedMarkers)) return

        val entries = dir.listFiles()
        // Pre-index image files in this folder for fast MeTube sidecar thumbnail lookup (.jpg/.png/.webp)
        val imageByStem = mutableMapOf<String, String>()
        entries.forEach { e ->
            if (!e.isDirectory) {
                val n = e.name ?: return@forEach
                val ext = n.substringAfterLast('.', "").lowercase()
                if (ext in IMAGE_EXTENSIONS) {
                    imageByStem[n.substringBeforeLast('.').lowercase()] = e.uri.toString()
                }
            }
        }
        val folderCoverFallback = imageByStem["cover"] ?: imageByStem["folder"]

        entries.forEach { entry ->
            if (entry.isDirectory) {
                val subName = entry.name?.takeIf { it.isNotBlank() } ?: "Subfolder"
                walkDocumentTree(
                    dir = entry,
                    currentFolderName = subName,
                    minDurationMs = minDurationMs,
                    excludedMarkers = excludedMarkers,
                    seenUris = seenUris,
                    allOut = allOut,
                    folderBuckets = folderBuckets,
                    depth = depth + 1,
                )
                return@forEach
            }

            val fileName = entry.name ?: return@forEach
            val ext = fileName.substringAfterLast('.', "").lowercase()
            if (ext !in SUPPORTED_EXTENSIONS) return@forEach

            val uriStr = entry.uri.toString()
            if (!seenUris.add(uriStr)) return@forEach

            val trackId = "local_saf_${sha1Short(uriStr)}"
            val metadata = readEmbeddedMetadata(entry.uri, trackId)
            if (metadata.durationMs in 1 until minDurationMs) return@forEach
            if (minDurationMs > 0L && metadata.durationMs == 0L) return@forEach

            val stemLower = fileName.substringBeforeLast('.').lowercase()
            val artwork = metadata.cachedArtUri
                ?: imageByStem[stemLower]
                ?: folderCoverFallback

            val (fallbackTitle, fallbackArtist) = parseFilenameFallback(fileName)
            val track = Track(
                id = trackId,
                title = metadata.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                artist = metadata.artist?.takeIf { it.isNotBlank() } ?: fallbackArtist,
                album = metadata.album.orEmpty(),
                durationMs = metadata.durationMs,
                artworkUri = artwork,
                source = TrackSource.LOCAL_DEVICE,
                localUri = uriStr,
                mimeType = entry.type ?: guessMime(ext),
                fileSize = entry.length(),
                fileName = fileName,
                category = "local",
            )
            allOut.add(track)

            val bucketKey = "${dir.uri}|$currentFolderName"
            folderBuckets.getOrPut(bucketKey) { mutableListOf() }.add(track)
        }
    }

    private data class EmbeddedMeta(
        val title: String?,
        val artist: String?,
        val album: String?,
        val durationMs: Long,
        val cachedArtUri: String?,
    )

    private fun readEmbeddedMetadata(uri: Uri, trackId: String): EmbeddedMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val artFile = File(artCacheDir, "$trackId.jpg")
            val cachedArtUri = if (artFile.exists() && artFile.length() > 0) {
                Uri.fromFile(artFile).toString()
            } else {
                val picBytes = retriever.embeddedPicture
                if (picBytes != null && picBytes.isNotEmpty()) {
                    runCatching {
                        artFile.writeBytes(picBytes)
                        Uri.fromFile(artFile).toString()
                    }.getOrNull()
                } else {
                    null
                }
            }

            EmbeddedMeta(title, artist, album, durationMs, cachedArtUri)
        } catch (_: Exception) {
            EmbeddedMeta(null, null, null, 0L, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun findSidecarImageFile(audioFile: File): String? {
        val parent = audioFile.parentFile ?: return null
        val stem = audioFile.nameWithoutExtension
        for (ext in IMAGE_EXTENSIONS) {
            val candidate = File(parent, "$stem.$ext")
            if (candidate.isFile && candidate.length() > 0) {
                return Uri.fromFile(candidate).toString()
            }
        }
        return null
    }

    private fun buildExcludedPathMarkers(): List<String> {
        val markers = mutableListOf(TrackDownloader.DEFAULT_FOLDER_NAME.lowercase())
        prefs.downloadTreeUri?.let { raw ->
            val decoded = Uri.decode(raw).lowercase()
            val tail = decoded.substringAfterLast(':').trim('/').takeIf { it.isNotBlank() }
            if (tail != null) markers.add(tail)
        }
        return markers
    }

    private fun isExcluded(path: String, markers: List<String>): Boolean {
        val lower = path.lowercase().replace('\\', '/')
        return markers.any { marker -> marker.isNotBlank() && lower.contains(marker) }
    }

    private fun parseFilenameFallback(fileName: String): Pair<String, String> {
        val stem = fileName.substringBeforeLast('.').trim()
        if (stem.contains(" - ")) {
            val artist = stem.substringBefore(" - ").trim()
            val title = stem.substringAfter(" - ").trim()
            return (title.ifBlank { stem }) to (artist.ifBlank { "Unknown Artist" })
        }
        return stem.ifBlank { "Untitled" } to "Unknown Artist"
    }

    private fun guessMime(ext: String): String = when (ext) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "webm" -> "audio/webm"
        else -> "audio/*"
    }

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "aac", "opus", "ogg", "flac", "wav", "webm")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")
    }
}
