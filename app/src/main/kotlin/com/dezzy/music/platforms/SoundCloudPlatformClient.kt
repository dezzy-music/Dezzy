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
 * Cliente de cuenta y biblioteca para SoundCloud (`api-v2.soundcloud.com`).
 * Usa el `oauth_token` capturado dentro del WebView (cifrado por SessionCrypto)
 * junto con un `client_id` público resuelto dinámicamente desde la web.
 */
object SoundCloudPlatformClient : ExternalPlatformClient {
    override val platform = ExternalPlatform.SOUNDCLOUD

    private const val API_V2 = "https://api-v2.soundcloud.com"
    private const val WEB_HOME = "https://soundcloud.com"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    @Volatile
    private var cachedClientId: String = ""

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    data class VerifiedSoundCloudProfile(
        val credentials: ExternalSessionCredentials,
        val username: String,
        val avatarUrl: String?,
    )

    suspend fun verifyOAuthSession(
        oauthToken: String,
        hintClientId: String = "",
    ): Result<VerifiedSoundCloudProfile> = runCatching {
        withContext(Dispatchers.IO) {
            val token = oauthToken.trim()
            require(token.isNotEmpty()) { "Token de SoundCloud vacío" }

            val clientId = hintClientId.takeIf { it.isNotBlank() } ?: resolvePublicClientId()
            require(clientId.isNotBlank()) { "No se pudo obtener el identificador de sesión de SoundCloud" }

            val me = getAuthedJson(
                url = "$API_V2/me?client_id=$clientId",
                oauthToken = token,
            ) ?: error("No se pudo verificar la cuenta de SoundCloud")

            parseMeProfile(token, clientId, me)
        }
    }

    internal fun parseMeProfile(
        oauthToken: String,
        clientId: String,
        me: JSONObject,
    ): VerifiedSoundCloudProfile {
        val token = oauthToken.trim()
        require(token.isNotEmpty()) { "Token de SoundCloud vacío" }
        require(clientId.isNotBlank()) { "Identificador de SoundCloud vacío" }
        val userId = me.optLong("id", 0L)
        require(userId > 0L) { "Sesión de SoundCloud no válida" }

        val username = me.optString("username", "").ifBlank {
            me.optString("full_name", "").ifBlank { "SoundCloud #$userId" }
        }
        val avatar = me.optString("avatar_url", "").takeIf { it.isNotBlank() }

        return VerifiedSoundCloudProfile(
            credentials = ExternalSessionCredentials(
                primaryToken = token,
                clientId = clientId,
                userId = userId.toString(),
            ),
            username = username,
            avatarUrl = avatar,
        )
    }

    override suspend fun fetchLibrary(creds: ExternalSessionCredentials): Result<RemoteLibrarySnapshot> =
        runCatching {
            withContext(Dispatchers.IO) {
                val token = creds.primaryToken
                val clientId = creds.clientId.takeIf { it.isNotBlank() } ?: resolvePublicClientId()
                val verified = verifyOAuthSession(token, clientId).getOrThrow()
                val userId = verified.credentials.userId
                val activeClientId = verified.credentials.clientId

                val likedTracks = fetchLikedTracks(userId, activeClientId, token)
                val playlists = fetchUserPlaylists(userId, activeClientId, token)

                RemoteLibrarySnapshot(
                    userId = userId,
                    username = verified.username,
                    avatarUrl = verified.avatarUrl,
                    likedTracks = likedTracks,
                    playlists = playlists,
                )
            }
        }

    private fun fetchLikedTracks(
        userId: String,
        clientId: String,
        oauthToken: String,
    ): List<RemoteTrack> {
        val out = ArrayList<RemoteTrack>()
        var nextUrl: String? = "$API_V2/users/$userId/track_likes?client_id=$clientId&limit=100&offset=0"
        var pages = 0
        while (nextUrl != null && pages < 10) {
            pages++
            val resolvedUrl = appendClientIdIfMissing(nextUrl, clientId)
            val json = getAuthedJson(resolvedUrl, oauthToken) ?: break
            val collection = json.optJSONArray("collection") ?: break
            for (i in 0 until collection.length()) {
                val entry = collection.optJSONObject(i) ?: continue
                val trackObj = entry.optJSONObject("track") ?: continue
                parseTrack(trackObj)?.let { out += it }
            }
            nextUrl = json.optString("next_href", "").takeIf { it.isNotBlank() }
        }
        return out
    }

