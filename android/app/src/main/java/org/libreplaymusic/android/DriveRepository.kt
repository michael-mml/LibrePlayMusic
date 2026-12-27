package org.libreplaymusic.android

import android.net.Uri
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal object DriveRepository {
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val FOLDER_MIME = "application/vnd.google-apps.folder"
    private const val CURRENT_FOLDER = "Libre Play Music"
    private const val LEGACY_FOLDER = "EchoDrive Music"

    fun listTracks(accessToken: String): List<DriveTrack> {
        val folderId = findMusicFolder(accessToken)
        val tracks = mutableListOf<DriveTrack>()
        var pageToken: String? = null

        do {
            val query = "'${escapeQuery(folderId)}' in parents and trashed=false"
            val page = request(
                accessToken,
                buildUrl(
                    "/files",
                    mapOf(
                        "q" to query,
                        "fields" to "nextPageToken,files(id,name,mimeType,appProperties)",
                        "pageSize" to "100",
                        "orderBy" to "name",
                        "pageToken" to pageToken
                    )
                )
            )
            val files = page.optJSONArray("files")
            if (files != null) {
                for (index in 0 until files.length()) {
                    val file = files.getJSONObject(index)
                    val mimeType = file.optString("mimeType")
                    if (!mimeType.startsWith("audio/")) continue

                    val name = file.optString("name", "Untitled")
                    val baseName = name.substringBeforeLast('.', name)
                    val split = ARTIST_TITLE_REGEX.find(baseName)
                    val appProperties = file.optJSONObject("appProperties")
                    tracks += DriveTrack(
                        id = file.getString("id"),
                        title = appProperties?.optString("title")
                            ?.takeUnless { it.isBlank() || it == "null" }
                            ?: split?.groupValues?.get(2)
                            ?: baseName,
                        artist = appProperties?.optString("artist")
                            ?.takeUnless { it.isBlank() || it == "null" }
                            ?: split?.groupValues?.get(1)
                            ?: "Unknown artist",
                        mimeType = mimeType
                    )
                }
            }
            pageToken = page.optString("nextPageToken").takeIf(String::isNotBlank)
        } while (pageToken != null)

        return tracks.sortedBy { it.title.lowercase() }
    }

    private fun findMusicFolder(accessToken: String): String {
        findFolder(accessToken, CURRENT_FOLDER)?.let { return it }
        findFolder(accessToken, LEGACY_FOLDER)?.let { return it }

        val body = JSONObject()
            .put("name", CURRENT_FOLDER)
            .put("mimeType", FOLDER_MIME)
            .toString()
        val result = request(
            accessToken,
            URL("$API/files?fields=id"),
            method = "POST",
            body = body
        )
        return result.getString("id")
    }

    private fun findFolder(accessToken: String, name: String): String? {
        val query = "name='${escapeQuery(name)}' and mimeType='$FOLDER_MIME' and trashed=false"
        val result = request(
            accessToken,
            buildUrl(
                "/files",
                mapOf("q" to query, "fields" to "files(id)", "pageSize" to "100")
            )
        )
        return result.optJSONArray("files")
            ?.takeIf { it.length() > 0 }
            ?.getJSONObject(0)
            ?.optString("id")
            ?.takeIf(String::isNotBlank)
    }

    private fun request(
        accessToken: String,
        url: URL,
        method: String = "GET",
        body: String? = null
    ): JSONObject {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                if (status == HttpURLConnection.HTTP_UNAUTHORIZED) DriveSession.disconnect()
                val message = try {
                    JSONObject(response).getJSONObject("error").optString("message")
                } catch (_: JSONException) {
                    ""
                }
                throw IOException(
                    message.ifBlank { "Google Drive request failed (HTTP $status)." }
                )
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildUrl(path: String, parameters: Map<String, String?>): URL {
        val builder = Uri.parse("$API$path").buildUpon()
        parameters.forEach { (name, value) ->
            if (value != null) builder.appendQueryParameter(name, value)
        }
        return URL(builder.build().toString())
    }

    private fun escapeQuery(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")

    private val ARTIST_TITLE_REGEX = Regex("^(.+?)\\s+[-–—]\\s+(.+)$")
}
