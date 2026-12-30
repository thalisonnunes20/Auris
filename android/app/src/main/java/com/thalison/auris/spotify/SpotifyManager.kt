package com.thalison.auris.spotify

import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.thalison.auris.data.model.SpotifyPlaylist
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.data.storage.AurisPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

data class ImportedSpotifyCollection(
    val title: String,
    val imageUrl: String?,
    val tracks: List<Track>,
)

class SpotifyManager(
    private val okHttpClient: OkHttpClient,
    private val prefs: AurisPreferences,
) {
    val isLoggedIn: Boolean
        get() = !prefs.spotifyAccessToken.isNullOrBlank() || !prefs.spotifyRefreshToken.isNullOrBlank()

    fun buildAuthIntent(clientId: String): Intent {
        val cleanId = clientId.trim()
        require(cleanId.isNotBlank()) { "Informe o Client ID do Spotify nos Ajustes." }
        prefs.spotifyClientId = cleanId

        val verifier = generateCodeVerifier()
        prefs.spotifyPkceVerifier = verifier
        val challenge = generateCodeChallenge(verifier)

        val authUri = Uri.Builder()
            .scheme("https")
            .authority("accounts.spotify.com")
            .appendPath("authorize")
            .appendQueryParameter("client_id", cleanId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter(
                "scope",
                "user-library-read playlist-read-private playlist-read-collaborative",
            )
            .build()

        return Intent(Intent.ACTION_VIEW, authUri)
    }

    suspend fun handleAuthCallback(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val error = uri.getQueryParameter("error")
            if (!error.isNullOrBlank()) {
                throw IOException("Autorização negada pelo Spotify: $error")
            }
            val code = uri.getQueryParameter("code")
                ?: throw IOException("Código de autorização ausente")
            val verifier = prefs.spotifyPkceVerifier
                ?: throw IOException("Sessão PKCE expirada — tente conectar novamente")
            val clientId = prefs.spotifyClientId
                .ifBlank { throw IOException("Client ID do Spotify não configurado") }

            val form = FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build()

            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .post(form)
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("Falha ao obter token do Spotify (HTTP ${resp.code}): $raw")
                }
                val json = JSONObject(raw)
                prefs.spotifyAccessToken = json.getString("access_token")
                json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                    prefs.spotifyRefreshToken = it
                }
                val expiresIn = json.optLong("expires_in", 3600L)
                prefs.spotifyExpiresAt = System.currentTimeMillis() + (expiresIn * 1000L)
                prefs.spotifyPkceVerifier = null
            }

            val profileName = fetchUserDisplayName()
            prefs.spotifyUserName = profileName
            profileName
        }
    }

    fun logout() {
        prefs.clearSpotifyAuth()
    }

    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val current = prefs.spotifyAccessToken
        val expiresAt = prefs.spotifyExpiresAt
        if (!current.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return@withContext current
        }

        val refresh = prefs.spotifyRefreshToken ?: return@withContext null
        val clientId = prefs.spotifyClientId.ifBlank { return@withContext null }

        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", clientId)
            .build()

        val req = Request.Builder()
            .url("https://accounts.spotify.com/api/token")
            .post(form)
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string().orEmpty())
                val newToken = json.getString("access_token")
                prefs.spotifyAccessToken = newToken
                json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                    prefs.spotifyRefreshToken = it
                }
                prefs.spotifyExpiresAt =
                    System.currentTimeMillis() + (json.optLong("expires_in", 3600L) * 1000L)
                newToken
            }
        }.getOrNull()
    }

    private fun fetchUserDisplayName(): String {
        val token = prefs.spotifyAccessToken ?: return "Conta Spotify"
        val req = Request.Builder()
            .url("https://api.spotify.com/v1/me")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use "Conta Spotify"
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("display_name").ifBlank { json.optString("id", "Conta Spotify") }
            }
        }.getOrDefault("Conta Spotify")
    }

    suspend fun fetchUserPlaylists(): Result<List<SpotifyPlaylist>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getValidAccessToken()
                ?: throw IOException("Conecte sua conta Spotify nos Ajustes ou na aba Spotify")
            val playlists = mutableListOf(
                SpotifyPlaylist(
                    id = LIKED_SONGS_ID,
                    name = "Músicas Curtidas",
                    description = "Suas faixas salvas no Spotify",
                    isLikedSongs = true,
                )
            )
            var nextUrl: String? = "https://api.spotify.com/v1/me/playlists?limit=50"
            var pages = 0
            while (nextUrl != null && pages < 5) {
                pages++
                val req = Request.Builder()
                    .url(nextUrl)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                nextUrl = okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.code == 403) {
                        // Spotify Dev Mode / Free tier can return 403 on /me/playlists; still keep Liked Songs item
                        return@use null
                    }
                    if (!resp.isSuccessful) {
                        val detail = runCatching {
                            JSONObject(resp.body?.string().orEmpty())
                                .optJSONObject("error")?.optString("message")
                        }.getOrNull()?.takeIf { it.isNotBlank() }
                        throw IOException(detail ?: "Falha ao buscar playlists (HTTP ${resp.code})")
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val items = json.optJSONArray("items") ?: JSONArray()
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val images = obj.optJSONArray("images")
                        val imgUrl = images?.optJSONObject(0)?.optString("url")
                        playlists.add(
                            SpotifyPlaylist(
                                id = obj.getString("id"),
                                name = obj.optString("name", "Playlist"),
                                description = obj.optString("description", ""),
                                imageUrl = imgUrl?.takeIf { it.isNotBlank() },
                                trackCount = obj.optJSONObject("tracks")?.optInt("total", 0) ?: 0,
                            )
                        )
                    }
                    json.optString("next").takeIf { it.isNotBlank() && it != "null" }
                }
            }
            playlists
        }
    }

    suspend fun fetchPlaylistTracks(playlist: SpotifyPlaylist): Result<List<Track>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = getValidAccessToken()
                    ?: throw IOException("Sessão Spotify expirada. Conecte novamente.")
                val tracks = mutableListOf<Track>()
                var nextUrl: String? = if (playlist.isLikedSongs) {
                    "https://api.spotify.com/v1/me/tracks?limit=50"
                } else {
                    "https://api.spotify.com/v1/playlists/${playlist.id}/tracks?limit=100"
                }
                var pages = 0
                while (nextUrl != null && pages < 6) {
                    pages++
                    val req = Request.Builder()
                        .url(nextUrl)
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                    nextUrl = okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val raw = resp.body?.string().orEmpty()
                            val detail = runCatching {
                                JSONObject(raw).optJSONObject("error")?.optString("message")
                            }.getOrNull()?.takeIf { it.isNotBlank() }
                            val msg = if (resp.code == 403) {
                                "Spotify HTTP 403${detail?.let { ": $it" }.orEmpty()} — verifique se sua conta está em User Management no Dashboard (ou se o app exige Spotify Premium)."
                            } else {
                                detail ?: "Falha ao carregar faixas (HTTP ${resp.code})"
                            }
                            throw IOException(msg)
                        }
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val items = json.optJSONArray("items") ?: JSONArray()
                        for (i in 0 until items.length()) {
                            val wrapper = items.optJSONObject(i) ?: continue
                            val trackObj = wrapper.optJSONObject("track") ?: continue
                            parseApiTrack(trackObj)?.let { tracks.add(it) }
                        }
                        json.optString("next").takeIf { it.isNotBlank() && it != "null" }
                    }
                }
                tracks
            }
        }

    suspend fun importFromLink(rawInput: String): Result<ImportedSpotifyCollection> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (type, id) = parseSpotifyLink(rawInput)
                    ?: throw IOException("Link inválido. Cole um link de playlist, álbum ou música do Spotify.")

                val token = getValidAccessToken()
                if (token != null) {
                    val apiResult = runCatching { fetchViaOfficialApi(token, type, id) }.getOrNull()
                    if (apiResult != null && apiResult.tracks.isNotEmpty()) {
                        return@runCatching apiResult
                    }
                }

                fetchViaEmbedPage(type, id)
            }
        }

    private fun fetchViaOfficialApi(
        token: String,
        type: String,
        id: String,
    ): ImportedSpotifyCollection {
        return when (type) {
            "track" -> {
                val req = Request.Builder()
                    .url("https://api.spotify.com/v1/tracks/$id")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val track = parseApiTrack(obj) ?: throw IOException("Faixa inválida")
                    ImportedSpotifyCollection(track.title, track.artworkUri, listOf(track))
                }
            }
            "album" -> {
                val req = Request.Builder()
                    .url("https://api.spotify.com/v1/albums/$id")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val albumName = obj.optString("name", "Álbum")
                    val cover = obj.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    val items = obj.optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
                    val tracks = buildList {
                        for (i in 0 until items.length()) {
                            val item = items.optJSONObject(i) ?: continue
                            val sid = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                            val artist = parseArtistsArray(item.optJSONArray("artists"))
                            add(
                                Track(
                                    id = "sp_$sid",
                                    title = item.optString("name", "Faixa"),
                                    artist = artist,
                                    album = albumName,
                                    durationMs = item.optLong("duration_ms", 0L),
                                    artworkUri = cover?.takeIf { it.isNotBlank() },
                                    source = TrackSource.SPOTIFY,
                                    spotifyId = sid,
                                )
                            )
                        }
                    }
                    ImportedSpotifyCollection(albumName, cover, tracks)
                }
            }
            else -> {
                val req = Request.Builder()
                    .url("https://api.spotify.com/v1/playlists/$id")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val name = obj.optString("name", "Playlist Spotify")
                    val cover = obj.optJSONArray("images")?.optJSONObject(0)?.optString("url")
                    val items = obj.optJSONObject("tracks")?.optJSONArray("items") ?: JSONArray()
                    val tracks = buildList {
                        for (i in 0 until items.length()) {
                            val trackObj = items.optJSONObject(i)?.optJSONObject("track") ?: continue
                            parseApiTrack(trackObj)?.let { add(it) }
                        }
                    }
                    ImportedSpotifyCollection(name, cover, tracks)
                }
            }
        }
    }

    private fun fetchViaEmbedPage(type: String, id: String): ImportedSpotifyCollection {
        val url = "https://open.spotify.com/embed/$type/$id"
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36",
            )
            .get()
            .build()

        val html = okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Não foi possível ler o link público do Spotify (HTTP ${resp.code})")
            }
            resp.body?.string().orEmpty()
        }

        val regex = Regex(
            """<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        val jsonRaw = regex.find(html)?.groupValues?.getOrNull(1)
            ?: throw IOException("Formato de página do Spotify inesperado")

        val root = JSONObject(jsonRaw)
        val entity = root
            .optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: throw IOException("Playlist/música não encontrada ou privada. Conecte sua conta Spotify.")

        val title = entity.optString("title", entity.optString("name", "Spotify"))
        val cover = entity.optJSONObject("visualIdentity")
            ?.optJSONArray("image")
            ?.optJSONObject(0)
            ?.optString("url")
            ?.takeIf { it.isNotBlank() }

        val tracks = mutableListOf<Track>()
        if (type == "track") {
            val sid = entity.optString("id").ifBlank { id }
            val artists = entity.optJSONArray("artists")
            val artistName = if (artists != null && artists.length() > 0) {
                (0 until artists.length()).mapNotNull {
                    artists.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
                }.joinToString(", ")
            } else {
                entity.optString("subtitle", "Artista desconhecido")
            }
            tracks.add(
                Track(
                    id = "sp_$sid",
                    title = title,
                    artist = artistName.ifBlank { "Artista desconhecido" },
                    durationMs = entity.optLong("duration", 0L),
                    artworkUri = cover,
                    source = TrackSource.SPOTIFY,
                    spotifyId = sid,
                )
            )
        } else {
            val trackList = entity.optJSONArray("trackList") ?: JSONArray()
            for (i in 0 until trackList.length()) {
                val item = trackList.optJSONObject(i) ?: continue
                val uri = item.optString("uri", "")
                val sid = uri.substringAfterLast(':').takeIf { it.isNotBlank() } ?: "${id}_$i"
                val trackTitle = item.optString("title", "Sem título")
                val artist = item.optString("subtitle", "Artista desconhecido")
                    .replace('\u00A0', ' ')
                tracks.add(
                    Track(
                        id = "sp_$sid",
                        title = trackTitle,
                        artist = artist.ifBlank { "Artista desconhecido" },
                        album = title,
                        durationMs = item.optLong("duration", 0L),
                        // Do not stamp the playlist collage cover onto individual playlist tracks.
                        artworkUri = if (type == "album") cover else null,
                        source = TrackSource.SPOTIFY,
                        spotifyId = sid,
                    )
                )
            }
        }

        if (tracks.isEmpty()) {
            throw IOException("Nenhuma faixa encontrada neste link do Spotify.")
        }
        return ImportedSpotifyCollection(title = title, imageUrl = cover, tracks = tracks)
    }

    private fun parseApiTrack(obj: JSONObject): Track? {
        val sid = obj.optString("id").takeIf { it.isNotBlank() && it != "null" } ?: return null
        val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
        val artist = parseArtistsArray(obj.optJSONArray("artists"))
        val albumObj = obj.optJSONObject("album")
        val albumName = albumObj?.optString("name").orEmpty()
        val cover = albumObj?.optJSONArray("images")?.optJSONObject(0)?.optString("url")
            ?.takeIf { it.isNotBlank() }
        return Track(
            id = "sp_$sid",
            title = name,
            artist = artist,
            album = albumName,
            durationMs = obj.optLong("duration_ms", 0L),
            artworkUri = cover,
            source = TrackSource.SPOTIFY,
            spotifyId = sid,
        )
    }

    private fun parseArtistsArray(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return "Artista desconhecido"
        return (0 until arr.length()).mapNotNull {
            arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
        }.joinToString(", ").ifBlank { "Artista desconhecido" }
    }

    fun parseSpotifyLink(raw: String): Pair<String, String>? {
        val input = raw.trim()
        val uriRegex = Regex("""^spotify:(playlist|track|album):([A-Za-z0-9]+)""")
        uriRegex.find(input)?.let { m ->
            return m.groupValues[1] to m.groupValues[2]
        }
        val urlRegex = Regex("""open\.spotify\.com/(?:intl-[a-z]{2}/)?(playlist|track|album)/([A-Za-z0-9]+)""")
        urlRegex.find(input)?.let { m ->
            return m.groupValues[1] to m.groupValues[2]
        }
        return null
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        const val REDIRECT_URI = "auris://spotify-callback"
        const val LIKED_SONGS_ID = "__liked_songs__"
    }
}
