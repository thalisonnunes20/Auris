package com.thalison.auris.catalog

import com.thalison.auris.data.model.CatalogAlbum
import com.thalison.auris.data.model.CatalogArtist
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

data class CatalogSearchResult(
    val tracks: List<Track> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val artists: List<CatalogArtist> = emptyList(),
)

/**
 * Spotify-style structured catalog search (tracks, albums, artists with crisp square covers)
 * powered by Deezer's free public API (no login or Premium required).
 * Playback and downloads resolve audio automatically via YouTubeAudioResolver.
 */
class CatalogClient(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun search(query: String): CatalogSearchResult = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext CatalogSearchResult()
        val encoded = URLEncoder.encode(clean, "UTF-8")

        coroutineScope {
            val tracksDef = async { runCatching { fetchSearchTracks(encoded) }.getOrDefault(emptyList()) }
            val albumsDef = async { runCatching { fetchSearchAlbums(encoded) }.getOrDefault(emptyList()) }
            val artistsDef = async { runCatching { fetchSearchArtists(encoded) }.getOrDefault(emptyList()) }
            CatalogSearchResult(
                tracks = tracksDef.await(),
                albums = albumsDef.await(),
                artists = artistsDef.await(),
            )
        }
    }

    suspend fun fetchAlbumTracks(album: CatalogAlbum): List<Track> = withContext(Dispatchers.IO) {
        val url = "https://api.deezer.com/album/${album.id}/tracks?limit=100"
        val json = getJson(url)
        val data = json.optJSONArray("data") ?: JSONArray()
        buildList(data.length()) {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val artist = obj.optJSONObject("artist")?.optString("name").orEmpty()
                    .ifBlank { album.artist }
                add(
                    Track(
                        id = "cat_$id",
                        title = obj.optString("title", "Untitled"),
                        artist = artist,
                        album = album.title,
                        durationMs = obj.optLong("duration", 0L) * 1000L,
                        artworkUri = album.coverUrl,
                        source = TrackSource.SPOTIFY,
                        category = "spotify",
                    )
                )
            }
        }
    }

    suspend fun fetchArtistTopTracks(artist: CatalogArtist): List<Track> = withContext(Dispatchers.IO) {
        val url = "https://api.deezer.com/artist/${artist.id}/top?limit=25"
        val json = getJson(url)
        parseTrackList(json.optJSONArray("data"))
    }

    private fun fetchSearchTracks(encodedQuery: String): List<Track> {
        val json = getJson("https://api.deezer.com/search/track?q=$encodedQuery&limit=20")
        return parseTrackList(json.optJSONArray("data"))
    }

    private fun fetchSearchAlbums(encodedQuery: String): List<CatalogAlbum> {
        val json = getJson("https://api.deezer.com/search/album?q=$encodedQuery&limit=10")
        val data = json.optJSONArray("data") ?: JSONArray()
        return buildList(data.length()) {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val cover = obj.optString("cover_big").takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.optString("cover_medium").takeIf { it.isNotBlank() && it != "null" }
                add(
                    CatalogAlbum(
                        id = id,
                        title = obj.optString("title", "Album"),
                        artist = obj.optJSONObject("artist")?.optString("name").orEmpty(),
                        coverUrl = cover,
                        trackCount = obj.optInt("nb_tracks", 0),
                    )
                )
            }
        }
    }

    private fun fetchSearchArtists(encodedQuery: String): List<CatalogArtist> {
        val json = getJson("https://api.deezer.com/search/artist?q=$encodedQuery&limit=10")
        val data = json.optJSONArray("data") ?: JSONArray()
        return buildList(data.length()) {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val pic = obj.optString("picture_medium").takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.optString("picture_big").takeIf { it.isNotBlank() && it != "null" }
                add(
                    CatalogArtist(
                        id = id,
                        name = obj.optString("name", "Artist"),
                        pictureUrl = pic,
                        fans = obj.optLong("nb_fan", 0L),
                    )
                )
            }
        }
    }

    private fun parseTrackList(data: JSONArray?): List<Track> {
        if (data == null) return emptyList()
        return buildList(data.length()) {
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val albumObj = obj.optJSONObject("album")
                val cover = albumObj?.optString("cover_big")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: albumObj?.optString("cover_medium")?.takeIf { it.isNotBlank() && it != "null" }
                add(
                    Track(
                        id = "cat_$id",
                        title = obj.optString("title", "Untitled"),
                        artist = obj.optJSONObject("artist")?.optString("name").orEmpty()
                            .ifBlank { "Unknown Artist" },
                        album = albumObj?.optString("title").orEmpty(),
                        durationMs = obj.optLong("duration", 0L) * 1000L,
                        artworkUri = cover,
                        source = TrackSource.SPOTIFY,
                        category = "spotify",
                    )
                )
            }
        }
    }

    private fun getJson(url: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Auris-Android/0.2")
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Catalog request failed (HTTP ${resp.code})")
            }
            JSONObject(resp.body?.string().orEmpty())
        }
    }
}
