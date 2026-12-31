package com.thalison.auris.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.thalison.auris.artwork.artworkCacheKey
import com.thalison.auris.data.model.CatalogAlbum
import com.thalison.auris.data.model.CatalogArtist
import com.thalison.auris.data.model.SavedPlaylist
import com.thalison.auris.data.model.SpotifyPlaylist
import com.thalison.auris.data.model.Track
import com.thalison.auris.data.model.TrackSource
import com.thalison.auris.ui.AurisUiState
import com.thalison.auris.ui.SearchProvider
import com.thalison.auris.ui.components.TrackArtwork
import com.thalison.auris.ui.components.TrackRow
import com.thalison.auris.ui.i18n.LocalStrings
import com.thalison.auris.youtube.YtMusicItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpotifyScreen(
    uiState: AurisUiState,
    currentTrackId: String?,
    downloadProgress: Map<String, Float>,
    resolvedArtworks: Map<String, String>,
    onRequestArtwork: (Track, String?) -> Unit,
    onSearchMusic: (String) -> Unit,
    onSetSearchProvider: (SearchProvider) -> Unit,
    onOpenCatalogAlbum: (CatalogAlbum) -> Unit,
    onOpenCatalogArtist: (CatalogArtist) -> Unit,
    onLoadYtMusicExplore: () -> Unit,
    onOpenYtMusicItem: (YtMusicItem) -> Unit,
    onClearSearch: () -> Unit,
    onImportLink: (String) -> Unit,
    onImportPlaylistFile: () -> Unit,
    onDownloadYouTubeToPhone: (String) -> Unit,
    onDownloadYouTubeToServer: (String) -> Unit,
    onOpenAllUnified: () -> Unit,
    onPlayAllUnified: (shuffle: Boolean) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenYouTubeLiked: () -> Unit,
    onOpenSavedPlaylist: (SavedPlaylist) -> Unit,
    onSyncSavedPlaylist: (SavedPlaylist) -> Unit,
    onDeleteSavedPlaylist: (String) -> Unit,
    onRemoveTrackFromPlaylist: (String, Track) -> Unit,
    onRefreshPlaylists: () -> Unit,
    onOpenPlaylist: (SpotifyPlaylist) -> Unit,
    onBackFromCollection: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onPlayShuffled: (List<Track>) -> Unit,
    onEnqueueTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onDownloadAll: (List<Track>) -> Unit,
    onUploadTrack: (Track) -> Unit,
) {
    val s = LocalStrings.current
    var searchDraft by rememberSaveable(uiState.searchQuery) { mutableStateOf(uiState.searchQuery) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var linkExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<Pair<SavedPlaylist, Track>?>(null) }
    var linkInput by rememberSaveable { mutableStateOf("") }

    AnimatedContent(
        targetState = uiState.selectedCollectionTitle != null,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally(tween(220)) { it } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(120)))
            } else {
                (slideInHorizontally(tween(220)) { -it } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(tween(200)) { it } + fadeOut(tween(120)))
            }
        },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        label = "spotify_drilldown",
    ) { inCollection ->
        if (inCollection && uiState.selectedCollectionTitle != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            val activeSaved = uiState.selectedSavedPlaylist
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onBackFromCollection) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.selectedCollectionTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (uiState.viewingAllUnified) {
                            s.unifiedCount(uiState.allUnifiedTracks.size)
                        } else {
                            s.trackCount(uiState.spotifyTracks.size)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (activeSaved?.sourceUrl != null) {
                    val isSyncing = uiState.syncingPlaylistId == activeSaved.id
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .size(22.dp),
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        IconButton(onClick = { onSyncSavedPlaylist(activeSaved) }) {
                            Icon(Icons.Rounded.Sync, contentDescription = s.sync)
                        }
                    }
                }
            }

            val baseUnified = if (uiState.viewingAllUnified) uiState.allUnifiedTracks else uiState.spotifyTracks
            var unifiedFilter by rememberSaveable { mutableStateOf("all") }
            if (uiState.viewingAllUnified && baseUnified.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "all" to s.all,
                        "favorites" to s.likedSongs,
                        "spotify" to "Spotify",
                        "youtube" to "YouTube",
                        "local" to s.local,
                        "server" to s.server,
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = unifiedFilter == key,
                            onClick = { unifiedFilter = key },
                            label = { Text(label) },
                        )
                    }
                }
            }
            val displayTracks = if (uiState.viewingAllUnified && unifiedFilter != "all") {
                baseUnified.filter { t ->
                    when (unifiedFilter) {
                        "favorites" -> t.id in uiState.favoriteTrackIds
                        "local" -> t.source == TrackSource.LOCAL_DEVICE
                        "server" -> t.source == TrackSource.SERVER
                        else -> t.category.equals(unifiedFilter, ignoreCase = true)
                    }
                }
            } else {
                baseUnified
            }

            if (uiState.spotifyLoading) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            } else if (displayTracks.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = when {
                            uiState.viewingFavorites -> s.emptyFavorites
                            uiState.viewingAllUnified -> s.emptyUnified
                            else -> s.emptyPlaylist
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = { onPlayTracks(displayTracks, 0) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.playAll, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onPlayShuffled(displayTracks) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.shuffle, maxLines = 1)
                    }
                    IconButton(onClick = { onDownloadAll(displayTracks) }) {
                        Icon(Icons.Outlined.Download, contentDescription = s.downloadOffline)
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(displayTracks, key = { _, t -> t.id }) { idx, track ->
                        val isDown = (track.spotifyId != null && track.spotifyId in uiState.downloadedSpotifyIds) ||
                            ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.downloadedKeys)
                        val onServer = (track.spotifyId != null && track.spotifyId in uiState.serverSpotifyIds) ||
                            ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.serverKeys)
                        val coverToSuppress = uiState.selectedCollectionCover
                        val effectiveArt = resolvedArtworks[track.artworkCacheKey()]
                            ?: track.artworkUri?.takeUnless {
                                it.contains("mosaic.scdn.co", ignoreCase = true) ||
                                    (!coverToSuppress.isNullOrBlank() && it == coverToSuppress &&
                                        track.source == TrackSource.SPOTIFY)
                            }
                        LaunchedEffect(track.id) {
                            if (effectiveArt == null) {
                                onRequestArtwork(track, coverToSuppress)
                            }
                        }
                        TrackRow(
                            track = track.copy(artworkUri = effectiveArt),
                            isCurrent = track.id == currentTrackId,
                            isDownloaded = isDown,
                            isOnServer = onServer,
                            isFavorite = track.id in uiState.favoriteTrackIds,
                            downloadProgress = downloadProgress[track.id],
                            isUploading = track.id in uiState.uploadingTrackIds,
                            onClick = { onPlayTracks(displayTracks, idx) },
                            onLongClick = {
                                if (activeSaved != null) {
                                    pendingRemove = activeSaved to track
                                } else {
                                    onEnqueueTrack(track)
                                }
                            },
                            onFavoriteClick = { onToggleFavorite(track) },
                            onDownloadClick = if (track.localUri == null) ({ onDownloadTrack(track) }) else null,
                            onUploadClick = if (uiState.activeServer != null && !onServer) {
                                { onUploadTrack(track) }
                            } else null,
                            onDeleteClick = if (activeSaved != null) ({ pendingRemove = activeSaved to track }) else null,
                        )
                    }
                }
            }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
        // Main Home view: clean header with animated Search & Link icon toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Auris",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = {
                linkExpanded = !linkExpanded
                if (linkExpanded) searchExpanded = false
            }) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = s.linkCardTitle,
                    tint = if (linkExpanded) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = {
                searchExpanded = !searchExpanded
                if (searchExpanded) {
                    linkExpanded = false
                } else if (uiState.searchQuery.isBlank() && uiState.searchResults.isEmpty()) {
                    searchDraft = ""
                }
            }) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = s.search,
                    tint = if (searchExpanded || uiState.searchResults.isNotEmpty()) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Collapsible animated Search Bar
        AnimatedVisibility(
            visible = searchExpanded || uiState.searching || uiState.searchResults.isNotEmpty() ||
                uiState.catalogAlbums.isNotEmpty() || uiState.catalogArtists.isNotEmpty(),
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
        ) {
            OutlinedTextField(
                value = searchDraft,
                onValueChange = { searchDraft = it },
                placeholder = {
                    Text(
                        text = s.searchPlaceholder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchDraft.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                searchDraft = ""
                                searchExpanded = false
                                onClearSearch()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = s.clear)
                            }
                            IconButton(
                                onClick = { onSearchMusic(searchDraft) },
                                enabled = searchDraft.isNotBlank() && !uiState.searching,
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = s.search,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchMusic(searchDraft) }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Collapsible animated Spotify/YouTube Link Importer
        AnimatedVisibility(
            visible = linkExpanded,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
        ) {
            val isYouTube = linkInput.contains("youtube.com", ignoreCase = true) ||
                linkInput.contains("youtu.be", ignoreCase = true)
            val isYouTubePlaylist = isYouTube && (
                linkInput.contains("list=", ignoreCase = true) ||
                    linkInput.contains("/playlist", ignoreCase = true)
                )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(text = s.linkCardTitle, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = linkInput,
                        onValueChange = { linkInput = it },
                        placeholder = {
                            Text(
                                text = s.linkPlaceholder,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (isYouTube && !isYouTubePlaylist) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = {
                                    onDownloadYouTubeToPhone(linkInput)
                                    linkInput = ""
                                    linkExpanded = false
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(s.onPhone)
                            }
                            if (uiState.activeServer != null) {
                                OutlinedButton(
                                    onClick = {
                                        onDownloadYouTubeToServer(linkInput)
                                        linkInput = ""
                                        linkExpanded = false
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(s.onServer)
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                onImportLink(linkInput)
                                linkInput = ""
                                linkExpanded = false
                            },
                            enabled = linkInput.isNotBlank() && !uiState.spotifyLoading,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (uiState.spotifyLoading) s.importing else s.saveAndOpenPlaylist)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            linkExpanded = false
                            onImportPlaylistFile()
                        },
                        enabled = !uiState.spotifyLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (uiState.language == com.thalison.auris.data.model.AppLanguage.PT_BR) {
                                "Importar arquivo (.json / .csv)"
                            } else {
                                "Import file (.json / .csv)"
                            }
                        )
                    }
                }
            }
        }

        val hasSearchContent = uiState.searching ||
            uiState.searchResults.isNotEmpty() ||
            uiState.catalogAlbums.isNotEmpty() ||
            uiState.catalogArtists.isNotEmpty()

        if (hasSearchContent || uiState.searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = uiState.searchProvider == SearchProvider.CATALOG,
                    onClick = { onSetSearchProvider(SearchProvider.CATALOG) },
                    label = { Text(s.searchCatalog, maxLines = 1) },
                )
                FilterChip(
                    selected = uiState.searchProvider == SearchProvider.YT_MUSIC,
                    onClick = { onSetSearchProvider(SearchProvider.YT_MUSIC) },
                    label = { Text("YT Music", maxLines = 1) },
                )
                FilterChip(
                    selected = uiState.searchProvider == SearchProvider.YOUTUBE,
                    onClick = { onSetSearchProvider(SearchProvider.YOUTUBE) },
                    label = { Text(s.searchYouTube, maxLines = 1) },
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    searchDraft = ""
                    onClearSearch()
                }) {
                    Text(s.clearSearch)
                }
            }
        }

        if (uiState.searching) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator()
                Text(s.searching, style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }

        if (uiState.searchResults.isNotEmpty() || uiState.catalogAlbums.isNotEmpty() || uiState.catalogArtists.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.catalogArtists.isNotEmpty()) {
                    item {
                        Text(s.artists, style = MaterialTheme.typography.titleMedium)
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(uiState.catalogArtists, key = { it.id }) { artist ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(84.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onOpenCatalogArtist(artist) }
                                        .padding(4.dp),
                                ) {
                                    AsyncImage(
                                        model = artist.pictureUrl,
                                        contentDescription = artist.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clip(CircleShape),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.catalogAlbums.isNotEmpty()) {
                    item {
                        Text(s.albums, style = MaterialTheme.typography.titleMedium)
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(uiState.catalogAlbums, key = { it.id }) { album ->
                                Column(
                                    modifier = Modifier
                                        .width(116.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onOpenCatalogAlbum(album) }
                                        .padding(4.dp),
                                ) {
                                    TrackArtwork(
                                        artworkUri = album.coverUrl,
                                        isCurrent = false,
                                        sizeDp = 108,
                                        cornerRadiusDp = 12,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = album.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = album.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.searchResults.isNotEmpty()) {
                    item {
                        Text("${s.tracks} (${uiState.searchResults.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    itemsIndexed(uiState.searchResults, key = { _, t -> t.id }) { idx, track ->
                        val isDown = "${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.downloadedKeys
                        val onServer = (track.spotifyId != null && track.spotifyId in uiState.serverSpotifyIds) ||
                            ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.serverKeys)
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isDownloaded = isDown,
                            isOnServer = onServer,
                            isFavorite = track.id in uiState.favoriteTrackIds,
                            downloadProgress = downloadProgress[track.id],
                            isUploading = track.id in uiState.uploadingTrackIds,
                            onClick = {
                                onPlayTracks(uiState.searchResults, idx)
                                searchDraft = ""
                                searchExpanded = false
                                onClearSearch()
                            },
                            onLongClick = { onEnqueueTrack(track) },
                            onFavoriteClick = { onToggleFavorite(track) },
                            onDownloadClick = { onDownloadTrack(track) },
                            onUploadClick = if (uiState.activeServer != null && !onServer) {
                                { onUploadTrack(track) }
                            } else null,
                        )
                    }
                }
            }
            return@Column
        }

        // Scrollable Home library
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAllUnified),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .size(46.dp)
                                .padding(8.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.allMusicTitle,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = s.allMusicSubtitle(uiState.allUnifiedTracks.size),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        IconButton(onClick = { onPlayAllUnified(true) }) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = s.shuffle,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenFavorites),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(46.dp)
                                .padding(8.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.likedSongs,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = s.favoritesSubtitle(uiState.favoriteTracks.size),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenHistory() },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .size(46.dp)
                                .padding(8.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (uiState.language == com.thalison.auris.data.model.AppLanguage.PT_BR) "Histórico" else "History",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = s.trackCountShort(uiState.historyTracks.size),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            if (uiState.savedPlaylists.isNotEmpty()) {
                item {
                    Text(
                        text = s.savedPlaylists,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(uiState.savedPlaylists, key = { it.id }) { pl ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSavedPlaylist(pl) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TrackArtwork(
                                artworkUri = pl.imageUrl,
                                isCurrent = false,
                                sizeDp = 46,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = s.trackCountShort(pl.tracks.size),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (pl.tracks.isNotEmpty()) {
                                IconButton(onClick = { onPlayShuffled(pl.tracks) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = s.shuffle,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (pl.sourceUrl != null) {
                                if (uiState.syncingPlaylistId == pl.id) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp)
                                            .size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    IconButton(onClick = { onSyncSavedPlaylist(pl) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Sync,
                                            contentDescription = s.sync,
                                            tint = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { onDeleteSavedPlaylist(pl.id) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = s.remove,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.hasYouTubeCookies) {
                item {
                    Text(
                        text = "YouTube Music (Cookies)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenYouTubeLiked),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(46.dp).padding(8.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.likedSongs,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "YouTube Music (list=LM)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.spotifyLoggedIn && uiState.spotifyPlaylists.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Spotify (${uiState.spotifyUserName ?: "OK"})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onRefreshPlaylists) {
                            Icon(Icons.Rounded.Refresh, contentDescription = s.refresh)
                        }
                    }
                }
                items(uiState.spotifyPlaylists, key = { "oauth_${it.id}" }) { pl ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPlaylist(pl) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pl.isLikedSongs) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(46.dp).padding(8.dp),
                                )
                            } else {
                                TrackArtwork(
                                    artworkUri = pl.imageUrl,
                                    isCurrent = false,
                                    sizeDp = 46,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (pl.isLikedSongs) pl.description else s.trackCountShort(pl.trackCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (uiState.language == com.thalison.auris.data.model.AppLanguage.PT_BR) {
                            "Explorar YouTube Music"
                        } else {
                            "Explore YouTube Music"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onLoadYtMusicExplore, enabled = !uiState.ytMusicLoading) {
                        Icon(Icons.Rounded.Refresh, contentDescription = s.refresh)
                    }
                }
            }

            if (uiState.ytMusicLoading) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                uiState.ytMusicSections.forEach { section ->
                    item {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(section.items, key = { "${section.title}_${it.id}" }) { ymItem ->
                                Column(
                                    modifier = Modifier
                                        .width(124.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onOpenYtMusicItem(ymItem) }
                                        .padding(4.dp),
                                ) {
                                    TrackArtwork(
                                        artworkUri = ymItem.artworkUri,
                                        isCurrent = false,
                                        sizeDp = 116,
                                        cornerRadiusDp = 12,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = ymItem.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (ymItem.subtitle.isNotBlank()) {
                                        Text(
                                            text = ymItem.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
            }
        }
    }

    pendingRemove?.let { (pl, target) ->
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(
            onDismissRequest = { pendingRemove = null },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = target.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = target.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onEnqueueTrack(target)
                            pendingRemove = null
                        }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text("Adicionar à fila", style = MaterialTheme.typography.bodyLarge)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onRemoveTrackFromPlaylist(pl.id, target)
                            pendingRemove = null
                        }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Remover de \"${pl.name}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                TextButton(
                    onClick = { pendingRemove = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(s.cancel)
                }
            }
        }
    }
}
