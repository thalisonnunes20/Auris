package com.thalison.auris.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thalison.auris.AurisApplication
import com.thalison.auris.artwork.artworkCacheKey
import com.thalison.auris.data.model.AppLanguage
import com.thalison.auris.data.model.CatalogAlbum
import com.thalison.auris.data.model.CatalogArtist
import com.thalison.auris.data.model.LocalFolderPlaylist
import com.thalison.auris.data.model.LocalScanMode
import com.thalison.auris.lyrics.LyricsHelper
import com.thalison.auris.data.model.SavedPlaylist
import com.thalison.auris.data.model.ServerConfig
import com.thalison.auris.data.model.ServerStats
import com.thalison.auris.data.model.SpotifyPlaylist
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.UpdateInfo
import com.thalison.auris.updater.UpdateCheckResult
import com.thalison.auris.youtube.YtMusicItem
import com.thalison.auris.youtube.YtMusicSection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SearchProvider {
    CATALOG,
    YT_MUSIC,
    YOUTUBE,
}

data class AurisUiState(
    val language: AppLanguage = AppLanguage.EN_US,

    // Direct search & library
    val searchQuery: String = "",
    val searchProvider: SearchProvider = SearchProvider.CATALOG,
    val searchResults: List<Track> = emptyList(),
    val catalogAlbums: List<CatalogAlbum> = emptyList(),
    val catalogArtists: List<CatalogArtist> = emptyList(),
    val searching: Boolean = false,
    val ytMusicSections: List<YtMusicSection> = emptyList(),
    val ytMusicLoading: Boolean = false,
    val favoriteTracks: List<Track> = emptyList(),
    val historyTracks: List<Track> = emptyList(),
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val selectedSavedPlaylistId: String? = null,
    val viewingFavorites: Boolean = false,
    val viewingAllUnified: Boolean = false,
    val syncingPlaylistId: String? = null,

    // Spotify
    val spotifyClientId: String = "",
    val spotifyLoggedIn: Boolean = false,
    val spotifyUserName: String? = null,
    val spotifyPlaylists: List<SpotifyPlaylist> = emptyList(),
    val selectedCollectionTitle: String? = null,
    val selectedCollectionCover: String? = null,
    val spotifyTracks: List<Track> = emptyList(),
    val spotifyLoading: Boolean = false,

    // App Downloads
    val downloadedTracks: List<Track> = emptyList(),
    val downloadTreeUri: String? = null,

    // Local device scanner
    val localScanMode: LocalScanMode = LocalScanMode.ALL_STORAGE,
    val selectedLocalFolders: List<String> = emptyList(),
    val minLocalDurationSec: Int = 15,
    val localTracks: List<Track> = emptyList(),
    val localFolderPlaylists: List<LocalFolderPlaylist> = emptyList(),
    val selectedLocalPlaylistId: String? = null,
    val localScanning: Boolean = false,
    val localHasScanned: Boolean = false,

    // Lyrics
    val currentTrackLyrics: String? = null,

    // Servers
    val servers: List<ServerConfig> = emptyList(),
    val activeServerId: String? = null,
    val serverStats: ServerStats? = null,
    val serverTracks: List<Track> = emptyList(),
    val serverLoading: Boolean = false,
    val syncLoading: Boolean = false,
    val offloadToServer: Boolean = true,
    val youtubeVideoMode: Boolean = false,
    val hasYouTubeCookies: Boolean = false,
    val uploadingTrackIds: Set<String> = emptySet(),
    val serverStatusError: String? = null,

    // Updater
    val updateChecking: Boolean = false,
    val availableUpdate: UpdateInfo? = null,
    val updateStatusMessage: String? = null,
    val updateDownloadProgress: Float? = null,
    val readyUpdateApkUri: Uri? = null,
) {
    val activeServer: ServerConfig?
        get() = servers.firstOrNull { it.id == activeServerId } ?: servers.firstOrNull()

    val downloadedSpotifyIds: Set<String>
        get() = downloadedTracks.mapNotNull { it.spotifyId }.toSet()

    val downloadedKeys: Set<String>
        get() = downloadedTracks.map { "${it.artist.lowercase()}|${it.title.lowercase()}" }.toSet()

    val serverSpotifyIds: Set<String>
        get() = serverTracks.mapNotNull { it.spotifyId }.toSet()

    val serverKeys: Set<String>
        get() = buildSet {
            serverTracks.forEach { t ->
                add("${t.artist.lowercase()}|${t.title.lowercase()}")
                t.fileName?.takeIf { it.isNotBlank() }?.let { add("file:${it.lowercase()}") }
            }
        }

    val favoriteTrackIds: Set<String>
        get() = favoriteTracks.map { it.id }.toSet()

    val selectedSavedPlaylist: SavedPlaylist?
        get() = selectedSavedPlaylistId?.let { id -> savedPlaylists.firstOrNull { it.id == id } }

    val selectedLocalPlaylist: LocalFolderPlaylist?
        get() = selectedLocalPlaylistId?.let { id -> localFolderPlaylists.firstOrNull { it.id == id } }

    /**
     * Unified library combining ALL separated folders so the user can play everything together.
     */
    val allUnifiedTracks: List<Track>
        get() {
            val seen = mutableSetOf<String>()
            val combined = mutableListOf<Track>()
            fun addUnique(t: Track) {
                val key = t.spotifyId?.takeIf { it.isNotBlank() }?.let { "sp:$it" }
                    ?: t.serverTrackId?.takeIf { it.isNotBlank() }?.let { "srv:$it" }
                    ?: "${t.artist.lowercase()}|${t.title.lowercase()}"
                if (seen.add(key)) combined.add(t)
            }
            downloadedTracks.forEach(::addUnique)
            localTracks.forEach(::addUnique)
            serverTracks.forEach(::addUnique)
            favoriteTracks.forEach(::addUnique)
            return combined
        }
}

class AurisViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AurisApplication
    private val prefs = app.prefs
    private val downloadsRepo = app.downloadsRepo
    private val libraryRepo = app.libraryRepo
    private val artworkResolver = app.artworkResolver
    private val catalogClient = app.catalogClient
    private val ytResolver = app.ytResolver
    private val ytMusicClient = app.ytMusicClient
    private val downloader = app.downloader
    private val localScanner = app.localScanner
    private val spotifyManager = app.spotifyManager
    private val serverClient = app.serverClient
    private val updater = app.updater

    val playerController = app.playerController
    val playbackState = playerController.state
    val downloadProgress = downloader.downloadProgress

    private val _uiState = MutableStateFlow(AurisUiState())
    val uiState: StateFlow<AurisUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _openPlayerRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val openPlayerRequests: SharedFlow<Unit> = _openPlayerRequests.asSharedFlow()

    private val _resolvedArtworks = MutableStateFlow<Map<String, String>>(emptyMap())
    val resolvedArtworks: StateFlow<Map<String, String>> = _resolvedArtworks.asStateFlow()

    private val pendingArtworkKeys = mutableSetOf<String>()
    private var lastLocalScanMs = 0L
    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val uploadJobs = ConcurrentHashMap<String, Job>()

    init {
        playerController.connect()
        loadInitialState()
        loadYouTubeMusicExplore()
        startRemoteHeartbeatLoop()
        viewModelScope.launch {
            var lastTrackId: String? = null
            playerController.state.collect { ps ->
                ps.statusMessage?.let { msg ->
                    _messages.tryEmit(msg)
                    playerController.clearStatusMessage()
                }
                val current = ps.currentTrack
                if (current?.id != lastTrackId) {
                    lastTrackId = current?.id
                    loadLyricsForTrack(current)
                    if (current != null) {
                        recordTrackHistory(current)
                    }
                }
            }
        }
    }

    private fun loadInitialState() {
        val servers = prefs.getServers()
        val active = servers.firstOrNull { it.isActive } ?: servers.firstOrNull()
        _uiState.update {
            it.copy(
                language = prefs.language,
                spotifyClientId = prefs.spotifyClientId,
                spotifyLoggedIn = spotifyManager.isLoggedIn,
                spotifyUserName = prefs.spotifyUserName,
                downloadTreeUri = prefs.downloadTreeUri,
                localScanMode = prefs.localScanMode,
                selectedLocalFolders = prefs.selectedLocalFolderUris,
                minLocalDurationSec = prefs.minLocalDurationSec,
                servers = servers,
                activeServerId = active?.id,
                offloadToServer = prefs.offloadToServer,
                youtubeVideoMode = prefs.youtubeVideoMode,
                hasYouTubeCookies = prefs.buildYouTubeCookieHeader().isNotEmpty(),
            )
        }
        refreshDownloads()
        refreshLibrary()
        loadCachedLocalAndScheduleAutoScan()
        viewModelScope.launch(Dispatchers.IO) {
            _resolvedArtworks.value = artworkResolver.preloadCache()
        }
        if (spotifyManager.isLoggedIn) {
            refreshSpotifyPlaylists()
        }
        if (active != null) {
            refreshActiveServer()
        }
    }

    fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    fun setLanguage(lang: AppLanguage) {
        prefs.language = lang
        _uiState.update { it.copy(language = lang) }
    }

    fun setOffloadToServer(enabled: Boolean) {
        prefs.offloadToServer = enabled
        _uiState.update { it.copy(offloadToServer = enabled) }
    }

    fun setYouTubeVideoMode(enabled: Boolean) {
        prefs.youtubeVideoMode = enabled
        _uiState.update { it.copy(youtubeVideoMode = enabled) }
        if (!enabled) {
            playerController.setForegroundVideoActive(false)
        }
    }

    fun importYouTubeCookies(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val text = app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                prefs.youtubeCookiesRaw = text
                val header = prefs.buildYouTubeCookieHeader()
                if (header.isBlank()) {
                    prefs.youtubeCookiesRaw = ""
                    throw IllegalArgumentException("Nenhum cookie válido do YouTube encontrado no arquivo.")
                }
                _uiState.update { it.copy(hasYouTubeCookies = true) }
                _messages.tryEmit("Cookies do YouTube importados com sucesso!")
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Falha ao ler cookies.txt")
            }
        }
    }

    fun clearYouTubeCookies() {
        prefs.youtubeCookiesRaw = ""
        _uiState.update { it.copy(hasYouTubeCookies = false) }
        _messages.tryEmit("Cookies do YouTube removidos.")
    }

    fun requestOpenFullPlayer() {
        _openPlayerRequests.tryEmit(Unit)
    }

    fun ensureTrackArtwork(track: Track, playlistCover: String? = null) {
        val key = track.artworkCacheKey()
        if (_resolvedArtworks.value.containsKey(key)) return
        if (!artworkResolver.needsArtworkResolution(track, playlistCover)) return
        synchronized(pendingArtworkKeys) {
            if (!pendingArtworkKeys.add(key)) return
        }
        viewModelScope.launch {
            try {
                val url = artworkResolver.resolveForTrack(track, playlistCover)
                if (!url.isNullOrBlank()) {
                    _resolvedArtworks.update { it + (key to url) }
                }
            } finally {
                synchronized(pendingArtworkKeys) {
                    pendingArtworkKeys.remove(key)
                }
            }
        }
    }

    // --- Playback ---

    fun playTracks(tracks: List<Track>, index: Int) {
        playerController.playQueue(tracks, index)
    }

    fun enqueueTrack(track: Track) {
        playerController.enqueueTrack(track)
        _messages.tryEmit("Adicionada à fila: ${track.title}")
    }

    fun playShuffled(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        playerController.playQueue(tracks.shuffled(), 0)
    }

    // --- Lyrics ---

    private fun loadLyricsForTrack(track: Track?) {
        if (track == null) {
            _uiState.update { it.copy(currentTrackLyrics = null) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val key = LyricsHelper.trackLyricsKey(track)
            val saved = libraryRepo.getLyrics(key)
                ?: LyricsHelper.readSidecarLyrics(app, track)?.also { sidecar ->
                    libraryRepo.saveLyrics(key, sidecar)
                }
            _uiState.update { it.copy(currentTrackLyrics = saved) }
        }
    }

    fun saveLyricsForTrack(track: Track, text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val key = LyricsHelper.trackLyricsKey(track)
            libraryRepo.saveLyrics(key, text)
            _uiState.update { it.copy(currentTrackLyrics = text.trim().ifBlank { null }) }
        }
    }

    // --- Direct Search & Library (Favorites / Saved Playlists) ---

    private fun refreshLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            val favs = libraryRepo.getFavorites()
            val playlists = libraryRepo.getSavedPlaylists()
            val history = libraryRepo.getHistory()
            _uiState.update { state ->
                val syncedTracks = when {
                    state.viewingFavorites -> favs
                    state.selectedSavedPlaylistId != null -> {
                        playlists.firstOrNull { it.id == state.selectedSavedPlaylistId }?.tracks
                            ?: state.spotifyTracks
                    }
                    else -> state.spotifyTracks
                }
                state.copy(
                    favoriteTracks = favs,
                    historyTracks = history,
                    savedPlaylists = playlists,
                    spotifyTracks = syncedTracks,
                )
            }
        }
    }

    private fun recordTrackHistory(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.recordHistory(track)
            val history = libraryRepo.getHistory()
            _uiState.update { it.copy(historyTracks = history) }
            _uiState.value.activeServer?.let { server ->
                if (serverClient.isServerReachable(server)) {
                    serverClient.syncRecordHistory(server, track)
                }
            }
        }
    }

    fun setSearchProvider(provider: SearchProvider) {
        if (_uiState.value.searchProvider == provider) return
        _uiState.update { it.copy(searchProvider = provider) }
        val activeQuery = _uiState.value.searchQuery
        if (activeQuery.isNotBlank()) {
            searchMusic(activeQuery)
        }
    }

    fun searchMusic(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) {
            clearSearch()
            return
        }
        val provider = _uiState.value.searchProvider
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    searchQuery = clean,
                    searching = true,
                    catalogAlbums = emptyList(),
                    catalogArtists = emptyList(),
                )
            }
            val activeServer = _uiState.value.activeServer
            val useServer = _uiState.value.offloadToServer && activeServer != null && serverClient.isServerReachable(activeServer)
            if (provider == SearchProvider.CATALOG) {
                runCatching {
                    if (useServer) {
                        serverClient.searchCatalogOnServer(activeServer!!, clean).getOrNull()
                            ?: catalogClient.search(clean)
                    } else {
                        catalogClient.search(clean)
                    }
                }
                    .onSuccess { res ->
                        _uiState.update {
                            it.copy(
                                searchResults = res.tracks,
                                catalogAlbums = res.albums,
                                catalogArtists = res.artists,
                                searching = false,
                            )
                        }
                        if (res.tracks.isEmpty() && res.albums.isEmpty() && res.artists.isEmpty()) {
                            _messages.tryEmit("No results found for \"$clean\".")
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(searching = false) }
                        _messages.tryEmit("Search error: ${err.message}")
                    }
            } else if (provider == SearchProvider.YT_MUSIC) {
                runCatching {
                    val ymResults = ytMusicClient.searchMusic(clean).getOrNull().orEmpty()
                    ymResults.ifEmpty { ytResolver.searchTracks(clean) }
                }
                    .onSuccess { results ->
                        _uiState.update {
                            it.copy(
                                searchResults = results,
                                searching = false,
                            )
                        }
                        if (results.isEmpty()) {
                            _messages.tryEmit("No results found for \"$clean\".")
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(searching = false) }
                        _messages.tryEmit("Search error: ${err.message}")
                    }
            } else {
                runCatching {
                    if (useServer) {
                        serverClient.searchYouTubeOnServer(activeServer!!, clean).getOrNull()
                            ?: ytResolver.searchTracks(clean)
                    } else {
                        ytResolver.searchTracks(clean)
                    }
                }
                    .onSuccess { results ->
                        _uiState.update {
                            it.copy(
                                searchResults = results,
                                searching = false,
                            )
                        }
                        if (results.isEmpty()) {
                            _messages.tryEmit("No results found for \"$clean\".")
                        }
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(searching = false) }
                        _messages.tryEmit("Search error: ${err.message}")
                    }
            }
        }
    }

    fun loadYouTubeMusicExplore(force: Boolean = false) {
        if (!force && (_uiState.value.ytMusicLoading || _uiState.value.ytMusicSections.isNotEmpty())) return
        viewModelScope.launch {
            _uiState.update { it.copy(ytMusicLoading = true) }
            ytMusicClient.fetchExploreSections()
                .onSuccess { sections ->
                    _uiState.update { it.copy(ytMusicSections = sections, ytMusicLoading = false) }
                }
                .onFailure {
                    _uiState.update { it.copy(ytMusicLoading = false) }
                }
        }
    }

    fun openYtMusicItem(item: YtMusicItem) {
        if (item.track != null) {
            playerController.playSingle(item.track)
            return
        }
        val browseId = item.browseId ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    spotifyLoading = true,
                    selectedSavedPlaylistId = null,
                    viewingFavorites = false,
                    viewingAllUnified = false,
                    selectedCollectionTitle = item.title,
                    selectedCollectionCover = item.artworkUri,
                    spotifyTracks = emptyList(),
                )
            }
            ytMusicClient.fetchPlaylistTracks(browseId, item.title)
                .onSuccess { (title, tracks) ->
                    _uiState.update {
                        it.copy(
                            selectedCollectionTitle = title,
                            spotifyTracks = tracks,
                            spotifyLoading = false,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit(err.message ?: "Não foi possível abrir esta playlist do YT Music.")
                }
        }
    }

    fun openCatalogAlbum(album: CatalogAlbum) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    spotifyLoading = true,
                    selectedSavedPlaylistId = null,
                    viewingFavorites = false,
                    viewingAllUnified = false,
                    selectedCollectionTitle = album.title,
                    selectedCollectionCover = album.coverUrl,
                )
            }
            runCatching { catalogClient.fetchAlbumTracks(album) }
                .onSuccess { tracks ->
                    _uiState.update { it.copy(spotifyTracks = tracks, spotifyLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit("Error loading album: ${err.message}")
                }
        }
    }

    fun openCatalogArtist(artist: CatalogArtist) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    spotifyLoading = true,
                    selectedSavedPlaylistId = null,
                    viewingFavorites = false,
                    viewingAllUnified = false,
                    selectedCollectionTitle = artist.name,
                    selectedCollectionCover = artist.pictureUrl,
                )
            }
            runCatching { catalogClient.fetchArtistTopTracks(artist) }
                .onSuccess { tracks ->
                    _uiState.update { it.copy(spotifyTracks = tracks, spotifyLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit("Error loading artist: ${err.message}")
                }
        }
    }

    fun clearSearch() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                catalogAlbums = emptyList(),
                catalogArtists = emptyList(),
                searching = false,
            )
        }
    }

    fun toggleFavorite(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            val added = libraryRepo.toggleFavorite(track)
            val favs = libraryRepo.getFavorites()
            _uiState.update { state ->
                state.copy(
                    favoriteTracks = favs,
                    spotifyTracks = if (state.viewingFavorites) favs else state.spotifyTracks,
                )
            }
            _messages.tryEmit(if (added) "Adicionada às curtidas" else "Removida das curtidas")
            _uiState.value.activeServer?.let { server ->
                serverClient.syncToggleFavorite(server, track)
            }
        }
    }

    fun openSavedPlaylist(playlist: SavedPlaylist) {
        _uiState.update {
            it.copy(
                selectedSavedPlaylistId = playlist.id,
                viewingFavorites = false,
                selectedCollectionTitle = playlist.name,
                selectedCollectionCover = playlist.imageUrl,
                spotifyTracks = playlist.tracks,
            )
        }
    }

    fun openFavorites() {
        val favs = _uiState.value.favoriteTracks
        _uiState.update {
            it.copy(
                selectedSavedPlaylistId = null,
                viewingFavorites = true,
                viewingAllUnified = false,
                selectedCollectionTitle = "Músicas Curtidas",
                selectedCollectionCover = null,
                spotifyTracks = favs,
            )
        }
    }

    fun openHistory() {
        val hist = _uiState.value.historyTracks
        _uiState.update {
            it.copy(
                selectedSavedPlaylistId = null,
                viewingFavorites = false,
                viewingAllUnified = false,
                selectedCollectionTitle = if (_uiState.value.language == AppLanguage.PT_BR) "Histórico" else "History",
                selectedCollectionCover = null,
                spotifyTracks = hist,
            )
        }
    }

    fun shareTrack(track: Track) {
        viewModelScope.launch {
            val server = _uiState.value.activeServer
            val shareUrl = if (server != null && serverClient.isServerReachable(server)) {
                serverClient.createShareLink(server, track).getOrNull()
            } else null

            val finalLink = shareUrl
                ?: track.youtubeUrl?.takeIf { it.isNotBlank() }
                ?: track.spotifyId?.let { "https://open.spotify.com/track/$it" }
                ?: ""

            val text = if (finalLink.isNotBlank()) {
                "Ouça \"${track.title}\" — ${track.artist}\n$finalLink"
            } else {
                "Ouça \"${track.title}\" — ${track.artist}"
            }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, track.title)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, "Compartilhar música").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { app.startActivity(chooser) }
                .onFailure { _messages.tryEmit("Não foi possível abrir o compartilhamento.") }
        }
    }

    fun openAllUnified() {
        val all = _uiState.value.allUnifiedTracks
        _uiState.update {
            it.copy(
                selectedSavedPlaylistId = null,
                viewingFavorites = false,
                viewingAllUnified = true,
                selectedCollectionTitle = "Todas as Músicas",
                selectedCollectionCover = null,
                spotifyTracks = all,
            )
        }
    }

    fun playAllUnified(shuffle: Boolean) {
        val all = _uiState.value.allUnifiedTracks
        if (all.isEmpty()) {
            _messages.tryEmit("Nenhuma música offline, local ou no servidor ainda.")
            return
        }
        val list = if (shuffle) all.shuffled() else all
        playerController.playQueue(list, 0)
    }

    fun downloadYouTubeLinkToPhone(rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _messages.tryEmit("Baixando áudio do YouTube no celular...")
            downloader.downloadYouTubeLink(clean)
                .onSuccess { track ->
                    refreshDownloads()
                    _messages.tryEmit("Salva em Baixadas/YouTube: ${track.title}")
                }
                .onFailure { err ->
                    _messages.tryEmit("Erro ao baixar do YouTube: ${err.message}")
                }
        }
    }

    fun downloadYouTubeLinkToServer(rawUrl: String) {
        val clean = rawUrl.trim()
        val server = _uiState.value.activeServer
        if (server == null) {
            _messages.tryEmit("Cadastre um servidor na aba Servidor primeiro.")
            return
        }
        if (clean.isBlank()) return
        viewModelScope.launch {
            _messages.tryEmit("Baixando no servidor (pasta youtube/)...")
            serverClient.downloadYouTubeOnServer(server, clean)
                .onSuccess { track ->
                    _messages.tryEmit("Salva no servidor/youtube/: ${track.title}")
                    refreshActiveServer()
                }
                .onFailure { err ->
                    _messages.tryEmit("Erro no servidor: ${err.message}")
                }
        }
    }

    fun scanActiveServerLibrary() {
        val server = _uiState.value.activeServer ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(serverLoading = true) }
            serverClient.scanLibrary(server)
                .onSuccess { res ->
                    _messages.tryEmit("Pasta library/: +${res.added} nova(s), -${res.removed} removida(s), ${res.total} total.")
                    refreshActiveServer()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(serverLoading = false) }
                    _messages.tryEmit("Erro ao escanear servidor: ${err.message}")
                }
        }
    }

    fun syncSavedPlaylist(playlist: SavedPlaylist) {
        val sourceUrl = playlist.sourceUrl ?: return
        if (_uiState.value.syncingPlaylistId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(syncingPlaylistId = playlist.id) }
            val isYt = sourceUrl.contains("youtube.com", ignoreCase = true) ||
                sourceUrl.contains("youtu.be", ignoreCase = true)
            val result = if (isYt) {
                runCatching {
                    val ytPl = ytResolver.importPlaylist(sourceUrl)
                    com.thalison.auris.spotify.ImportedSpotifyCollection(
                        title = ytPl.title,
                        imageUrl = ytPl.imageUrl,
                        tracks = ytPl.tracks,
                    )
                }
            } else {
                spotifyManager.importFromLink(sourceUrl)
            }
            result.onSuccess { col ->
                    val excluded = prefs.getExcludedPlaylistTrackIds(playlist.id)
                    val filteredTracks = col.tracks.filterNot {
                        it.id in excluded || (!it.spotifyId.isNullOrBlank() && it.spotifyId in excluded)
                    }
                    val updated = playlist.copy(
                        name = col.title,
                        imageUrl = col.imageUrl ?: playlist.imageUrl,
                        tracks = filteredTracks,
                        updatedAt = System.currentTimeMillis(),
                    )
                    withContext(Dispatchers.IO) {
                        libraryRepo.upsertPlaylist(updated)
                        _uiState.value.activeServer?.let { server ->
                            serverClient.syncUpsertPlaylist(server, updated)
                        }
                    }
                    val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                    _uiState.update { state ->
                        val viewingThis = state.selectedSavedPlaylistId == updated.id
                        state.copy(
                            syncingPlaylistId = null,
                            savedPlaylists = playlists,
                            selectedCollectionTitle = if (viewingThis) updated.name else state.selectedCollectionTitle,
                            selectedCollectionCover = if (viewingThis) updated.imageUrl else state.selectedCollectionCover,
                            spotifyTracks = if (viewingThis) updated.tracks else state.spotifyTracks,
                        )
                    }
                    _messages.tryEmit("Sincronizada: ${updated.name} (${updated.tracks.size} faixa(s))")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(syncingPlaylistId = null) }
                    _messages.tryEmit("Erro ao sincronizar: ${err.message}")
                }
        }
    }

    fun removeTrackFromSavedPlaylist(playlistId: String, track: Track) {
        prefs.excludeTrackFromPlaylist(playlistId, track.id, track.spotifyId)
        viewModelScope.launch(Dispatchers.IO) {
            val current = libraryRepo.getSavedPlaylists().firstOrNull { it.id == playlistId } ?: return@launch
            val updatedTracks = current.tracks.filterNot {
                it.id == track.id || (!track.spotifyId.isNullOrBlank() && it.spotifyId == track.spotifyId)
            }
            val updated = current.copy(tracks = updatedTracks, updatedAt = System.currentTimeMillis())
            libraryRepo.upsertPlaylist(updated)
            _uiState.value.activeServer?.let { server ->
                serverClient.syncUpsertPlaylist(server, updated)
            }
            val playlists = libraryRepo.getSavedPlaylists()
            _uiState.update { state ->
                val viewingThis = state.selectedSavedPlaylistId == playlistId
                state.copy(
                    savedPlaylists = playlists,
                    spotifyTracks = if (viewingThis) updatedTracks else state.spotifyTracks,
                )
            }
            _messages.tryEmit("Removida da playlist: ${track.title}")
        }
    }

    fun deleteSavedPlaylist(playlistId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            libraryRepo.deletePlaylist(playlistId)
            val playlists = libraryRepo.getSavedPlaylists()
            _uiState.update { state ->
                val closeView = state.selectedSavedPlaylistId == playlistId
                state.copy(
                    savedPlaylists = playlists,
                    selectedSavedPlaylistId = if (closeView) null else state.selectedSavedPlaylistId,
                    selectedCollectionTitle = if (closeView) null else state.selectedCollectionTitle,
                    selectedCollectionCover = if (closeView) null else state.selectedCollectionCover,
                    spotifyTracks = if (closeView) emptyList() else state.spotifyTracks,
                )
            }
            _messages.tryEmit("Playlist removida.")
        }
    }

    // --- Spotify ---

    fun updateSpotifyClientId(clientId: String) {
        prefs.spotifyClientId = clientId.trim()
        _uiState.update { it.copy(spotifyClientId = clientId.trim()) }
    }

    fun startSpotifyLogin(clientId: String): Intent? {
        return runCatching { spotifyManager.buildAuthIntent(clientId) }
            .onSuccess {
                _uiState.update { it.copy(spotifyClientId = clientId.trim()) }
            }
            .onFailure { err ->
                _messages.tryEmit(err.message ?: "Erro ao iniciar login do Spotify.")
            }
            .getOrNull()
    }

    fun handleSpotifyCallback(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(spotifyLoading = true) }
            spotifyManager.handleAuthCallback(uri)
                .onSuccess { displayName ->
                    _uiState.update {
                        it.copy(
                            spotifyLoggedIn = true,
                            spotifyUserName = displayName,
                            spotifyLoading = false,
                        )
                    }
                    _messages.tryEmit("Spotify conectado: $displayName")
                    refreshSpotifyPlaylists()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit(err.message ?: "Falha ao conectar Spotify.")
                }
        }
    }

    fun logoutSpotify() {
        spotifyManager.logout()
        _uiState.update {
            it.copy(
                spotifyLoggedIn = false,
                spotifyUserName = null,
                spotifyPlaylists = emptyList(),
                spotifyTracks = emptyList(),
                selectedCollectionTitle = null,
                selectedCollectionCover = null,
            )
        }
        _messages.tryEmit("Conta Spotify desconectada.")
    }

    fun refreshSpotifyPlaylists() {
        viewModelScope.launch {
            _uiState.update { it.copy(spotifyLoading = true) }
            spotifyManager.fetchUserPlaylists()
                .onSuccess { lists ->
                    _uiState.update { it.copy(spotifyPlaylists = lists, spotifyLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit(err.message ?: "Erro ao carregar playlists.")
                }
        }
    }

    fun openSpotifyPlaylist(playlist: SpotifyPlaylist) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    spotifyLoading = true,
                    selectedSavedPlaylistId = null,
                    viewingFavorites = false,
                    selectedCollectionTitle = playlist.name,
                    selectedCollectionCover = playlist.imageUrl,
                )
            }
            spotifyManager.fetchPlaylistTracks(playlist)
                .onSuccess { tracks ->
                    _uiState.update {
                        it.copy(spotifyTracks = tracks, spotifyLoading = false)
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit(err.message ?: "Erro ao abrir playlist.")
                }
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    out.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(c)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }

    fun importPlaylistFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(spotifyLoading = true) }
            runCatching {
                val (title, tracks) = withContext(Dispatchers.IO) {
                    val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Não foi possível ler o arquivo.")
                    val raw = when {
                        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                            String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
                        else -> String(bytes, Charsets.UTF_8)
                    }
                    val trimmed = raw.trim().trimStart('\uFEFF')
                    if (trimmed.startsWith("{")) {
                        val root = org.json.JSONObject(trimmed)
                        val plTitle = root.optString("title", "").ifBlank { "Playlist Importada" }
                        val entries = root.optJSONArray("entries") ?: org.json.JSONArray()
                        val seen = mutableSetOf<String>()
                        val parsed = buildList(entries.length()) {
                            for (i in 0 until entries.length()) {
                                val e = entries.optJSONObject(i) ?: continue
                                val vid = e.optString("id", "").trim()
                                val url = e.optString("webpage_url", "").ifBlank { e.optString("url", "") }
                                    .ifBlank { if (vid.isNotBlank()) "https://www.youtube.com/watch?v=$vid" else "" }
                                if (vid.isBlank() && url.isBlank()) continue
                                val tid = if (vid.isNotBlank()) "yt_$vid" else "yt_${i}_${url.hashCode()}"
                                if (!seen.add(tid)) continue
                                val artist = e.optString("channel", "").ifBlank { e.optString("uploader", "") }
                                    .removeSuffix(" - Topic").trim().ifBlank { "YouTube" }
                                val thumbs = e.optJSONArray("thumbnails")
                                val thumb = e.optString("thumbnail", "").ifBlank {
                                    if (thumbs != null && thumbs.length() > 0) {
                                        thumbs.optJSONObject(thumbs.length() - 1)?.optString("url", "").orEmpty()
                                    } else ""
                                }.ifBlank { null }
                                add(
                                    Track(
                                        id = tid,
                                        title = e.optString("title", "Sem título").ifBlank { "Sem título" },
                                        artist = artist,
                                        durationMs = (e.optDouble("duration", 0.0) * 1000.0).toLong(),
                                        artworkUri = thumb,
                                        source = com.thalison.auris.data.model.TrackSource.YOUTUBE,
                                        youtubeUrl = url,
                                        category = "youtube",
                                    )
                                )
                            }
                        }
                        plTitle to parsed
                    } else {
                        val lines = trimmed.lines().filter { it.isNotBlank() }
                        val headerCols = lines.firstOrNull()?.let { parseCsvLine(it) }.orEmpty()
                        val vidCol = headerCols.indexOfFirst {
                            it.equals("ID do vídeo", true) || it.equals("Video ID", true) || it.equals("id", true)
                        }.let { if (it >= 0) it else 0 }
                        val titleCol = headerCols.indexOfFirst { it.equals("Song Title", true) || it.equals("Title", true) }
                        val albumCol = headerCols.indexOfFirst { it.equals("Album Title", true) || it.equals("Album", true) }
                        val artistCol = headerCols.indexOfFirst { it.equals("Artist Name 1", true) || it.equals("Artist", true) }
                        val hasHeader = headerCols.any {
                            it.contains("video", true) || it.contains("vídeo", true) || it.equals("Song Title", true)
                        }
                        val seen = mutableSetOf<String>()
                        val parsed = buildList {
                            lines.forEachIndexed { idx, line ->
                                if (idx == 0 && hasHeader) return@forEachIndexed
                                val cols = parseCsvLine(line)
                                val vid = cols.getOrNull(vidCol)?.trim().orEmpty()
                                if (vid.isBlank() || vid.equals("Video ID", true) || vid.equals("ID do vídeo", true)) {
                                    return@forEachIndexed
                                }
                                val url = if (vid.startsWith("http")) vid else "https://www.youtube.com/watch?v=$vid"
                                val cleanId = vid.substringAfter("v=").substringBefore('&')
                                val tid = "yt_$cleanId"
                                if (!seen.add(tid)) return@forEachIndexed
                                val songTitle = cols.getOrNull(titleCol)?.trim()?.ifBlank { null }
                                    ?: "YouTube Track ($cleanId)"
                                val albumTitle = cols.getOrNull(albumCol)?.trim().orEmpty()
                                val artistName = cols.getOrNull(artistCol)?.trim()?.ifBlank { null } ?: "YouTube"
                                add(
                                    Track(
                                        id = tid,
                                        title = songTitle,
                                        artist = artistName,
                                        album = albumTitle,
                                        artworkUri = "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg",
                                        source = com.thalison.auris.data.model.TrackSource.YOUTUBE,
                                        youtubeUrl = url,
                                        category = "youtube",
                                    )
                                )
                            }
                        }
                        val plName = if (titleCol >= 0) "YouTube Music Library" else "Playlist Importada"
                        plName to parsed
                    }
                }
                if (tracks.isEmpty()) {
                    throw IllegalStateException("Nenhuma música encontrada no arquivo.")
                }
                val savedId = "yt_file_${UUID.randomUUID().toString().take(8)}"
                val saved = SavedPlaylist(
                    id = savedId,
                    name = title,
                    imageUrl = tracks.firstOrNull()?.artworkUri,
                    tracks = tracks,
                    updatedAt = System.currentTimeMillis(),
                )
                withContext(Dispatchers.IO) {
                    libraryRepo.upsertPlaylist(saved)
                    _uiState.value.activeServer?.let { server ->
                        serverClient.syncUpsertPlaylist(server, saved)
                    }
                }
                val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                _uiState.update {
                    it.copy(
                        savedPlaylists = playlists,
                        selectedSavedPlaylistId = savedId,
                        viewingFavorites = false,
                        selectedCollectionTitle = title,
                        selectedCollectionCover = saved.imageUrl,
                        spotifyTracks = tracks,
                        spotifyLoading = false,
                    )
                }
                _messages.tryEmit("Importada: $title (${tracks.size} faixa(s))")
            }.onFailure { err ->
                _uiState.update { it.copy(spotifyLoading = false) }
                _messages.tryEmit(err.message ?: "Falha ao importar arquivo.")
            }
        }
    }

    fun importSpotifyLink(rawLink: String) {
        val trimmed = rawLink.trim()
        if (trimmed.isBlank()) return
        val looksLikeUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.contains("spotify.com", ignoreCase = true) ||
            trimmed.contains("spotify:", ignoreCase = true) ||
            trimmed.contains("youtube.com", ignoreCase = true) ||
            trimmed.contains("youtu.be", ignoreCase = true)
        if (!looksLikeUrl) {
            _uiState.update { it.copy(searchProvider = SearchProvider.YOUTUBE) }
            searchMusic(trimmed)
            return
        }
        val isYt = trimmed.contains("youtube.com", ignoreCase = true) ||
            trimmed.contains("youtu.be", ignoreCase = true)
        val isYtPlaylist = isYt && (
            trimmed.contains("list=", ignoreCase = true) ||
                trimmed.contains("/playlist", ignoreCase = true)
            )
        if (isYt && !isYtPlaylist) {
            downloadYouTubeLinkToPhone(trimmed)
            return
        }
        if (isYtPlaylist) {
            viewModelScope.launch {
                _uiState.update { it.copy(spotifyLoading = true) }
                runCatching { ytResolver.importPlaylist(trimmed) }
                    .onSuccess { ytPl ->
                        val saved = SavedPlaylist(
                            id = ytPl.id,
                            name = ytPl.title,
                            sourceUrl = trimmed,
                            imageUrl = ytPl.imageUrl,
                            tracks = ytPl.tracks,
                            updatedAt = System.currentTimeMillis(),
                        )
                        withContext(Dispatchers.IO) {
                            libraryRepo.upsertPlaylist(saved)
                            _uiState.value.activeServer?.let { server ->
                                serverClient.syncUpsertPlaylist(server, saved)
                            }
                        }
                        val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                        _uiState.update {
                            it.copy(
                                savedPlaylists = playlists,
                                selectedSavedPlaylistId = ytPl.id,
                                viewingFavorites = false,
                                selectedCollectionTitle = ytPl.title,
                                selectedCollectionCover = ytPl.imageUrl,
                                spotifyTracks = ytPl.tracks,
                                spotifyLoading = false,
                            )
                        }
                        _messages.tryEmit("Salva: ${ytPl.title} (${ytPl.tracks.size} faixa(s))")
                    }
                    .onFailure { err ->
                        _uiState.update { it.copy(spotifyLoading = false) }
                        _messages.tryEmit(err.message ?: "Não foi possível importar a playlist do YouTube.")
                    }
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(spotifyLoading = true) }
            spotifyManager.importFromLink(trimmed)
                .onSuccess { col ->
                    val parsed = spotifyManager.parseSpotifyLink(trimmed)
                    val savedId = if (parsed != null) {
                        "sp_saved_${parsed.first}_${parsed.second}"
                    } else {
                        "sp_saved_${UUID.randomUUID()}"
                    }
                    val saved = SavedPlaylist(
                        id = savedId,
                        name = col.title,
                        sourceUrl = trimmed,
                        imageUrl = col.imageUrl,
                        tracks = col.tracks,
                        updatedAt = System.currentTimeMillis(),
                    )
                    withContext(Dispatchers.IO) {
                        libraryRepo.upsertPlaylist(saved)
                        _uiState.value.activeServer?.let { server ->
                            serverClient.syncUpsertPlaylist(server, saved)
                        }
                    }
                    val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                    _uiState.update {
                        it.copy(
                            savedPlaylists = playlists,
                            selectedSavedPlaylistId = savedId,
                            viewingFavorites = false,
                            selectedCollectionTitle = col.title,
                            selectedCollectionCover = col.imageUrl,
                            spotifyTracks = col.tracks,
                            spotifyLoading = false,
                        )
                    }
                    _messages.tryEmit("Salva: ${col.title} (${col.tracks.size} faixa(s))")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(spotifyLoading = false) }
                    _messages.tryEmit(err.message ?: "Não foi possível importar o link.")
                }
        }
    }

    fun clearSelectedSpotifyCollection() {
        _uiState.update {
            it.copy(
                selectedSavedPlaylistId = null,
                viewingFavorites = false,
                viewingAllUnified = false,
                selectedCollectionTitle = null,
                selectedCollectionCover = null,
                spotifyTracks = emptyList(),
            )
        }
    }

    // --- Downloads ---

    fun refreshDownloads() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = downloadsRepo.getAll()
            _uiState.update { it.copy(downloadedTracks = all) }
        }
    }

    fun downloadTrack(track: Track) {
        val server = _uiState.value.servers.firstOrNull { it.id == track.serverId }
            ?: _uiState.value.activeServer
        val job = viewModelScope.launch {
            try {
                _messages.tryEmit("Baixando \"${track.title}\"...")
                downloader.downloadTrack(track, server)
                    .onSuccess {
                        refreshDownloads()
                        _messages.tryEmit("Salva offline: ${track.title}")
                    }
                    .onFailure { err ->
                        if (err !is CancellationException) {
                            _messages.tryEmit("Erro ao baixar: ${err.message}")
                        }
                    }
            } finally {
                downloadJobs.remove(track.id)
            }
        }
        downloadJobs[track.id] = job
    }

    fun cancelDownload(track: Track) {
        downloadJobs.remove(track.id)?.cancel()
        downloader.cancelDownload(track.id)
        _messages.tryEmit("Download cancelado: ${track.title}")
    }

    fun downloadAllTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val server = _uiState.value.activeServer
        viewModelScope.launch {
            _messages.tryEmit("Baixando ${tracks.size} faixa(s)...")
            var okCount = 0
            tracks.forEach { track ->
                val alreadyDown = track.spotifyId?.let { it in _uiState.value.downloadedSpotifyIds } == true
                if (!alreadyDown) {
                    val res = downloader.downloadTrack(track, server)
                    if (res.isSuccess) {
                        okCount++
                        refreshDownloads()
                    }
                }
            }
            _messages.tryEmit("Download finalizado: $okCount nova(s) faixa(s) salva(s).")
        }
    }

    fun deleteDownloadedTrack(track: Track) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadsRepo.delete(track.id)
            val all = downloadsRepo.getAll()
            _uiState.update { it.copy(downloadedTracks = all) }
            _messages.tryEmit("Removida das baixadas: ${track.title}")
        }
    }

    fun setDownloadFolder(uri: Uri?) {
        val value = uri?.toString()
        prefs.downloadTreeUri = value
        _uiState.update { it.copy(downloadTreeUri = value) }
        if (value != null) {
            _messages.tryEmit("Pasta de downloads do app atualizada.")
        } else {
            _messages.tryEmit("Pasta de downloads restaurada para o padrão do app.")
        }
    }

    // --- Local Device Scanner ---

    fun setLocalScanMode(mode: LocalScanMode) {
        prefs.localScanMode = mode
        _uiState.update { it.copy(localScanMode = mode) }
    }

    fun addLocalFolder(uri: Uri) {
        val updated = (prefs.selectedLocalFolderUris + uri.toString()).distinct()
        prefs.selectedLocalFolderUris = updated
        _uiState.update { it.copy(selectedLocalFolders = updated) }
        _messages.tryEmit("Pasta adicionada ao scanner local.")
    }

    fun removeLocalFolder(uriString: String) {
        val updated = prefs.selectedLocalFolderUris.filterNot { it == uriString }
        prefs.selectedLocalFolderUris = updated
        _uiState.update { it.copy(selectedLocalFolders = updated) }
    }

    fun setMinLocalDurationSec(seconds: Int) {
        prefs.minLocalDurationSec = seconds
        _uiState.update { it.copy(minLocalDurationSec = seconds) }
    }

    fun openLocalPlaylist(playlist: LocalFolderPlaylist) {
        _uiState.update { it.copy(selectedLocalPlaylistId = playlist.id) }
    }

    fun clearLocalPlaylist() {
        _uiState.update { it.copy(selectedLocalPlaylistId = null) }
    }

    private fun loadCachedLocalAndScheduleAutoScan() {
        viewModelScope.launch(Dispatchers.IO) {
            val cached = libraryRepo.getCachedLocalLibrary()
            if (cached != null) {
                lastLocalScanMs = cached.scannedAt
                _uiState.update {
                    it.copy(
                        localTracks = cached.tracks,
                        localFolderPlaylists = cached.folderPlaylists,
                        localHasScanned = true,
                    )
                }
            }
            // Quiet initial refresh if cache is older than 3 minutes
            refreshLocalIfStale(maxAgeMs = 3 * 60_000L)
        }
        // Periodic background check every 5 minutes while app stays open
        viewModelScope.launch {
            while (true) {
                delay(5 * 60_000L)
                refreshLocalIfStale(maxAgeMs = 4 * 60_000L)
            }
        }
    }

    fun refreshLocalIfStale(maxAgeMs: Long = 2 * 60_000L) {
        val state = _uiState.value
        if (state.localScanning) return
        val canScan = state.localScanMode == LocalScanMode.SELECTED_FOLDERS &&
            state.selectedLocalFolders.isNotEmpty()
        if (!canScan && state.localScanMode == LocalScanMode.SELECTED_FOLDERS) return
        val elapsed = System.currentTimeMillis() - lastLocalScanMs
        if (lastLocalScanMs == 0L || elapsed >= maxAgeMs) {
            scanLocalMedia(silent = true)
        }
    }

    fun scanLocalMedia() {
        scanLocalMedia(silent = false)
    }

    fun ignoreLocalTrack(track: Track) {
        val key = track.localUri ?: track.id
        prefs.addIgnoredLocalTrackKey(key)
        viewModelScope.launch {
            val current = _uiState.value
            val updatedTracks = current.localTracks.filterNot { (it.localUri ?: it.id) == key }
            val updatedPlaylists = current.localFolderPlaylists.mapNotNull { pl ->
                val kept = pl.tracks.filterNot { (it.localUri ?: it.id) == key }
                if (kept.isEmpty()) null else pl.copy(tracks = kept)
            }
            withContext(Dispatchers.IO) {
                libraryRepo.saveCachedLocalLibrary(updatedTracks, updatedPlaylists)
            }
            _uiState.update { state ->
                val clearedSel = if (state.selectedLocalPlaylistId != null &&
                    updatedPlaylists.none { it.id == state.selectedLocalPlaylistId }
                ) null else state.selectedLocalPlaylistId
                state.copy(
                    localTracks = updatedTracks,
                    localFolderPlaylists = updatedPlaylists,
                    selectedLocalPlaylistId = clearedSel,
                )
            }
            _messages.tryEmit("Faixa ignorada nos arquivos locais.")
        }
    }

    fun scanLocalMedia(silent: Boolean) {
        if (_uiState.value.localScanning) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(localScanning = true) }
            }
            val prevCount = _uiState.value.localTracks.size
            val result = runCatching { localScanner.scan() }
            result.onSuccess { output ->
                lastLocalScanMs = System.currentTimeMillis()
                val ignored = prefs.getIgnoredLocalTrackKeys()
                val visibleTracks = output.tracks.filterNot { (it.localUri ?: it.id) in ignored }
                val visiblePlaylists = output.folderPlaylists.mapNotNull { pl ->
                    val kept = pl.tracks.filterNot { (it.localUri ?: it.id) in ignored }
                    if (kept.isEmpty()) null else pl.copy(tracks = kept)
                }
                withContext(Dispatchers.IO) {
                    libraryRepo.saveCachedLocalLibrary(visibleTracks, visiblePlaylists)
                }
                _uiState.update {
                    it.copy(
                        localTracks = visibleTracks,
                        localFolderPlaylists = visiblePlaylists,
                        localScanning = false,
                        localHasScanned = true,
                    )
                }
                if (!silent) {
                    _messages.tryEmit("Local scan: ${visibleTracks.size} track(s) in ${visiblePlaylists.size} folder(s).")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(localScanning = false, localHasScanned = true) }
                if (!silent) {
                    _messages.tryEmit("Scan error: ${err.message}")
                }
            }
        }
    }

    // --- Go Servers ---

    fun addServer(
        name: String,
        baseUrl: String,
        apiToken: String,
        username: String = "",
        password: String = "",
        isRegister: Boolean = false,
    ) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        if (cleanUrl.isBlank()) {
            _messages.tryEmit("Informe a URL do servidor.")
            return
        }
        val cleanName = name.trim().ifBlank { "Servidor Auris" }
        val newServer = ServerConfig(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            baseUrl = cleanUrl,
            apiToken = apiToken.trim(),
            isActive = true,
            username = username.trim(),
        )
        val updated = prefs.getServers().map { it.copy(isActive = false) } + newServer
        prefs.saveServers(updated)
        _uiState.update {
            it.copy(
                servers = updated,
                activeServerId = newServer.id,
                serverTracks = emptyList(),
                serverStats = null,
                serverStatusError = null,
            )
        }
        if (username.isNotBlank() && password.isNotBlank()) {
            loginServer(newServer.id, username, password, isRegister)
        } else {
            refreshActiveServer()
        }
    }

    fun updateServer(
        serverId: String,
        name: String,
        baseUrl: String,
        apiToken: String,
    ) {
        val cleanUrl = baseUrl.trim().trimEnd('/')
        if (cleanUrl.isBlank()) {
            _messages.tryEmit("Informe a URL do servidor.")
            return
        }
        val cleanName = name.trim().ifBlank { "Servidor Auris" }
        val updated = prefs.getServers().map { srv ->
            if (srv.id == serverId) {
                srv.copy(name = cleanName, baseUrl = cleanUrl, apiToken = apiToken.trim())
            } else {
                srv
            }
        }
        prefs.saveServers(updated)
        _uiState.update { it.copy(servers = updated) }
        refreshActiveServer()
    }

    fun loginServer(
        serverId: String,
        username: String,
        password: String,
        isRegister: Boolean,
    ) {
        val target = prefs.getServers().firstOrNull { it.id == serverId } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(serverLoading = true, serverStatusError = null) }
            serverClient.loginOrRegister(target, username, password, isRegister)
                .onSuccess { auth ->
                    val updated = prefs.getServers().map { s ->
                        if (s.id == serverId) {
                            s.copy(username = auth.username, sessionToken = auth.token)
                        } else s
                    }
                    prefs.saveServers(updated)
                    _uiState.update { it.copy(servers = updated, serverLoading = false) }
                    _messages.tryEmit("Conectado como ${auth.username}")
                    refreshActiveServer()
                    syncWithServer()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            serverLoading = false,
                            serverStatusError = err.message ?: "Falha no login",
                        )
                    }
                    _messages.tryEmit(err.message ?: "Falha no login")
                }
        }
    }

    fun syncWithServer() {
        val server = _uiState.value.activeServer ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(syncLoading = true) }
            serverClient.syncPull(server)
                .onSuccess { (remoteFavs, remotePlaylists, remoteHistory) ->
                    withContext(Dispatchers.IO) {
                        val existingFavIds = libraryRepo.getFavorites().map { it.id }.toSet()
                        remoteFavs.forEach { fav ->
                            if (fav.id !in existingFavIds) {
                                libraryRepo.toggleFavorite(fav)
                            }
                        }
                        val existingPlaylists = libraryRepo.getSavedPlaylists().associateBy { it.id }
                        remotePlaylists.forEach { rp ->
                            if (rp.id !in existingPlaylists) {
                                libraryRepo.upsertPlaylist(rp)
                            }
                        }
                        val existingHistIds = libraryRepo.getHistory().map { it.id }.toSet()
                        remoteHistory.asReversed().forEach { rh ->
                            if (rh.id !in existingHistIds) {
                                libraryRepo.recordHistory(rh)
                            }
                        }
                        // Push local items that server doesn't have yet
                        val remoteFavIds = remoteFavs.map { it.id }.toSet()
                        libraryRepo.getFavorites().forEach { lf ->
                            if (lf.id !in remoteFavIds) {
                                serverClient.syncToggleFavorite(server, lf)
                            }
                        }
                        val remotePlIds = remotePlaylists.map { it.id }.toSet()
                        libraryRepo.getSavedPlaylists().forEach { lp ->
                            if (lp.id !in remotePlIds) {
                                serverClient.syncUpsertPlaylist(server, lp)
                            }
                        }
                        val remoteHistIds = remoteHistory.map { it.id }.toSet()
                        libraryRepo.getHistory().take(25).forEach { lh ->
                            if (lh.id !in remoteHistIds) {
                                serverClient.syncRecordHistory(server, lh)
                            }
                        }
                    }
                    val favs = withContext(Dispatchers.IO) { libraryRepo.getFavorites() }
                    val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                    val history = withContext(Dispatchers.IO) { libraryRepo.getHistory() }
                    _uiState.update {
                        it.copy(
                            favoriteTracks = favs,
                            historyTracks = history,
                            savedPlaylists = playlists,
                            syncLoading = false,
                        )
                    }
                    _messages.tryEmit("Biblioteca sincronizada (${favs.size} curtidas, ${playlists.size} playlists)")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(syncLoading = false) }
                    _messages.tryEmit(err.message ?: "Erro ao sincronizar")
                }
        }
    }

    private fun startRemoteHeartbeatLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            val deviceName = android.os.Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Phone"
            val audioManager = app.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
            var tick = 0
            while (isActive) {
                delay(1500L)
                val server = _uiState.value.activeServer ?: continue
                if (tick % 5 == 0) {
                    pullRemoteLibraryQuietly(server)
                }
                tick++
                val ps = playbackState.value
                val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                val curVol = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: maxVol
                val normVol = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                val res = serverClient.sendRemoteHeartbeat(
                    server = server,
                    deviceId = prefs.deviceId,
                    deviceName = deviceName,
                    title = ps.currentTrack?.title,
                    artist = ps.currentTrack?.artist,
                    artworkUri = ps.currentTrack?.artworkUri,
                    positionMs = ps.positionMs,
                    durationMs = ps.durationMs,
                    volume = normVol,
                    isPlaying = ps.isPlaying,
                )
                res.onSuccess { commands ->
                    if (commands.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            commands.forEach { cmd ->
                                when (cmd.action) {
                                    "play_queue" -> if (cmd.tracks.isNotEmpty()) {
                                        playerController.playQueue(cmd.tracks, cmd.startIndex.coerceIn(0, cmd.tracks.lastIndex))
                                    }
                                    "toggle_play" -> playerController.togglePlayPause()
                                    "next" -> playerController.skipNext()
                                    "previous" -> playerController.skipPrevious()
                                    "seek" -> playerController.seekTo(cmd.positionMs)
                                    "set_volume" -> if (cmd.volume >= 0f && audioManager != null) {
                                        val target = (cmd.volume.coerceIn(0f, 1f) * maxVol).toInt()
                                        audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, target, 0)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun selectServer(serverId: String) {
        val updated = prefs.getServers().map { it.copy(isActive = it.id == serverId) }
        prefs.saveServers(updated)
        _uiState.update {
            it.copy(
                servers = updated,
                activeServerId = serverId,
                serverTracks = emptyList(),
                serverStats = null,
                serverStatusError = null,
            )
        }
        refreshActiveServer()
    }

    fun removeServer(serverId: String) {
        val remaining = prefs.getServers().filterNot { it.id == serverId }.toMutableList()
        if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
            remaining[0] = remaining[0].copy(isActive = true)
        }
        prefs.saveServers(remaining)
        val nextActive = remaining.firstOrNull { it.isActive }
        _uiState.update {
            it.copy(
                servers = remaining,
                activeServerId = nextActive?.id,
                serverTracks = emptyList(),
                serverStats = null,
                serverStatusError = null,
            )
        }
        _messages.tryEmit("Servidor removido.")
        if (nextActive != null) {
            refreshActiveServer()
        }
    }

    fun refreshActiveServer(query: String? = null) {
        val server = _uiState.value.activeServer ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(serverLoading = true, serverStatusError = null) }
            val ping = serverClient.testConnection(server)
            ping.onSuccess { stats ->
                val list = serverClient.listTracks(server, query = query)
                list.onSuccess { tracks ->
                    _uiState.update {
                        it.copy(
                            serverStats = stats,
                            serverTracks = tracks,
                            serverLoading = false,
                            serverStatusError = null,
                        )
                    }
                    pullRemoteLibraryQuietly(server)
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            serverStats = stats,
                            serverLoading = false,
                            serverStatusError = err.message,
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        serverLoading = false,
                        serverStats = null,
                        serverTracks = emptyList(),
                        serverStatusError = err.message ?: "Servidor inacessível",
                    )
                }
            }
        }
    }

    private suspend fun pullRemoteLibraryQuietly(server: ServerConfig) {
        serverClient.syncPull(server).onSuccess { (remoteFavs, remotePlaylists, remoteHistory) ->
            var changed = false
            withContext(Dispatchers.IO) {
                val existingFavIds = libraryRepo.getFavorites().map { it.id }.toSet()
                remoteFavs.forEach { fav ->
                    if (fav.id !in existingFavIds) {
                        libraryRepo.toggleFavorite(fav)
                        changed = true
                    }
                }
                val existingPlIds = libraryRepo.getSavedPlaylists().map { it.id }.toSet()
                remotePlaylists.forEach { rp ->
                    if (rp.id !in existingPlIds) {
                        libraryRepo.upsertPlaylist(rp)
                        changed = true
                    }
                }
                val existingHistIds = libraryRepo.getHistory().map { it.id }.toSet()
                remoteHistory.asReversed().forEach { rh ->
                    if (rh.id !in existingHistIds) {
                        libraryRepo.recordHistory(rh)
                        changed = true
                    }
                }
            }
            if (changed) {
                val favs = withContext(Dispatchers.IO) { libraryRepo.getFavorites() }
                val playlists = withContext(Dispatchers.IO) { libraryRepo.getSavedPlaylists() }
                val history = withContext(Dispatchers.IO) { libraryRepo.getHistory() }
                _uiState.update {
                    it.copy(
                        favoriteTracks = favs,
                        historyTracks = history,
                        savedPlaylists = playlists,
                    )
                }
            }
        }
    }

    fun testServerDraft(name: String, baseUrl: String, apiToken: String, onResult: (String) -> Unit) {
        val draft = ServerConfig(
            id = "draft",
            name = name.ifBlank { "Teste" },
            baseUrl = baseUrl.trim(),
            apiToken = apiToken.trim(),
        )
        viewModelScope.launch {
            serverClient.testConnection(draft)
                .onSuccess { stats ->
                    onResult("Conectado! ${stats.serverName} v${stats.version} (${stats.trackCount} faixa(s))")
                }
                .onFailure { err ->
                    onResult("Falha: ${err.message}")
                }
        }
    }

    fun uploadTrackToServer(track: Track) {
        val server = _uiState.value.activeServer
        if (server == null) {
            _messages.tryEmit("Cadastre um servidor na aba Servidor primeiro.")
            return
        }
        if (track.id in _uiState.value.uploadingTrackIds) return
        val stateNow = _uiState.value
        val alreadyOnServer = (track.spotifyId != null && track.spotifyId in stateNow.serverSpotifyIds) ||
            ("${track.artist.lowercase()}|${track.title.lowercase()}" in stateNow.serverKeys) ||
            (track.fileName?.let { "file:${it.lowercase()}" in stateNow.serverKeys } == true)
        if (alreadyOnServer) {
            _messages.tryEmit("Faixa já está no servidor.")
            return
        }

        val job = viewModelScope.launch {
            _uiState.update { it.copy(uploadingTrackIds = it.uploadingTrackIds + track.id) }
            var tempDownloaded: Track? = null
            try {
                // Reuse already downloaded or local track before downloading anything
                val existingDownload = stateNow.downloadedTracks.firstOrNull { dl ->
                    dl.id == track.id ||
                        (track.spotifyId != null && dl.spotifyId == track.spotifyId) ||
                        (!track.youtubeUrl.isNullOrBlank() && dl.youtubeUrl == track.youtubeUrl) ||
                        (dl.title.trim().equals(track.title.trim(), ignoreCase = true) &&
                            dl.artist.trim().equals(track.artist.trim(), ignoreCase = true))
                }?.takeIf { downloadsRepo.isAccessible(it) }
                    ?: track.spotifyId?.let { downloadsRepo.findBySpotifyId(it) }?.takeIf { downloadsRepo.isAccessible(it) }
                    ?: downloadsRepo.findByTitleArtist(track.title, track.artist)?.takeIf { downloadsRepo.isAccessible(it) }

                val existingLocal = if (existingDownload == null) {
                    stateNow.localTracks.firstOrNull { lt ->
                        lt.id == track.id ||
                            (!track.fileName.isNullOrBlank() && lt.fileName.equals(track.fileName, ignoreCase = true)) ||
                            (lt.title.trim().equals(track.title.trim(), ignoreCase = true) &&
                                lt.artist.trim().equals(track.artist.trim(), ignoreCase = true))
                    }
                } else {
                    null
                }

                val sourceTrack = when {
                    !track.localUri.isNullOrBlank() -> track
                    existingDownload != null -> existingDownload
                    existingLocal != null -> existingLocal
                    else -> {
                        _messages.tryEmit("Baixando \"${track.title}\" antes de enviar ao servidor...")
                        downloader.downloadTrack(track, null).getOrElse { err ->
                            if (err !is CancellationException) {
                                _messages.tryEmit("Falha ao preparar envio: ${err.message}")
                            }
                            return@launch
                        }.also {
                            tempDownloaded = it
                            refreshDownloads()
                        }
                    }
                }

                serverClient.uploadTrack(app, server, sourceTrack)
                    .onSuccess {
                        _messages.tryEmit("Enviada para ${server.name}: ${track.title}")
                        refreshActiveServer()
                    }
                    .onFailure { err ->
                        if (err !is CancellationException) {
                            _messages.tryEmit("Erro no envio: ${err.message}")
                        }
                    }
            } catch (ce: CancellationException) {
                tempDownloaded?.let { temp ->
                    withContext(Dispatchers.IO) { downloadsRepo.delete(temp.id) }
                    refreshDownloads()
                }
                throw ce
            } finally {
                uploadJobs.remove(track.id)
                _uiState.update { it.copy(uploadingTrackIds = it.uploadingTrackIds - track.id) }
            }
        }
        uploadJobs[track.id] = job
    }

    fun cancelUpload(track: Track) {
        uploadJobs.remove(track.id)?.cancel()
        serverClient.cancelUpload(track.id)
        downloader.cancelDownload(track.id)
        _uiState.update { it.copy(uploadingTrackIds = it.uploadingTrackIds - track.id) }
        _messages.tryEmit("Envio cancelado: ${track.title}")
    }

    fun deleteTrackFromServer(track: Track) {
        val server = _uiState.value.servers.firstOrNull { it.id == track.serverId }
            ?: _uiState.value.activeServer ?: return
        val serverTrackId = track.serverTrackId ?: return
        viewModelScope.launch {
            serverClient.deleteTrack(server, serverTrackId)
                .onSuccess {
                    _messages.tryEmit("Removida do servidor: ${track.title}")
                    refreshActiveServer()
                }
                .onFailure { err ->
                    _messages.tryEmit("Erro ao remover: ${err.message}")
                }
        }
    }

    // --- GitHub Auto-Updater ---

    fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateChecking = true,
                    updateStatusMessage = null,
                    availableUpdate = null,
                    readyUpdateApkUri = null,
                )
            }
            updater.checkForUpdate()
                .onSuccess { res ->
                    when (res) {
                        is UpdateCheckResult.Available -> _uiState.update {
                            it.copy(
                                updateChecking = false,
                                availableUpdate = res.info,
                                updateStatusMessage = "Nova versão disponível: ${res.info.tagName}",
                            )
                        }
                        is UpdateCheckResult.UpToDate -> _uiState.update {
                            it.copy(
                                updateChecking = false,
                                updateStatusMessage = "Você já está na versão mais recente.",
                            )
                        }
                        is UpdateCheckResult.NoReleaseYet -> _uiState.update {
                            it.copy(
                                updateChecking = false,
                                updateStatusMessage = res.message,
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            updateChecking = false,
                            updateStatusMessage = "Erro ao verificar: ${err.message}",
                        )
                    }
                }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = _uiState.value.availableUpdate ?: return
        if (_uiState.value.updateDownloadProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(updateDownloadProgress = 0.01f) }
            val result = updater.downloadAndPrepareInstall(app, info) { p ->
                _uiState.update { it.copy(updateDownloadProgress = p) }
            }
            result.onSuccess { apkUri ->
                _uiState.update {
                    it.copy(
                        updateDownloadProgress = null,
                        readyUpdateApkUri = apkUri,
                    )
                }
                val launched = withContext(Dispatchers.Main) {
                    updater.launchInstaller(app, apkUri)
                }
                if (!launched) {
                    _messages.tryEmit("Permita 'Instalar apps desconhecidos' para o Auris e toque em Instalar.")
                }
            }.onFailure { err ->
                _uiState.update { it.copy(updateDownloadProgress = null) }
                _messages.tryEmit("Erro ao baixar atualização: ${err.message}")
            }
        }
    }

    fun retryInstallReadyApk() {
        val uri = _uiState.value.readyUpdateApkUri ?: return
        val launched = updater.launchInstaller(app, uri)
        if (!launched) {
            _messages.tryEmit("Conceda permissão para instalar APKs e tente novamente.")
        }
    }
}
