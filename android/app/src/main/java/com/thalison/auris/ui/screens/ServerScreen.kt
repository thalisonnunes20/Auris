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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.thalison.auris.data.model.Track
import com.thalison.auris.ui.AurisUiState
import com.thalison.auris.ui.components.TrackRow
import com.thalison.auris.ui.components.formatFileSize
import com.thalison.auris.ui.i18n.LocalStrings

@Composable
fun ServerScreen(
    uiState: AurisUiState,
    currentTrackId: String?,
    downloadProgress: Map<String, Float>,
    onAddServer: (name: String, url: String, token: String, username: String, password: String, isRegister: Boolean) -> Unit,
    onUpdateServer: (serverId: String, name: String, url: String, token: String) -> Unit,
    onSelectServer: (String) -> Unit,
    onRemoveServer: (String) -> Unit,
    onRefreshServer: (String?) -> Unit,
    onLoginServer: (serverId: String, username: String, password: String, isRegister: Boolean) -> Unit,
    onSyncServer: () -> Unit,
    onScanServerLibrary: () -> Unit,
    onDownloadYouTubeToServer: (String) -> Unit,
    onTestServerDraft: (String, String, String, (String) -> Unit) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onPlayShuffled: (List<Track>) -> Unit,
    onEnqueueTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onDeleteServerTrack: (Track) -> Unit,
) {
    val s = LocalStrings.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editingServerId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAccountDialog by rememberSaveable { mutableStateOf(false) }
    var showYtDialog by rememberSaveable { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSource by rememberSaveable { mutableStateOf("all") }

    val filtered = remember(uiState.serverTracks, searchQuery, selectedSource) {
        val q = searchQuery.trim().lowercase()
        uiState.serverTracks.filter { track ->
            val srcMatch = selectedSource == "all" || track.category.equals(selectedSource, ignoreCase = true)
            val qMatch = q.isEmpty() ||
                track.title.lowercase().contains(q) ||
                track.artist.lowercase().contains(q)
            srcMatch && qMatch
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
                text = s.serversTitle,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (uiState.activeServer != null) {
                if (uiState.serverTracks.isNotEmpty()) {
                    IconButton(onClick = {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) {
                            searchQuery = ""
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
                IconButton(onClick = { showYtDialog = true }) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = s.ytServerDialogTitle)
                }
                IconButton(onClick = onScanServerLibrary) {
                    Icon(Icons.Rounded.FolderCopy, contentDescription = s.scan)
                }
                IconButton(onClick = { onRefreshServer(null) }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = s.refresh)
                }
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = s.add)
                }
            } else {
                OutlinedButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.add)
                }
            }
        }

        if (uiState.servers.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = s.noServerTitle,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = s.noServerBody,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            if (uiState.servers.size > 1) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.servers, key = { it.id }) { server ->
                        FilterChip(
                            selected = server.id == uiState.activeServer?.id,
                            onClick = { onSelectServer(server.id) },
                            label = { Text(server.name, maxLines = 1) },
                        )
                    }
                }
            }

            uiState.activeServer?.let { active ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDone,
                            contentDescription = null,
                            tint = if (uiState.serverStatusError == null && uiState.serverStats != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = active.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = active.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle = when {
                                uiState.serverLoading -> s.connecting
                                uiState.serverStatusError != null -> uiState.serverStatusError
                                uiState.serverStats != null -> {
                                    "${s.trackCount(uiState.serverStats.trackCount.toInt())} • ${formatFileSize(uiState.serverStats.totalBytes)} • v${uiState.serverStats.version}"
                                }
                                else -> s.readyToSync
                            }
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                            if (active.username.isNotBlank()) {
                                Text(
                                    "@${active.username} • Remote ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        IconButton(onClick = { editingServerId = active.id }) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Editar servidor",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { showAccountDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = "Conta",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onSyncServer,
                            enabled = !uiState.syncLoading,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Sync,
                                contentDescription = "Sincronizar",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { onRemoveServer(active.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remover servidor",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    listOf(
                        "all" to s.all,
                        "library" to s.folder,
                        "youtube" to "YouTube",
                        "spotify" to "Spotify",
                        "upload" to s.uploads,
                    ),
                    key = { it.first },
                ) { (key, label) ->
                    FilterChip(
                        selected = selectedSource == key,
                        onClick = { selectedSource = key },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }

            if (uiState.serverTracks.isNotEmpty()) {
                AnimatedVisibility(
                    visible = searchExpanded,
                    enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("${s.search}...", maxLines = 1) },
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
                        Text(s.playAll)
                    }
                    OutlinedButton(
                        onClick = { onPlayShuffled(filtered) },
                        enabled = filtered.isNotEmpty(),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = s.shuffle)
                    }
                }
            }

            if (uiState.serverLoading) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            } else if (filtered.isEmpty() && uiState.serverStatusError == null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = s.emptyServer,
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
                        val isDown = (track.spotifyId != null && track.spotifyId in uiState.downloadedSpotifyIds) ||
                            ("${track.artist.lowercase()}|${track.title.lowercase()}" in uiState.downloadedKeys)
                        TrackRow(
                            track = track,
                            isCurrent = track.id == currentTrackId,
                            isDownloaded = isDown,
                            isOnServer = true,
                            isFavorite = track.id in uiState.favoriteTrackIds,
                            downloadProgress = downloadProgress[track.id],
                            onClick = { onPlayTracks(filtered, idx) },
                            onLongClick = { onEnqueueTrack(track) },
                            onFavoriteClick = { onToggleFavorite(track) },
                            onDownloadClick = { onDownloadTrack(track) },
                            onDeleteClick = { onDeleteServerTrack(track) },
                        )
                    }
                }
            }
        }
    }

    val editingServer = uiState.servers.firstOrNull { it.id == editingServerId }
    if (showAddDialog || editingServer != null) {
        val isEdit = editingServer != null
        AddServerDialog(
            initialName = editingServer?.name ?: "",
            initialUrl = editingServer?.baseUrl ?: "http://",
            initialToken = editingServer?.apiToken ?: "",
            isEdit = isEdit,
            onDismiss = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                showAddDialog = false
                editingServerId = null
            },
            onTest = onTestServerDraft,
            onSave = { name, url, token, username, password, isRegister ->
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                if (editingServer != null) {
                    onUpdateServer(editingServer.id, name, url, token)
                } else {
                    onAddServer(name, url, token, username, password, isRegister)
                }
                showAddDialog = false
                editingServerId = null
            },
        )
    }

    if (showAccountDialog) {
        val active = uiState.activeServer
        if (active != null) {
            ServerAccountDialog(
                initialUsername = active.username,
                onDismiss = {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    showAccountDialog = false
                },
                onSubmit = { username, password, isRegister ->
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onLoginServer(active.id, username, password, isRegister)
                    showAccountDialog = false
                },
            )
        }
    }

    if (showYtDialog) {
        YouTubeServerDownloadDialog(
            onDismiss = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                showYtDialog = false
            },
            onDownload = { url ->
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                onDownloadYouTubeToServer(url)
                showYtDialog = false
            },
        )
    }
}

