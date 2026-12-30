package com.thalison.auris.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.thalison.auris.data.model.Track
import com.thalison.auris.ui.AurisUiState
import com.thalison.auris.ui.components.TrackRow
import com.thalison.auris.ui.i18n.LocalStrings

@Composable
fun DownloadsScreen(
    uiState: AurisUiState,
    currentTrackId: String?,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onEnqueueTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onUploadTrack: (Track) -> Unit,
    onDeleteTrack: (Track) -> Unit,
    @Suppress("UNUSED_PARAMETER") onPickDownloadFolder: () -> Unit,
) {
    val s = LocalStrings.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }

    val filtered = remember(uiState.downloadedTracks, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) uiState.downloadedTracks
        else uiState.downloadedTracks.filter { track ->
            track.title.lowercase().contains(q) ||
                track.artist.lowercase().contains(q)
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
                text = s.downloadsTitle,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (uiState.downloadedTracks.isNotEmpty()) {
                IconButton(onClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) {
                        query = ""
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                    }
                }) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = s.search,
                        tint = if (searchExpanded) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (uiState.downloadedTracks.isNotEmpty()) {
            AnimatedVisibility(
                visible = searchExpanded,
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(s.searchDownloads, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        onPlayTracks(filtered, 0)
                    },
                    enabled = filtered.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.playOffline(filtered.size))
                }
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        if (filtered.isNotEmpty()) {
                            onPlayTracks(filtered.shuffled(), 0)
                        }
                    },
                    enabled = filtered.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = s.shuffle)
                }
            }
        }

        if (filtered.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (uiState.downloadedTracks.isEmpty()) {
                        s.emptyDownloads
                    } else {
                        s.noSearchMatch(query)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(filtered, key = { _, t -> t.id }) { idx, track ->
                    val onServer = (track.spotifyId != null && track.spotifyId in uiState.serverSpotifyIds) ||
                        ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.serverKeys) ||
                        (track.fileName?.let { "file:${it.lowercase()}" in uiState.serverKeys } == true)
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        isDownloaded = true,
                        isOnServer = onServer,
                        isFavorite = track.id in uiState.favoriteTrackIds,
                        isUploading = track.id in uiState.uploadingTrackIds,
                        onClick = {
                            if (searchExpanded) {
                                searchExpanded = false
                                query = ""
                            }
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onPlayTracks(filtered, idx)
                        },
                        onLongClick = { onEnqueueTrack(track) },
                        onFavoriteClick = { onToggleFavorite(track) },
                        onUploadClick = if (uiState.activeServer != null && !onServer) {
                            { onUploadTrack(track) }
                        } else null,
                        onDeleteClick = { onDeleteTrack(track) },
                    )
                }
            }
        }
    }
}