    private fun fetchUserPlaylists(
        userId: String,
        clientId: String,
        oauthToken: String,
    ): List<RemotePlaylist> {
        val playlists = ArrayList<RemotePlaylist>()
        var nextUrl: String? =
            "$API_V2/users/$userId/playlists_without_albums?client_id=$clientId&limit=50&offset=0"
        var pages = 0
        while (nextUrl != null && pages < 5) {
            pages++
            val json = getAuthedJson(appendClientIdIfMissing(nextUrl, clientId), oauthToken) ?: break
            val collection = json.optJSONArray("collection") ?: break
            for (i in 0 until collection.length()) {
                val pl = collection.optJSONObject(i) ?: continue
                val id = pl.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
                val title = pl.optString("title", "").trim().ifBlank { continue }
                val artwork = normalizeArtworkUrl(pl.optString("artwork_url", ""))
                val rawTracks = pl.optJSONArray("tracks") ?: JSONArray()
                val hydrated = hydrateTracks(rawTracks, clientId, oauthToken)
                if (hydrated.isNotEmpty()) {
                    playlists += RemotePlaylist(id = id, name = title, thumbnailUrl = artwork, tracks = hydrated)
                }
            }
            nextUrl = json.optString("next_href", "").takeIf { it.isNotBlank() }
        }
        return playlists
    }

    private fun hydrateTracks(
        array: JSONArray,
        clientId: String,
        oauthToken: String,
    ): List<RemoteTrack> {
        val resolved = ArrayList<RemoteTrack>(array.length())
        val missingIds = ArrayList<Long>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val parsed = parseTrack(obj)
            if (parsed != null) {
                resolved += parsed
            } else {
                val tid = obj.optLong("id", 0L)
                if (tid > 0L) missingIds += tid
            }
        }
        if (missingIds.isNotEmpty()) {
            for (chunk in missingIds.chunked(50)) {
                val idsParam = chunk.joinToString(",")
                val raw = getAuthedRaw("$API_V2/tracks?ids=$idsParam&client_id=$clientId", oauthToken)
                    ?: continue
                val arr = runCatching { JSONArray(raw) }.getOrNull() ?: continue
                for (i in 0 until arr.length()) {
                    parseTrack(arr.optJSONObject(i))?.let { resolved += it }
                }
            }
        }
        return resolved
    }

    internal fun parseTrack(obj: JSONObject?): RemoteTrack? {
        if (obj == null) return null
        val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: return null
        val title = obj.optString("title", "").trim()
        if (title.isBlank()) return null
        val user = obj.optJSONObject("user")
        val artist = user?.optString("username", "")?.trim().orEmpty()
        val thumb = normalizeArtworkUrl(obj.optString("artwork_url", ""))
            ?: normalizeArtworkUrl(user?.optString("avatar_url", "").orEmpty())
        val durationMs = obj.optInt("duration", 0).coerceAtLeast(0)
        return RemoteTrack(
            remoteId = id,
            title = title,
            artist = artist,
            durationMs = durationMs,
            thumbnailUrl = thumb,
        )
    }

    private fun normalizeArtworkUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        return clean.replace("-large.", "-t500x500.")
    }

    private fun appendClientIdIfMissing(url: String, clientId: String): String {
        if (url.contains("client_id=")) return url
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}client_id=$clientId"
    }

    internal fun extractClientIdFromJs(js: String): String? {
        val clientIdRegex = Regex("""client_id:"([a-zA-Z0-9]{20,40})"""")
        return clientIdRegex.find(js)?.groupValues?.getOrNull(1)
    }

    private fun resolvePublicClientId(): String {
        cachedClientId.takeIf { it.isNotBlank() }?.let { return it }
        val scriptRegex = Regex("""src="(https://a-v2\.sndcdn\.com/assets/[^"]+\.js)"""")
        runCatching {
            val html = getPlainString(WEB_HOME).orEmpty()
            val scripts = scriptRegex.findAll(html).map { it.groupValues[1] }.toList().reversed()
            for (scriptUrl in scripts.take(5)) {
                val js = getPlainString(scriptUrl).orEmpty()
                val found = extractClientIdFromJs(js)
                if (found != null) {
                    cachedClientId = found
                    return cachedClientId
                }
            }
        }.onFailure {
            Timber.w(it, "SoundCloud client_id lookup failed")
        }
        return cachedClientId
    }

    private fun getPlainString(url: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()
        }
    }.getOrNull()

    private fun getAuthedRaw(url: String, oauthToken: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Authorization", "OAuth $oauthToken")
            .header("Accept", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            resp.body?.string()
        }
    }.getOrNull()

    private fun getAuthedJson(url: String, oauthToken: String): JSONObject? =
        getAuthedRaw(url, oauthToken)?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONObject(it) }.getOrNull()
        }
}
