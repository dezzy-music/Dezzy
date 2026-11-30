/**
 * Dezzy Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.dezzy.music.platforms

import androidx.annotation.DrawableRes
import com.dezzy.music.R

/**
 * Plataformas musicales soportadas para iniciar sesión dentro de Dezzy
 * e importar automáticamente favoritos, playlists y álbumes guardados.
 */
enum class ExternalPlatform(
    val id: String,
    val displayName: String,
    val loginUrl: String,
    val cookieOrigins: List<String>,
    val description: String,
    @DrawableRes val iconRes: Int,
) {
    DEEZER(
        id = "deezer",
        displayName = "Deezer",
        loginUrl = "https://account.deezer.com/login/",
        cookieOrigins = listOf("https://www.deezer.com", "https://account.deezer.com"),
        description = "Importa favoritas, playlists y álbumes (con soporte ISRC)",
        iconRes = R.drawable.ic_brand_deezer,
    ),
    SOUNDCLOUD(
        id = "soundcloud",
        displayName = "SoundCloud",
        loginUrl = "https://soundcloud.com/signin",
        cookieOrigins = listOf("https://soundcloud.com", "https://api-v2.soundcloud.com"),
        description = "Importa Me gusta y playlists desde tu cuenta",
        iconRes = R.drawable.ic_brand_soundcloud,
    ),
    APPLE_MUSIC(
        id = "apple_music",
        displayName = "Apple Music",
        loginUrl = "https://music.apple.com/login",
        cookieOrigins = listOf("https://music.apple.com", "https://amp-api.music.apple.com"),
        description = "Importa canciones, playlists y álbumes de tu biblioteca Apple",
        iconRes = R.drawable.ic_brand_apple_music,
    ),
    TIDAL(
        id = "tidal",
        displayName = "Tidal",
        loginUrl = "https://listen.tidal.com/",
        cookieOrigins = listOf("https://listen.tidal.com", "https://login.tidal.com"),
        description = "Importa pistas favoritas, playlists y álbumes",
        iconRes = R.drawable.ic_brand_tidal,
    ),
    ;

    companion object {
        fun fromId(id: String?): ExternalPlatform? = entries.firstOrNull { it.id == id }
    }
}

data class RemoteTrack(
    val remoteId: String,
    val title: String,
    val artist: String,
    val durationMs: Int = 0,
    val thumbnailUrl: String? = null,
    val albumTitle: String? = null,
    val explicit: Boolean = false,
    val isrc: String? = null,
)

data class RemotePlaylist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val tracks: List<RemoteTrack>,
)

data class RemoteLibrarySnapshot(
    val userId: String,
    val username: String,
    val avatarUrl: String? = null,
    val likedTracks: List<RemoteTrack> = emptyList(),
    val playlists: List<RemotePlaylist> = emptyList(),
)

/**
 * Credenciales efímeras descifradas en RAM exclusivamente para peticiones API.
 * Nunca se imprimen en logs ni se exponen en la UI.
 */
data class ExternalSessionCredentials(
    val primaryToken: String,
    val secondaryToken: String = "",
    val clientId: String = "",
    val userId: String = "",
    val countryCode: String = "",
)

/** Estado público (sin cookies ni tokens) mostrado en la interfaz de Dezzy. */
data class ExternalAccountState(
    val platform: ExternalPlatform,
    val connected: Boolean = false,
    val enabled: Boolean = true,
    val useForSearch: Boolean = false,
    val username: String = "",
    val avatarUrl: String? = null,
    val autoSync: Boolean = true,
    val syncLikes: Boolean = true,
    /**
     * Bifurcación idéntica a Spotify (`SpotifyPreloadLikedAsPlaylistKey`):
     * - true: crea una playlist dedicada ("Me gusta de X") sin tocar los Me gusta globales de la app.
     * - false: además de la playlist, marca cada pista como Me gusta en la biblioteca global.
     */
    val likedAsPlaylistOnly: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
    val lastSummary: String = "",
)

interface ExternalPlatformClient {
    val platform: ExternalPlatform

    suspend fun fetchLibrary(creds: ExternalSessionCredentials): Result<RemoteLibrarySnapshot>
}
