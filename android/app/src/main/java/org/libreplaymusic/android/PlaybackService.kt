package org.libreplaymusic.android

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var librarySession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val dataSourceFactory = DataSource.Factory {
            val token = DriveSession.accessToken
                ?: throw IOException("Open Libre Play Music on your phone and connect Drive.")
            DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(mapOf("Authorization" to "Bearer $token"))
                .createDataSource()
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        librarySession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(activityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        val allowedPackages = setOf(
            packageName,
            "com.google.android.projection.gearhead",
            "com.google.android.apps.automotive.media"
        )
        return librarySession?.takeIf { controllerInfo.packageName in allowedPackages }
    }

    override fun onDestroy() {
        librarySession?.run {
            player.release()
            release()
        }
        ioExecutor.shutdown()
        librarySession = null
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(rootItem(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (parentId == ROOT_ID) {
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.of(libraryItem()), params)
                )
            }
            if (parentId != LIBRARY_ID) {
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.of(), params)
                )
            }
            if (DriveSession.accessToken == null) {
                val prompt = infoItem(
                    "connect-drive",
                    "Open Libre Play Music on your phone and connect Drive"
                )
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.of(prompt), params)
                )
            }

            val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            ioExecutor.execute {
                try {
                    val token = DriveSession.accessToken
                        ?: throw IOException("Connect Google Drive in the phone app first.")
                    val tracks = DriveRepository.listTracks(token)
                    DriveSession.connect(token, tracks)
                    val start = page.toLong() * pageSize
                    val items = if (page < 0 || pageSize <= 0 || start >= tracks.size) {
                        emptyList()
                    } else {
                        tracks.drop(start.toInt()).take(pageSize).map(::trackItem)
                    }
                    result.set(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
                } catch (error: Exception) {
                    if (DriveSession.accessToken == null && error is IOException) {
                        result.set(
                            LibraryResult.ofItemList(
                                ImmutableList.of(
                                    infoItem(
                                        "connect-drive",
                                        "Reconnect Drive in Libre Play Music on your phone"
                                    )
                                ),
                                params
                            )
                        )
                    } else {
                        result.setException(error)
                    }
                }
            }
            return result
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = when (mediaId) {
                ROOT_ID -> rootItem()
                LIBRARY_ID -> libraryItem()
                else -> DriveSession.tracks
                    .firstOrNull { trackMediaId(it.id) == mediaId }
                    ?.let(::trackItem)
            } ?: return Futures.immediateFailedFuture(
                IllegalArgumentException("Media item '$mediaId' is not in the current library.")
            )
            return Futures.immediateFuture(LibraryResult.ofItem(item, null))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            val resolved = mutableListOf<MediaItem>()
            for (requested in mediaItems) {
                val item = DriveSession.tracks
                    .firstOrNull { trackMediaId(it.id) == requested.mediaId }
                    ?.let(::trackItem)
                    ?: return Futures.immediateFailedFuture(
                        IllegalArgumentException(
                            "The requested track is unavailable. Reconnect Drive on your phone."
                        )
                    )
                resolved += item
            }
            return Futures.immediateFuture(resolved)
        }
    }

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(ROOT_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Libre Play Music")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun libraryItem(): MediaItem = MediaItem.Builder()
        .setMediaId(LIBRARY_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Your music")
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun trackItem(track: DriveTrack): MediaItem {
        val mediaUri = Uri.parse("https://www.googleapis.com/drive/v3/files/${Uri.encode(track.id)}")
            .buildUpon()
            .appendQueryParameter("alt", "media")
            .build()
        return MediaItem.Builder()
            .setMediaId(trackMediaId(track.id))
            .setUri(mediaUri)
            .setMimeType(track.mimeType)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()
    }

    private fun infoItem(id: String, title: String): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(false)
                .setIsPlayable(false)
                .build()
        )
        .build()

    private fun trackMediaId(id: String): String = "$TRACK_PREFIX$id"

    private companion object {
        const val ROOT_ID = "libreplaymusic-root"
        const val LIBRARY_ID = "libreplaymusic-library"
        const val TRACK_PREFIX = "drive-track:"
    }
}