@Composable
private fun YouTubeServerDownloadDialog(
    onDismiss: () -> Unit,
    onDownload: (String) -> Unit,
) {
    val s = LocalStrings.current
    var url by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.ytServerDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = s.ytServerDialogBody,
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = { Text("https://youtu.be/...", maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onDownload(url) }, enabled = url.isNotBlank()) {
                Text(s.downloadBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        },
    )
}

@Composable
private fun AddServerDialog(
    initialName: String = "",
    initialUrl: String = "http://",
    initialToken: String = "",
    isEdit: Boolean = false,
    onDismiss: () -> Unit,
    onTest: (String, String, String, (String) -> Unit) -> Unit,
    onSave: (String, String, String, String, String, Boolean) -> Unit,
) {
    val s = LocalStrings.current
    var name by rememberSaveable(isEdit, initialName) { mutableStateOf(initialName) }
    var url by rememberSaveable(isEdit, initialUrl) { mutableStateOf(initialUrl) }
    var token by rememberSaveable(isEdit, initialToken) { mutableStateOf(initialToken) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var isRegister by rememberSaveable { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) s.editServerTitle else s.addServerDialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(s.serverNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(s.serverUrlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(s.serverTokenLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Usuário (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Senha (opcional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (username.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isRegister,
                            onClick = { isRegister = false },
                            label = { Text("Entrar") },
                        )
                        FilterChip(
                            selected = isRegister,
                            onClick = { isRegister = true },
                            label = { Text("Criar conta") },
                        )
                    }
                }
                if (testResult != null) {
                    Text(
                        text = testResult!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (testResult!!.startsWith("Conectado") || testResult!!.startsWith("Connected")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
                OutlinedButton(
                    onClick = {
                        testing = true
                        testResult = null
                        onTest(name, url, token) { res ->
                            testing = false
                            testResult = res
                        }
                    },
                    enabled = !testing && url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (testing) s.testing else s.testConnection)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, url, token, username, password, isRegister) },
                enabled = url.isNotBlank(),
            ) {
                Text(s.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        },
    )
}

@Composable
private fun ServerAccountDialog(
    initialUsername: String,
    onDismiss: () -> Unit,
    onSubmit: (username: String, password: String, isRegister: Boolean) -> Unit,
) {
    val s = LocalStrings.current
    var username by rememberSaveable { mutableStateOf(initialUsername) }
    var password by rememberSaveable { mutableStateOf("") }
    var isRegister by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Conta Auris Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isRegister,
                        onClick = { isRegister = false },
                        label = { Text("Entrar") },
                    )
                    FilterChip(
                        selected = isRegister,
                        onClick = { isRegister = true },
                        label = { Text("Criar conta") },
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Usuário") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Senha") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(username, password, isRegister) },
                enabled = username.trim().length >= 3 && password.length >= 4,
            ) {
                Text(if (isRegister) "Criar conta" else "Entrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        },
    )
}
