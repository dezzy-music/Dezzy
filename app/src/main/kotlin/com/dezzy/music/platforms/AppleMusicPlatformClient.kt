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
 * Cliente de cuenta y biblioteca para Apple Music (`amp-api.music.apple.com`).
 * Utiliza `media-user-token` y el JWT de MusicKit capturados en WebView (ambos
 * cifrados con Android KeyStore mediante SessionCrypto, sin exponer cookies).
 */
object AppleMusicPlatformClient : ExternalPlatformClient {
    override val platform = ExternalPlatform.APPLE_MUSIC

    private const val AMP_API = "https://amp-api.music.apple.com"
    private const val WEB_HOME = "https://music.apple.com"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @Volatile
    private var cachedDeveloperJwt: String = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    data class VerifiedAppleMusicProfile(
        val credentials: ExternalSessionCredentials,
        val username: String,
    )

    suspend fun verifySession(
        mediaUserToken: String,
        hintDeveloperToken: String = "",
    ): Result<VerifiedAppleMusicProfile> = runCatching {
        withContext(Dispatchers.IO) {
            val userToken = mediaUserToken.trim()
            require(userToken.isNotEmpty()) { "Token de usuario de Apple Music vacío" }

            val devToken = hintDeveloperToken.takeIf { it.isNotBlank() } ?: resolveDeveloperJwt()
            require(devToken.isNotBlank()) { "No se pudo obtener el token público de MusicKit" }

            val sf = getAmpJson(
                url = "$AMP_API/v1/me/storefront",
                devToken = devToken,
                mediaUserToken = userToken,
            ) ?: error("Apple Music no validó la sesión (¿inicio incompleto?)")

            parseStorefrontProfile(userToken, devToken, sf)
        }
    }

    internal fun parseStorefrontProfile(
        mediaUserToken: String,
        developerToken: String,
        sf: JSONObject,
    ): VerifiedAppleMusicProfile {
        val userToken = mediaUserToken.trim()
        require(userToken.isNotEmpty()) { "Token de usuario de Apple Music vacío" }
        require(developerToken.isNotBlank()) { "Token de MusicKit vacío" }

        val sfObj = sf.optJSONArray("data")?.optJSONObject(0)
            ?: error("Respuesta de storefront de Apple Music vacía")
        val cc = sfObj.optString("id", "us").uppercase().ifBlank { "US" }
        val storeName = sfObj.optJSONObject("attributes")?.optString("name", "")?.trim().orEmpty()

        return VerifiedAppleMusicProfile(
            credentials = ExternalSessionCredentials(
                primaryToken = userToken,
                secondaryToken = developerToken,
                userId = "apple_$cc",
                countryCode = cc,
            ),
            username = if (storeName.isNotBlank()) "Apple Music ($storeName)" else "Apple Music",
        )
    }

    override suspend fun fetchLibrary(creds: ExternalSessionCredentials): Result<RemoteLibrarySnapshot> =
        runCatching {
            withContext(Dispatchers.IO) {
                val userToken = creds.primaryToken
                val devToken = creds.secondaryToken.takeIf { it.isNotBlank() } ?: resolveDeveloperJwt()
                val verified = verifySession(userToken, devToken).getOrThrow()
                val activeDev = verified.credentials.secondaryToken

                val likedTracks = fetchLibrarySongs(activeDev, userToken)
                val playlists = fetchLibraryPlaylists(activeDev, userToken)

                RemoteLibrarySnapshot(
                    userId = verified.credentials.userId,
                    username = verified.username,
                    avatarUrl = null,
                    likedTracks = likedTracks,
                    playlists = playlists,
                )
            }
        }

