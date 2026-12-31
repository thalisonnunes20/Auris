package com.thalison.auris.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import com.thalison.auris.ui.components.FullPlayerSheet
import com.thalison.auris.ui.components.LocalCancelDownload
import com.thalison.auris.ui.components.LocalCancelUpload
import com.thalison.auris.ui.components.LocalShareTrack
import com.thalison.auris.ui.components.MiniPlayerBar
import com.thalison.auris.ui.i18n.AurisStrings
import com.thalison.auris.ui.i18n.LocalStrings
import com.thalison.auris.ui.i18n.stringsFor
import com.thalison.auris.ui.screens.DownloadsScreen
import com.thalison.auris.ui.screens.LocalScreen
import com.thalison.auris.ui.screens.ServerScreen
import com.thalison.auris.ui.screens.SettingsScreen
import com.thalison.auris.ui.screens.SpotifyScreen

private enum class AurisTab(
    val labelOf: (AurisStrings) -> String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME({ it.navHome }, Icons.Rounded.Home, Icons.Outlined.Home),
    DOWNLOADS({ it.navDownloads }, Icons.Rounded.DownloadForOffline, Icons.Outlined.DownloadForOffline),
    LOCAL({ it.navLocal }, Icons.Rounded.Folder, Icons.Outlined.FolderOpen),
    SERVER({ it.navServer }, Icons.Rounded.Cloud, Icons.Outlined.CloudQueue),
    SETTINGS({ it.navSettings }, Icons.Rounded.Settings, Icons.Outlined.Settings),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AurisApp(viewModel: AurisViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val resolvedArtworks by viewModel.resolvedArtworks.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { AurisTab.entries.size })
    val coroutineScope = rememberCoroutineScope()

    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var isAppForeground by remember { mutableStateOf(true) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isAppForeground = true
                Lifecycle.Event.ON_STOP -> {
                    isAppForeground = false
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isAppForeground, showFullPlayer, uiState.youtubeVideoMode) {
        viewModel.playerController.setForegroundVideoActive(
            isAppForeground && showFullPlayer,
        )
    }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            viewModel.scanLocalMedia()
        } else {
            viewModel.emitMessage("Permissão de áudio negada. Você ainda pode escolher pastas manualmente.")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* Best-effort for media notification on Android 13+ */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openPlayerRequests.collect {
            if (viewModel.playbackState.value.currentTrack != null) {
                showFullPlayer = true
            }
        }
    }

    val playlistFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importPlaylistFile(uri)
        }
    }

    val cookiesPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importYouTubeCookies(uri)
        }
    }

    val downloadFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.setDownloadFolder(uri)
        }
    }

    val localFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.addLocalFolder(uri)
        }
    }

    val strings = stringsFor(uiState.language)
    val isImeVisible = WindowInsets.isImeVisible
    val shouldHandleBack = !isImeVisible && (showFullPlayer ||
        pagerState.currentPage != 0 ||
        uiState.selectedCollectionTitle != null ||
        uiState.selectedLocalPlaylistId != null ||
        uiState.searchResults.isNotEmpty() ||
        uiState.catalogAlbums.isNotEmpty() ||
        uiState.catalogArtists.isNotEmpty() ||
        uiState.searchQuery.isNotBlank())

    BackHandler(enabled = shouldHandleBack) {
        when {
            showFullPlayer -> showFullPlayer = false
            pagerState.currentPage == 0 && uiState.selectedCollectionTitle != null ->
                viewModel.clearSelectedSpotifyCollection()
            pagerState.currentPage == AurisTab.LOCAL.ordinal && uiState.selectedLocalPlaylistId != null ->
                viewModel.clearLocalPlaylist()
            pagerState.currentPage == 0 &&
                (uiState.searchResults.isNotEmpty() ||
                    uiState.catalogAlbums.isNotEmpty() ||
                    uiState.catalogArtists.isNotEmpty() ||
                    uiState.searchQuery.isNotBlank()) ->
                viewModel.clearSearch()
            pagerState.currentPage != 0 ->
                coroutineScope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    CompositionLocalProvider(
        LocalStrings provides strings,
        LocalCancelDownload provides viewModel::cancelDownload,
        LocalCancelUpload provides viewModel::cancelUpload,
        LocalShareTrack provides viewModel::shareTrack,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                val currentData = snackbarHostState.currentSnackbarData
                key(currentData) {
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            if (value != SwipeToDismissBoxValue.Settled) {
                                currentData?.dismiss()
                                true
                            } else {
                                false
                            }
                        },
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        backgroundContent = {},
                        content = { SnackbarHost(snackbarHostState) },
                    )
                }
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = playbackState.currentTrack != null,
                        enter = expandVertically(),
                        exit = shrinkVertically(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MiniPlayerBar(
                                state = playbackState,
                                onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                                onNext = { viewModel.playerController.skipNext() },
                                onOpenFullPlayer = { showFullPlayer = true },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                        }
                    }
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        AurisTab.entries.forEach { tab ->
                            val isSelected = pagerState.currentPage == tab.ordinal
                            val tabLabel = tab.labelOf(strings)
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    if (tab == AurisTab.HOME && isSelected && uiState.selectedCollectionTitle != null) {
                                        viewModel.clearSelectedSpotifyCollection()
                                    } else if (tab == AurisTab.LOCAL && isSelected && uiState.selectedLocalPlaylistId != null) {
                                        viewModel.clearLocalPlaylist()
                                    }
                                    coroutineScope.launch {
                                        val current = pagerState.currentPage
                                        val diff = kotlin.math.abs(tab.ordinal - current)
                                        if (diff > 1) {
                                            val neighbor = if (tab.ordinal > current) tab.ordinal - 1 else tab.ordinal + 1
                                            pagerState.scrollToPage(neighbor)
                                        }
                                        if (tab.ordinal != pagerState.currentPage) {
                                            pagerState.animateScrollToPage(
                                                page = tab.ordinal,
                                                animationSpec = tween(220),
                                            )
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tabLabel,
                                    )
                                },
                                label = {
                                    Text(
                                        text = tabLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    when (AurisTab.entries[page]) {
                        AurisTab.HOME -> SpotifyScreen(
                            uiState = uiState,
                            currentTrackId = playbackState.currentTrack?.id,
                            downloadProgress = downloadProgress,
                            resolvedArtworks = resolvedArtworks,
                            onRequestArtwork = viewModel::ensureTrackArtwork,
                            onSearchMusic = viewModel::searchMusic,
                            onSetSearchProvider = viewModel::setSearchProvider,
                            onOpenCatalogAlbum = viewModel::openCatalogAlbum,
                            onOpenCatalogArtist = viewModel::openCatalogArtist,
                            onLoadYtMusicExplore = { viewModel.loadYouTubeMusicExplore(true) },
                            onOpenYtMusicItem = viewModel::openYtMusicItem,
                            onClearSearch = viewModel::clearSearch,
                            onImportLink = viewModel::importSpotifyLink,
                            onImportPlaylistFile = { playlistFilePicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                            onDownloadYouTubeToPhone = viewModel::downloadYouTubeLinkToPhone,
                            onDownloadYouTubeToServer = viewModel::downloadYouTubeLinkToServer,
                            onOpenAllUnified = viewModel::openAllUnified,
                            onPlayAllUnified = viewModel::playAllUnified,
                            onOpenFavorites = viewModel::openFavorites,
                            onOpenHistory = viewModel::openHistory,
                            onOpenYouTubeLiked = { viewModel.importSpotifyLink("https://www.youtube.com/playlist?list=LM") },
                            onOpenSavedPlaylist = viewModel::openSavedPlaylist,
                            onSyncSavedPlaylist = viewModel::syncSavedPlaylist,
                            onDeleteSavedPlaylist = viewModel::deleteSavedPlaylist,
                            onRemoveTrackFromPlaylist = viewModel::removeTrackFromSavedPlaylist,
                            onRefreshPlaylists = viewModel::refreshSpotifyPlaylists,
                            onOpenPlaylist = viewModel::openSpotifyPlaylist,
                            onBackFromCollection = viewModel::clearSelectedSpotifyCollection,
                            onPlayTracks = viewModel::playTracks,
                            onPlayShuffled = viewModel::playShuffled,
                            onEnqueueTrack = viewModel::enqueueTrack,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onDownloadTrack = viewModel::downloadTrack,
                            onDownloadAll = viewModel::downloadAllTracks,
                            onUploadTrack = viewModel::uploadTrackToServer,
                        )

                        AurisTab.DOWNLOADS -> DownloadsScreen(
                            uiState = uiState,
                            currentTrackId = playbackState.currentTrack?.id,
                            onPlayTracks = viewModel::playTracks,
                            onEnqueueTrack = viewModel::enqueueTrack,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onUploadTrack = viewModel::uploadTrackToServer,
                            onDeleteTrack = viewModel::deleteDownloadedTrack,
                            onPickDownloadFolder = { downloadFolderPicker.launch(null) },
                        )

                        AurisTab.LOCAL -> LocalScreen(
                            uiState = uiState,
                            hasAudioPermission = hasAudioPermission,
                            currentTrackId = playbackState.currentTrack?.id,
                            onRequestPermission = { audioPermissionLauncher.launch(audioPermission) },
                            onScan = viewModel::scanLocalMedia,
                            onOpenSettings = {
                                coroutineScope.launch { pagerState.animateScrollToPage(AurisTab.SETTINGS.ordinal) }
                            },
                            onOpenFolderPlaylist = viewModel::openLocalPlaylist,
                            onBackFromFolderPlaylist = viewModel::clearLocalPlaylist,
                            onPlayTracks = viewModel::playTracks,
                            onPlayShuffled = viewModel::playShuffled,
                            onEnqueueTrack = viewModel::enqueueTrack,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onUploadTrack = viewModel::uploadTrackToServer,
                            onIgnoreLocalTrack = viewModel::ignoreLocalTrack,
                        )

                        AurisTab.SERVER -> ServerScreen(
                            uiState = uiState,
                            currentTrackId = playbackState.currentTrack?.id,
                            downloadProgress = downloadProgress,
                            onAddServer = viewModel::addServer,
                            onUpdateServer = viewModel::updateServer,
                            onSelectServer = viewModel::selectServer,
                            onRemoveServer = viewModel::removeServer,
                            onRefreshServer = viewModel::refreshActiveServer,
                            onLoginServer = viewModel::loginServer,
                            onSyncServer = viewModel::syncWithServer,
                            onScanServerLibrary = viewModel::scanActiveServerLibrary,
                            onDownloadYouTubeToServer = viewModel::downloadYouTubeLinkToServer,
                            onTestServerDraft = viewModel::testServerDraft,
                            onPlayTracks = viewModel::playTracks,
                            onPlayShuffled = viewModel::playShuffled,
                            onEnqueueTrack = viewModel::enqueueTrack,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onDownloadTrack = viewModel::downloadTrack,
                            onDeleteServerTrack = viewModel::deleteTrackFromServer,
                        )

                        AurisTab.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            onSelectLanguage = viewModel::setLanguage,
                            onSelectScanMode = viewModel::setLocalScanMode,
                            onAddLocalFolder = { localFolderPicker.launch(null) },
                            onRemoveLocalFolder = viewModel::removeLocalFolder,
                            onScanLocalMedia = viewModel::scanLocalMedia,
                            onSaveSpotifyClientId = viewModel::updateSpotifyClientId,
                            onStartSpotifyLogin = { clientId ->
                                viewModel.startSpotifyLogin(clientId)?.let { intent ->
                                    context.startActivity(intent)
                                }
                            },
                            onLogoutSpotify = viewModel::logoutSpotify,
                            onPickDownloadFolder = { downloadFolderPicker.launch(null) },
                            onResetDownloadFolder = { viewModel.setDownloadFolder(null) },
                            onSetMinDurationSec = viewModel::setMinLocalDurationSec,
                            onCheckUpdates = viewModel::checkForUpdates,
                            onDownloadUpdate = viewModel::downloadAndInstallUpdate,
                            onRetryInstallApk = viewModel::retryInstallReadyApk,
                            onCopyMessage = viewModel::emitMessage,
                            onSetOffloadToServer = viewModel::setOffloadToServer,
                            onSetYouTubeVideoMode = viewModel::setYouTubeVideoMode,
                            onImportYouTubeCookies = { cookiesPicker.launch(arrayOf("text/*", "*/*")) },
                            onClearYouTubeCookies = viewModel::clearYouTubeCookies,
                        )
                    }
                }
            }
        }

        if (showFullPlayer && playbackState.currentTrack != null) {
            val current = playbackState.currentTrack!!
            val isDownloaded = current.localUri != null ||
                (current.spotifyId != null && current.spotifyId in uiState.downloadedSpotifyIds) ||
                ("${current.artist.lowercase()}|${current.title.lowercase()}" in uiState.downloadedKeys)
            FullPlayerSheet(
                state = playbackState,
                resolvedArtworks = resolvedArtworks,
                hasActiveServer = uiState.activeServer != null,
                isCurrentDownloaded = isDownloaded,
                isCurrentFavorite = current.id in uiState.favoriteTrackIds,
                currentLyrics = uiState.currentTrackLyrics,
                onDismiss = { showFullPlayer = false },
                onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                onNext = { viewModel.playerController.skipNext() },
                onPrevious = { viewModel.playerController.skipPrevious() },
                onSeek = { viewModel.playerController.seekTo(it) },
                onToggleShuffle = { viewModel.playerController.toggleShuffle() },
                onCycleRepeat = { viewModel.playerController.cycleRepeat() },
                onToggleFavorite = viewModel::toggleFavorite,
                onDownload = viewModel::downloadTrack,
                onUpload = viewModel::uploadTrackToServer,
                onSaveLyrics = viewModel::saveLyricsForTrack,
                onSelectQueueIndex = { idx ->
                    viewModel.playerController.playQueue(playbackState.queue, idx)
                },
                onToggleVideoMode = { viewModel.playerController.toggleVideoMode() },
                onAttachVideoSurface = { tv -> viewModel.playerController.attachVideoSurface(tv) },
            )
        }
    }
}
