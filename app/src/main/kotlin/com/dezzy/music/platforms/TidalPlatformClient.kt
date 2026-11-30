/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Cliente de cuenta y biblioteca para Tidal (`api.tidal.com/v1`).
 * Usa el token Bearer de sesión capturado dentro del WebView (cifrado por
 * SessionCrypto, sin almacenar cookies ni tokens sin cifrar en disco).
 */
object TidalPlatformClient : ExternalPlatformClient {
    override val platform = ExternalPlatform.TIDAL

    private const val API_BASE = "https://api.tidal.com/v1"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    data class VerifiedTidalProfile(
        val credentials: ExternalSessionCredentials,
        val username: String,
        val avatarUrl: String?,
    )

    suspend fun verifyBearerSession(accessToken: String): Result<VerifiedTidalProfile> = runCatching {
        withContext(Dispatchers.IO) {
            val token = accessToken.trim().removePrefix("Bearer ").trim()
            require(token.isNotEmpty()) { "Token de sesión de Tidal vacío" }

            val session = getAuthedJson("$API_BASE/sessions", token)
                ?: error("No se pudo validar la sesión de Tidal")
            val userId = session.optLong("userId", 0L)
            require(userId > 0L) { "Sesión de Tidal sin usuario activo" }
            val cc = session.optString("countryCode", "US").ifBlank { "US" }
            val userObj = getAuthedJson("$API_BASE/users/$userId?countryCode=$cc", token)
            parseSessionAndUser(token, session, userObj)
        }
    }

    internal fun parseSessionAndUser(
        accessToken: String,
        session: JSONObject,
        userObj: JSONObject?,
    ): VerifiedTidalProfile {
        val token = accessToken.trim().removePrefix("Bearer ").trim()
        require(token.isNotEmpty()) { "Token de sesión de Tidal vacío" }
        val userId = session.optLong("userId", 0L)
        require(userId > 0L) { "Sesión de Tidal sin usuario activo" }
        val cc = session.optString("countryCode", "US").ifBlank { "US" }

        val username = userObj?.optString("nickname", "")?.takeIf { it.isNotBlank() }
            ?: userObj?.optString("username", "")?.takeIf { it.isNotBlank() }
            ?: session.optString("username", "").takeIf { it.isNotBlank() }
            ?: "Tidal #$userId"
        val picId = userObj?.optString("picture", "")?.takeIf { it.isNotBlank() }
        val avatar = picId?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/480x480.jpg" }

        return VerifiedTidalProfile(
            credentials = ExternalSessionCredentials(
                primaryToken = token,
                userId = userId.toString(),
                countryCode = cc,
            ),
            username = username,
            avatarUrl = avatar,
        )
    }

    override suspend fun fetchLibrary(creds: ExternalSessionCredentials): Result<RemoteLibrarySnapshot> =
        runCatching {
            withContext(Dispatchers.IO) {
                val verified = verifyBearerSession(creds.primaryToken).getOrThrow()
                val token = verified.credentials.primaryToken
                val userId = verified.credentials.userId
                val cc = verified.credentials.countryCode

                val likedTracks = fetchFavoriteTracks(userId, cc, token)
                val playlists = fetchUserPlaylists(userId, cc, token)

                RemoteLibrarySnapshot(
                    userId = userId,
                    username = verified.username,
                    avatarUrl = verified.avatarUrl,
                    likedTracks = likedTracks,
                    playlists = playlists,
                )
            }
        }

    private fun fetchFavoriteTracks(userId: String, cc: String, token: String): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        val limit = 100
        while (offset < 1000) {
            val json = getAuthedJson(
                "$API_BASE/users/$userId/favorites/tracks?countryCode=$cc&limit=$limit&offset=$offset",
                token,
            ) ?: break
            val items = json.optJSONArray("items") ?: break
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val itemWrapper = items.optJSONObject(i) ?: continue
                val trackObj = itemWrapper.optJSONObject("item") ?: itemWrapper
                parseTrack(trackObj)?.let { out += it }
            }
            val total = json.optInt("totalNumberOfItems", out.size)
            offset += items.length()
            if (items.length() < limit || offset >= total) break
        }
        return out
    }

    private fun fetchUserPlaylists(userId: String, cc: String, token: String): List<RemotePlaylist> {
        val playlists = ArrayList<RemotePlaylist>()
        var offset = 0
        val limit = 50
        while (offset < 250) {
            val json = getAuthedJson(
                "$API_BASE/users/$userId/playlists?countryCode=$cc&limit=$limit&offset=$offset",
                token,
            ) ?: break
            val items = json.optJSONArray("items") ?: break
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val pl = items.optJSONObject(i) ?: continue
                val uuid = pl.optString("uuid", "").trim().ifBlank { continue }
                val title = pl.optString("title", "").trim().ifBlank { continue }
                val imgId = pl.optString("squareImage", "").takeIf { it.isNotBlank() }
                    ?: pl.optString("image", "").takeIf { it.isNotBlank() }
                val cover = imgId?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/640x640.jpg" }
                val tracks = fetchPlaylistTracks(uuid, cc, token)
                if (tracks.isNotEmpty()) {
                    playlists += RemotePlaylist(id = uuid, name = title, thumbnailUrl = cover, tracks = tracks)
                }
            }
            val total = json.optInt("totalNumberOfItems", playlists.size)
            offset += items.length()
            if (items.length() < limit || offset >= total) break
        }
        return playlists
    }

    private fun fetchPlaylistTracks(uuid: String, cc: String, token: String): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>()
        var offset = 0
        val limit = 100
        while (offset < 1000) {
            val json = getAuthedJson(
                "$API_BASE/playlists/$uuid/items?countryCode=$cc&limit=$limit&offset=$offset",
                token,
            ) ?: break
            val items = json.optJSONArray("items") ?: break
            if (items.length() == 0) break
            for (i in 0 until items.length()) {
                val wrapper = items.optJSONObject(i) ?: continue
                val trackObj = wrapper.optJSONObject("item") ?: wrapper
                parseTrack(trackObj)?.let { out += it }
            }
            val total = json.optInt("totalNumberOfItems", out.size)
            offset += items.length()
            if (items.length() < limit || offset >= total) break
        }
        return out
    }

    internal fun parseTrack(obj: JSONObject?): RemoteTrack? {
        if (obj == null) return null
        val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString()
            ?: obj.optString("id", "").takeIf { it.isNotBlank() }
            ?: return null
        val title = obj.optString("title", "").trim().ifBlank { return null }
        val artist = obj.optJSONObject("artist")?.optString("name", "")?.trim()
            ?: obj.optJSONArray("artists")?.optJSONObject(0)?.optString("name", "")?.trim()
            ?: ""
        val album = obj.optJSONObject("album")
        val coverId = album?.optString("cover", "")?.takeIf { it.isNotBlank() }
        val thumb = coverId?.let { "https://resources.tidal.com/images/${it.replace('-', '/')}/640x640.jpg" }
        val durationMs = obj.optInt("duration", 0).coerceAtLeast(0) * 1000
        return RemoteTrack(
            remoteId = id,
            title = title,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = thumb,
            albumTitle = album?.optString("title", "")?.takeIf { it.isNotBlank() },
            explicit = obj.optBoolean("explicit", false),
            isrc = obj.optString("isrc", "").takeIf { it.isNotBlank() },
        )
    }

    private fun getAuthedJson(url: String, token: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }
    }.onFailure {
        Timber.w(it, "Tidal API request error")
    }.getOrNull()
}
