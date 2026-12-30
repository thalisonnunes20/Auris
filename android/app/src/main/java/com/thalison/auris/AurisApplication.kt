package com.thalison.auris

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.thalison.auris.artwork.TrackArtworkResolver
import com.thalison.auris.catalog.CatalogClient
import com.thalison.auris.data.storage.AurisPreferences
import com.thalison.auris.data.storage.DownloadsRepository
import com.thalison.auris.data.storage.LibraryRepository
import com.thalison.auris.download.TrackDownloader
import com.thalison.auris.player.PlayerController
import com.thalison.auris.scanner.LocalAudioScanner
import com.thalison.auris.server.AurisServerClient
import com.thalison.auris.spotify.SpotifyManager
import com.thalison.auris.updater.GitHubUpdater
import com.thalison.auris.youtube.YouTubeAudioResolver
import com.thalison.auris.youtube.YouTubeMusicClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AurisApplication : Application(), SingletonImageLoader.Factory {
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var prefs: AurisPreferences
        private set
    lateinit var downloadsRepo: DownloadsRepository
        private set
    lateinit var libraryRepo: LibraryRepository
        private set
    lateinit var artworkResolver: TrackArtworkResolver
        private set
    lateinit var catalogClient: CatalogClient
        private set
    lateinit var ytResolver: YouTubeAudioResolver
        private set
    lateinit var ytMusicClient: YouTubeMusicClient
        private set
    lateinit var serverClient: AurisServerClient
        private set
    lateinit var downloader: TrackDownloader
        private set
    lateinit var localScanner: LocalAudioScanner
        private set
    lateinit var spotifyManager: SpotifyManager
        private set
    lateinit var updater: GitHubUpdater
        private set
    lateinit var playerController: PlayerController
        private set

    override fun onCreate() {
        super.onCreate()
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        prefs = AurisPreferences(this)
        downloadsRepo = DownloadsRepository(this)
        libraryRepo = LibraryRepository(this)
        artworkResolver = TrackArtworkResolver(okHttpClient, libraryRepo)
        catalogClient = CatalogClient(okHttpClient)
        ytResolver = YouTubeAudioResolver(okHttpClient) { prefs.buildYouTubeCookieHeader() }
        ytMusicClient = YouTubeMusicClient(okHttpClient) { prefs.buildYouTubeCookieHeader() }
        serverClient = AurisServerClient(okHttpClient)
        downloader = TrackDownloader(
            context = this,
            okHttpClient = okHttpClient,
            prefs = prefs,
            downloadsRepo = downloadsRepo,
            ytResolver = ytResolver,
            serverClient = serverClient,
            artworkResolver = artworkResolver,
        )
        localScanner = LocalAudioScanner(this, prefs)
        spotifyManager = SpotifyManager(okHttpClient, prefs)
        updater = GitHubUpdater(okHttpClient)
        playerController = PlayerController(
            context = this,
            prefs = prefs,
            downloadsRepo = downloadsRepo,
            serverClient = serverClient,
            ytResolver = ytResolver,
            artworkResolver = artworkResolver,
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(50L * 1024 * 1024)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
}
