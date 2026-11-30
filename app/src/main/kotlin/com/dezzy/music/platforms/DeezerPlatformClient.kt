/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Cliente de cuenta y biblioteca de Deezer usando la sesión `arl` cifrada
 * (sin almacenar cookies en texto plano ni requerir copia manual de tokens).
 */
object DeezerPlatformClient : ExternalPlatformClient {
    override val platform = ExternalPlatform.DEEZER

    private const val GW_URL = "https://www.deezer.com/ajax/gw-light.php"
    private const val PUBLIC_API = "https://api.deezer.com"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    data class VerifiedDeezerProfile(
        val credentials: ExternalSessionCredentials,
        val username: String,
        val avatarUrl: String?,
    )

    suspend fun verifyArlSession(arl: String): Result<VerifiedDeezerProfile> = runCatching {
        withContext(Dispatchers.IO) {
            val cleanArl = arl.trim()
            require(cleanArl.isNotEmpty()) { "Sesión de Deezer vacía" }
            val userData = callGw(method = "deezer.getUserData", arl = cleanArl, apiToken = "")
            parseGwUserProfile(cleanArl, userData)
        }
    }

    internal fun parseGwUserProfile(arl: String, userData: JSONObject): VerifiedDeezerProfile {
        val cleanArl = arl.trim()
        require(cleanArl.isNotEmpty()) { "Sesión de Deezer vacía" }
        val results = userData.optJSONObject("results")
            ?: error("Respuesta inválida de Deezer")
        val user = results.optJSONObject("USER")
            ?: error("No se detectó sesión activa de Deezer")
        val userId = user.optLong("USER_ID", 0L)
        require(userId > 0L) { "Inicia sesión en Deezer para continuar" }

        val apiToken = results.optString("checkForm", "")
        val username = user.optString("BLOG_NAME", "").ifBlank { "Deezer #$userId" }
        val picMd5 = user.optString("USER_PICTURE", "")
        val avatarUrl = if (picMd5.isNotBlank()) {
            "https://e-cdns-images.dzcdn.net/images/user/$picMd5/250x250-000000-80-0-0.jpg"
        } else {
            null
        }

        return VerifiedDeezerProfile(
            credentials = ExternalSessionCredentials(
                primaryToken = cleanArl,
                secondaryToken = apiToken,
                userId = userId.toString(),
            ),
            username = username,
            avatarUrl = avatarUrl,
        )
    }

    override suspend fun fetchLibrary(creds: ExternalSessionCredentials): Result<RemoteLibrarySnapshot> =
        runCatching {
            withContext(Dispatchers.IO) {
                val arl = creds.primaryToken
                val verified = verifyArlSession(arl).getOrThrow()
                val apiToken = verified.credentials.secondaryToken
                val userId = verified.credentials.userId

                // 1. Pistas favoritas ("Canciones que me gustan")
                val likedTracks = fetchFavoriteTracks(arl = arl, apiToken = apiToken, userId = userId)

                // 2. Playlists del usuario (privadas + públicas vía gateway + api pública fallback)
                val playlists = fetchUserPlaylists(arl = arl, apiToken = apiToken, userId = userId)

                RemoteLibrarySnapshot(
                    userId = userId,
                    username = verified.username,
                    avatarUrl = verified.avatarUrl,
                    likedTracks = likedTracks,
                    playlists = playlists,
                )
            }
        }

    private fun fetchFavoriteTracks(
        arl: String,
        apiToken: String,
        userId: String,
    ): List<RemoteTrack> {
        val gwTracks = runCatching {
            val payload = JSONObject().apply {
                put("user_id", userId.toLongOrNull() ?: 0L)
                put("tab", "loved")
                put("nb", 1000)
                put("start", 0)
            }
            val resp = callGw(
                method = "favorite_song.getList",
                arl = arl,
                apiToken = apiToken,
                bodyJson = payload,
            )
            val data = resp.optJSONObject("results")?.optJSONArray("data")
            parseGwSongs(data)
        }.getOrNull().orEmpty()

        if (gwTracks.isNotEmpty()) return gwTracks

        // Respaldo: Loved tracks públicas desde api.deezer.com
        val out = ArrayList<RemoteTrack>()
        var nextUrl: String? = "$PUBLIC_API/user/$userId/tracks?limit=100"
        var pages = 0
        while (nextUrl != null && pages < 10) {
            pages++
            val json = getPublicJson(nextUrl) ?: break
            val data = json.optJSONArray("data") ?: break
            out += parsePublicTracks(data)
            nextUrl = json.optString("next", "").takeIf { it.isNotBlank() }
        }
        return out
    }

    private fun fetchUserPlaylists(
        arl: String,
        apiToken: String,
        userId: String,
    ): List<RemotePlaylist> {
        val summaries = ArrayList<Triple<String, String, String?>>()
        val profileResp = runCatching {
            val payload = JSONObject().apply {
                put("user_id", userId.toLongOrNull() ?: 0L)
                put("tab", "playlists")
                put("nb", 100)
            }
            callGw(method = "deezer.pageProfile", arl = arl, apiToken = apiToken, bodyJson = payload)
        }.getOrNull()

        val gwData = profileResp
            ?.optJSONObject("results")
            ?.optJSONObject("TAB")
            ?.optJSONObject("playlists")
            ?.optJSONArray("data")

        if (gwData != null) {
            summaries += parseGwPlaylistsSummary(profileResp)
        } else {
            val publicJson = getPublicJson("$PUBLIC_API/user/$userId/playlists?limit=50")
            summaries += parsePublicPlaylistsSummary(publicJson)
        }

        val playlists = ArrayList<RemotePlaylist>(summaries.size)
        for ((pid, title, cover) in summaries) {
            val tracks = fetchPlaylistTracks(pid, arl, apiToken)
            if (tracks.isNotEmpty()) {
                playlists += RemotePlaylist(id = pid, name = title, thumbnailUrl = cover, tracks = tracks)
            }
        }
        return playlists
    }

