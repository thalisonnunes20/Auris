package com.thalison.auris

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.thalison.auris.player.AurisPlaybackService
import com.thalison.auris.spotify.SpotifyManager
import com.thalison.auris.ui.AurisApp
import com.thalison.auris.ui.AurisViewModel
import com.thalison.auris.ui.theme.AurisTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AurisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            AurisTheme {
                AurisApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLocalIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(AurisPlaybackService.EXTRA_OPEN_PLAYER, false)) {
            intent.removeExtra(AurisPlaybackService.EXTRA_OPEN_PLAYER)
            viewModel.requestOpenFullPlayer()
        }
        val data = intent.data ?: return
        if (data.toString().startsWith(SpotifyManager.REDIRECT_URI)) {
            viewModel.handleSpotifyCallback(data)
        }
    }
}
