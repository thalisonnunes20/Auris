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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thalison.auris.data.model.LocalFolderPlaylist
import com.thalison.auris.data.model.LocalScanMode
import com.thalison.auris.data.model.Track
import com.thalison.auris.ui.AurisUiState
import com.thalison.auris.ui.components.TrackArtwork
import com.thalison.auris.ui.components.TrackRow
import com.thalison.auris.ui.i18n.LocalStrings

@Composable
fun LocalScreen(
    uiState: AurisUiState,
    hasAudioPermission: Boolean,
    currentTrackId: String?,
    onRequestPermission: () -> Unit,
    onScan: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFolderPlaylist: (LocalFolderPlaylist) -> Unit,
    onBackFromFolderPlaylist: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onPlayShuffled: (List<Track>) -> Unit,
    onEnqueueTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onUploadTrack: (Track) -> Unit,
    onIgnoreLocalTrack: (Track) -> Unit,
) {
    val s = LocalStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingIgnoreTrack by remember { mutableStateOf<Track?>(null) }

    AnimatedContent(
        targetState = uiState.selectedLocalPlaylist != null,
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
        label = "local_playlist_drilldown",
    ) { inPlaylist ->
    val selectedPl = uiState.selectedLocalPlaylist
    if (inPlaylist && selectedPl != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onBackFromFolderPlaylist) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.back)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedPl.name,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = s.trackCount(selectedPl.tracks.size),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onPlayTracks(selectedPl.tracks, 0) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.playAll)
                }
                OutlinedButton(
                    onClick = { onPlayShuffled(selectedPl.tracks) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.shuffle)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(selectedPl.tracks, key = { _, t -> t.id }) { idx, track ->
                    val onServer = (track.spotifyId != null && track.spotifyId in uiState.serverSpotifyIds) ||
                        ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.serverKeys) ||
                        (track.fileName?.let { "file:${it.lowercase()}" in uiState.serverKeys } == true)
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isOnServer = onServer,
                        isFavorite = track.id in uiState.favoriteTrackIds,
                        isUploading = track.id in uiState.uploadingTrackIds,
                        onClick = { onPlayTracks(selectedPl.tracks, idx) },
                        onLongClick = { pendingIgnoreTrack = track },
                        onFavoriteClick = { onToggleFavorite(track) },
                        onUploadClick = if (uiState.activeServer != null && !onServer) {
                            { onUploadTrack(track) }
                        } else null,
                    )
                }
            }
        }
    } else {

    val filtered = remember(uiState.localTracks, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) uiState.localTracks
        else uiState.localTracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.fileName.orEmpty().lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.localTitle,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (uiState.localTracks.isNotEmpty()) {
                IconButton(onClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) query = ""
                }) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = s.search,
                        tint = if (searchExpanded) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            IconButton(
                onClick = {
                    if (uiState.localScanMode == LocalScanMode.ALL_STORAGE && !hasAudioPermission) {
                        onRequestPermission()
                    } else {
                        onScan()
                    }
                },
                enabled = !uiState.localScanning,
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = s.refresh)
            }
        }

        if (uiState.localScanMode == LocalScanMode.ALL_STORAGE && !hasAudioPermission) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(text = s.audioPermTitle, style = MaterialTheme.typography.titleMedium)
                    Text(text = s.audioPermBody, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
                        Text(s.allowAndScan)
                    }
                }
            }
        } else if (uiState.localScanMode == LocalScanMode.SELECTED_FOLDERS && uiState.selectedLocalFolders.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = s.noFoldersSelected, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onOpenSettings) {
                        Text(s.localConfigureHint)
                    }
                }
            }
        } else if (!uiState.localHasScanned && !uiState.localScanning) {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                Text(s.scanLocalBtn)
            }
        }

        if (uiState.localScanning) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator()
                Text(s.scanningAudio, style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }

        if (uiState.localTracks.isNotEmpty()) {
            AnimatedVisibility(
                visible = searchExpanded,
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(s.filterLocalPlaceholder(uiState.localTracks.size), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onPlayTracks(filtered, 0) },
                    enabled = filtered.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.playLocal(filtered.size))
                }
                OutlinedButton(
                    onClick = { onPlayShuffled(filtered) },
                    enabled = filtered.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = s.shuffle)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (query.isBlank() && uiState.localFolderPlaylists.isNotEmpty()) {
                    item {
                        Text(s.folderPlaylists, style = MaterialTheme.typography.titleMedium)
                    }
                    items(uiState.localFolderPlaylists, key = { it.id }) { pl ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFolderPlaylist(pl) },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (pl.coverUri != null) {
                                    TrackArtwork(artworkUri = pl.coverUri, isCurrent = false, sizeDp = 44)
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp).padding(8.dp),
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
                                        text = s.trackCount(pl.tracks.size),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                IconButton(onClick = { onPlayShuffled(pl.tracks) }) {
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
                        Text(
                            text = s.allLocalTracks,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                itemsIndexed(filtered, key = { _, t -> t.id }) { idx, track ->
                    val onServer = (track.spotifyId != null && track.spotifyId in uiState.serverSpotifyIds) ||
                        ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.serverKeys) ||
                        (track.fileName?.let { "file:${it.lowercase()}" in uiState.serverKeys } == true)
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isOnServer = onServer,
                        isFavorite = track.id in uiState.favoriteTrackIds,
                        isUploading = track.id in uiState.uploadingTrackIds,
                        onClick = {
                            onPlayTracks(filtered, idx)
                            if (searchExpanded) {
                                searchExpanded = false
                                query = ""
                            }
                        },
                        onLongClick = { pendingIgnoreTrack = track },
                        onFavoriteClick = { onToggleFavorite(track) },
                        onUploadClick = if (uiState.activeServer != null && !onServer) {
                            { onUploadTrack(track) }
                        } else null,
                    )
                }
            }
        } else if (uiState.localHasScanned) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = s.emptyLocal(uiState.minLocalDurationSec),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
    }
    }

    pendingIgnoreTrack?.let { target ->
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(
            onDismissRequest = { pendingIgnoreTrack = null },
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
                Spacer(Modifier.size(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onEnqueueTrack(target)
                            pendingIgnoreTrack = null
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
                            onIgnoreLocalTrack(target)
                            pendingIgnoreTrack = null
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
                        text = "Ignorar arquivo local",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                TextButton(
                    onClick = { pendingIgnoreTrack = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(s.cancel)
                }
            }
        }
    }
}