    private fun fetchPlaylistTracks(playlistId: String, arl: String, apiToken: String): List<RemoteTrack> {
        val gwTracks = runCatching {
            val payload = JSONObject().apply {
                put("playlist_id", playlistId)
                put("start", 0)
                put("nb", 1000)
            }
            val resp = callGw(
                method = "playlist.getSongs",
                arl = arl,
                apiToken = apiToken,
                bodyJson = payload,
            )
            parseGwSongs(resp.optJSONObject("results")?.optJSONArray("data"))
        }.getOrNull().orEmpty()

        if (gwTracks.isNotEmpty()) return gwTracks

        val out = ArrayList<RemoteTrack>()
        var nextUrl: String? = "$PUBLIC_API/playlist/$playlistId/tracks?limit=100"
        var pages = 0
        while (nextUrl != null && pages < 10) {
            pages++
            val json = getPublicJson(nextUrl) ?: break
            val data = json.optJSONArray("data") ?: break
            out += parsePublicTracks(data)
            nextUrl = json.optString("next", "").takeIf { it.isNotBlank() }
        }
        return out
    }

    internal fun parseGwPlaylistsSummary(profileResp: JSONObject?): List<Triple<String, String, String?>> {
        val gwData = profileResp
            ?.optJSONObject("results")
            ?.optJSONObject("TAB")
            ?.optJSONObject("playlists")
            ?.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Triple<String, String, String?>>(gwData.length())
        for (i in 0 until gwData.length()) {
            val item = gwData.optJSONObject(i) ?: continue
            val pid = item.optString("PLAYLIST_ID", "")
            val title = item.optString("TITLE", "").trim()
            if (pid.isBlank() || title.isBlank()) continue
            if (item.optInt("STATUS", 0) == 4) continue // Loved playlist handled separately
            val pic = item.optString("PLAYLIST_PICTURE", "")
            val picType = item.optString("PICTURE_TYPE", "playlist")
            val cover = if (pic.isNotBlank()) {
                "https://e-cdns-images.dzcdn.net/images/$picType/$pic/500x500-000000-80-0-0.jpg"
            } else {
                null
            }
            out += Triple(pid, title, cover)
        }
        return out
    }

    internal fun parsePublicPlaylistsSummary(publicJson: JSONObject?): List<Triple<String, String, String?>> {
        val data = publicJson?.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Triple<String, String, String?>>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            if (item.optBoolean("is_loved_track", false)) continue
            val pid = item.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val title = item.optString("title", "").trim().ifBlank { continue }
            val cover = item.optString("picture_big", "").takeIf { it.isNotBlank() }
                ?: item.optString("picture_medium", "").takeIf { it.isNotBlank() }
            out += Triple(pid, title, cover)
        }
        return out
    }

    internal fun parseGwSongs(array: JSONArray?): List<RemoteTrack> {
        if (array == null) return emptyList()
        val out = ArrayList<RemoteTrack>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optString("SNG_ID", "").ifBlank { continue }
            val title = o.optString("SNG_TITLE", "").trim().ifBlank { continue }
            val artist = o.optString("ART_NAME", "").trim()
            val durationMs = o.optInt("DURATION", 0) * 1000
            val md5 = o.optString("ALB_PICTURE", "")
            val thumb = if (md5.isNotBlank()) {
                "https://e-cdns-images.dzcdn.net/images/cover/$md5/500x500-000000-80-0-0.jpg"
            } else {
                null
            }
            out += RemoteTrack(
                remoteId = id,
                title = title,
                artist = artist,
                durationMs = durationMs,
                thumbnailUrl = thumb,
                albumTitle = o.optString("ALB_TITLE", "").takeIf { it.isNotBlank() },
                explicit = o.optInt("EXPLICIT_LYRICS", 0) > 0,
                isrc = o.optString("ISRC", "").takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    internal fun parsePublicTracks(array: JSONArray): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val title = o.optString("title", "").trim().ifBlank { continue }
            val artist = o.optJSONObject("artist")?.optString("name", "")?.trim().orEmpty()
            val album = o.optJSONObject("album")
            val thumb = album?.optString("cover_big", "")?.takeIf { it.isNotBlank() }
                ?: album?.optString("cover_medium", "")?.takeIf { it.isNotBlank() }
            out += RemoteTrack(
                remoteId = id,
                title = title,
                artist = artist,
                durationMs = o.optInt("duration", 0) * 1000,
                thumbnailUrl = thumb,
                albumTitle = album?.optString("title", "")?.takeIf { it.isNotBlank() },
                explicit = o.optBoolean("explicit_lyrics", false),
                isrc = o.optString("isrc", "").takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    private fun callGw(
        method: String,
        arl: String,
        apiToken: String,
        bodyJson: JSONObject = JSONObject(),
    ): JSONObject {
        val url = "$GW_URL?method=$method&input=3&api_version=1.0&api_token=$apiToken"
        val reqBody = bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(url)
            .post(reqBody)
            .header("User-Agent", UA)
            .header("Cookie", "arl=$arl")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful || raw.isBlank()) {
                error("Deezer HTTP ${resp.code}")
            }
            return JSONObject(raw)
        }
    }

    private fun getPublicJson(url: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }
    }.onFailure {
        Timber.w(it, "Deezer public API error")
    }.getOrNull()
}
