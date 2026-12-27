package org.libreplaymusic.android

data class DriveTrack(
    val id: String,
    val title: String,
    val artist: String,
    val mimeType: String
)

object DriveSession {
    @Volatile
    var accessToken: String? = null
        private set

    @Volatile
    var tracks: List<DriveTrack> = emptyList()
        private set

    fun connect(token: String, library: List<DriveTrack>) {
        accessToken = token
        tracks = library
    }

    fun disconnect() {
        accessToken = null
        tracks = emptyList()
    }
}
