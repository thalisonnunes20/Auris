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
import java.security.MessageDigest

data class YtMusicItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUri: String?,
    val videoId: String? = null,
    val browseId: String? = null,
    val track: Track? = null,
)

data class YtMusicSection(
    val title: String,
    val items: List<YtMusicItem>,
)

class YouTubeMusicClient(
    private val okHttpClient: OkHttpClient,
    private val cookieHeaderProvider: () -> String,
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun webRemixContext(): JSONObject = JSONObject().apply {
        put(
            "client",
            JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", "1.20241120.01.00")
                put("hl", "pt")
                put("gl", "BR")
            },
        )
    }

    private fun computeSapisidHash(cookieHeader: String): String? {
        val pairs = cookieHeader.split(";").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
        }.toMap()
        val sapisid = pairs["SAPISID"] ?: pairs["__Secure-3PAPISID"] ?: pairs["__Secure-1PAPISID"] ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val raw = "$ts $sapisid https://music.youtube.com"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun postInnerTube(endpoint: String, body: JSONObject): JSONObject {
        val reqBuilder = Request.Builder()
            .url("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("Origin", "https://music.youtube.com")
            .header("X-Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .post(body.toString().toRequestBody(jsonMediaType))

        val cookies = cookieHeaderProvider().trim()
        if (cookies.isNotEmpty()) {
            reqBuilder.header("Cookie", cookies)
            computeSapisidHash(cookies)?.let { auth ->
                reqBuilder.header("Authorization", auth)
            }
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("YT Music HTTP ${resp.code}")
            }
            return JSONObject(resp.body?.string().orEmpty())
        }
    }

    suspend fun fetchExploreSections(): Result<List<YtMusicSection>> = withContext(Dispatchers.IO) {
        runCatching {
            val hasCookies = cookieHeaderProvider().isNotBlank()
            val browseIds = if (hasCookies) listOf("FEmusic_home", "FEmusic_explore") else listOf("FEmusic_explore")
            for (browseId in browseIds) {
                val sections = runCatching {
                    val payload = JSONObject().apply {
                        put("context", webRemixContext())
                        put("browseId", browseId)
                    }
                    parseSections(postInnerTube("browse", payload))
                }.getOrDefault(emptyList())
                if (sections.isNotEmpty()) {
                    return@runCatching sections
                }
            }
            emptyList()
        }
    }

    suspend fun searchMusic(query: String): Result<List<Track>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("context", webRemixContext())
                put("query", query.trim())
                // Filter for Songs on YouTube Music
                put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
            }
            val root = postInnerTube("search", payload)
            val tracks = mutableListOf<Track>()
            collectTracksRecursive(root, tracks)
            tracks.distinctBy { it.id }.take(25)
        }
    }

    suspend fun fetchPlaylistTracks(browseId: String, fallbackTitle: String): Result<Pair<String, List<Track>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanBrowse = if (browseId.startsWith("VL") || browseId.startsWith("MPRE") || browseId.startsWith("FEmusic")) {
                    browseId
                } else {
                    "VL$browseId"
                }
                val payload = JSONObject().apply {
                    put("context", webRemixContext())
                    put("browseId", cleanBrowse)
                }
                val root = postInnerTube("browse", payload)
                val tracks = mutableListOf<Track>()
                collectTracksRecursive(root, tracks)
                val headerTitle = root.optJSONObject("header")
                    ?.optJSONObject("musicDetailHeaderRenderer")
                    ?.optJSONObject("title")
                    ?.let(::readRunsText)
                    ?.ifBlank { fallbackTitle }
                    ?: fallbackTitle
                headerTitle to tracks.distinctBy { it.id }
            }
        }

    private fun parseSections(root: JSONObject): List<YtMusicSection> {
        val sections = mutableListOf<YtMusicSection>()
        val shelves = mutableListOf<JSONObject>()
        findObjectsByKey(root, "musicCarouselShelfRenderer", shelves)
        findObjectsByKey(root, "musicShelfRenderer", shelves)

        for (shelf in shelves) {
            val title = shelf.optJSONObject("header")
                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("title")
                ?.let(::readRunsText)
                ?: shelf.optJSONObject("title")?.let(::readRunsText)
                ?: continue
            if (title.isBlank()) continue

            val contents = shelf.optJSONArray("contents") ?: continue
            val items = mutableListOf<YtMusicItem>()
            for (i in 0 until contents.length()) {
                val entry = contents.optJSONObject(i) ?: continue
                entry.optJSONObject("musicTwoRowItemRenderer")?.let { twoRow ->
                    parseTwoRowItem(twoRow)?.let(items::add)
                }
                entry.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem ->
                    parseListItemTrack(listItem)?.let { tr ->
                        items.add(
                            YtMusicItem(
                                id = tr.id,
                                title = tr.title,
                                subtitle = tr.artist,
                                artworkUri = tr.artworkUri,
                                videoId = tr.id.removePrefix("yt_"),
                                track = tr,
                            )
                        )
                    }
                }
            }
            if (items.isNotEmpty()) {
                sections.add(YtMusicSection(title = title, items = items.take(15)))
            }
        }
        return sections.take(8)
    }

    private fun parseTwoRowItem(obj: JSONObject): YtMusicItem? {
        val title = obj.optJSONObject("title")?.let(::readRunsText)?.ifBlank { null } ?: return null
        val subtitle = obj.optJSONObject("subtitle")?.let(::readRunsText).orEmpty()
        val thumb = extractBestThumb(obj.optJSONObject("thumbnailRenderer"))
        val nav = obj.optJSONObject("navigationEndpoint") ?: return null
        val videoId = nav.optJSONObject("watchEndpoint")?.optString("videoId")?.ifBlank { null }
        val browseId = nav.optJSONObject("browseEndpoint")?.optString("browseId")?.ifBlank { null }
        if (videoId == null && browseId == null) return null

        val track = videoId?.let { vid ->
            Track(
                id = "yt_$vid",
                title = title,
                artist = subtitle.substringBefore("•").trim().ifBlank { "YouTube Music" },
                artworkUri = thumb,
                source = TrackSource.YOUTUBE,
                youtubeUrl = "https://www.youtube.com/watch?v=$vid",
                category = "youtube",
            )
        }
        return YtMusicItem(
            id = videoId ?: browseId ?: title,
            title = title,
            subtitle = subtitle,
            artworkUri = thumb,
            videoId = videoId,
            browseId = browseId,
            track = track,
        )
    }

    private fun parseListItemTrack(obj: JSONObject): Track? {
        val videoId = obj.optJSONObject("playlistItemData")?.optString("videoId")?.ifBlank { null }
            ?: obj.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId")
                ?.ifBlank { null }
            ?: return null

        val flex = obj.optJSONArray("flexColumns") ?: return null
        val title = flex.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.let(::readRunsText)
            ?.ifBlank { null }
            ?: return null
        val subtitleRaw = flex.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.let(::readRunsText)
            .orEmpty()
        val artist = subtitleRaw.split("•").firstOrNull()?.trim()?.ifBlank { null } ?: "YouTube Music"
        val thumb = extractBestThumb(obj.optJSONObject("thumbnail"))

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

    private fun collectTracksRecursive(node: Any?, out: MutableList<Track>) {
        when (node) {
            is JSONObject -> {
                if (node.has("musicResponsiveListItemRenderer")) {
                    parseListItemTrack(node.getJSONObject("musicResponsiveListItemRenderer"))?.let(out::add)
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    collectTracksRecursive(node.opt(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectTracksRecursive(node.opt(i), out)
                }
            }
        }
    }

    private fun findObjectsByKey(node: Any?, targetKey: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                if (node.has(targetKey)) {
                    node.optJSONObject(targetKey)?.let(out::add)
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    findObjectsByKey(node.opt(keys.next()), targetKey, out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findObjectsByKey(node.opt(i), targetKey, out)
                }
            }
        }
    }

    private fun readRunsText(obj: JSONObject): String {
        val runs = obj.optJSONArray("runs") ?: return obj.optString("simpleText", "")
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text", "").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun extractBestThumb(obj: JSONObject?): String? {
        if (obj == null) return null
        val thumbs = obj.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?: obj.optJSONArray("thumbnails")
            ?: return null
        if (thumbs.length() == 0) return null
        return thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.ifBlank { null }
    }
}