    private fun fetchLibrarySongs(devToken: String, userToken: String): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>()
        var nextPath: String? = "/v1/me/library/songs?limit=100"
        var pages = 0
        while (nextPath != null && pages < 10) {
            pages++
            val url = if (nextPath.startsWith("http")) nextPath else "$AMP_API$nextPath"
            val json = getAmpJson(url, devToken, userToken) ?: break
            out += parseTracks(json.optJSONArray("data"))
            nextPath = json.optString("next", "").takeIf { it.isNotBlank() }
        }
        return out
    }

    private fun fetchLibraryPlaylists(devToken: String, userToken: String): List<RemotePlaylist> {
        val playlists = ArrayList<RemotePlaylist>()
        var nextPath: String? = "/v1/me/library/playlists?limit=100"
        var pages = 0
        while (nextPath != null && pages < 5) {
            pages++
            val url = if (nextPath.startsWith("http")) nextPath else "$AMP_API$nextPath"
            val json = getAmpJson(url, devToken, userToken) ?: break
            val data = json.optJSONArray("data") ?: break
            for (i in 0 until data.length()) {
                val pl = data.optJSONObject(i) ?: continue
                val id = pl.optString("id", "").trim().ifBlank { continue }
                val attr = pl.optJSONObject("attributes") ?: continue
                val name = attr.optString("name", "").trim().ifBlank { continue }
                val cover = formatArtwork(attr.optJSONObject("artwork")?.optString("url", ""))
                val tracks = fetchPlaylistTracks(id, devToken, userToken)
                if (tracks.isNotEmpty()) {
                    playlists += RemotePlaylist(id = id, name = name, thumbnailUrl = cover, tracks = tracks)
                }
            }
            nextPath = json.optString("next", "").takeIf { it.isNotBlank() }
        }
        return playlists
    }

    private fun fetchPlaylistTracks(playlistId: String, devToken: String, userToken: String): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>()
        var nextPath: String? = "/v1/me/library/playlists/$playlistId/tracks?limit=100"
        var pages = 0
        while (nextPath != null && pages < 10) {
            pages++
            val url = if (nextPath.startsWith("http")) nextPath else "$AMP_API$nextPath"
            val json = getAmpJson(url, devToken, userToken) ?: break
            out += parseTracks(json.optJSONArray("data"))
            nextPath = json.optString("next", "").takeIf { it.isNotBlank() }
        }
        return out
    }

    internal fun parseTracks(array: JSONArray?): List<RemoteTrack> {
        if (array == null) return emptyList()
        val out = ArrayList<RemoteTrack>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim().ifBlank { continue }
            val attr = item.optJSONObject("attributes") ?: continue
            val title = attr.optString("name", "").trim().ifBlank { continue }
            val artist = attr.optString("artistName", "").trim()
            val album = attr.optString("albumName", "").trim().takeIf { it.isNotBlank() }
            val durationMs = attr.optInt("durationInMillis", 0).coerceAtLeast(0)
            val cover = formatArtwork(attr.optJSONObject("artwork")?.optString("url", ""))
            val explicit = attr.optString("contentRating", "").equals("explicit", ignoreCase = true)
            val catalogId = attr.optJSONObject("playParams")?.optString("catalogId", "")
                ?.takeIf { it.isNotBlank() } ?: id
            out += RemoteTrack(
                remoteId = catalogId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                thumbnailUrl = cover,
                albumTitle = album,
                explicit = explicit,
            )
        }
        return out
    }

    private fun formatArtwork(template: String?): String? {
        val clean = template?.trim().orEmpty()
        if (clean.isBlank()) return null
        return clean.replace("{w}", "500").replace("{h}", "500")
    }

    internal fun extractDeveloperJwtFromText(text: String): String? {
        val jwtRegex = Regex("""eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
        return jwtRegex.find(text)?.value
    }

    private fun resolveDeveloperJwt(): String {
        cachedDeveloperJwt.takeIf { it.isNotBlank() }?.let { return it }
        val scriptRegex = Regex("""src="(/assets/index[^"]*\.js)"""")
        runCatching {
            val html = getPlainString(WEB_HOME).orEmpty()
            extractDeveloperJwtFromText(html)?.let {
                cachedDeveloperJwt = it
                return cachedDeveloperJwt
            }
            val scripts = scriptRegex.findAll(html).map { "$WEB_HOME${it.groupValues[1]}" }.toList()
            for (scriptUrl in scripts.take(4)) {
                val js = getPlainString(scriptUrl).orEmpty()
                extractDeveloperJwtFromText(js)?.let {
                    cachedDeveloperJwt = it
                    return cachedDeveloperJwt
                }
            }
        }.onFailure {
            Timber.w(it, "Apple Music developer JWT lookup failed")
        }
        return cachedDeveloperJwt
    }

    private fun getPlainString(url: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun getAmpJson(url: String, devToken: String, mediaUserToken: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Authorization", "Bearer $devToken")
            .header("Media-User-Token", mediaUserToken)
            .header("Origin", WEB_HOME)
            .header("Referer", "$WEB_HOME/")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }
    }.getOrNull()
}
