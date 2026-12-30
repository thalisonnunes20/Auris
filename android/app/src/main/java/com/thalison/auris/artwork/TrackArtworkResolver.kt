package com.thalison.auris.artwork

import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.data.storage.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

fun Track.artworkCacheKey(): String {
    spotifyId?.takeIf { it.isNotBlank() }?.let { return "sp:$it" }
    return "ta:${artist.trim().lowercase()}|${title.trim().lowercase()}"
}

class TrackArtworkResolver(
    private val okHttpClient: OkHttpClient,
    private val libraryRepo: LibraryRepository,
) {
    private val memoryCache = ConcurrentHashMap<String, String>()
    private val failedKeys = ConcurrentHashMap.newKeySet<String>()
    private val semaphore = Semaphore(4)

    @Volatile
    private var preloaded = false

    fun preloadCache(): Map<String, String> {
        if (!preloaded) {
            synchronized(this) {
                if (!preloaded) {
                    memoryCache.putAll(libraryRepo.getAllCachedArtworks())
                    preloaded = true
                }
            }
        }
        return memoryCache.toMap()
    }

    fun needsArtworkResolution(track: Track, playlistCover: String? = null): Boolean {
        val current = track.artworkUri?.trim().orEmpty()
        if (current.isBlank()) return true
        if (current.contains("mosaic.scdn.co", ignoreCase = true)) return true
        if (!playlistCover.isNullOrBlank() && current == playlistCover && track.source == TrackSource.SPOTIFY) {
            return true
        }
        return false
    }

    fun cleanTrackArtwork(track: Track, playlistCover: String? = null): String? {
        val current = track.artworkUri?.trim().takeIf { !it.isNullOrBlank() } ?: return null
        if (current.contains("mosaic.scdn.co", ignoreCase = true)) return null
        if (!playlistCover.isNullOrBlank() && current == playlistCover && track.source == TrackSource.SPOTIFY) {
            return null
        }
        return current
    }

    suspend fun resolveForTrack(track: Track, playlistCover: String? = null): String? =
        withContext(Dispatchers.IO) {
            preloadCache()
            val key = track.artworkCacheKey()
            memoryCache[key]?.let { return@withContext it }

            cleanTrackArtwork(track, playlistCover)?.let { return@withContext it }
            if (key in failedKeys) return@withContext null

            semaphore.withPermit {
                memoryCache[key]?.let { return@withPermit it }

                val found = (track.spotifyId?.takeIf { it.isNotBlank() }?.let { fetchSpotifyTrackCover(it) })
                    ?: fetchDeezerCover(track.artist, track.title)

                if (!found.isNullOrBlank()) {
                    memoryCache[key] = found
                    libraryRepo.putCachedArtwork(key, found)
                    found
                } else {
                    failedKeys.add(key)
                    null
                }
            }
        }

    private fun fetchSpotifyTrackCover(spotifyId: String): String? {
        // 1. Try Spotify track embed page (most reliable for exact i.scdn.co cover URL)
        runCatching {
            val req = Request.Builder()
                .url("https://open.spotify.com/embed/track/$spotifyId")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36",
                )
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string().orEmpty()
                val nextMatch = NEXT_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
                if (!nextMatch.isNullOrBlank()) {
                    val entity = JSONObject(nextMatch)
                        .optJSONObject("props")
                        ?.optJSONObject("pageProps")
                        ?.optJSONObject("state")
                        ?.optJSONObject("data")
                        ?.optJSONObject("entity")
                    val fromVisual = entity?.optJSONObject("visualIdentity")
                        ?.optJSONArray("image")
                        ?.optJSONObject(0)
                        ?.optString("url")
                        ?.takeIf { it.isNotBlank() && !it.contains("mosaic.scdn.co", true) }
                    if (fromVisual != null) return fromVisual
                }
                val direct = SCDN_IMAGE_REGEX.find(html)?.value
                if (!direct.isNullOrBlank()) return direct
                null
            }
        }.getOrNull()?.let { return it }

        // 2. Try Spotify oEmbed thumbnail_url if present
        return runCatching {
            val encoded = URLEncoder.encode("https://open.spotify.com/track/$spotifyId", "UTF-8")
            val req = Request.Builder()
                .url("https://open.spotify.com/oembed?url=$encoded")
                .header("User-Agent", "Mozilla/5.0 (Android) Auris/0.2")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val thumb = JSONObject(resp.body?.string().orEmpty())
                    .optString("thumbnail_url")
                    .takeIf { it.isNotBlank() && it != "null" && !it.contains("mosaic.scdn.co", true) }
                thumb
            }
        }.getOrNull()
    }

    private fun fetchDeezerCover(artist: String, title: String): String? {
        val cleanArtist = artist.split(",").firstOrNull()?.trim().orEmpty()
        val query = "$cleanArtist $title".trim()
        if (query.isBlank()) return null

        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://api.deezer.com/search/track?q=$encoded&limit=1")
                .header("User-Agent", "Auris-Android/0.2")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")
                val album = data?.optJSONObject(0)?.optJSONObject("album") ?: return@use null
                album.optString("cover_big").takeIf { it.isNotBlank() && it != "null" }
                    ?: album.optString("cover_medium").takeIf { it.isNotBlank() && it != "null" }
            }
        }.getOrNull()
    }

    companion object {
        private val NEXT_DATA_REGEX = Regex(
            """<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        private val SCDN_IMAGE_REGEX = Regex("""https://i\.scdn\.co/image/[A-Za-z0-9]+""")
    }
}
