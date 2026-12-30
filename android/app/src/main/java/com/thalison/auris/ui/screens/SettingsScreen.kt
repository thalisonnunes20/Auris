package com.thalison.auris.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.thalison.auris.BuildConfig
import com.thalison.auris.data.model.AppLanguage
import com.thalison.auris.data.model.LocalScanMode
import com.thalison.auris.spotify.SpotifyManager
import com.thalison.auris.ui.AurisUiState
import com.thalison.auris.ui.i18n.LocalStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: AurisUiState,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectScanMode: (LocalScanMode) -> Unit,
    onAddLocalFolder: () -> Unit,
    onRemoveLocalFolder: (String) -> Unit,
    onScanLocalMedia: () -> Unit,
    onSaveSpotifyClientId: (String) -> Unit,
    onStartSpotifyLogin: (String) -> Unit,
    onLogoutSpotify: () -> Unit,
    onPickDownloadFolder: () -> Unit,
    onResetDownloadFolder: () -> Unit,
    onSetMinDurationSec: (Int) -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onRetryInstallApk: () -> Unit,
    onCopyMessage: (String) -> Unit,
    onSetOffloadToServer: (Boolean) -> Unit,
    onSetYouTubeVideoMode: (Boolean) -> Unit,
    onImportYouTubeCookies: () -> Unit,
    onClearYouTubeCookies: () -> Unit,
) {
    val s = LocalStrings.current
    var clientIdDraft by rememberSaveable(uiState.spotifyClientId) {
        mutableStateOf(uiState.spotifyClientId)
    }
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(text = s.settingsTitle, style = MaterialTheme.typography.headlineSmall)

        // Hot-swap Language selector
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(s.languageTitle, style = MaterialTheme.typography.titleMedium)
                Text(s.languageSubtitle, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = uiState.language == lang,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(lang.displayName) },
                        )
                    }
                }
            }
        }

        // Server Offloading (RAM / Battery optimization)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (uiState.language == AppLanguage.PT_BR) {
                            "Processar buscas e áudio no servidor"
                        } else {
                            "Offload search & audio to server"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (uiState.language == AppLanguage.PT_BR) {
                            "Usa o servidor Go conectado para buscar músicas e resolver streams do YouTube, economizando RAM e bateria no celular (com fallback local automático)."
                        } else {
                            "Uses the connected Go server for music search and YouTube stream resolution to save phone RAM and battery (with automatic on-device fallback)."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = uiState.offloadToServer,
                    onCheckedChange = onSetOffloadToServer,
                )
            }
        }

        // YouTube Video Mode (foreground only)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (uiState.language == AppLanguage.PT_BR) {
                            "Modo Vídeo do YouTube"
                        } else {
                            "YouTube Video Mode"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (uiState.language == AppLanguage.PT_BR) {
                            "Exibe o vídeo no player enquanto o app estiver aberto em primeiro plano e volta para áudio automaticamente em segundo plano."
                        } else {
                            "Plays video in the foreground player and automatically switches back to audio-only in the background."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = uiState.youtubeVideoMode,
                    onCheckedChange = onSetYouTubeVideoMode,
                )
            }
        }

        // YouTube Cookies (Anti-Bot bypass on device)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (uiState.language == AppLanguage.PT_BR) {
                        "Cookies do YouTube (Opcional)"
                    } else {
                        "YouTube Cookies (Optional)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (uiState.language == AppLanguage.PT_BR) {
                        if (uiState.hasYouTubeCookies) {
                            "cookies.txt ativo no aparelho para evitar bloqueios de login/anti-bot."
                        } else {
                            "Importe o arquivo cookies.txt para evitar o erro 'Sign in to confirm you're not a bot' sem depender do servidor."
                        }
                    } else {
                        if (uiState.hasYouTubeCookies) {
                            "cookies.txt active on this device to prevent YouTube login/bot checks."
                        } else {
                            "Import a cookies.txt file to avoid YouTube 'Sign in to confirm you're not a bot' errors on-device."
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onImportYouTubeCookies,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (uiState.language == AppLanguage.PT_BR) "Importar cookies.txt" else "Import cookies.txt"
                        )
                    }
                    if (uiState.hasYouTubeCookies) {
                        OutlinedButton(onClick = onClearYouTubeCookies) {
                            Text(if (uiState.language == AppLanguage.PT_BR) "Limpar" else "Clear")
                        }
                    }
                }
            }
        }

        // Spotify OAuth config (Advanced)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(s.spotifyOAuthTitle, style = MaterialTheme.typography.titleMedium)
                Text(s.spotifyOAuthBody, style = MaterialTheme.typography.bodyMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = SpotifyManager.REDIRECT_URI,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f).padding(top = 12.dp),
                    )
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(SpotifyManager.REDIRECT_URI))
                        onCopyMessage("Redirect URI copied!")
                    }) {
                        Text(s.copy)
                    }
                }
                OutlinedTextField(
                    value = clientIdDraft,
                    onValueChange = { clientIdDraft = it },
                    label = { Text("Spotify Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onSaveSpotifyClientId(clientIdDraft) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(s.saveId)
                    }
                    if (uiState.spotifyLoggedIn) {
                        Button(onClick = onLogoutSpotify, modifier = Modifier.weight(1f)) {
                            Text(s.logout)
                        }
                    } else {
                        Button(
                            onClick = { onStartSpotifyLogin(clientIdDraft) },
                            enabled = clientIdDraft.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(s.connect)
                        }
                    }
                }
            }
        }

        // Local Offline Music Folders
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(s.localScannerSettingsTitle, style = MaterialTheme.typography.titleMedium)
                Text(s.localScannerSettingsBody, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.localScanMode == LocalScanMode.ALL_STORAGE,
                        onClick = { onSelectScanMode(LocalScanMode.ALL_STORAGE) },
                        label = { Text(s.allDevice) },
                    )
                    FilterChip(
                        selected = uiState.localScanMode == LocalScanMode.SELECTED_FOLDERS,
                        onClick = { onSelectScanMode(LocalScanMode.SELECTED_FOLDERS) },
                        label = { Text(s.selectedFolders) },
                    )
                }
                if (uiState.localScanMode == LocalScanMode.SELECTED_FOLDERS) {
                    if (uiState.selectedLocalFolders.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            uiState.selectedLocalFolders.forEach { folderUri ->
                                val label = Uri.decode(folderUri).substringAfterLast(':').ifBlank { s.folder }
                                InputChip(
                                    selected = true,
                                    onClick = { onRemoveLocalFolder(folderUri) },
                                    label = { Text(label) },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = s.remove,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    } else {
                        Text(s.noFoldersSelected, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onAddLocalFolder, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.add)
                        }
                        Button(
                            onClick = onScanLocalMedia,
                            enabled = uiState.selectedLocalFolders.isNotEmpty() && !uiState.localScanning,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(s.scan)
                        }
                    }
                }
            }
        }

        // App Downloads Folder
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(s.downloadFolderTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = uiState.downloadTreeUri?.let { Uri.decode(it).substringAfterLast(':') }
                        ?: s.downloadFolderDefault,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onPickDownloadFolder, modifier = Modifier.weight(1f)) {
                        Text(s.chooseFolder)
                    }
                    if (uiState.downloadTreeUri != null) {
                        OutlinedButton(onClick = onResetDownloadFolder) {
                            Text(s.defaultLabel)
                        }
                    }
                }
            }
        }

        // Local scanner filter
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(s.localFilterTitle, style = MaterialTheme.typography.titleMedium)
                Text(s.localFilterBody, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30, 60).forEach { sec ->
                        FilterChip(
                            selected = uiState.minLocalDurationSec == sec,
                            onClick = { onSetMinDurationSec(sec) },
                            label = { Text(if (sec == 0) s.everything else "${sec}s+") },
                        )
                    }
                }
            }
        }

        // GitHub Updater
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(s.updatesTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Auris v${BuildConfig.VERSION_NAME} • ${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                uiState.updateStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                uiState.updateDownloadProgress?.let { p ->
                    LinearProgressIndicator(
                        progress = { p.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !uiState.updateChecking && uiState.updateDownloadProgress == null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (uiState.updateChecking) s.checking else s.check)
                    }
                    when {
                        uiState.readyUpdateApkUri != null -> {
                            Button(onClick = onRetryInstallApk, modifier = Modifier.weight(1f)) {
                                Text(s.installApk)
                            }
                        }
                        uiState.availableUpdate != null -> {
                            Button(
                                onClick = onDownloadUpdate,
                                enabled = uiState.updateDownloadProgress == null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(s.downloadTag(uiState.availableUpdate.tagName))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
