package com.thalison.auris.youtube

import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs

data class ResolvedAudio(
    val streamUrl: String,
    val mimeType: String,
    val extension: String,
    val durationMs: Long,
    val title: String,
    val thumbnailUrl: String? = null,
    val videoStreamUrl: String? = null,
)

data class ImportedYouTubePlaylist(
    val id: String,
    val title: String,
    val imageUrl: String?,
    val tracks: List<Track>,
)

class YouTubeAudioResolver(
    private val okHttpClient: OkHttpClient,
    private val cookieHeaderProvider: () -> String = { "" },
) {
    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(OkHttpNewPipeDownloader(okHttpClient, cookieHeaderProvider), Localization.DEFAULT)
                initialized = true
            }
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 15): List<Track> =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext emptyList()

            val searchExtractor = ServiceList.YouTube.getSearchExtractor(cleanQuery)
            searchExtractor.fetchPage()

            searchExtractor.initialPage.items
                .filterIsInstance<StreamInfoItem>()
                .filter { it.url.isNotBlank() && it.duration > 0 }
                .take(limit)
                .map { item ->
                    val videoId = extractVideoId(item.url)
                    val uploader = item.uploaderName.orEmpty()
                        .removeSuffix(" - Topic")
                        .trim()
                        .ifBlank { "YouTube" }
                    val thumb = item.thumbnails
                        .maxByOrNull { it.width }
                        ?.url
                        ?.takeIf { it.isNotBlank() }

                    Track(
                        id = "yt_$videoId",
                        title = item.name.ifBlank { "Sem título" },
                        artist = uploader,
                        durationMs = item.duration * 1000L,
                        artworkUri = thumb,
                        source = TrackSource.YOUTUBE,
                        youtubeUrl = item.url,
                    )
                }
        }

    suspend fun importPlaylist(rawUrl: String): ImportedYouTubePlaylist =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            val listId = Regex("[?&]list=([A-Za-z0-9_-]+)").find(rawUrl)?.groupValues?.get(1)
            if (listId.equals("LM", ignoreCase = true)) {
                return@withContext importYouTubeMusicLiked()
            }
            val useCookies = cookieHeaderProvider().isNotBlank() &&
                rawUrl.contains("list=LM", ignoreCase = true)
            OkHttpNewPipeDownloader.withAuthCookies(useCookies) {
            val normalizedUrl = if (listId != null) {
                "https://www.youtube.com/playlist?list=$listId"
            } else {
                rawUrl.trim().replace("music.youtube.com", "www.youtube.com", ignoreCase = true)
            }

            val extractor = ServiceList.YouTube.getPlaylistExtractor(normalizedUrl)
            extractor.fetchPage()

            val tracks = mutableListOf<Track>()
            val seenIds = mutableSetOf<String>()
            var page = extractor.initialPage
            var pageCount = 0

            fun collectItems(items: List<*>) {
                items.filterIsInstance<StreamInfoItem>()
                    .filter { it.url.isNotBlank() }
                    .forEach { item ->
                        val videoId = extractVideoId(item.url)
                        val trackId = "yt_$videoId"
                        if (!seenIds.add(trackId)) return@forEach
                        val uploader = item.uploaderName.orEmpty()
                            .removeSuffix(" - Topic")
                            .trim()
                            .ifBlank { "YouTube" }
                        val thumb = item.thumbnails
                            .maxByOrNull { it.width }
                            ?.url
                            ?.takeIf { it.isNotBlank() }
                        tracks.add(
                            Track(
                                id = trackId,
                                title = item.name.ifBlank { "Sem título" },
                                artist = uploader,
                                durationMs = if (item.duration > 0) item.duration * 1000L else 0L,
                                artworkUri = thumb,
                                source = TrackSource.YOUTUBE,
                                youtubeUrl = item.url,
                                category = "youtube",
                            )
                        )
                    }
            }

            collectItems(page.items)
            while (page.hasNextPage() && pageCount < 15) {
                pageCount++
                page = extractor.getPage(page.nextPage)
                collectItems(page.items)
            }

            if (tracks.isEmpty()) {
                throw IOException("Nenhuma faixa encontrada nesta playlist do YouTube.")
            }

            val cover = runCatching {
                extractor.thumbnails.maxByOrNull { it.width }?.url?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: tracks.firstOrNull()?.artworkUri

            val title = extractor.name.orEmpty().ifBlank { "Playlist YouTube" }
            val plId = "yt_pl_${listId ?: normalizedUrl.hashCode()}"
            ImportedYouTubePlaylist(
                id = plId,
                title = title,
                imageUrl = cover,
                tracks = tracks,
            )
            }
        }

    suspend fun resolveFromVideoUrl(
        videoUrl: String,
        excludeUrls: Set<String> = emptySet(),
    ): ResolvedAudio =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            try {
                OkHttpNewPipeDownloader.withAuthCookies(false) {
                    resolveFromVideoUrlInternal(videoUrl, excludeUrls)
                }
            } catch (e: Throwable) {
                if (cookieHeaderProvider().isNotBlank() &&
                    (e.message?.contains("LOGIN_REQUIRED", true) == true ||
                        e.message?.contains("Sign in", true) == true ||
                        e.message?.contains("bot", true) == true)
                ) {
                    OkHttpNewPipeDownloader.withAuthCookies(true) {
                        resolveFromVideoUrlInternal(videoUrl, excludeUrls)
                    }
                } else {
                    throw e
                }
            }
        }

    private fun resolveFromVideoUrlInternal(
        videoUrl: String,
        excludeUrls: Set<String>,
    ): ResolvedAudio {
            val streamExtractor = ServiceList.YouTube.getStreamExtractor(videoUrl)
            streamExtractor.fetchPage()

            val allStreams = (streamExtractor.audioStreams ?: emptyList())
                .filter { it != null && it.isUrl && !it.content.isNullOrBlank() }
            val validStreams = allStreams.filterNot { it.content in excludeUrls }
                .ifEmpty { allStreams }

            if (validStreams.isEmpty()) {
                throw IOException("Nenhum stream de áudio disponível para \"${streamExtractor.name}\".")
            }

            val bestStream = pickBestAudioStream(validStreams)
            val format = bestStream.format
            val mimeType = format?.mimeType ?: "audio/mp4"
            val extension = format?.suffix?.lowercase()?.takeIf { it.isNotBlank() } ?: "m4a"
            val durationMs = if (streamExtractor.length > 0) {
                streamExtractor.length * 1000L
            } else {
                0L
            }

            val thumb = runCatching {
                streamExtractor.thumbnails.maxByOrNull { it.width }?.url?.takeIf { it.isNotBlank() }
            }.getOrNull()

            val videoUrl = runCatching {
                (streamExtractor.videoStreams ?: emptyList())
                    .filter { it != null && it.isUrl && !it.content.isNullOrBlank() }
                    .sortedWith(
                        compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> {
                            if (it.format?.mimeType?.contains("mp4", true) == true) 2 else 1
                        }.thenByDescending {
                            if (it.height in 360..720) 2 else 1
                        }.thenByDescending { it.height }
                    )
                    .firstOrNull()
                    ?.content
                    ?.takeIf { it.isNotBlank() }
                    ?: streamExtractor.hlsUrl?.takeIf { it.isNotBlank() }
            }.getOrNull()

            return ResolvedAudio(
                streamUrl = bestStream.content,
                mimeType = mimeType,
                extension = extension,
                durationMs = durationMs,
                title = streamExtractor.name.orEmpty().ifBlank { "Sem título" },
                thumbnailUrl = thumb,
                videoStreamUrl = videoUrl,
            )
        }

    suspend fun resolveForTrack(
        title: String,
        artist: String,
        targetDurationMs: Long = 0L,
        excludeUrls: Set<String> = emptySet(),
    ): ResolvedAudio = withContext(Dispatchers.IO) {
        ensureInitialized()

        val query = buildString {
            val cleanArtist = artist.trim()
            val cleanTitle = title.trim()
            if (cleanArtist.isNotEmpty() &&
                !cleanArtist.equals("Unknown Artist", ignoreCase = true) &&
                !cleanArtist.equals("Artista desconhecido", ignoreCase = true)
            ) {
                append(cleanArtist)
                append(" - ")
            }
            append(cleanTitle)
            append(" audio")
        }

        val searchExtractor = ServiceList.YouTube.getSearchExtractor(query)
        searchExtractor.fetchPage()

        val candidates = searchExtractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .filter { it.url.isNotBlank() && it.duration > 0 }
            .take(8)

        if (candidates.isEmpty()) {
            throw IOException("Nenhum resultado encontrado no YouTube para \"$title\".")
        }

        val bestCandidate = pickBestCandidate(candidates, title, artist, targetDurationMs)
        val resolved = resolveFromVideoUrl(bestCandidate.url, excludeUrls)
        if (resolved.durationMs > 0L) resolved else resolved.copy(durationMs = bestCandidate.duration * 1000L)
    }

    private fun extractVideoId(url: String): String {
        val vParam = url.substringAfter("v=", "").substringBefore('&')
        if (vParam.isNotBlank()) return vParam
        return url.substringAfterLast('/').substringBefore('?').ifBlank { url.hashCode().toString() }
    }

    private fun pickBestCandidate(
        candidates: List<StreamInfoItem>,
        title: String,
        artist: String,
        targetDurationMs: Long,
    ): StreamInfoItem {
        val targetSec = targetDurationMs / 1000L
        val lowerTitle = title.lowercase().trim()
        val lowerArtist = artist.lowercase().trim()
        val unwantedTags = listOf(
            "slowed", "reverb", "sped up", "speed up", "nightcore",
            "remix", "live", "ao vivo", "cover", "karaoke",
            "reaction", "react", "8d", "bass boosted", "instrumental",
            "1 hour", "1 hora", "full album", "playlist", "mashup",
        )

        return candidates.maxByOrNull { item ->
            var score = 0
            val itemName = item.name.orEmpty().lowercase()
            val uploader = item.uploaderName.orEmpty().lowercase()

            if (itemName == lowerTitle) score += 45
            else if (itemName.contains(lowerTitle)) score += 30

            if (lowerArtist.isNotBlank() && (itemName.contains(lowerArtist) || uploader.contains(lowerArtist))) {
                score += 25
            }
            if (itemName.contains("official audio") || itemName.contains("official music video")) score += 12
            if (uploader.endsWith("- topic") || itemName.contains("topic") || uploader.contains("vevo")) {
                score += 25
            }
            if (item.duration > 900) score -= 60
            for (tag in unwantedTags) {
                if (itemName.contains(tag) && !lowerTitle.contains(tag) && !lowerArtist.contains(tag)) {
                    score -= 45
                }
            }
            if (targetSec > 0) {
                val diff = abs(item.duration - targetSec)
                score += when {
                    diff <= 3 -> 60
                    diff <= 10 -> 35
                    diff <= 20 -> 15
                    diff > 45 -> -35
                    else -> 0
                }
            }
            score
        } ?: candidates.first()
    }

    private fun pickBestAudioStream(streams: List<AudioStream>): AudioStream {
        return streams.sortedWith(
            compareByDescending<AudioStream> { stream ->
                when (stream.format) {
                    MediaFormat.M4A -> 3
                    MediaFormat.WEBMA_OPUS -> 2
                    MediaFormat.WEBMA -> 1
                    else -> 0
                }
            }.thenByDescending { it.averageBitrate }
        ).first()
    }

    private fun importYouTubeMusicLiked(): ImportedYouTubePlaylist {
        val cookie = cookieHeaderProvider().trim()
        if (cookie.isBlank()) {
            throw IOException("Importe seu cookies.txt nos Ajustes para carregar Músicas Curtidas do YouTube Music.")
        }
        val tracks = mutableListOf<Track>()
        val seenIds = mutableSetOf<String>()
        var lastError: String? = null

        // 1. Try www.youtube.com Innertube WEB browse (VLLM) - matches yt-dlp's playlist?list=LM
        runCatching {
            fetchInnertubeLiked(
                endpoint = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                origin = "https://www.youtube.com",
                clientName = "WEB",
                clientVersion = "2.20241127.01.00",
                clientIdHeader = "1",
                cookie = cookie,
                seenIds = seenIds,
                out = tracks,
            )
        }.onFailure { lastError = it.message }

        // 2. Fallback to music.youtube.com WEB_REMIX
        if (tracks.isEmpty()) {
            runCatching {
                fetchInnertubeLiked(
                    endpoint = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                    origin = "https://music.youtube.com",
                    clientName = "WEB_REMIX",
                    clientVersion = "1.20241127.01.00",
                    clientIdHeader = "67",
                    cookie = cookie,
                    seenIds = seenIds,
                    out = tracks,
                )
            }.onFailure { lastError = it.message }
        }

        // 3. Fallback to HTML ytInitialData on www.youtube.com/playlist?list=LM
        if (tracks.isEmpty()) {
            val htmlReq = Request.Builder()
                .url("https://www.youtube.com/playlist?list=LM")
                .header("Cookie", cookie)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8")
                .get()
                .build()
            val html = okHttpClient.newCall(htmlReq).execute().use { it.body?.string().orEmpty() }
            val marker = "var ytInitialData = "
            val idx = html.indexOf(marker)
            if (idx >= 0) {
                val jsonStart = idx + marker.length
                val endIdx = html.indexOf(";</script>", jsonStart)
                if (endIdx > jsonStart) {
                    runCatching {
                        val obj = JSONObject(html.substring(jsonStart, endIdx))
                        extractYtMusicTracks(obj, seenIds, tracks)
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            val detail = lastError?.let { " ($it)" }.orEmpty()
            throw IOException("Nenhuma música curtida encontrada$detail. Reimporte o cookies.txt nos Ajustes.")
        }

        return ImportedYouTubePlaylist(
            id = "yt_pl_LM",
            title = "Músicas Curtidas (YT Music)",
            imageUrl = tracks.firstOrNull()?.artworkUri,
            tracks = tracks,
        )
    }

    private fun fetchInnertubeLiked(
        endpoint: String,
        origin: String,
        clientName: String,
        clientVersion: String,
        clientIdHeader: String,
        cookie: String,
        seenIds: MutableSet<String>,
        out: MutableList<Track>,
    ) {
        val auth = buildSapisidHash(cookie, origin)
            ?: throw IOException("Cookie SAPISID não encontrado no cookies.txt.")
        var continuation: String? = null
        var pages = 0
        while (pages < 10) {
            pages++
            val bodyJson = JSONObject().apply {
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", clientName)
                            .put("clientVersion", clientVersion)
                            .put("hl", "pt")
                            .put("gl", "BR"),
                    ),
                )
                if (continuation == null) {
                    put("browseId", "VLLM")
                } else {
                    put("continuation", continuation)
                }
            }.toString()

            val req = Request.Builder()
                .url(endpoint)
                .header("Cookie", cookie)
                .header("Authorization", auth)
                .header("Origin", origin)
                .header("X-Origin", origin)
                .header("X-Goog-AuthUser", "0")
                .header("X-YouTube-Client-Name", clientIdHeader)
                .header("X-YouTube-Client-Version", clientVersion)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val respJson = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                JSONObject(resp.body?.string().orEmpty())
            }

            extractYtMusicTracks(respJson, seenIds, out)
            continuation = findNextContinuation(respJson)
            if (continuation.isNullOrBlank()) break
        }
    }

    private fun extractYtMusicTracks(node: Any?, seenIds: MutableSet<String>, out: MutableList<Track>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("musicResponsiveListItemRenderer")?.let { renderer ->
                    parseYtMusicItem(renderer)?.let { t ->
                        if (seenIds.add(t.id)) out.add(t)
                    }
                }
                node.optJSONObject("playlistVideoRenderer")?.let { renderer ->
                    parsePlaylistVideoRenderer(renderer)?.let { t ->
                        if (seenIds.add(t.id)) out.add(t)
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "musicResponsiveListItemRenderer" && k != "playlistVideoRenderer") {
                        extractYtMusicTracks(node.opt(k), seenIds, out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    extractYtMusicTracks(node.opt(i), seenIds, out)
                }
            }
        }
    }

    private fun parsePlaylistVideoRenderer(renderer: JSONObject): Track? {
        val videoId = renderer.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = renderer.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
            ?.optString("text")?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("title")?.optString("simpleText")?.takeIf { it.isNotBlank() }
            ?: return null
        val artist = renderer.optJSONObject("shortBylineText")?.optJSONArray("runs")?.optJSONObject(0)
            ?.optString("text")?.removeSuffix(" - Topic")?.trim()?.ifBlank { null }
            ?: "YouTube"
        val lengthSec = renderer.optString("lengthSeconds").toLongOrNull() ?: 0L
        val thumbs = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = if (thumbs != null && thumbs.length() > 0) {
            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
        } else null
        return Track(
            id = "yt_$videoId",
            title = title,
            artist = artist,
            durationMs = lengthSec * 1000L,
            artworkUri = thumb,
            source = TrackSource.YOUTUBE,
            youtubeUrl = "https://www.youtube.com/watch?v=$videoId",
            category = "youtube",
        )
    }

    private fun parseYtMusicItem(renderer: JSONObject): Track? {
        val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: renderer.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")
                ?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null

        val flexCols = renderer.optJSONArray("flexColumns") ?: return null
        val title = flexCols.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text")
            ?.takeIf { it.isNotBlank() } ?: return null

        val artistRuns = flexCols.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")?.optJSONArray("runs")
        val artist = artistRuns?.optJSONObject(0)?.optString("text")?.takeIf { it.isNotBlank() } ?: "YouTube Music"

        val thumbs = renderer.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = if (thumbs != null && thumbs.length() > 0) {
            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
        } else null

        return Track(
            id = "yt_$videoId",
            title = title,
            artist = artist,
            artworkUri = thumb,
            source = TrackSource.YOUTUBE,
            youtubeUrl = "https://www.youtube.com/watch?v=$videoId",
            category = "youtube",
        )
    }

    private fun findNextContinuation(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val next = node.optJSONObject("nextContinuationData")?.optString("continuation")
                if (!next.isNullOrBlank()) return next
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findNextContinuation(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findNextContinuation(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun buildSapisidHash(cookieHeader: String, origin: String): String? {
        val pairs = cookieHeader.split(";").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
        }.toMap()
        val sapisid = pairs["SAPISID"]
            ?: pairs["__Secure-3PAPISID"]
            ?: pairs["__Secure-1PAPISID"]
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val input = "$ts $sapisid $origin"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }
}
