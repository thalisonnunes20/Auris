package com.thalison.auris.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.thalison.auris.AurisApplication
import com.thalison.auris.MainActivity

class AurisPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(HTTP_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        activeExoPlayer = exoPlayer

        val playerController = (application as AurisApplication).playerController
        val player = object : ForwardingPlayer(exoPlayer) {
            private fun hasQueue(): Boolean = playerController.state.value.queue.size > 1

            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                return if (hasQueue()) {
                    base.buildUpon()
                        .add(COMMAND_SEEK_TO_NEXT)
                        .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .add(COMMAND_SEEK_TO_PREVIOUS)
                        .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .build()
                } else {
                    base
                }
            }

            override fun isCommandAvailable(command: Int): Boolean {
                if (hasQueue() && (
                        command == COMMAND_SEEK_TO_NEXT ||
                            command == COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                            command == COMMAND_SEEK_TO_PREVIOUS ||
                            command == COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                        )
                ) {
                    return true
                }
                return super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean = hasQueue() || super.hasNextMediaItem()

            override fun hasPreviousMediaItem(): Boolean = hasQueue() || super.hasPreviousMediaItem()

            override fun seekToNext() {
                if (hasQueue()) playerController.skipNext() else super.seekToNext()
            }

            override fun seekToNextMediaItem() {
                if (hasQueue()) playerController.skipNext() else super.seekToNextMediaItem()
            }

            override fun seekToPrevious() {
                if (hasQueue()) playerController.skipPrevious() else super.seekToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                if (hasQueue()) playerController.skipPrevious() else super.seekToPreviousMediaItem()
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_PLAYER, true)
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        activeExoPlayer = null
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "com.thalison.auris.OPEN_PLAYER"
        private const val HTTP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        @Volatile
        private var activeExoPlayer: ExoPlayer? = null

        fun attachVideoTextureView(textureView: android.view.TextureView?) {
            activeExoPlayer?.setVideoTextureView(textureView)
        }
    }
}
