package com.thalison.auris.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.thalison.auris.artwork.TrackArtworkResolver
import com.thalison.auris.data.model.RepeatMode
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.data.storage.AurisPreferences
import com.thalison.auris.data.storage.DownloadsRepository
import com.thalison.auris.server.AurisServerClient
import com.thalison.auris.youtube.YouTubeAudioResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

data class PlaybackUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val slideDirection: Int = 1,
    val videoModeEnabled: Boolean = false,
    val hasVideoStream: Boolean = false,
    val resolvingTrackId: String? = null,
    val statusMessage: String? = null,
)

class PlayerController(
    private val context: Context,
    private val prefs: AurisPreferences,
    private val downloadsRepo: DownloadsRepository,
    private val serverClient: AurisServerClient,
    private val ytResolver: YouTubeAudioResolver,
    private val artworkResolver: TrackArtworkResolver,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var tickerJob: Job? = null
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var consecutiveErrors = 0
    private var retriedTrackId: String? = null
    private var lastResolvedUrl: String? = null
    private val failedStreamUrls = mutableSetOf<String>()
    private var preselectedShuffleIndex: Int? = null
    private var upNextCount: Int = 0
    private var currentAudioUri: Uri? = null
    private var currentVideoUri: Uri? = null
    private var currentMediaMetadata: MediaMetadata? = null
    private var videoSurfaceView: android.view.TextureView? = null
    private var foregroundVideoActive: Boolean = false

    private data class CachedPlayable(
        val resolved: ResolvedPlayable,
        val artworkUri: String?,
        val cachedAtMs: Long,
    )

    private val preResolvedCache = ConcurrentHashMap<String, CachedPlayable>()

    private val _state = MutableStateFlow(PlaybackUiState(videoModeEnabled = prefs.youtubeVideoMode))
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(
            context,
            ComponentName(context, AurisPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { controller ->
                mediaController = controller
                attachListener(controller)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun attachListener(player: Player) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    consecutiveErrors = 0
                    startTicker()
                } else {
                    stopTicker()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val isBuffering = playbackState == Player.STATE_BUFFERING
                val duration = player.duration.takeIf { it > 0 } ?: _state.value.durationMs
                if (playbackState == Player.STATE_READY) {
                    consecutiveErrors = 0
                }
                _state.update {
                    it.copy(
                        isBuffering = isBuffering,
                        durationMs = duration,
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    handleTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.currentTrack
                val currentUri = player.currentMediaItem?.localConfiguration?.uri
                // If video stream failed, fall back seamlessly to audio-only stream
                if (_state.value.videoModeEnabled && currentVideoUri != null && currentUri == currentVideoUri && currentAudioUri != null) {
                    currentVideoUri = null
                    foregroundVideoActive = false
                    _state.update {
                        it.copy(
                            videoModeEnabled = false,
                            hasVideoStream = false,
                            statusMessage = "Vídeo indisponível, tocando apenas áudio.",
                        )
                    }
                    switchStreamForCurrentMode(false)
                    return
                }
                val detail = formatPlaybackError(error)
                // YouTube stream URLs can expire or get throttled (403); retry once with a fresh URL.
                if (track != null && track.localUri.isNullOrBlank() &&
                    track.serverTrackId.isNullOrBlank() && retriedTrackId != track.id
                ) {
                    retriedTrackId = track.id
                    lastResolvedUrl?.let { failedStreamUrls.add(it) }
                    playTrackAt(_state.value.currentIndex, _state.value.slideDirection)
                    return
                }
                val failedTitle = track?.title.orEmpty()
                handleTrackFailure(if (failedTitle.isNotBlank()) "$failedTitle: $detail" else detail)
            }
        })
    }

    fun playQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        consecutiveErrors = 0
        retriedTrackId = null
        preselectedShuffleIndex = null
        upNextCount = 0
        failedStreamUrls.clear()
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                statusMessage = null,
            )
        }
        playTrackAt(safeIndex, direction = 1)
    }

    fun playSingle(track: Track) {
        playQueue(listOf(track), 0)
    }

    fun enqueueTrack(track: Track) {
        val current = _state.value
        if (current.queue.isEmpty() || current.currentTrack == null) {
            playSingle(track)
            return
        }
        val insertAt = (current.currentIndex + 1 + upNextCount).coerceIn(0, current.queue.size)
        val mutable = current.queue.toMutableList()
        mutable.add(insertAt, track)
        upNextCount++
        preselectedShuffleIndex = null
        _state.update { it.copy(queue = mutable) }
        if (upNextCount == 1) {
            prefetchJob?.cancel()
            prefetchNextTrack(current.currentIndex)
        }
    }

    fun togglePlayPause() {
        val player = mediaController ?: return
        if (player.isPlaying) {
            player.pause()
        } else if (player.mediaItemCount > 0) {
            player.play()
        } else {
            _state.value.currentTrack?.let { playTrackAt(_state.value.currentIndex) }
        }
    }

    fun seekTo(positionMs: Long) {
        val player = mediaController ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val nextIndex = if (upNextCount > 0 && current.currentIndex + 1 < current.queue.size) {
            upNextCount--
            preselectedShuffleIndex = null
            current.currentIndex + 1
        } else if (current.shuffleEnabled && current.queue.size > 1) {
            val pre = preselectedShuffleIndex?.takeIf { it in current.queue.indices && it != current.currentIndex }
            preselectedShuffleIndex = null
            pre ?: run {
                var candidate = Random.nextInt(current.queue.size)
                while (candidate == current.currentIndex) {
                    candidate = Random.nextInt(current.queue.size)
                }
                candidate
            }
        } else {
            preselectedShuffleIndex = null
            (current.currentIndex + 1) % current.queue.size
        }
        retriedTrackId = null
        playTrackAt(nextIndex, direction = 1)
    }

    fun skipPrevious() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        if (current.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (current.currentIndex > 0) {
            current.currentIndex - 1
        } else {
            current.queue.lastIndex
        }
        retriedTrackId = null
        playTrackAt(prevIndex, direction = -1)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeat() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun attachVideoSurface(textureView: android.view.TextureView?) {
        if (textureView != null && videoSurfaceView === textureView) {
            if (_state.value.videoModeEnabled) {
                AurisPlaybackService.attachVideoTextureView(textureView)
            }
            return
        }
        videoSurfaceView = textureView
        if (_state.value.videoModeEnabled && textureView != null) {
            AurisPlaybackService.attachVideoTextureView(textureView)
            val currentMediaUri = mediaController?.currentMediaItem?.localConfiguration?.uri
            if (currentVideoUri != null && currentMediaUri != currentVideoUri) {
                switchStreamForCurrentMode(true)
            }
        } else {
            AurisPlaybackService.attachVideoTextureView(null)
        }
    }

    fun setForegroundVideoActive(active: Boolean) {
        foregroundVideoActive = active && (prefs.youtubeVideoMode || _state.value.videoModeEnabled)
        if (foregroundVideoActive) {
            val player = mediaController
            val currentMediaUri = player?.currentMediaItem?.localConfiguration?.uri
            if (currentVideoUri != null && currentMediaUri != currentVideoUri) {
                switchStreamForCurrentMode(true)
            } else if (videoSurfaceView != null) {
                AurisPlaybackService.attachVideoTextureView(videoSurfaceView)
            }
        } else {
            AurisPlaybackService.attachVideoTextureView(null)
        }
    }

    fun toggleVideoMode() {
        val nextEnabled = !_state.value.videoModeEnabled
        prefs.youtubeVideoMode = nextEnabled
        foregroundVideoActive = nextEnabled
        _state.update { it.copy(videoModeEnabled = nextEnabled) }
        if (nextEnabled && currentVideoUri == null) {
            val track = _state.value.currentTrack ?: return
            scope.launch {
                val resolved = runCatching {
                    withContext(Dispatchers.IO) {
                        if (!track.youtubeUrl.isNullOrBlank()) {
                            ytResolver.resolveFromVideoUrl(track.youtubeUrl, failedStreamUrls)
                        } else {
                            ytResolver.resolveForTrack(track.title, track.artist, track.durationMs, failedStreamUrls)
                        }
                    }
                }.getOrNull()
                val vUri = resolved?.videoStreamUrl?.let { Uri.parse(it) }
                if (vUri != null) {
                    currentVideoUri = vUri
                    if (_state.value.videoModeEnabled && _state.value.currentTrack?.id == track.id) {
                        switchStreamForCurrentMode(true)
                    }
                } else {
                    foregroundVideoActive = false
                    _state.update { it.copy(videoModeEnabled = false, statusMessage = "Vídeo indisponível para esta faixa.") }
                }
            }
            return
        }
        switchStreamForCurrentMode(nextEnabled)
    }

    private fun switchStreamForCurrentMode(useVideo: Boolean) {
        val player = mediaController ?: return
        val targetUri = if (useVideo && currentVideoUri != null) currentVideoUri else currentAudioUri
        val track = _state.value.currentTrack ?: return
        if (targetUri == null) return
        val currentMediaUri = player.currentMediaItem?.localConfiguration?.uri
        if (currentMediaUri == targetUri) {
            AurisPlaybackService.attachVideoTextureView(if (useVideo) videoSurfaceView else null)
            return
        }
        val pos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.isPlaying
        val item = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(targetUri)
            .setMediaMetadata(currentMediaMetadata ?: MediaMetadata.EMPTY)
            .build()
        player.setMediaItem(item)
        player.seekTo(pos)
        player.prepare()
        AurisPlaybackService.attachVideoTextureView(if (useVideo && currentVideoUri != null) videoSurfaceView else null)
        if (wasPlaying) player.play()
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    private fun handleTrackEnded() {
        val current = _state.value
        if (current.queue.isEmpty()) return
        when (current.repeatMode) {
            RepeatMode.ONE -> {
                seekTo(0L)
                mediaController?.play()
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                if (current.shuffleEnabled || current.currentIndex < current.queue.lastIndex) {
                    skipNext()
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                }
            }
        }
    }

    private fun playTrackAt(index: Int, direction: Int = 1) {
        val queue = _state.value.queue
        val track = queue.getOrNull(index) ?: return

        resolveJob?.cancel()
        prefetchJob?.cancel()
        stopTicker()
        mediaController?.pause()
        connect()

        _state.update {
            it.copy(
                currentIndex = index,
                currentTrack = track,
                slideDirection = direction,
                positionMs = 0L,
                durationMs = track.durationMs,
                resolvingTrackId = track.id,
                isBuffering = true,
                statusMessage = null,
            )
        }

        resolveJob = scope.launch {
            val cached = preResolvedCache.remove(track.id)?.takeIf {
                System.currentTimeMillis() - it.cachedAtMs < 10 * 60_000L &&
                    it.resolved.uri.toString() !in failedStreamUrls
            }
            val resolvedResult = if (cached != null) {
                Result.success(cached.resolved)
            } else {
                try {
                    Result.success(resolvePlayableData(track))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
            resolvedResult.onSuccess { resolved ->
                lastResolvedUrl = resolved.uri.toString()
                val player = waitForController()
                if (player == null) {
                    _state.update {
                        it.copy(
                            resolvingTrackId = null,
                            isBuffering = false,
                            statusMessage = "Serviço de áudio indisponível.",
                        )
                    }
                    return@onSuccess
                }

                val realArt = cached?.artworkUri
                    ?: artworkResolver.resolveForTrack(track)
                    ?: resolved.fallbackArtworkUrl
                    ?: artworkResolver.cleanTrackArtwork(track)

                val updatedTrack = if (realArt != null) {
                    track.copy(artworkUri = realArt)
                } else {
                    track
                }

                val metadata = MediaMetadata.Builder()
                    .setTitle(updatedTrack.title)
                    .setArtist(updatedTrack.artist)
                    .setAlbumTitle(updatedTrack.album)
                    .apply {
                        updatedTrack.artworkUri?.let { art ->
                            setArtworkUri(Uri.parse(art))
                        }
                    }
                    .build()

                val wantVideo = prefs.youtubeVideoMode || _state.value.videoModeEnabled
                var finalVideoUri = resolved.videoUri
                if (wantVideo && finalVideoUri == null &&
                    (!updatedTrack.youtubeUrl.isNullOrBlank() ||
                        updatedTrack.source == TrackSource.YOUTUBE ||
                        updatedTrack.source == TrackSource.SPOTIFY ||
                        updatedTrack.source == TrackSource.SERVER ||
                        updatedTrack.source == TrackSource.APP_DOWNLOAD)
                ) {
                    finalVideoUri = runCatching {
                        withContext(Dispatchers.IO) {
                            val ytRes = if (!updatedTrack.youtubeUrl.isNullOrBlank()) {
                                ytResolver.resolveFromVideoUrl(updatedTrack.youtubeUrl, failedStreamUrls)
                            } else {
                                ytResolver.resolveForTrack(updatedTrack.title, updatedTrack.artist, updatedTrack.durationMs, failedStreamUrls)
                            }
                            ytRes.videoStreamUrl?.let { Uri.parse(it) }
                        }
                    }.getOrNull()
                }

                currentAudioUri = resolved.uri
                currentVideoUri = finalVideoUri
                currentMediaMetadata = metadata
                val activeUri = if (wantVideo && finalVideoUri != null) {
                    finalVideoUri
                } else {
                    resolved.uri
                }

                val item = MediaItem.Builder()
                    .setMediaId(updatedTrack.id)
                    .setUri(activeUri)
                    .setMediaMetadata(metadata)
                    .build()

                player.setMediaItem(item)
                if (wantVideo && finalVideoUri != null) {
                    AurisPlaybackService.attachVideoTextureView(videoSurfaceView)
                } else {
                    AurisPlaybackService.attachVideoTextureView(null)
                }
                player.prepare()
                player.play()

                val canVideo = resolved.videoUri != null ||
                    !updatedTrack.youtubeUrl.isNullOrBlank() ||
                    updatedTrack.source == TrackSource.YOUTUBE ||
                    updatedTrack.source == TrackSource.SPOTIFY ||
                    updatedTrack.source == TrackSource.SERVER ||
                    updatedTrack.source == TrackSource.APP_DOWNLOAD

                _state.update {
                    val updatedQueue = it.queue.toMutableList()
                    if (index in updatedQueue.indices) {
                        updatedQueue[index] = updatedTrack
                    }
                    it.copy(
                        queue = updatedQueue,
                        currentTrack = updatedTrack,
                        hasVideoStream = canVideo,
                        resolvingTrackId = null,
                        durationMs = if (resolved.durationMs > 0L) resolved.durationMs else it.durationMs,
                    )
                }
                prefetchNextTrack(index)
            }.onFailure { err ->
                val trace = err.stackTrace
                    .firstOrNull { !it.className.startsWith("java.util.Objects") }
                    ?.let { "${it.fileName}:${it.lineNumber}" }
                    ?: err.stackTrace.firstOrNull()?.let { "${it.fileName}:${it.lineNumber}" }
                    ?: "unknown"
                val detail = err.message?.takeIf { it.isNotBlank() }
                    ?: "${err.javaClass.simpleName} ($trace)"
                handleTrackFailure("${track.title}: $detail")
            }
        }
    }

    private fun handleTrackFailure(message: String) {
        val current = _state.value
        val canAdvance = current.queue.size > 1 && consecutiveErrors < minOf(current.queue.size - 1, 5)
        if (canAdvance) {
            consecutiveErrors++
            _state.update {
                it.copy(
                    resolvingTrackId = null,
                    isBuffering = false,
                    statusMessage = "$message — pulando para próxima",
                )
            }
            skipNext()
        } else {
            consecutiveErrors = 0
            _state.update {
                it.copy(
                    resolvingTrackId = null,
                    isBuffering = false,
                    isPlaying = false,
                    statusMessage = message,
                )
            }
        }
    }

    private fun formatPlaybackError(error: PlaybackException): String {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            val msg = cause.responseMessage?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
            return "HTTP ${cause.responseCode}$msg"
        }
        val causeMsg = cause?.localizedMessage?.takeIf { it.isNotBlank() }
        if (causeMsg != null) return "${error.errorCodeName} ($causeMsg)"
        return error.localizedMessage?.takeIf { it.isNotBlank() } ?: error.errorCodeName
    }

    private suspend fun waitForController(): MediaController? {
        repeat(20) {
            mediaController?.let { return it }
            delay(50)
        }
        return mediaController
    }

    /**
     * Smart playback priority:
     * 1. Direct localUri (Local device or App Download)
     * 2. Matching App Download in SQLite (offline)
     * 3. Known Go server track stream
     * 4. Active Go server match by spotifyId
     * 5. On-device YouTube audio resolution via NewPipeExtractor
     */
    private data class ResolvedPlayable(
        val uri: Uri,
        val durationMs: Long,
        val fallbackArtworkUrl: String? = null,
        val videoUri: Uri? = null,
    )

    private suspend fun resolvePlayableData(track: Track): ResolvedPlayable {
        if (!track.localUri.isNullOrBlank()) {
            return ResolvedPlayable(Uri.parse(track.localUri), track.durationMs)
        }

        val offlineMatch = track.spotifyId?.let { downloadsRepo.findBySpotifyId(it) }
            ?: if (track.youtubeUrl.isNullOrBlank()) downloadsRepo.findByTitleArtist(track.title, track.artist)
            else downloadsRepo.findByTitleArtist(track.title, track.artist)?.takeIf { it.youtubeUrl == track.youtubeUrl }
        if (offlineMatch != null && downloadsRepo.isAccessible(offlineMatch)) {
            offlineMatch.localUri?.let {
                return ResolvedPlayable(Uri.parse(it), offlineMatch.durationMs, offlineMatch.artworkUri)
            }
        }

        val servers = prefs.getServers()
        var notifiedOffline = false
        fun notifyOfflineOnce() {
            if (!notifiedOffline) {
                notifiedOffline = true
                _state.update { it.copy(statusMessage = "Servidor offline — tocando direto no app") }
            }
        }

        if (!track.serverTrackId.isNullOrBlank()) {
            val server = servers.firstOrNull { it.id == track.serverId }
                ?: servers.firstOrNull { it.isActive }
                ?: servers.firstOrNull()
            if (server != null) {
                if (serverClient.isServerReachable(server)) {
                    val url = serverClient.buildStreamUrl(server, track.serverTrackId)
                    return ResolvedPlayable(Uri.parse(url), track.durationMs)
                } else {
                    notifyOfflineOnce()
                }
            }
        }

        val activeServer = servers.firstOrNull { it.isActive } ?: servers.firstOrNull()
        val serverOnline = activeServer != null && serverClient.isServerReachable(activeServer)
        if (activeServer != null && !serverOnline) {
            notifyOfflineOnce()
        }

        if (serverOnline && activeServer != null && !track.spotifyId.isNullOrBlank()) {
            val serverTracks = serverClient.listTracks(activeServer, spotifyId = track.spotifyId)
                .getOrNull()
            val match = serverTracks?.firstOrNull()
            if (match?.serverTrackId != null) {
                val url = serverClient.buildStreamUrl(activeServer, match.serverTrackId)
                return ResolvedPlayable(
                    Uri.parse(url),
                    if (match.durationMs > 0) match.durationMs else track.durationMs,
                    match.artworkUri,
                )
            }
        }

        if (prefs.offloadToServer && serverOnline && activeServer != null && retriedTrackId != track.id) {
            val serverResolved = serverClient.resolveAudioOnServer(
                server = activeServer,
                title = track.title,
                artist = track.artist,
                youtubeUrl = track.youtubeUrl,
            ).getOrNull()
            if (serverResolved != null && serverResolved.streamUrl !in failedStreamUrls) {
                return ResolvedPlayable(
                    uri = Uri.parse(serverResolved.streamUrl),
                    durationMs = if (serverResolved.durationMs > 0L) serverResolved.durationMs else track.durationMs,
                    fallbackArtworkUrl = serverResolved.thumbnailUrl,
                    videoUri = serverResolved.videoStreamUrl?.let { Uri.parse(it) },
                )
            }
        }

        val resolved = if (!track.youtubeUrl.isNullOrBlank()) {
            ytResolver.resolveFromVideoUrl(track.youtubeUrl, failedStreamUrls)
        } else {
            ytResolver.resolveForTrack(track.title, track.artist, track.durationMs, failedStreamUrls)
        }
        return ResolvedPlayable(
            uri = Uri.parse(resolved.streamUrl),
            durationMs = if (resolved.durationMs > 0L) resolved.durationMs else track.durationMs,
            fallbackArtworkUrl = resolved.thumbnailUrl,
            videoUri = resolved.videoStreamUrl?.let { Uri.parse(it) },
        )
    }

    private fun prefetchNextTrack(currentIdx: Int) {
        val stateNow = _state.value
        if (stateNow.queue.size <= 1) return
        val nextIndex = if (upNextCount > 0 && currentIdx + 1 < stateNow.queue.size) {
            preselectedShuffleIndex = null
            currentIdx + 1
        } else if (stateNow.shuffleEnabled) {
            var candidate = Random.nextInt(stateNow.queue.size)
            while (candidate == currentIdx) {
                candidate = Random.nextInt(stateNow.queue.size)
            }
            preselectedShuffleIndex = candidate
            candidate
        } else {
            preselectedShuffleIndex = null
            (currentIdx + 1) % stateNow.queue.size
        }
        val nextTrack = stateNow.queue.getOrNull(nextIndex) ?: return
        if (preResolvedCache.containsKey(nextTrack.id)) return

        prefetchJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val resolved = resolvePlayableData(nextTrack)
                val art = artworkResolver.resolveForTrack(nextTrack)
                    ?: resolved.fallbackArtworkUrl
                    ?: artworkResolver.cleanTrackArtwork(nextTrack)
                preResolvedCache[nextTrack.id] = CachedPlayable(
                    resolved = resolved,
                    artworkUri = art,
                    cachedAtMs = System.currentTimeMillis(),
                )
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                val player = mediaController
                if (player != null && player.isPlaying && _state.value.resolvingTrackId == null) {
                    _state.update {
                        it.copy(
                            positionMs = player.currentPosition.coerceAtLeast(0L),
                            durationMs = player.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                        )
                    }
                }
                delay(500L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}
